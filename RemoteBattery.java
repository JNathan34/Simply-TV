package uk.plexpoint.tvhome;

import android.bluetooth.*;
import android.content.*;
import android.os.Build;
import android.os.SystemClock;
import android.view.InputDevice;
import java.util.*;

/** Only the active remote. Never substitute the TV, a phone, or a paired headset. */
final class RemoteBattery extends BroadcastReceiver {
    private static final String LEVEL="android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String AMAZON="amazon.bluetooth.input.profile.action.BATTERY_LEVEL_UPDATE";
    private static final UUID SERVICE=UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID VALUE=UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private final Home h;
    private boolean registered;
    private long measured,attempt;
    private String device="";
    private int percent=-1;
    private final SessionPolicy.Battery stable=new SessionPolicy.Battery();
    private BluetoothGatt pending;
    private final Runnable timeout=this::closeGatt;

    RemoteBattery(Home home){h=home;}
    private boolean allowed(){return h.panels.devices.nearby.canConnect();}
    private static boolean remote(String name){
        if(name==null)return false;
        String n=name.trim().toLowerCase(Locale.ROOT);
        return n.equals("ar")||n.equals("ar keyboard")||n.contains("remote")&&
            (n.contains("fire tv")||n.contains("amazon")||n.contains("alexa")||n.contains("google tv")||n.contains("android tv"));
    }
    void listen(){
        if(registered||!allowed())return;
        IntentFilter f=new IntentFilter(LEVEL);
        f.addAction(AMAZON);f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        try{
            if(Build.VERSION.SDK_INT>=33)h.registerReceiver(this,f,Context.RECEIVER_EXPORTED);
            else h.registerReceiver(this,f);
            registered=true;
        }catch(RuntimeException denied){}
    }
    void release(){
        closeGatt();
        if(registered)try{h.unregisterReceiver(this);}catch(RuntimeException ignored){}
        registered=false;
    }
    private void closeGatt(){
        h.handler.removeCallbacks(timeout);
        BluetoothGatt g=pending;pending=null;
        if(g!=null)try{g.close();}catch(RuntimeException ignored){}
    }
    private void set(int n){
        if(n<0||n>100)return;
        long now=SystemClock.elapsedRealtime();
        int old=percent;
        boolean stale=now-measured>=3600000L;
        percent=stable.accept(n,now);measured=now;
        if((old!=percent||stale)&&h.active&&h.panels.mode==Panels.ACCOUNT)h.refresh();
    }
    private InputDevice current(){
        InputDevice found=null;
        for(int id:InputDevice.getDeviceIds()){
            InputDevice d=InputDevice.getDevice(id);
            if(d==null||d.isVirtual()||!d.isEnabled()||!d.supportsSource(InputDevice.SOURCE_DPAD))continue;
            if(!remote(d.getName())&&!(d.getVendorId()==0x0171&&d.getName().toLowerCase(Locale.ROOT).contains("remote")))continue;
            if(found!=null&&!found.getDescriptor().equals(d.getDescriptor()))return null;
            found=d;
        }
        return found;
    }
    private boolean match(InputDevice input){
        String key=input==null?"":input.getDescriptor();
        if(!key.equals(device)){
            device=key;percent=-1;stable.reset();measured=attempt=0;closeGatt();
        }
        return input!=null;
    }
    @Override public void onReceive(Context context,Intent i){
        if(!allowed())return;
        try{
            BluetoothDevice b=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if(b==null||!remote(b.getName())||b.getBondState()!=BluetoothDevice.BOND_BONDED)return;
            if(BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(i.getAction())){
                percent=-1;attempt=0;closeGatt();h.refresh();return;
            }
            if(!match(current()))return;
            int n=i.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL",-1);
            if(n<0&&AMAZON.equals(i.getAction()))n=i.getIntExtra("amazon.bluetooth.input.profile.extra.BATTERY_LEVEL",-1);
            set(n);
        }catch(RuntimeException ignored){}
    }
    String label(){return percent>=0&&SystemClock.elapsedRealtime()-measured<3600000L?percent+"%":"";}
    void check(){
        if(!h.active)return;
        listen();
        try{
            InputDevice input=current();
            if(!match(input))return;
            if(Build.VERSION.SDK_INT>=31){
                android.hardware.BatteryState state=input.getBatteryState();
                float level=state.getCapacity();
                if(state.isPresent()&&level>=0&&level<=1){set(Math.round(100*level));return;}
            }
            long now=SystemClock.elapsedRealtime();
            if(!allowed()||pending!=null||percent>=0&&now-measured<300000||attempt!=0&&now-attempt<60000)return;
            attempt=now;
            BluetoothManager m=h.getSystemService(BluetoothManager.class);
            if(m==null)return;
            BluetoothDevice only=null;
            for(BluetoothDevice b:m.getConnectedDevices(BluetoothProfile.GATT)){
                if(b.getBondState()!=BluetoothDevice.BOND_BONDED||!remote(b.getName()))continue;
                if(only!=null)return;
                only=b;
            }
            // One read on an existing LE link. No discovery scan, pairing or polling service.
            if(only!=null){
                pending=only.connectGatt(h.getApplicationContext(),false,callback,BluetoothDevice.TRANSPORT_LE);
                h.handler.postDelayed(timeout,4500);
            }
        }catch(RuntimeException ignored){closeGatt();}
    }
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){
            h.handler.post(()->{
                if(g!=pending)return;
                try{if(status==0&&state==BluetoothProfile.STATE_CONNECTED&&g.discoverServices())return;}
                catch(RuntimeException ignored){}
                closeGatt();
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int status){
            h.handler.post(()->{
                if(g!=pending)return;
                try{
                    BluetoothGattService s=g.getService(SERVICE);
                    BluetoothGattCharacteristic ch=s==null?null:s.getCharacteristic(VALUE);
                    if(status==0&&ch!=null&&g.readCharacteristic(ch))return;
                }catch(RuntimeException ignored){}
                closeGatt();
            });
        }
        @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,int status){
            onCharacteristicRead(g,ch,ch.getValue(),status);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] data,int status){
            int n=status==0&&VALUE.equals(ch.getUuid())&&data!=null&&data.length==1?data[0]&255:-1;
            h.handler.post(()->{if(g==pending){set(n);closeGatt();}});
        }
    };
}

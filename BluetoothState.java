package uk.plexpoint.tvhome;

import android.bluetooth.*;
import android.media.*;
import android.os.Build;
import java.util.*;

/** One definition of Connected for the tile and the accessory list.
 * Only accept an active Bluetooth profile or output that maps to a bonded device.
 * Android retains some sleeping remotes in the input list, so names alone are insufficient.
 */
final class BluetoothState {
    private final Nearby n;
    private final Map<Integer,BluetoothProfile> profiles=new HashMap<>();
    private BluetoothProfile.ServiceListener observer;
    BluetoothState(Nearby nearby){n=nearby;}
    void watch(){
        boolean visible=n.h.active&&(n.p.mode==Panels.ACCOUNT||n.p.mode==Panels.BLUETOOTH);
        if(!visible||!n.canConnect()){stop();return;}
        if(observer!=null)return;
        try{
            final BluetoothAdapter adapter=n.bt();
            if(adapter==null||!adapter.isEnabled())return;
            observer=new BluetoothProfile.ServiceListener(){
                @Override public void onServiceConnected(int type,BluetoothProfile proxy){
                    if(this!=observer){release(type,proxy);return;}
                    profiles.put(type,proxy);
                    update();
                }
                @Override public void onServiceDisconnected(int type){
                    if(this!=observer)return;
                    profiles.remove(type);update();
                }
            };
            for(int profile:new int[]{BluetoothProfile.A2DP,BluetoothProfile.HEADSET})
                adapter.getProfileProxy(n.h.getApplicationContext(),observer,profile);
        }catch(RuntimeException ignored){}
    }
    private void update(){
        if(n.h.active&&(n.p.mode==Panels.ACCOUNT||n.p.mode==Panels.BLUETOOTH)){n.p.build();n.h.refresh();}
    }
    private void release(int type,BluetoothProfile proxy){
        try{n.bt().closeProfileProxy(type,proxy);}catch(RuntimeException ignored){}
    }
    void stop(){
        if(observer==null)return;
        observer=null;
        for(Map.Entry<Integer,BluetoothProfile> entry:profiles.entrySet())release(entry.getKey(),entry.getValue());
        profiles.clear();
    }
    Set<BluetoothDevice> active(Set<BluetoothDevice> paired){
        Set<BluetoothDevice> live=new HashSet<>();
        for(BluetoothProfile profile:profiles.values())try{live.addAll(profile.getConnectedDevices());}catch(RuntimeException ignored){}
        try{
            BluetoothManager manager=n.h.getSystemService(BluetoothManager.class);
            if(manager!=null)live.addAll(manager.getConnectedDevices(BluetoothProfile.GATT));
        }catch(RuntimeException ignored){}
        if(Build.VERSION.SDK_INT>=28)try{
            AudioManager audio=n.h.getSystemService(AudioManager.class);
            for(AudioDeviceInfo output:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
                if(output.getType()!=AudioDeviceInfo.TYPE_BLUETOOTH_A2DP&&output.getType()!=AudioDeviceInfo.TYPE_BLUETOOTH_SCO)continue;
                for(BluetoothDevice b:paired)if(b.getAddress().equalsIgnoreCase(output.getAddress()))live.add(b);
            }
        }catch(RuntimeException ignored){}
        live.retainAll(paired);return live;
    }
    String summary(){
        if(!n.canConnect())return "View devices";
        try{
            BluetoothAdapter radio=n.bt();
            if(radio==null)return "Unavailable";
            if(!radio.isEnabled())return "Off";
            return active(radio.getBondedDevices()).isEmpty()?"Not connected":"Connected";
        }catch(RuntimeException unavailable){return "View devices";}
    }
}

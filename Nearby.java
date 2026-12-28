package uk.plexpoint.tvhome;

import android.Manifest.permission;
import android.bluetooth.*;
import android.content.*;
import android.net.wifi.*;
import android.os.Build;
import android.os.SystemClock;

import java.util.*;
import static uk.plexpoint.tvhome.Panels.*;

/** Scans start only from an explicit remote action. No network or device history is logged. */
@SuppressWarnings("deprecation")
final class Nearby {
    final DevicePanels d;
    final Panels p;
    final Home h;
    static final int WIFI_REQUEST=904, BOND_REQUEST=905, BT_REQUEST=906;
    final LinkedHashMap<String,BluetoothDevice> seen=new LinkedHashMap<>();
    final LinkedHashMap<String,Choice> choices=new LinkedHashMap<>();
    BluetoothDevice device;
    Choice target;
    boolean registered,discovering,scanning;
    long lastScan;
    String status="";
    Nearby(DevicePanels view){d=view;p=d.p;h=d.h;}
    static final class Choice{
        final String name;
        String type;
        int saved=-1;
        Choice(String n,String t){name=n;type=t;}
    }
    WifiManager wifi(){return h.getApplicationContext().getSystemService(WifiManager.class);}
    BluetoothAdapter bt(){
        BluetoothManager manager=h.getSystemService(BluetoothManager.class);
        return manager==null?null:manager.getAdapter();
    }
    String networkStatus(String link){
        if(link.equals("Offline"))return "Offline";
        if(link.contains("unavailable"))return "Unavailable";
        if(link.contains("Check internet"))return "No internet";
        // Only read an SSID if the user already allowed Wi-Fi discovery.
        if(link.startsWith("Wi-Fi")&&location())try{
            WifiInfo info=wifi().getConnectionInfo();
            String value=info==null?null:info.getSSID();
            if(value!=null&&value.startsWith("\"")&&value.endsWith("\"")&&value.length()>=2)
                value=value.substring(1,value.length()-1);
            if(value!=null&&!value.isEmpty()&&!value.equalsIgnoreCase("<unknown ssid>")&&!value.equals("0x"))
                return value.replaceAll("[\\p{Cc}\\p{Cf}]"," ");
        }catch(RuntimeException ignored){}
        return "Connected";
    }
    String bluetoothStatus(){
        if(!canConnect())return "View devices";
        try{
            BluetoothAdapter a=bt();if(a==null)return "Unavailable";
            if(!a.isEnabled())return "Off";
            // An accessory may be paired and asleep. Only claim a live connection on positive evidence.
            for(int profile:new int[]{BluetoothProfile.A2DP,BluetoothProfile.HEADSET})
                if(a.getProfileConnectionState(profile)==BluetoothProfile.STATE_CONNECTED)return "Connected";
            if("Bluetooth".equals(p.tv.audioOutput()))return "Connected";
            try{
                BluetoothManager bt=h.getSystemService(BluetoothManager.class);
                if(bt!=null&&!bt.getConnectedDevices(BluetoothProfile.GATT).isEmpty())return "Connected";
            }catch(RuntimeException ignored){}
            Set<BluetoothDevice> paired=a.getBondedDevices();
            for(int id:android.view.InputDevice.getDeviceIds()){
                android.view.InputDevice input=android.view.InputDevice.getDevice(id);
                if(input==null||input.isVirtual()||(Build.VERSION.SDK_INT>=29&&!input.isExternal()))continue;
                String name=input.getName().toLowerCase(Locale.ROOT);
                for(BluetoothDevice bonded:paired){
                    String label=bonded.getName();
                    if(label!=null&&!label.isEmpty()&&(name.equals(label.toLowerCase(Locale.ROOT))||
                        name.startsWith(label.toLowerCase(Locale.ROOT)+" ")))return "Connected";
                }
            }
            return "On";
        }catch(RuntimeException unavailable){return "View devices";}
    }
    boolean location(){
        return d.granted(permission.ACCESS_FINE_LOCATION)||(Build.VERSION.SDK_INT<29&&d.granted(permission.ACCESS_COARSE_LOCATION));
    }
    boolean canConnect(){return Build.VERSION.SDK_INT>=31?d.granted(permission.BLUETOOTH_CONNECT):d.granted(permission.BLUETOOTH);}
    boolean canScan(){return Build.VERSION.SDK_INT>=31?d.granted(permission.BLUETOOTH_SCAN)&&canConnect():location();}
    void request(int code){
        if(!"uk.plexpoint.tvhome".equals(h.getPackageName())){h.toast("Offline preview");return;}
        try{
            String[] permissions;
            if(Build.VERSION.SDK_INT>=31){
                permissions=code==BOND_REQUEST?new String[]{permission.BLUETOOTH_CONNECT}
                    :new String[]{permission.BLUETOOTH_CONNECT,permission.BLUETOOTH_SCAN};
            }else permissions=new String[]{Build.VERSION.SDK_INT<29?permission.ACCESS_COARSE_LOCATION:permission.ACCESS_FINE_LOCATION};
            h.requestPermissions(permissions,code);
        }catch(RuntimeException unavailable){h.toast("Permission unavailable");}
    }
    void permissionResult(int code){
        if(code==BOND_REQUEST&&p.mode==BLUETOOTH&&canConnect()){p.build();h.refresh();return;}
        if(code==BT_REQUEST&&p.mode==BLUETOOTH&&canScan()){findBluetooth();return;}
        if(code==WIFI_REQUEST&&p.mode==NETWORK&&location()){findWifi();return;}
        if(code>=WIFI_REQUEST&&code<=BT_REQUEST)h.toast("Nearby access was not granted");
    }
    final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent i){
            try{
                String action=i.getAction();
                if(BluetoothDevice.ACTION_FOUND.equals(action)&&p.mode==SCANNER){
                    BluetoothDevice b=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if(b!=null&&b.getBondState()==BluetoothDevice.BOND_NONE&&b.getName()!=null)seen.put(b.getAddress(),b);
                }else if(BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)&&p.mode==SCANNER){
                    discovering=false;status=seen.isEmpty()?"No accessories found.":"Choose a device to pair.";
                }else if(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(action)&&p.mode==NETWORKS){
                    scanning=false;readNetworks();
                }else return;
                p.build();h.refresh();
            }catch(RuntimeException ignored){}
        }
    };
    final Runnable timeout=this::expired;
    void expired(){
        if(p.mode!=SCANNER&&p.mode!=NETWORKS)return;
        stopScan();status=p.mode==SCANNER?"Scan complete":"Showing available networks";
        p.build();h.refresh();
    };
    void listen(boolean wifi){
        IntentFilter filter=new IntentFilter();
        if(wifi)filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        else{filter.addAction(BluetoothDevice.ACTION_FOUND);filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);}
        if(Build.VERSION.SDK_INT>=33)h.registerReceiver(receiver,filter,Context.RECEIVER_EXPORTED);
        else h.registerReceiver(receiver,filter);
        registered=true;h.handler.postDelayed(timeout,18000);
    }
    void stopScan(){
        h.handler.removeCallbacks(timeout);
        if(registered)try{h.unregisterReceiver(receiver);}catch(RuntimeException ignored){}
        if(discovering&&canScan())try{bt().cancelDiscovery();}catch(RuntimeException ignored){}
        registered=discovering=scanning=false;
    }
    void close(){if(joining!=-1)restore();stopScan();seen.clear();choices.clear();device=null;target=null;}
    void findBluetooth(){
        if(!canScan()){request(BT_REQUEST);return;}
        stopScan();seen.clear();
        try{
            if(bt()==null||!bt().isEnabled()){h.toast("Bluetooth is off");return;}
            if(p.mode!=SCANNER)p.push(SCANNER);
            listen(false);
            discovering=bt().startDiscovery();
            status=discovering?"Looking for nearby devices…":"Discovery unavailable. Check device permissions.";
        }catch(RuntimeException e){stopScan();status="Couldn’t scan for devices.";}
        p.build();h.refresh();
    }
    void confirmDevice(BluetoothDevice b){stopScan();device=b;p.push(PAIR);}
    void pair(){
        try{
            if(device==null||!canConnect())return;
            boolean requested=device.createBond();
            h.toast(requested?"Pairing requested":"Couldn’t start pairing");
            p.previous();
        }catch(RuntimeException e){h.toast("Pairing is restricted on this device");}
    }
    void findWifi(){
        if(Build.VERSION.SDK_INT>28){h.toast("Network changes are managed by the device");return;}
        if(!location()){request(WIFI_REQUEST);return;}
        stopScan();
        try{
            if(!wifi().isWifiEnabled()){h.toast("Wi-Fi is switched off");return;}
            if(p.mode!=NETWORKS)p.push(NETWORKS);
            readNetworks();
            if(lastScan==0||SystemClock.elapsedRealtime()-lastScan>30000){
                listen(true);scanning=wifi().startScan();lastScan=SystemClock.elapsedRealtime();
                if(scanning)status="Looking for nearby networks…";
            }
        }catch(RuntimeException denied){stopScan();status="Scanning unavailable. Check location access.";}
        p.build();h.refresh();
    }
    static String unquote(String text){
        if(text==null||text.equals(WifiManager.UNKNOWN_SSID))return "";
        return text.length()>1&&text.startsWith("\"")&&text.endsWith("\"")?text.substring(1,text.length()-1):text;
    }
    void readNetworks(){
        choices.clear();
        List<WifiConfiguration> saved=wifi().getConfiguredNetworks();
        if(saved!=null)for(WifiConfiguration config:saved){
            String name=unquote(config.SSID);
            if(name.isEmpty()||config.networkId<0)continue;
            Choice c=new Choice(name,"Saved");c.saved=config.networkId;choices.put(name,c);
        }
        List<ScanResult> scans=wifi().getScanResults();
        if(scans!=null){
            scans=new ArrayList<>(scans);scans.sort((a,b)->Integer.compare(b.level,a.level));
            for(ScanResult r:scans){
                String name=r.SSID;
                if(name==null||name.isEmpty()||choices.containsKey(name))continue;
                String caps=r.capabilities.toUpperCase(Locale.ROOT);
                String type=caps.contains("PSK")&&!caps.contains("EAP")?"WPA":
                    caps.matches("(\\[ESS\\])?(\\[WPS\\])?")?"Open":"Restricted";
                choices.put(name,new Choice(name,type));
            }
        }
        status=choices.isEmpty()?"No networks found. Check location access.":"Select a network";
    }
    void pick(Choice c){
        stopScan();target=c;
        if(c.type.equals("Restricted")){h.toast("This network needs system authentication");return;}
        p.push(JOIN);
    }
    int prior=-1,joining=-1,added=-1;
    int tries;
    final Runnable verify=new Runnable(){public void run(){
        try{
            WifiInfo info=wifi().getConnectionInfo();
            if(info!=null&&info.getNetworkId()==joining&&info.getSupplicantState()==SupplicantState.COMPLETED){
                h.toast("Connected");joining=prior=added=-1;
                if(p.mode==NETWORKS){readNetworks();p.build();h.refresh();}return;
            }
            if(++tries<20){h.handler.postDelayed(this,1000);return;}
        }catch(RuntimeException ignored){}
        restore();
    }};
    void restore(){
        h.handler.removeCallbacks(verify);
        try{
            if(added!=-1)wifi().removeNetwork(added);
            if(prior!=-1)wifi().enableNetwork(prior,true);
        }catch(RuntimeException ignored){}
        joining=prior=added=-1;h.toast("Couldn’t connect. Check the network.");
    }
    void join(String pass){
        if(target==null||Build.VERSION.SDK_INT>28||!location()||joining!=-1)return;
        boolean protectedNet=target.type.equals("WPA");
        if(protectedNet&&(pass.length()<8||pass.length()>63||!pass.matches("[ -~]+"))){
            h.toast("Use 8 to 63 characters");return;
        }
        try{
            WifiManager w=wifi();
            if(!safe(target.name)||protectedNet&&!safe(pass)){h.toast("This network needs system sign-in");return;}
            int id=target.saved;
            WifiInfo current=w.getConnectionInfo();prior=current==null?-1:current.getNetworkId();
            if(id>=0&&id==prior){h.toast("Already connected");return;}
            if(id<0){
                WifiConfiguration cfg=new WifiConfiguration();
                cfg.SSID="\""+target.name+"\"";
                if(protectedNet){cfg.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);cfg.preSharedKey="\""+pass+"\"";}
                else if(target.type.equals("Open"))cfg.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                else return;
                id=w.addNetwork(cfg);cfg.preSharedKey=null;added=id;
            }
            if(id<0||!w.enableNetwork(id,true)){restore();return;}
            joining=id;tries=0;
            if(p.mode==PASSWORD)p.previous();
            if(p.mode==JOIN)p.previous();
            h.toast("Connecting…");h.handler.postDelayed(verify,1000);
        }catch(RuntimeException failure){restore();}
    }
    static boolean safe(String s){return !s.isEmpty()&&s.indexOf('"')<0&&s.indexOf('\\')<0&&!s.matches(".*[\\p{Cntrl}].*");}
    void build(){
        switch(p.mode){
            case NETWORK:
                p.heading="Wi-Fi & network";
                p.sub=p.tv.connection();
                WifiManager manager=wifi();
                if(manager!=null&&manager.isWifiEnabled()){
                    try{
                        WifiInfo info=manager.getConnectionInfo();
                        String ssid=unquote(info.getSSID());
                        if(!ssid.isEmpty())d.info("wifi",ssid,"Connected");
                        if(info.getLinkSpeed()>0)d.info("wifi","Link speed",info.getLinkSpeed()+" Mbps");
                    }catch(RuntimeException ignored){}
                    if(Build.VERSION.SDK_INT<=28){
                        d.row("wifi","Choose a network",this::findWifi);
                        if(!location())p.sub+="\nScanning requires location permission.";
                    }else p.sub+="\nThis version of Android manages Wi-Fi changes.";
                }else p.sub+="\nWi-Fi is off.";
                d.row("refresh","Refresh connection",()->{p.build();h.refresh();});break;
            case NETWORKS:
                p.heading="Wi-Fi networks";p.sub=status;
                d.row("refresh",scanning?"Scanning…":"Scan again",this::findWifi);
                for(Choice choice:choices.values())d.value("wifi",choice.name,choice.type,()->pick(choice));
                break;
            case JOIN:
                p.heading=target.name;
                p.sub=target.type.equals("Open")?"Open network. Traffic may be visible to others.":"Switch the TV to this Wi-Fi network?";
                d.row("undo","Cancel",p::previous);
                if(target.type.equals("WPA"))d.row("privacy","Enter password",d::password);
                else d.row("wifi","Connect",()->join(""));
                break;
            case PASSWORD:p.heading=target.name;break;
            case BLUETOOTH:
                p.heading="Bluetooth";p.sub="Paired devices";
                if(bt()==null){p.sub="No Bluetooth adapter found.";d.back();return;}
                if(!canConnect()){d.row("bluetooth","Allow nearby devices",()->request(BOND_REQUEST));return;}
                if(!bt().isEnabled()){p.sub="Bluetooth is off.";d.back();return;}
                d.row("add","Pair an accessory",this::findBluetooth);
                if(!canScan()&&Build.VERSION.SDK_INT<=30)p.sub="Scanning requires location permission.";
                for(BluetoothDevice b:bt().getBondedDevices()){
                    String name=b.getName();
                    if(name!=null)d.info("bluetooth",name,"Paired");
                }
                break;
            case SCANNER:
                p.heading="Accessories";p.sub=status;
                d.row("refresh",discovering?"Searching…":"Scan again",this::findBluetooth);
                for(BluetoothDevice b:seen.values())if(b.getName()!=null)d.row("bluetooth",b.getName(),()->confirmDevice(b));
                break;
            case PAIR:
                p.heading="Pair accessory?";
                p.sub=device.getName();d.row("undo","Cancel",p::previous);d.row("bluetooth","Pair",this::pair);break;
            default:d.back();
        }
    }
}

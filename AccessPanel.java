package uk.plexpoint.tvhome;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import static uk.plexpoint.tvhome.Panels.*;

/** Permission requests are always initiated by an explicit selection. Never change an app-op. */
final class AccessPanel {
    final Home h;
    final Panels p;
    final Nearby nearby;
    final boolean fire;
    private boolean pendingSystem;
    private int denied;
    private static final String SCREEN="permissions.return",TIME="permissions.time",FROM_UPDATE="permissions.update";
    AccessPanel(Nearby n){
        h=n.h;p=n.p;nearby=n;
        fire=Build.MANUFACTURER.equalsIgnoreCase("Amazon");
    }
    boolean installer(){
        try{return h.getPackageManager().canRequestPackageInstalls();}
        catch(RuntimeException unsupported){return false;}
    }
    boolean allowed(int kind){
        if(kind==WIFI_ALLOW)return nearby.location();
        if(kind==BT_ALLOW)return nearby.canConnect()&&(Build.VERSION.SDK_INT<31||nearby.canScan());
        return installer();
    }
    String state(int kind){
        if(allowed(kind))return "Allowed";
        if(kind==BT_ALLOW&&nearby.canConnect())return "Paired only";
        return "Not granted";
    }
    String settings(){return fire?"Fire TV settings":"Device settings";}
    void list(){
        p.heading="Permissions";
        p.sub="Select a permission to review or change it.";
        entry("Network scanning","wifi",WIFI_ALLOW);
        entry("Bluetooth","bluetooth",BT_ALLOW);
        entry("Install updates","download",INSTALL_ALLOW);
    }
    private void entry(String label,String icon,int mode){
        p.value(label,state(mode),()->p.push(mode));p.icon(icon);
    }
    void details(){
        int kind=p.mode;
        boolean ok=allowed(kind),wifi=kind==WIFI_ALLOW,install=kind==INSTALL_ALLOW;
        p.heading=install?"Install updates":wifi?"Network scanning":"Bluetooth";
        String reason;
        if(install)reason=ok?"Simply TV can offer verified updates. You still confirm each installation.":
            fire?"In My Fire TV, open Developer Options → Install unknown apps and allow Simply TV. Return here to install.":
            "Allow installs from Simply TV on the next screen. Return here to install the verified update.";
        else if(wifi)reason="Android requires "+(Build.VERSION.SDK_INT>=29?"precise ":"")+
            "location access to find Wi-Fi networks. Names stay on this device. Simply TV never reads GPS coordinates.";
        else if(Build.VERSION.SDK_INT<31)reason="Android grants Bluetooth access at install. To find new accessories, also allow network scanning.";
        else reason="Allow nearby devices to see connected accessories and find new ones when you start a scan.";
        if(denied==kind&&!ok)reason="Access wasn’t granted. Retry or use app permissions in "+settings()+".";
        p.sub=state(kind)+"\n"+reason;
        if(!ok&&!install&&(wifi||Build.VERSION.SDK_INT>=31)){
            p.option("Grant permission",()->nearby.request(wifi?Nearby.WIFI_REQUEST:Nearby.BT_REQUEST));p.icon("check");
        }
        if(kind==BT_ALLOW&&Build.VERSION.SDK_INT<31){
            entry("Network scanning","wifi",WIFI_ALLOW);
        }else{
            if(install&&ok&&h.updates.available()&&!h.updates.busy()){
                p.option("Install now",()->{p.previous();if(p.mode!=UPDATE)p.push(UPDATE);h.updates.select();});p.icon("download");
            }
            p.option((install&&!ok?"Allow in ":"Manage in ")+(fire?"Fire TV settings":"device settings"),()->manage(install));p.icon("external");
        }
        p.option("Back",p::previous);p.icon("undo");
    }
    void manage(boolean install){
        Uri self=Uri.fromParts("package",h.getPackageName(),null);
        Intent target=new Intent(install?Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES:Settings.ACTION_APPLICATION_DETAILS_SETTINGS,self);
        // Android can restart the process as soon as a permission changes.
        h.pref.edit().putInt(SCREEN,p.mode).putLong(TIME,System.currentTimeMillis())
            .putBoolean(FROM_UPDATE,p.contains(UPDATE)).commit();
        pendingSystem=true;
        if(!h.open(target)){
            forget();
            pendingSystem=false;
            h.toast(install?"Open "+settings()+" and choose Install unknown apps":"Open "+settings()+" and choose App permissions");
        }
    }
    private void forget(){h.pref.edit().remove(SCREEN).remove(TIME).remove(FROM_UPDATE).apply();}
    boolean returning(){
        boolean was=pendingSystem;pendingSystem=false;
        if(!h.pref.contains(SCREEN))return was;
        int dialog=h.pref.getInt(SCREEN,0);
        long age=System.currentTimeMillis()-h.pref.getLong(TIME,0);
        boolean update=h.pref.getBoolean(FROM_UPDATE,false);
        forget();
        if(age<0||age>180000||dialog<WIFI_ALLOW||dialog>INSTALL_ALLOW)return was;
        if(p.mode==0&&!h.guard.locked){
            p.open(SETTINGS);p.tv.section=update?7:5;p.tv.inside=true;p.tv.build();
            p.tv.action=update?1:p.tv.actions.size()-1;
            p.push(update?UPDATE:PERMISSIONS);p.index=update?0:dialog-WIFI_ALLOW;
            p.push(dialog);
        }
        if(p.mode==dialog&&allowed(dialog)&&!update)p.previous();
        if(p.mode==dialog&&update&&installer())p.previous();
        return true;
    }
    void requested(){pendingSystem=true;}
    void failed(){pendingSystem=false;}
    void result(int code){
        pendingSystem=false;
        int kind=code==Nearby.WIFI_REQUEST?WIFI_ALLOW:BT_ALLOW;
        denied=allowed(kind)?0:kind;
        if(p.mode==kind||p.mode==PERMISSIONS){
            if(denied==0&&p.mode==kind)p.previous();
            else p.build();
            h.toast(denied==0?"Permission granted":"Permission wasn’t granted");h.refresh();
        }else nearby.permissionResult(code);
    }
}

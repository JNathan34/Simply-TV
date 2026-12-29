package uk.plexpoint.tvhome;

import android.Manifest.permission;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.wifi.*;
import android.os.Build;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;

import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Panels.*;

/** User-initiated, public Android controls. Never open an unrelated settings activity. */
@SuppressWarnings("deprecation")
final class DevicePanels {
    final Home h;
    final Panels p;
    final TvKeys input=new TvKeys(true);
    final Nearby nearby;
    final AccessPanel accessPanel;
    int previousMode=-1,testMode;
    boolean snapshotSecure;
    DevicePanels(Panels panels){p=panels;h=p.h;nearby=new Nearby(this);accessPanel=new AccessPanel(nearby);}
    boolean current(){return p.mode>=DISPLAY&&p.mode<=DEVICE_INFO||p.mode>=WIFI_ALLOW&&p.mode<=INSTALL_ALLOW;}
    void row(String icon,String name,Runnable action){p.option(name,action);p.icon(icon);}
    void value(String icon,String name,String note,Runnable action){p.value(name,note,action);p.icon(icon);}
    void info(String icon,String name,String note){
        value(icon,name,note,()->h.toast(name+"  ·  "+note));
    }
    void toggle(String icon,String name,boolean checked,Runnable action){p.toggle(name,checked,action);p.icon(icon);}
    void back(){row("undo","Back",p::previous);}
    private void clock(boolean twelve){
        h.clock12=twelve;
        h.pref.edit().putBoolean(h.personal("clock12"),twelve).apply();
        p.previous();
    }
    boolean granted(String key){return h.checkSelfPermission(key)==PackageManager.PERMISSION_GRANTED;}
    void build(){
        try{
            switch(p.mode){
                case DISPLAY:display();break;
                case MODE_TEST:
                    p.heading="Keep this display mode?";
                    p.sub="The previous mode returns in 15 seconds.";
                    row("undo","Revert",p::previous);
                    row("check","Keep",()->{
                        h.pref.edit().putInt("displayMode",testMode).apply();previousMode=-1;p.previous();
                    });break;
                case SOUND:sound();break;
                case ACCESS:access();break;
                case TIME:
                    Date now=new Date();
                    p.heading=h.simple?"Clock format":"Date & time";
                    p.sub=android.text.format.DateFormat.format("EEEE, d MMMM yyyy",now).toString()+"  ·  "+TimeZone.getDefault().getID().replace('_',' ');
                    value(h.clock12?"check":"clock","12-hour",Screen.clockText(true,now),()->clock(true));
                    value(h.clock12?"clock":"check","24-hour",Screen.clockText(false,now),()->clock(false));
                    if(!h.simple)toggle("clock","Show clock on Home",h.showClock,()->{
                        h.showClock=!h.showClock;h.pref.edit().putBoolean(h.personal("clock"),h.showClock).apply();
                    });
                    break;
                case STORAGE:
                    p.heading="App storage";p.sub=p.tv.space()+" on this device";
                    row("dots","Your apps",()->{p.close();h.selectPage(APPS);h.row=h.catalog.rails.isEmpty()?0:1;h.screen.reconcile();});
                    row("edit","Edit favourites",()->p.push(PINS));break;
                case DEVICE:
                    p.heading="About this device";p.sub=Build.MANUFACTURER+"   ·   "+Build.MODEL;
                    info("info","Android",Build.VERSION.RELEASE);
                    info("storage","Free space",p.tv.space());
                    info("display","Display",p.tv.resolution());
                    info("code","ADB debugging",android.provider.Settings.Global.getInt(h.getContentResolver(),
                        android.provider.Settings.Global.ADB_ENABLED,0)==1?"On":"Off");
                    row("download","Software update",()->p.push(UPDATE));break;
                case PERMISSIONS:accessPanel.list();break;
                case WIFI_ALLOW:case BT_ALLOW:case INSTALL_ALLOW:accessPanel.details();break;
                case REMOTES:
                    p.heading="Remotes";
                    p.lastStatus=android.os.SystemClock.elapsedRealtime();
                    Set<String> inputs=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                    for(int id:InputDevice.getDeviceIds()){
                        InputDevice d=InputDevice.getDevice(id);
                        if(d==null||!Navigation.controller(d.isVirtual(),d.supportsSource(InputDevice.SOURCE_DPAD),
                            d.supportsSource(InputDevice.SOURCE_GAMEPAD),d.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC))continue;
                        String name=d.getName().trim();
                        if(!name.isEmpty())inputs.add(name);
                    }
                    p.sub=inputs.isEmpty()?"No remotes or controllers detected.":"";
                    for(String name:inputs)value("remote",name,"Shortcuts",()->p.push(REMOTE));
                    row("bluetooth","Bluetooth",()->p.push(BLUETOOTH));
                    if(inputs.isEmpty())row("help","Remote shortcuts",()->p.push(REMOTE));
                    break;
                default:nearby.build();break;
            }
        }catch(RuntimeException unavailable){
            p.rows.clear();p.sub="This device restricts access to this control.";back();
        }
    }
    void display(){
        p.heading="Display";
        p.sub=p.tv.resolution()+"\nDisplay mode for Simply TV only.";
        Display screen=h.screen.getDisplay();
        int id=h.getWindow().getAttributes().preferredDisplayModeId;
        value("display","Automatic",id==0?"Active":"",()->test(0));
        if(screen!=null){
            Display.Mode[] modes=screen.getSupportedModes();
            Arrays.sort(modes,(a,b)->{
                int d=Integer.compare(b.getPhysicalWidth(),a.getPhysicalWidth());
                return d!=0?d:Float.compare(b.getRefreshRate(),a.getRefreshRate());
            });
            for(Display.Mode m:modes){
                float hz=m.getRefreshRate();
                String rate=Math.abs(hz-Math.round(hz))<.008f?String.valueOf(Math.round(hz)):String.format(Locale.ROOT,"%.2f",hz);
                value("display",m.getPhysicalHeight()+"p   ·   "+rate+" Hz",m.getModeId()==id?"Selected":m.getModeId()==screen.getMode().getModeId()?"Current":"",()->test(m.getModeId()));
            }
        }
    }
    void applyMode(int id){
        WindowManager.LayoutParams attrs=h.getWindow().getAttributes();
        attrs.preferredDisplayModeId=id;h.getWindow().setAttributes(attrs);
    }
    void restoreMode(){
        int id=h.pref.getInt("displayMode",0);if(id==0||h.screen.getDisplay()==null)return;
        try{for(Display.Mode m:h.screen.getDisplay().getSupportedModes())if(m.getModeId()==id)applyMode(id);}
        catch(RuntimeException ignored){}
    }
    void revert(){if(p.mode==MODE_TEST){p.previous();h.refresh();}}
    final Runnable revert=this::revert;
    void test(int id){
        if(previousMode!=-1||id==h.getWindow().getAttributes().preferredDisplayModeId)return;
        previousMode=h.getWindow().getAttributes().preferredDisplayModeId;testMode=id;
        try{p.push(MODE_TEST);h.handler.postDelayed(revert,15000);applyMode(id);}
        catch(RuntimeException e){revert();h.toast("Display change unavailable");}
    }
    boolean adjustable(){
        AudioManager a=h.getSystemService(AudioManager.class);return a!=null&&!a.isVolumeFixed();
    }
    void volume(int direction){
        try{
            AudioManager a=h.getSystemService(AudioManager.class);
            if(a.isVolumeFixed()){h.toast("Use the TV volume buttons");return;}
            a.adjustStreamVolume(AudioManager.STREAM_MUSIC,direction,0);
            p.build();h.refresh();
        }catch(RuntimeException e){h.toast("Use the TV volume buttons");}
    }
    boolean soundKey(int key){
        if((key==LEFT||key==RIGHT)&&p.index<p.rows.size()&&p.rows.get(p.index).icon.equals("speaker")){
            volume(key==LEFT?-1:1);return true;
        }
        return false;
    }
    void sound(){
        p.heading="Audio output";
        p.sub=p.tv.audioOutput()+"\n"+(adjustable()?"Left and Right adjust volume.":"Use your TV remote for volume.");
        if(adjustable()){
            AudioManager audio=h.getSystemService(AudioManager.class);
            value("speaker","Media volume",audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),()->h.toast("Use Left and Right"));
        }
        row("bluetooth","Bluetooth audio",()->p.push(BLUETOOTH));
        toggle("music","Navigation sounds",h.navSound,h.sounds::toggle);
        row("info","Audio format",()->h.toast("Surround sound is managed by the device"));
    }
    void access(){
        p.heading="Accessibility";
        CaptioningManager captions=h.getSystemService(CaptioningManager.class);
        AccessibilityManager services=h.getSystemService(AccessibilityManager.class);
        p.sub="Device-wide captions and services are managed in Fire TV settings.";
        info("access","Captions",captions!=null&&captions.isEnabled()?"On":"Off");
        info("access","Accessibility services",services!=null&&services.isEnabled()?"On":"Off");
        toggle("motion","Reduce motion",h.reduceMotion,()->{h.reduceMotion=!h.reduceMotion;h.save();});
        toggle("contrast","High contrast",h.highContrast,()->{h.highContrast=!h.highContrast;h.save();});
    }
    void permissionResult(int code){accessPanel.result(code);}
    boolean revealPassword,eyeFocused;
    void mask(){if(revealPassword){revealPassword=false;h.refresh();}}
    private final Runnable maskPassword=this::mask;
    private void togglePassword(){
        h.handler.removeCallbacks(maskPassword);
        revealPassword=!revealPassword;
        if(revealPassword)h.handler.postDelayed(maskPassword,15000);
        h.refresh();
    }
    void password(){
        revealPassword=eyeFocused=false;input.reset();snapshotSecure=(h.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0;
        h.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);p.push(PASSWORD);
    }
    void passwordKey(int key){
        if(key==BACK){p.previous();return;}
        if(key==MENU){togglePassword();return;}
        if(eyeFocused){
            if(key==OK)togglePassword();
            else if(key==DOWN)eyeFocused=false;
            return;
        }
        if(key==UP&&input.row==0){eyeFocused=true;return;}
        if(key==UP||key==DOWN)input.vertical(key==UP?-1:1);
        else if(key==LEFT||key==RIGHT)input.horizontal(key==LEFT?-1:1);
        else if(key==OK)passwordPress(false);
    }
    void passwordPress(boolean hold){
        if(eyeFocused){togglePassword();return;}
        if(input.press(hold)){maskPassword.run();nearby.join(input.query);}
    }
    void clearInput(){
        h.handler.removeCallbacks(maskPassword);revealPassword=eyeFocused=false;input.reset();
        if(!snapshotSecure)h.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    void leaving(int mode){
        if(mode==MODE_TEST){
            h.handler.removeCallbacks(revert);
            if(previousMode>=0)try{applyMode(previousMode);}catch(RuntimeException ignored){}
            previousMode=-1;
        }
        if(mode==PASSWORD)clearInput();
        if(mode==SCANNER||mode==NETWORKS||mode==NETWORK||mode==BLUETOOTH)nearby.stopScan();
    }
    void paused(){
        if(p.mode==PASSWORD||p.mode==MODE_TEST)p.previous();
        nearby.stopScan();
    }
    void leaveAll(){leaving(p.mode);nearby.stopScan();}
    void close(){leaveAll();nearby.close();}
}

package uk.plexpoint.tvhome;

import android.net.*;
import android.os.StatFs;
import android.view.Display;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** Reads public status only. System changes go to the device's own trusted settings UI. */
final class TvSettings {
    static final String[] TITLES={"Display & sound","Network & internet","Remotes & Bluetooth","Accounts & sign-in",
        "Apps","Privacy","Accessibility","System"};
    static final String[] GLYPHS={"display","wifi","bluetooth","person","dots","shield","access","monitor"};
    static final class Item {
        final String name,note;
        final Runnable press;
        final boolean toggle,checked;
        Item(String name,String note,Runnable press,boolean toggle,boolean checked){
            this.name=name;this.note=note;this.press=press;this.toggle=toggle;this.checked=checked;
        }
    }
    final Home home;
    final Panels panels;
    final ArrayList<Item> actions=new ArrayList<>();
    int section,action;
    boolean inside;
    String status="";
    TvSettings(Panels p){panels=p;home=p.h;}
    void reset(){inside=false;section=action=0;build();}
    void openApps(){section=4;action=0;inside=true;build();home.refresh();}
    void row(String name,String note,Runnable next){actions.add(new Item(name,note,next,false,false));}
    void link(String label,String note,int page){row(label,note,()->panels.push(page));}
    void toggle(String label,String note,boolean checked,Runnable change){
        actions.add(new Item(label,note,change,true,checked));
    }
    void panel(String label,String note,String amazon,String fallback){
        row(label,note,()->home.devicePanel(amazon,fallback));
    }
    String connection(){
        try{
            ConnectivityManager cm=home.getSystemService(ConnectivityManager.class);
            NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());
            if(n==null)return "Offline";
            String type=n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":
                n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":"Network";
            return type+(n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?" connected":" · Check internet access");
        }catch(RuntimeException unavailable){return "Choose a network or check the connection";}
    }
    String resolution(){
        Display display=home.screen.getDisplay();
        if(display==null)return "Resolution and refresh rate";
        Display.Mode m=display.getMode();
        return m.getPhysicalWidth()+" × "+m.getPhysicalHeight()+"   ·   "+Math.round(m.getRefreshRate())+" Hz";
    }
    String space(){
        try{
            StatFs fs=new StatFs(home.getFilesDir().getPath());
            return android.text.format.Formatter.formatFileSize(home,fs.getAvailableBytes())+" free on this device";
        }catch(RuntimeException unavailable){return "Storage and permissions";}
    }
    String displayStatus(){
        String port="";
        try{
            android.media.AudioManager audio=home.getSystemService(android.media.AudioManager.class);
            for(android.media.AudioDeviceInfo output:audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)){
                int t=output.getType();
                if(t==android.media.AudioDeviceInfo.TYPE_HDMI||t==android.media.AudioDeviceInfo.TYPE_HDMI_ARC)port="HDMI";
            }
        }catch(RuntimeException ignored){}
        return Title.words(resolution(),port);
    }
    void build(){
        actions.clear();status="";
        switch(section){
            case 0:
                if(home.deviceIntent("VIDEO_SETTINGS")!=null){
                    panel("Display",resolution(),"VIDEO_SETTINGS","DISPLAY_SETTINGS");
                    panel("Audio","Output, surround sound and sync","AUDIO","SOUND_SETTINGS");
                    panel("Dynamic range","HDR and dynamic range options","VIDEO_HDR_SETTING","DISPLAY_SETTINGS");
                    panel("HDMI-CEC","Control compatible equipment","HDMI_CEC_DEVICE_CONTROL","DISPLAY_SETTINGS");
                }else{
                    status=displayStatus();
                    row("Picture and audio settings","In Fire TV settings, choose Display & Sounds",home::settings);
                    link("Ambient mode","Full-screen photos and clock",Panels.AMBIENT);
                    toggle("Reduce motion","Skip home screen transitions",home.reduceMotion,()->{home.reduceMotion=!home.reduceMotion;home.save();});
                }
                link("Customise home","Rows, tabs and appearance",Panels.LAYOUT);
                link("Wallpapers",Wallpapers.TITLES[home.wallpapers.index],Panels.WALLPAPERS);
                break;
            case 1:
                row("Wi-Fi and networks",connection(),()->home.settingsPage("WIFI_SETTINGS"));
                panel("Add a network","Join a hidden Wi-Fi network","ADD_NETWORK","WIFI_SETTINGS");
                break;
            case 2:
                panel("Remotes and Bluetooth devices","Pair or manage accessories","CONTROLLERS","BLUETOOTH_SETTINGS");
                panel("Game controllers","Add and manage gamepads","GAMEPADS","BLUETOOTH_SETTINGS");
                panel("Other Bluetooth devices","Headphones, speakers and keyboards","INPUT_DEVICES","BLUETOOTH_SETTINGS");
                link("Remote shortcuts","What the buttons do in Simply TV",Panels.REMOTE);
                break;
            case 3:
                link(home.accounts.name,"Switch profile",Panels.PROFILES);
                link("Manage accounts","Add or remove a Google profile",Panels.MANAGE_ACCOUNTS);
                link("YouTube",home.tube.relink()?"Reconnect":home.tube.hasSetup()?"Connected":"Connect",Panels.YOUTUBE);
                link("Your services","Streaming, channels and programme guide",Panels.SOURCES);
                break;
            case 4:
                row("Your apps","Browse installed apps",()->{
                    panels.close();home.selectPage(APPS);home.row=home.catalog.rails.isEmpty()?0:1;
                    home.screen.reconcile();home.refresh();
                });
                link("Edit favourites","Select apps to show on For you",Panels.PINS);
                link("Show or hide apps","Choose which apps appear in search and Apps",Panels.VISIBLE);
                panel("Manage installed apps",space(),"MANAGE_APPLICATIONS","APPLICATION_SETTINGS");
                break;
            case 5:
                link("Privacy and preferences","Search history, pictures and recommendations",Panels.PRIVACY);
                if(home.accounts.linked())toggle("Remember videos I open","YouTube videos opened on this profile",home.tube.recording(),home.tube::toggleRecording);
                if(!home.tube.recent.isEmpty())link("Clear recently opened videos","Only removes the list on this profile",Panels.CLEAR);
                if(home.deviceIntent("PRIVACY_SETTINGS")!=null)panel("Device privacy","Fire TV privacy controls","PRIVACY_SETTINGS","PRIVACY_SETTINGS");
                else row("Device privacy","In Fire TV settings, choose Preferences → Privacy",home::settings);
                break;
            case 6:
                toggle("Reduce motion","Skip home screen transitions",home.reduceMotion,()->{home.reduceMotion=!home.reduceMotion;home.save();});
                if(home.deviceIntent("ACCESSIBILITY")!=null){
                    panel("Closed captions","Caption appearance and preferences","ACCESSIBILITY_CLOSED_CAPTION","CAPTIONING_SETTINGS");
                    panel("Audio description","Spoken descriptions where available","AUDIO_DESCRIPTION","ACCESSIBILITY_SETTINGS");
                    panel("Accessibility settings","All device accessibility options","ACCESSIBILITY","ACCESSIBILITY_SETTINGS");
                }else row("Captions and audio description","In Fire TV settings, choose Accessibility",home::settings);
                break;
            case 7:
                panel("About this device",android.os.Build.MODEL,"ABOUT","DEVICE_INFO_SETTINGS");
                if(home.deviceIntent("LANGUAGE")!=null)panel("Language",Locale.getDefault().getDisplayLanguage(),"LANGUAGE","LOCALE_SETTINGS");
                if(home.deviceIntent("TIME_ZONE")!=null)panel("Time zone",TimeZone.getDefault().getID().replace('_',' '),"TIME_ZONE","DATE_SETTINGS");
                if(actions.size()==1){
                    status=Title.words(Locale.getDefault().getDisplayLanguage(),TimeZone.getDefault().getID().replace('_',' '));
                    row("Language and time zone","In Fire TV settings, choose Preferences",home::settings);
                }
                row("Fire TV settings","All system controls",home::settings);
                link("About Simply TV","Version and sources",Panels.ABOUT);
                link("Reset home layout","Keep accounts and watchlist",Panels.RESET);
                break;
        }
        action=clamp(action,actions.size());
    }
    void key(int k){
        if(k==MENU){panels.close();return;}
        if(k==BACK||k==LEFT){
            if(inside)inside=false;else panels.previous();
            return;
        }
        if(k==UP||k==DOWN){
            int delta=k==DOWN?1:-1;
            if(inside)action=clamp(action+delta,actions.size());
            else{section=clamp(section+delta,TITLES.length);action=0;build();}
            return;
        }
        if(k==OK||k==RIGHT){
            if(!inside){inside=true;return;}
            if(k==RIGHT||actions.isEmpty())return;
            actions.get(action).press.run();
            if(panels.mode==Panels.SETTINGS)build();
        }
    }
}

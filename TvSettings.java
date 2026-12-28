package uk.plexpoint.tvhome;

import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.*;
import android.os.StatFs;
import android.view.Display;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** Launcher settings stay local. Only explicit system and permission actions open device UI. */
final class TvSettings {
    static final String[] TITLES={"Display & sound","Connections","Accounts & sign-in","Home screen",
        "Apps","Privacy","Accessibility","System"};
    static final String[] GLYPHS={"display","wifi","person","home","dots","shield","access","monitor"};
    static final class Item {
        final String icon,name,note;
        final Runnable press;
        final boolean toggle,checked;
        Item(String icon,String name,String note,Runnable press,boolean toggle,boolean checked){
            this.icon=icon;this.name=name;this.note=note;this.press=press;this.toggle=toggle;this.checked=checked;
        }
    }
    final Home home;
    final Panels panels;
    final ArrayList<Item> actions=new ArrayList<>();
    int section,action;
    boolean inside;
    TvSettings(Panels p){panels=p;home=p.h;}
    void reset(){inside=false;section=action=0;build();}
    void row(String icon,String name,String note,Runnable next){actions.add(new Item(icon,name,note,next,false,false));}
    void link(String icon,String label,String note,int page){row(icon,label,note,()->panels.push(page));}
    void toggle(String icon,String label,String note,boolean checked,Runnable change){
        actions.add(new Item(icon,label,note,change,true,checked));
    }
    String connection(){
        try{
            ConnectivityManager cm=home.getSystemService(ConnectivityManager.class);
            NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());
            if(n==null)return "Offline";
            String type=n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":
                n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":"Network";
            return type+(n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?" connected":" · Check internet");
        }catch(RuntimeException unavailable){return "Network status unavailable";}
    }
    String audioOutput(){
        try{
            AudioManager audio=home.getSystemService(AudioManager.class);
            String label="System default";
            for(AudioDeviceInfo device:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
                switch(device.getType()){
                    case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:return "Bluetooth";
                    case AudioDeviceInfo.TYPE_HDMI_ARC:case AudioDeviceInfo.TYPE_HDMI:label="HDMI";break;
                    case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:return "Headphones";
                }
            }
            return label;
        }catch(RuntimeException ignored){return "System default";}
    }
    String resolution(){
        Display display=home.screen.getDisplay();
        if(display==null)return "Screen resolution";
        Display.Mode m=display.getMode();
        return m.getPhysicalWidth()+" × "+m.getPhysicalHeight()+"   ·   "+Math.round(m.getRefreshRate())+" Hz";
    }
    String space(){
        try{
            StatFs fs=new StatFs(home.getFilesDir().getPath());
            return android.text.format.Formatter.formatFileSize(home,fs.getAvailableBytes())+" free";
        }catch(RuntimeException unavailable){return "Local storage";}
    }
    void motion(){
        toggle("motion","Reduce motion","Skip transitions",home.reduceMotion,()->{home.reduceMotion=!home.reduceMotion;home.save();});
    }
    void build(){
        actions.clear();
        switch(section){
            case 0:
                link("display","Display",resolution(),Panels.DISPLAY);
                link("speaker","Audio output",audioOutput(),Panels.SOUND);
                link("ambient","Screensaver","Photos and clock",Panels.WALLPAPERS);
                toggle("music","Navigation sounds","Simply TV clicks",home.navSound,home.sounds::toggle);
                motion();break;
            case 1:
                link("wifi","Wi-Fi & network",connection(),Panels.NETWORK);
                link("bluetooth","Bluetooth","Accessories and speakers",Panels.BLUETOOTH);
                link("remote","Remotes","Connected input devices",Panels.REMOTES);
                link("help","Remote shortcuts","Buttons and gestures",Panels.REMOTE);
                break;
            case 2:
                link("person",home.accounts.name,"Switch profile",Panels.PROFILES);
                link("person","Manage accounts","Add, protect or remove a profile",Panels.MANAGE_ACCOUNTS);
                link("history","Layout backup",home.layouts.summary(),Panels.DRIVE);
                link("play","YouTube",home.tube.relink()?"Reconnect":home.tube.hasSetup()?"Connected":"Connect",Panels.YOUTUBE);
                link("services","Your services","Channels and TV guide",Panels.SOURCES);
                link("privacy","Profiles & PIN","PIN, idle time and Guest",Panels.ACCOUNT_LOCK);break;
            case 3:
                toggle("dots","Simple mode",home.simple?"Apps only":"Show only your apps",home.simple,()->home.simpleMode(!home.simple));
                if(home.simple){
                    link("clock","Clock format",home.clock12?"12-hour":"24-hour",Panels.TIME);
                    toggle("history","Recently used apps first","Simple mode and Your apps",home.recentApps(),()->home.sortHomeApps(!home.recentApps()));
                    link("ambient","Wallpapers",Wallpapers.TITLES[home.wallpapers.index],Panels.WALLPAPERS);
                    link("sliders","Quick settings","Arrange controls and pin apps",Panels.QUICK_EDIT);
                    for(int i=0;i<HomeEditor.SIZES.length;i++){
                        final int n=i;
                        row("dots",HomeEditor.SIZES[i]+" tiles",home.size==i?"Selected":"",()->{home.size=n;home.save();home.resetHome();});
                    }
                    break;
                }
                if(home.tabs.visible(FOR_YOU))link("appearance","Customise home","Choose and arrange rows",Panels.LAYOUT);
                toggle("history","Recently used apps first","Your apps · Opened from Simply TV",home.recentApps(),()->home.sortHomeApps(!home.recentApps()));
                if(home.tabs.visible(LIBRARY))link("edit","Customise Library","Choose and arrange rows",Panels.LIBRARY_LAYOUT);
                link("home","Top tabs","Choose which tabs appear",Panels.TOP_TABS);
                link("appearance","Appearance","Colour, app size and motion",Panels.APPEARANCE);
                link("sliders","Quick settings","Arrange controls and pin apps",Panels.QUICK_EDIT);
                link("home","Home button",Navigation.NAMES[home.landing],Panels.HOME_BUTTON);
                if(home.lib.linked())link("library","Continue watching",home.lib.libraryCount(),Panels.WATCH);
                toggle("image","Show spotlight","Movies from your Plex library",home.showSpotlight,()->{
                    home.showSpotlight=!home.showSpotlight;home.hero=0;home.save();
                });
                if(home.showSpotlight)toggle("motion","Slideshow","Change the spotlight every 12 seconds",home.rotate,()->{
                    home.rotate=!home.rotate;home.save();
                });
                toggle("visible","Service badges","Provider icons on titles",home.showBadges,()->{
                    home.showBadges=!home.showBadges;home.save();
                });
                link("ambient","Wallpapers",Wallpapers.TITLES[home.wallpapers.index],Panels.WALLPAPERS);
                row("remote","Run setup again","Sign in or choose your apps",()->home.welcome.open(false));
                break;
            case 4:
                link("dots","Your apps","Open, update or uninstall",Panels.MANAGE_APPS);
                row("download","Popular apps","Install apps and pin favourites",home.welcome::catalogue);
                link("download","App updates","Check for updates in each store",Panels.APP_UPDATES);
                link("edit","Favourites","Visible on For you",Panels.PINS);
                link("storage","App storage",space(),Panels.STORAGE);break;
            case 5:
                link("shield","Preferences","Search and recommendations",Panels.PRIVACY);
                if(home.accounts.linked())toggle("history","Remember videos I open","YouTube on this profile",home.tube.recording(),home.tube::toggleRecording);
                if(!home.tube.recent.isEmpty())link("trash","Clear recent videos","This profile only",Panels.CLEAR);
                link("privacy","Permissions","Device access",Panels.PERMISSIONS);break;
            case 6:
                motion();
                toggle("contrast","High contrast","Darker backgrounds",home.highContrast,()->{home.highContrast=!home.highContrast;home.save();});
                toggle("dots","Larger app tiles","Fit fewer apps on a row",home.size==2,()->{home.size=home.size==2?1:2;home.save();});
                link("access","Device accessibility","Captions and available services",Panels.ACCESS);break;
            case 7:
                link("info","About this device",android.os.Build.MODEL,Panels.DEVICE);
                link("download","Software update",home.updates.summary(),Panels.UPDATE);
                link("clock","Date & time",TimeZone.getDefault().getID().replace('_',' '),Panels.TIME);
                link("home","About Simply TV","Version and sources",Panels.ABOUT);
                link("undo","Reset home layout","Keep accounts and watchlist",Panels.RESET);
                link("trash","Factory reset Simply TV","Erase this app’s data",Panels.ERASE);
                row("external",panels.devices.accessPanel.settings(),"Open all system controls",home::settings);break;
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

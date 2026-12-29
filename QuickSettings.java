package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Panels.*;
import static uk.plexpoint.tvhome.Home.*;

/** Edit the dashboard using the same grid and focus order as the finished panel. */
final class QuickSettings {
    private static final String PREF="quick.tiles";
    private final Panels p;
    private final Home h;
    QuickLayout layout;
    boolean moving;
    private int slot,origin;
    int action=-1;
    static final String[] ACTIONS={"Move","Pin an app","Choose a control"};
    static final String[] ICONS={"reorder","pin","sliders"};
    private String original;
    QuickSettings(Panels panels){p=panels;h=p.h;}
    void load(){
        moving=false;
        layout=new QuickLayout(h.profileApps.visible(LIVE),h.pref.getString(h.profileApps.key(PREF),""));
    }
    private void save(){h.pref.edit().putString(h.profileApps.key(PREF),layout.encode()).apply();}
    void begin(int at){load();p.index=at>=0&&at<QuickLayout.COUNT?at:0;action=-1;}
    private void action(String text,String icon,int mode){p.option(text,()->p.push(mode));p.icon(icon);}
    private void tile(String key){
        switch(key){
            case "ambient":action("Screensaver","ambient",AMBIENT);break;
            case "network":
                String link=p.tv.connection();
                String label=link.startsWith("Ethernet")?"Ethernet":link.startsWith("Network")?"Network":"Wi-Fi";
                p.value(label,h.hidePersonal&&link.endsWith(" connected")?"Connected":p.devices.nearby.networkStatus(link),()->p.push(NETWORK));
                last().enabled=link.endsWith(" connected");p.icon(link.startsWith("Ethernet")?"ethernet":"wifi");break;
            case "live":
                if(h.profileApps.visible(LIVE)){p.option("Live TV",h::live);p.icon("guide");}
                else action("Display","display",DISPLAY);
                break;
            case "bluetooth":
                String bt=p.devices.nearby.bluetoothStatus();
                p.value("Bluetooth",bt,()->p.push(BLUETOOTH));p.icon("bluetooth");last().enabled=bt.equals("Connected");break;
            case "sound":p.value("Audio output",p.tv.audioOutput(),()->p.push(SOUND));p.icon("display");break;
            case "access":
                p.option("Accessibility",()->{
                    p.push(SETTINGS);
                    if(p.mode==SETTINGS){p.tv.section=6;p.tv.inside=true;p.tv.build();}
                });p.icon("access");break;
            case "display":action("Display","display",DISPLAY);break;
            case "remotes":action("Remotes","remote",REMOTES);break;
            case "apps":action("Your apps","dots",MANAGE_APPS);break;
            case "pins":action("Favourites","pin",PINS);break;
            case "updates":action("Updates","download",APP_UPDATES);break;
            case "clock":action("Clock format","clock",TIME);break;
            case "about":action("About","info",ABOUT);break;
            case "shortcuts":action("Remote help","help",REMOTE);break;
            case "space":action("Storage","storage",STORAGE);break;
            default:
                String id=key.substring(4);
                Home.App a=h.all.get(id);
                if(a==null||!h.profileApps.visible(id))action("Your apps","dots",MANAGE_APPS);
                else{p.option(a.name,()->h.appOpening.run(id,()->{p.close();h.launch(id);}));p.appIcon(id);}
        }
    }
    private Option last(){return p.rows.get(p.rows.size()-1);}
    void tiles(){
        if(layout==null)load();
        for(int i=0;i<QuickLayout.COUNT;i++)tile(layout.get(i));
    }
    private void choose(String key){
        layout.replace(slot,key);save();action=-1;p.previous();
    }
    void build(){
        if(layout==null)load();
        switch(p.mode){
            case QUICK_EDIT:
                p.heading=moving?"Move shortcut":"Edit quick settings";tiles();break;
            case QUICK_APPS:
                p.heading="Pin an app";
                ArrayList<String> apps=h.catalog.gridOrder();
                apps.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
                for(String id:apps){
                    p.value(h.all.get(id).name,tag("app:"+id),()->choose("app:"+id));p.appIcon(id);
                }
                if(apps.isEmpty()){p.sub="No apps available.";p.option("Back",p::previous);}
                break;
            case QUICK_CONTROLS:
                p.heading="Choose a control";
                for(String key:QuickLayout.CONTROLS){
                    if(key.equals("live")&&!h.profileApps.visible(LIVE))continue;
                    tile(key);Option control=p.rows.remove(p.rows.size()-1);
                    p.value(control.name,tag(key),()->choose(key));p.icon(control.icon);
                }
                break;
        }
    }
    private String tag(String key){
        for(int i=0;i<6;i++)if(layout.get(i).equals(key))return i==slot?"Selected":"Swap";
        return "";
    }
    void editKey(int key){
        int i=p.index,dx=key==LEFT?-1:key==RIGHT?1:0,dy=key==UP?-1:key==DOWN?1:0;
        if(moving){
            if(key==BACK||key==MENU){layout=new QuickLayout(h.profileApps.visible(LIVE),original);p.index=origin;moving=false;}
            else if(key==OK){save();moving=false;}
            else{p.index=QuickLayout.place(i,dx,dy);layout.move(i,p.index);}
            p.build();return;
        }
        if(action>=0){
            if(key==BACK||key==LEFT||key==MENU||key==UP&&action==0)action=-1;
            else if(dy!=0)action=Home.clamp(action+dy,ACTIONS.length);
            else if(key==OK){
                if(action==0){
                    original=layout.encode();origin=i;moving=true;action=-1;p.build();
                }else p.push(action==1?QUICK_APPS:QUICK_CONTROLS);
            }
            return;
        }
        if(key==BACK||key==MENU){
            if(!p.back.isEmpty()&&p.back.peek()[0]==ACCOUNT){
                p.back.peek()[1]=i+2;p.quickTile=i%2;
            }
            p.previous();return;
        }
        if(key==OK){slot=i;action=0;return;}
        p.index=QuickLayout.place(i,dx,dy);
    }
}

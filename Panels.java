package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** Remote-operated account, quick settings and context sheets. */
final class Panels {
    static final int ACCOUNT=1,LAYOUT=2,PINS=3,APP=4,PROFILES=5,RESET=6,DISCONNECT=7,REMOVE=8,
        SOURCES=9,TITLE=10,ABOUT=11,TASTE=12,PRIVACY=13,VISIBLE=14,YOUTUBE=16,SUBS=17,YT_REMOVE=18,CLEAR=19,AMBIENT=22,SETTINGS=23,MANAGE_ACCOUNTS=24,WALLPAPERS=25,REMOTE=26,UPDATE=27,WATCH=28,MOVE=29,
        DISPLAY=30,SOUND=31,NETWORK=32,BLUETOOTH=33,REMOTES=34,ACCESS=35,STORAGE=36,PERMISSIONS=37,
        DEVICE=38,TIME=39,MODE_TEST=40,NETWORKS=41,JOIN=42,PASSWORD=43,PAIR=44,SCANNER=45,DEVICE_INFO=46,PROMPT=47,LIBRARY_LAYOUT=48,RESET_LIBRARY=49,
        WIFI_ALLOW=50,BT_ALLOW=51,INSTALL_ALLOW=52,ACCOUNT_LOCK=53,LOCK_TIME=54,SIGN_IN=55,
        ERASE=56,ERASE_CONFIRM=57,HOME_BUTTON=58,SEARCH_SERVICES=59;
    static final String CHART_TOGGLE="Trending on YouTube";
    long drawMinute=-1,lastStatus;
    int quickTile=1,alertCount;
    final AppMove mover;
    final DevicePanels devices;
    final Set<String> cleared=new HashSet<>();
    static final class Option {
        final String name,value;
        final Runnable press;
        String icon="",pkg="";
        boolean toggle,enabled;
        Option(String n,String v,Runnable p){name=n;value=v;press=p;}
    }
    final Home h;
    final TvSettings tv;
    final HomeEditor editor;
    boolean managing;
    final ArrayList<String> members=new ArrayList<>();
    final HashMap<String,android.graphics.Bitmap> portraits=new HashMap<>();
    int mode,index;
    ChannelDirectory directory=new ChannelDirectory();
    String heading="",sub="",app;
    Title media;
    final ArrayList<Option> rows=new ArrayList<>();
    final ArrayDeque<int[]> back=new ArrayDeque<>();
    Panels(Home home){h=home;tv=new TvSettings(this);editor=new HomeEditor(this);mover=new AppMove(home);devices=new DevicePanels(this);}
    void open(int next){
        back.clear();push(next);
        back.clear();
    }
    void push(int next){
        if(mode==ACCOUNT&&(next==SETTINGS||next==PROFILES))h.screen.quick.enter(this,next==PROFILES);
        if(mode!=0)back.push(new int[]{mode,index});
        mode=next;index=0;
        if(next==ACCOUNT)quickTile=1;
        if(next==LOCK_TIME)index=Math.max(0,java.util.Arrays.binarySearch(SessionPolicy.MINUTES,h.guard.delay()));
        if(next==LAYOUT||next==LIBRARY_LAYOUT)editor.open(next==LIBRARY_LAYOUT);
        if(next==SETTINGS)tv.reset();
        if(next==PROFILES){
            managing=false;portraits.clear();listProfiles();
            index=Math.max(0,members.indexOf(h.accounts.active));
        }
        if(next==SUBS)directory.load(h.tube.subscriptions,true);
        build();
        h.screen.drawerChanged();h.refresh();
    }
    void listProfiles(){
        members.clear();members.addAll(h.accounts.ids());
        members.sort((a,b)->h.accounts.displayName(a).compareToIgnoreCase(h.accounts.displayName(b)));
        if(h.guard.showGuest())members.add(Accounts.GUEST);
    }
    void close(){if(mode==ACCOUNT&&h.screen!=null)h.screen.quick.dismiss(this);devices.leaveAll();back.clear();portraits.clear();members.clear();mode=index=0;if(h.screen!=null)h.screen.drawerChanged();h.refresh();}
    void previous(){
        devices.leaving(mode);
        if(back.isEmpty()){close();return;}
        boolean profiles=mode==PROFILES;
        int[] pair=back.pop();
        if(profiles){if(pair[0]==ACCOUNT)h.screen.settingsView.keepProfiles();members.clear();portraits.clear();}
        if(pair[0]==PROFILES)listProfiles();
        boolean returnToQuick=(mode==SETTINGS||profiles)&&pair[0]==ACCOUNT;
        mode=pair[0];index=pair[1];build();h.screen.drawerChanged();
        if(returnToQuick)h.screen.quick.leave(profiles);
    }
    boolean editing(){return mode==LAYOUT||mode==LIBRARY_LAYOUT;}
    void erase(){
        if(mode!=ERASE_CONFIRM||index!=1||h.guard.locked||h.guard.entering())return;
        try{
            if(h.getSystemService(android.app.ActivityManager.class).clearApplicationUserData())return;
        }catch(RuntimeException restricted){}
        previous();h.toast("Reset unavailable. Use Clear data in device settings.");
    }
    void app(String pkg){app=pkg;open(APP);}
    void title(Title t){if(t==null)return;media=t;open(TITLE);}
    void option(String text,Runnable cb){rows.add(new Option(text,"",cb));}
    void value(String text,String value,Runnable cb){rows.add(new Option(text,value,cb));}
    void toggle(String label,boolean on,Runnable cb){
        Option row=new Option(label,"",cb);row.toggle=true;row.enabled=on;rows.add(row);
    }
    void icon(String name){rows.get(rows.size()-1).icon=name;}
    void appIcon(String id){rows.get(rows.size()-1).pkg=id;}
    void alert(String id,String name,String note,String icon,Runnable press){
        if(cleared.contains(id))return;
        value(name,note,press);icon(icon);rows.get(rows.size()-1).pkg=id;alertCount++;
    }
    void quick(){
        lastStatus=android.os.SystemClock.elapsedRealtime();
        heading=h.accounts.name;
        option("Settings",()->push(SETTINGS));
        option("Switch account",()->push(PROFILES));
        option("Screensaver",()->push(AMBIENT));icon("ambient");
        String link=tv.connection();
        value(link.startsWith("Ethernet")?"Ethernet":link.startsWith("Network")?"Network":"Wi-Fi",
            devices.nearby.networkStatus(link),()->push(NETWORK));
        rows.get(3).enabled=link.endsWith(" connected");
        icon(link.startsWith("Ethernet")?"ethernet":"wifi");
        if(h.all.containsKey(LIVE)&&!h.hiddenApps.contains(LIVE)){option("Live TV",h::live);icon("guide");}
        else{option("Display",()->push(DISPLAY));icon("display");}
        String bt=devices.nearby.bluetoothStatus();
        value("Bluetooth",bt,()->push(BLUETOOTH));icon("bluetooth");
        rows.get(5).enabled=bt.equals("Connected");
        value("Audio output",tv.audioOutput(),()->push(SOUND));icon("display");
        option("Accessibility",()->{push(SETTINGS);tv.section=6;tv.inside=true;tv.build();});icon("access");
        alertCount=0;
        if(h.updates.available())alert("release."+h.updates.version(),"Software update",h.updates.summary(),"download",()->push(UPDATE));
        if(link.equals("Offline"))alert("offline","No connection","Open network settings","wifi",()->push(NETWORK));
        else cleared.remove("offline");
        if(h.tube.relink())alert("youtube","Reconnect YouTube","Refresh your connection","play",()->push(YOUTUBE));
        else cleared.remove("youtube");
        try{
            if(android.provider.Settings.Global.getInt(h.getContentResolver(),android.provider.Settings.Global.ADB_ENABLED,0)==1){
                alert("debug","ADB debugging is on","About this device","code",()->push(DEVICE));
            }else cleared.remove("debug");
        }catch(RuntimeException ignored){}
        if(alertCount>0){
            option("Clear all",()->{
                for(int i=0;i<alertCount;i++)cleared.add(rows.get(8+i).pkg);
                index=6+quickTile;
            });icon("trash");
        }
        option("Simply TV",()->{push(UPDATE);h.updates.manual();});icon("download");
        option("Remote shortcuts",()->push(REMOTE));icon("help");
    }
    void resumeDirectory(){
        if(!h.tube.hasSetup()||h.tube.subscriptions.isEmpty())return;
        mode=SUBS;index=0;directory.load(h.tube.subscriptions,false);build();h.screen.drawerChanged();h.refresh();
    }
    boolean contains(int panel){
        if(mode==panel)return true;
        for(int[] frame:back)if(frame[0]==panel)return true;
        return false;
    }
    android.graphics.Bitmap picture(String id){
        if(id.equals(h.accounts.active))return h.accounts.photo;
        if(!portraits.containsKey(id))portraits.put(id,h.accounts.picture(id));
        return portraits.get(id);
    }
    void key(int key){
        if(mode==PROMPT){
            if(key==BACK||key==MENU)h.updates.later();
            else if(key==LEFT||key==UP)index=0;
            else if(key==RIGHT||key==DOWN)index=1;
            else if(key==OK){if(index==0)h.updates.select();else h.updates.later();}
            return;
        }
        if(mode==PASSWORD){devices.passwordKey(key);return;}
        if(!devices.nearby.busyText().isEmpty()||mode==UPDATE&&h.updates.busy()||
            mode==WATCH&&h.lib.sections.isEmpty()&&(h.lib.busy||h.lib.browsing)){
            if(key==BACK||key==LEFT||key==MENU)previous();
            return;
        }
        if(mode==MOVE){mover.key(key);return;}
        if(mode==SETTINGS){tv.key(key);return;}
        if(editing()){editor.key(key);return;}
        if(mode==WALLPAPERS){h.wallpapers.key(key);return;}
        if(mode==PROFILES&&key==BACK&&managing){managing=false;return;}
        if(key==BACK){previous();return;}
        if(mode==PROFILES){
            if(key==UP||key==DOWN)managing=key==DOWN;
            else if(key==LEFT||key==RIGHT){if(!managing)index=clamp(index+(key==LEFT?-1:1),rows.size());}
            else if(key==MENU||key==OK&&managing)push(MANAGE_ACCOUNTS);
            else if(key==OK&&!rows.isEmpty())rows.get(index).press.run();
            return;
        }
        if(mode==SUBS&&!directory.channels.isEmpty()&&h.tube.hasSetup()){
            if(key==MENU)directory.letters=!directory.letters;
            if(key==LEFT||key==RIGHT)directory.horizontal(key==LEFT?-1:1);
            if(key==UP||key==DOWN)directory.vertical(key==UP?-1:1);
            if(key==OK&&directory.open()){
                Title t=directory.current();mode=0;index=0;h.resultsScreen.openChannel(t);h.resultsScreen.fromDirectory=true;
            }
            return;
        }
        if(key==MENU){close();return;}
        if(mode==SOUND&&devices.soundKey(key))return;
        if(rows.isEmpty()){close();return;}
        if(mode==ACCOUNT){
            if(key==OK){rows.get(index).press.run();if(mode==ACCOUNT)build();return;}
            if(index<8)quickTile=index%2;
            else if(index>=rows.size()-2)quickTile=index-rows.size()+2;
            index=Navigation.quick(index,rows.size(),key==LEFT?-1:key==RIGHT?1:0,key==UP?-1:key==DOWN?1:0,quickTile);
            if(index<8)quickTile=index%2;
            else if(index>=rows.size()-2)quickTile=index-rows.size()+2;
            return;
        }
        if(key==UP||key==DOWN){index=clamp(index+(key==UP?-1:1),rows.size());return;}
        if(key==LEFT||key==RIGHT){
            Option o=rows.get(index);
            if(o.toggle){if(o.enabled!=(key==RIGHT))o.press.run();build();return;}
            if(key==LEFT){previous();return;}
            if(key==RIGHT&&mode!=ACCOUNT&&mode!=PRIVACY)return;
        }
        if(key==OK||key==RIGHT){
            rows.get(index).press.run();
            if(mode!=0)build();
        }
    }
    void pin(String pkg){
        if(h.fav.contains(pkg)){
            if(h.fav.size()==1){h.toast("Keep at least one favourite app");return;}
            h.fav.remove(pkg);
        }else{h.hiddenApps.remove(pkg);h.fav.add(pkg);}
        h.save();
    }
    void visibility(String pkg){
        if(!h.hiddenApps.remove(pkg)){
            if(h.fav.contains(pkg)&&h.fav.size()==1){h.toast("Keep at least one favourite app");return;}
            h.fav.remove(pkg);h.hiddenApps.add(pkg);
        }
        h.save();
    }
    void build(){
        rows.clear();sub="";
        boolean linked=h.accounts.linked();
        switch(mode){
            case ACCOUNT:quick();break;
            default:if(devices.current())devices.build();break;
            case MOVE:case PROMPT:return;
            case WATCH:
                heading="Continue watching";sub="Choose the libraries for this profile.";
                if(!h.lib.linked())option("Connect Plex",()->{close();h.shortcut("library");});
                else if(h.lib.sections.isEmpty()){
                    sub=h.lib.busy||h.lib.browsing?"Finding your libraries…":"No libraries loaded.";
                    option("Refresh libraries",h.lib::sync);icon("refresh");
                }else{
                    Set<String> enabled=h.lib.enabledSections();
                    for(Map.Entry<String,String> entry:h.lib.sections.entrySet()){
                        String id=entry.getKey();
                        toggle(entry.getValue(),enabled.contains(id),()->h.lib.chooseLibrary(id));icon("library");
                    }
                }
                break;
            case UPDATE:
                heading="Software update";sub=h.updates.detail();
                if(h.updates.available()&&!h.updates.busy()&&!devices.accessPanel.installer()){
                    option("Allow updates",()->push(INSTALL_ALLOW));icon("privacy");
                }else{option(h.updates.action(),h.updates::select);icon(h.updates.available()?"download":"refresh");}
                if(h.updates.available()&&!h.updates.busy()){option("Check again",h.updates::manual);icon("refresh");}
                break;
            case WALLPAPERS:
                heading="Wallpapers";return;
            case AMBIENT:
                heading="Ambient mode";break;
            case SETTINGS:
                heading="Settings";tv.build();break;
            case SIGN_IN:
                heading="Sign in with Google";
                sub="Use one QR code for your name, photo and optional read-only YouTube subscriptions. Your connection stays encrypted on this device.";
                option("Google + YouTube",h.google::combined);icon("play");
                option("Google profile only",()->h.google.start(false));icon("person");break;
            case ACCOUNT_LOCK:h.guard.settings(this);break;
            case LOCK_TIME:h.guard.delayOptions(this);break;
            case PROFILES:
                heading="Switch account";
                for(String id:members){
                    String label=id.equals(Accounts.GUEST)?"Guest":h.accounts.displayName(id);
                    option(label,()->h.guard.choose(id));
                }
                if(!h.guard.locked)option("Add account",h.google::start);
                break;
            case MANAGE_ACCOUNTS:
                heading="Manage accounts";sub="Watchlists and recommendations belong to each profile. Other apps keep their own sign-ins.";
                for(String id:h.accounts.ids())value(h.accounts.displayName(id),id.equals(h.accounts.active)?"Active":h.guard.pinned(id)?"PIN":"",()->h.guard.choose(id));
                if(h.guard.showGuest())value("Guest",linked?"":"Active",()->h.guard.choose(Accounts.GUEST));
                option("Profiles & PIN",()->push(ACCOUNT_LOCK));
                option("Add Google account",h.google::start);
                if(linked)option("Remove this profile",()->push(REMOVE));
                break;
            case REMOVE:
                heading="Remove profile?";
                sub="Clears this profile, YouTube connection, recently opened videos and preferences from this TV. Your Google account stays intact.";
                option("Keep profile",this::previous);
                option("Remove from this TV",h.guard::confirmRemove);break;
            case HOME_BUTTON:
                heading="Home button";sub="Choose the tab that opens when you press Home.";
                for(int id:new int[]{FOR_YOU,APPS,LIBRARY,SEARCH,MOVIES,SHOWS}){
                    if(!h.tabs.visible(id))continue;
                    if(h.landing==id)index=rows.size();
                    value(Navigation.NAMES[id],h.landing==id?"Current":"",()->{
                        h.landing=h.tabs.landing(id);
                        h.pref.edit().putInt("landing",h.landing).apply();
                        previous();
                    });
                }
                break;
            case LIBRARY_LAYOUT:heading="Customise Library";break;
            case RESET_LIBRARY:
                heading="Reset Library rows?";sub="Show all available rows in their original order. Your watchlist and services stay as they are.";
                option("Cancel",this::previous);
                option("Reset rows",()->{h.catalog.resetLibrary();previous();editor.group=0;editor.onBar=true;editor.reset();});break;
            case LAYOUT:
                heading="Customise home";break;
            case RESET:
                heading="Reset home layout?";sub="Restores the default app order, colours and rows. Keeps your accounts and watchlist.";
                option("Keep my layout",this::previous);
                option("Reset layout",()->{
                    h.tabs.flags=Navigation.DEFAULT;h.landing=FOR_YOU;h.theme=0;h.size=1;h.spotlight=0;h.showClock=h.reduceMotion=h.appsFirst=false;
                    h.showBadges=h.showSpotlight=h.showRecent=h.showResume=h.rotate=h.youtubePicks=true;
                    h.wallpapers.reset();h.hiddenApps=new LinkedHashSet<>(UTILITY);h.pref.edit().remove("fav").remove("appOrder").apply();h.fav.clear();h.scan();h.catalog.resetRows();h.save();h.resetHome();h.toast("Layout restored");
                });break;
            case SEARCH_SERVICES:
                heading="Search services";
                sub="Include shows from BBC iPlayer, Prime Video, Netflix and other supported apps. TVmaze receives a title only when you submit it. Listings can vary by region and subscription.";
                toggle("Search TVmaze",h.finder.listings.enabled(),h.finder.listings::toggle);
                option("Done",this::previous);
                break;
            case SOURCES:
                heading="Your services";sub="Choose your Library services. Press Menu on a video to add its channel.";
                if(h.lib.linked()){option("Continue watching",()->push(WATCH));icon("library");}
                value("YouTube",h.tube.relink()?"Reconnect":h.tube.hasSetup()?h.tube.busy?"Syncing…":"Connected":"Connect",()->push(YOUTUBE));
                toggle("YouTube in top picks",h.youtubePicks,()->{h.youtubePicks=!h.youtubePicks;h.save();});
                toggle("UK programme guide",h.discover.guideOn(),()->{
                    h.pref.edit().putBoolean(h.discover.local("guide"),!h.discover.guideOn()).apply();h.discover.sync(true);h.loaded();
                });
                value("Search services",h.finder.listings.enabled()?"TVmaze on":"TVmaze off",()->push(SEARCH_SERVICES));icon("search-apps");
                if(h.pref.contains("nativeSearch")&&h.services.shown(Home.YOUTUBE))
                    toggle(CHART_TOGGLE,h.services.chartOn(),h.services::toggleChart);
                for(String id:new String[]{NETFLIX,PRIME})if(h.services.shown(id)){
                    toggle(h.services.label(id)+" releases",h.services.enabled(id),()->h.services.toggle(id));
                    appIcon(id);
                }
                for(int i=0;i<Discover.CHANNELS.length;i++){
                    int n=i;toggle(Discover.CHANNELS[n],h.discover.enabled(n),()->h.discover.toggleChannel(Discover.IDS[n],Discover.CHANNELS[n]));
                }
                for(Map.Entry<String,String> channel:h.discover.personal.entrySet())
                    toggle(channel.getValue(),true,()->h.discover.toggleChannel(channel.getKey(),channel.getValue()));
                option(h.lib.linked()?"Refresh Plex":"Connect Plex",()->{close();h.shortcut("library");});
                if(h.lib.linked())option("Disconnect Plex",()->push(DISCONNECT));
                option("Refresh all services",()->{close();h.discover.sync(true);h.tube.sync(true);h.lib.sync();h.toast("Refreshing your services");});
                break;
            case YOUTUBE:
                heading="YouTube";
                boolean connected=h.tube.hasSetup();
                sub=connected?h.tube.status()+"\nPicks come from your subscriptions. Open YouTube Home for its own recommendations.":
                    "Connect the Google account on this profile for read-only access to your subscriptions. Anyone using this profile can see your rows.";
                if(!linked)option("Choose a Google profile",()->push(PROFILES));
                else if(!connected)option(h.tube.relink()?"Reconnect YouTube":"Connect YouTube",()->h.google.start(true));
                if(connected){
                    if(!h.tube.subscriptions.isEmpty())value("All subscriptions",Integer.toString(h.tube.subscriptions.size()),()->push(SUBS));
                    option(h.tube.busy?"Syncing…":"Refresh subscriptions",()->h.tube.sync(true));
                    if(h.tube.subscriptions.size()>32){
                        option("Check every channel for uploads",()->h.tube.sync(true,true));icon("refresh");
                    }
                }
                option("Open YouTube Home",()->{close();h.shortcut("youtube-home");});
                if(linked){
                    toggle("Remember videos I open",h.tube.recording(),h.tube::toggleRecording);
                    if(!h.tube.recent.isEmpty())option("Clear recently opened videos",()->push(CLEAR));
                }
                if(connected)option("Reconnect YouTube",()->h.google.start(true));
                if(connected||h.tube.relink())option("Disconnect YouTube",()->push(YT_REMOVE));
                break;
            case SUBS:
                heading="Subscriptions";
                directory.load(h.tube.subscriptions,false);
                if(!h.tube.hasSetup()||directory.channels.isEmpty()){sub="No subscriptions available.";option("Done",this::previous);}
                break;
            case YT_REMOVE:
                heading="Disconnect YouTube?";
                sub="Removes access, subscriptions and recently opened videos from this TV profile. Your Google account and YouTube app stay signed in.";
                option("Keep connected",this::previous);
                option("Disconnect",()->{close();directory.clear();h.tube.disconnect();h.resetHome();});break;
            case CLEAR:
                heading="Clear recently opened?";
                sub="Removes the list of videos you opened from this profile. Your YouTube account and watch history stay as they are.";
                option("Keep videos",this::previous);
                option("Clear list",()->{h.tube.forget(null);previous();});break;
            case DISCONNECT:
                heading="Disconnect Plex?";sub="Clears Plex access, artwork and saved Plex titles for every profile on this TV.";
                option("Keep connected",this::previous);
                option("Disconnect",()->{h.lib.disconnect();h.catalog.forgetLibrary();h.finder.clear();h.resetHome();});break;
            case VISIBLE:
                heading="Show or hide apps";sub="Hidden apps also leave your favourites.";
                ArrayList<String> visible=new ArrayList<>(h.all.keySet());
                visible.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
                for(String id:visible){toggle(h.all.get(id).name,!h.hiddenApps.contains(id),()->visibility(id));appIcon(id);}
                break;
            case PINS:
                heading="Favourite apps";sub="Choose your home screen apps.";
                ArrayList<String> apps=new ArrayList<>(h.all.keySet());
                apps.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
                apps.removeAll(h.hiddenApps);
                for(String id:apps){toggle(h.all.get(id).name,h.fav.contains(id),()->pin(id));appIcon(id);}
                break;
            case APP:
                heading=h.all.containsKey(app)?h.all.get(app).name:"App";
                option("Open",()->{close();h.launch(app);});icon("play");
                if(h.page==APPS||h.page==FOR_YOU&&h.fav.contains(app)){option("Move",()->mover.start(app));icon("reorder");}
                boolean pinned=h.fav.contains(app);
                option(pinned?"Unpin from home":"Pin to home",()->{pin(app);close();});icon(pinned?"unpin":"pin");
                option("Hide from Apps",()->{visibility(app);close();});icon("hide");
                option("Show or hide apps",()->push(VISIBLE));icon("visible");
                if(Home.YOUTUBE.equals(app)){option("YouTube subscriptions",()->push(YOUTUBE));icon("play");}
                break;
            case TITLE:
                heading=media.title;sub=media.sub;
                option(h.watchText(media),()->{close();h.play(media);});icon("play");
                if(media.kind.equals("clip"))break;
                if(media.origin==Title.VIDEO&&h.tube.hasRecent(media.id)){
                    option("Remove from recently opened",()->{close();h.tube.forget(media.id);});icon("history");
                }
                if(media.origin==Title.VIDEO&&h.discover.validId(media.channelId)){
                    boolean added=h.discover.added(media.channelId);
                    option(added?"Remove channel from Library":"Add channel to Library",()->{
                        close();h.discover.toggleChannel(media.channelId,media.feed);
                    });icon(added?"unpin":"pin");
                }
                boolean saved=h.catalog.saved.containsKey(media.key()),liked=h.catalog.likes.containsKey(media.key());
                option(saved?"Remove from watchlist":"Add to watchlist",()->{close();h.catalog.toggle(media,true);});icon(saved?"check":"add");
                option(liked?"Remove like":"More like this",()->{close();h.catalog.toggle(media,false);});icon("like");
                option("Not for me",()->{close();h.catalog.hide(media);if(h.detail==media)h.backDetail();});icon("hide");
                break;
            case PRIVACY:
                heading="Privacy and preferences";sub="Search history and your TV watchlist are saved locally for the active profile.";
                option("Clear recent searches",()->{h.catalog.searchHistory(null);h.finder.clear();h.resultsScreen.clear();h.toast("Search history cleared");});
                if(linked)option("YouTube activity on this TV",()->push(YOUTUBE));
                option("Reset recommendations",()->push(TASTE));
                if(linked)option("Remove this profile",()->push(REMOVE));break;
            case TASTE:
                heading="Reset recommendations?";sub="This clears your likes and hidden titles. Your watchlist stays as it is.";
                option("Keep my preferences",this::previous);
                option("Reset recommendations",()->{h.catalog.clearPreferences();previous();});break;
            case REMOTE:
                heading="Remote shortcuts";
                sub="Home opens "+Navigation.NAMES[h.landing]+". Change it in Settings → Home screen → Home button.\n\nHold Menu for voice input when available. Select Search to type.\n\nTap Menu on Library to arrange rows. On a tile, Menu opens its actions.\n\nPlay opens the selected title or submits a search. Back returns to the previous view.\n\nFire TV manages the microphone and holding Home.";
                if(h.touch!=null)sub+="\n\nOn a phone, swipe to move, tap to select or hold for Menu.";
                option("Done",this::previous);break;
            case ABOUT:
                heading="Simply TV";
                sub="Version "+h.updates.current+"  ·  "+(devices.accessPanel.fire?"Fire TV":"Android")+
                    "\n\nCreated by Jacob Nathan\n© 2026 Jacob Nathan. All rights reserved."+
                    "\n\nIndependent TV launcher. Third-party artwork and libraries keep their original licences."+
                    "\n\nProgramme data by TVmaze.com  ·  CC BY-SA\nVideos from YouTube  ·  Artwork from your services"+
                    "\nWallpapers by Romain Guy  ·  CC0\nGoogle Sans  ·  SIL OFL\nZXing and Material Symbols  ·  Apache 2.0";
                option("Done",this::previous);break;
            case ERASE:
                heading="Reset Simply TV?";
                sub="This removes every profile, PIN, sign-in, watchlist, preference and downloaded file in Simply TV on this device. Google setup will need to be added again.\n\nOther apps, online accounts and the Home helper stay in place. Device permissions may remain enabled.";
                option("Cancel",this::previous);
                option("Continue",h.guard::confirmErase);break;
            case ERASE_CONFIRM:
                heading="Erase all Simply TV data?";
                sub="This cannot be undone. Simply TV will close. Open the app again to start fresh.";
                option("Keep my data",this::previous);
                option("Erase everything in Simply TV",this::erase);icon("trash");break;
        }
        index=clamp(index,rows.size());
    }
}

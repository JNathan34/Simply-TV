package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** Remote-operated account, quick settings and context sheets. */
final class Panels {
    static final int ACCOUNT=1,LAYOUT=2,PINS=3,APP=4,PROFILES=5,RESET=6,DISCONNECT=7,REMOVE=8,
        SOURCES=9,TITLE=10,ABOUT=11,TASTE=12,PRIVACY=13,YOUTUBE=16,SUBS=17,YT_REMOVE=18,CLEAR=19,AMBIENT=22,SETTINGS=23,MANAGE_ACCOUNTS=24,WALLPAPERS=25,REMOTE=26,UPDATE=27,WATCH=28,MOVE=29,
        DISPLAY=30,SOUND=31,NETWORK=32,BLUETOOTH=33,REMOTES=34,ACCESS=35,STORAGE=36,PERMISSIONS=37,
        DEVICE=38,TIME=39,MODE_TEST=40,NETWORKS=41,JOIN=42,PASSWORD=43,PAIR=44,SCANNER=45,DEVICE_INFO=46,PROMPT=47,LIBRARY_LAYOUT=48,RESET_LIBRARY=49,
        WIFI_ALLOW=50,BT_ALLOW=51,INSTALL_ALLOW=52,ACCOUNT_LOCK=53,LOCK_TIME=54,DRIVE=55,
        ERASE=56,ERASE_CONFIRM=57,HOME_BUTTON=58,SEARCH_SERVICES=59,RESTORE_LAYOUT=60,REPLACE_LAYOUT=61,APP_UPDATES=62,
        TOP_TABS=63,APPEARANCE=64,SHORTCUTS=65,PHONE=66,PROFILE_DETAILS=67,MANAGE_APPS=68,APP_INFO=69,
        QUICK_EDIT=70,QUICK_APPS=72,QUICK_CONTROLS=73,PLAYER_PROFILE=74,PLAYER_NAME=75,PROFILE_APPS=76,LINK_PLEX=77,VIEWER_STORE=78;
    static final String CHART_TOGGLE="Trending on YouTube";
    long drawMinute=-1,lastStatus;
    int quickTile=1,alertCount;
    final AppMove mover;
    final QuickSettings dashboard;
    final DevicePanels devices;
    final Set<String> cleared=new HashSet<>();
    static final class Option {
        final String name,value;
        final Runnable press;
        String icon="",pkg="",account="",badge="";
        boolean toggle,enabled;
        Option(String n,String v,Runnable p){name=n;value=v;press=p;}
    }
    final Home h;
    final TvSettings tv;
    final HomeEditor editor;
    final ArrayList<String> members=new ArrayList<>();
    final LinkedHashMap<String,ViewerCards.Card> peers=new LinkedHashMap<>();
    private String activeCard="";
    final HashMap<String,android.graphics.Bitmap> portraits=new HashMap<>();
    int mode,index;
    ChannelDirectory directory=new ChannelDirectory();
    String heading="",sub="",app;
    Title media;
    final ArrayList<Option> rows=new ArrayList<>();
    final ArrayDeque<int[]> back=new ArrayDeque<>();
    Panels(Home home){h=home;tv=new TvSettings(this);dashboard=new QuickSettings(this);editor=new HomeEditor(this);mover=new AppMove(home);devices=new DevicePanels(this);}
    void open(int next){
        back.clear();push(next);
        back.clear();
    }
    void push(int next){
        if(h.floating()&&((QuickOverlay)h).route(next))return;
        // The editor can be opened from a running saver or from Settings.
        // Reuse the existing saver on preview or timeout instead of nesting it.
        if(next==AMBIENT&&mode==WALLPAPERS&&!back.isEmpty()&&back.peek()[0]==AMBIENT){
            previous();return;
        }
        if(mode==PHONE)close();
        if(next==AMBIENT)h.screen.beforeAmbient();
        if(mode==ACCOUNT&&(next==SETTINGS||next==PROFILES))h.screen.quick.enter(this,next==PROFILES);
        boolean inPlace=mode==ACCOUNT&&next==QUICK_EDIT;
        int editSlot=inPlace&&index>=2&&index<8?index-2:0;
        if(mode!=0)back.push(new int[]{mode,index});
        mode=next;index=0;
        if(next==ACCOUNT){quickTile=0;dashboard.load();}
        if(next==QUICK_EDIT)dashboard.begin(editSlot);
        if(next==TIME)index=h.clock12?0:1;
        if(next==LOCK_TIME)index=Math.max(0,java.util.Arrays.binarySearch(SessionPolicy.MINUTES,h.guard.delay()));
        if(editing())editor.open(next);
        if(next==SETTINGS)tv.reset();
        if(next==VIEWER_STORE)h.viewerStore.open();
        if(next==PROFILES){
            portraits.clear();listProfiles();
            index=profileIndex();
        }
        if(next==SUBS)directory.load(h.tube.subscriptions,true);
        build();
        h.screen.drawerChanged();if(inPlace)h.screen.drawerStart=0;h.refresh();
    }
    int currentProfile(){return members.indexOf(activeCard);}
    boolean storePicker(){return mode==PROFILES&&contains(VIEWER_STORE);}
    int profileIndex(){return Math.max(0,currentProfile());}
    String memberName(String id){
        ViewerCards.Card card=peers.get(id);
        if(card!=null)return card.name;
        if(ViewerLink.PEER.equals(id))return ViewerLink.cards()==null?"Other profiles":"Set up profile";
        return id.equals(Accounts.GUEST)?"Guest":h.accounts.displayName(id);
    }
    boolean memberPinned(String id){
        ViewerCards.Card card=peers.get(id);
        return card!=null?card.pinned:h.guard.pinned(id);
    }
    void listProfiles(){
        peers.clear();members.clear();members.addAll(new TreeSet<>(h.accounts.ids()));
        activeCard=h.accounts.active;
        ViewerCards cards=ViewerLink.cards();
        boolean other=ViewerLink.secondary();
        if(cards!=null){
            Map<String,String> local=new HashMap<>();
            for(String id:members)local.put(ViewerCards.handle(cards.nonce,id),id);
            // A test profile can still exist in the original app installation.
            // Prefer the independent copy, keeping every original setting
            // available under Manage accounts. Never lose the only route back.
            boolean distinctMain=other?!local.keySet().containsAll(cards.people.keySet()):
                !cards.people.keySet().containsAll(local.keySet());
            for(ViewerCards.Card c:cards.people.values()){
                String key="peer."+c.handle,match=local.get(c.handle);
                if(match!=null&&distinctMain){
                    if(other)continue;
                    members.remove(match);
                    if(match.equals(activeCard))activeCard=key;
                }
                peers.put(key,c);members.add(key);
            }
        }
        // Keep the order independent of which Android user is currently open.
        members.sort(Comparator.comparing(this::memberName,String.CASE_INSENSITIVE_ORDER)
            .thenComparing(id->peers.containsKey(id)!=other));
        if(storePicker()){
            members.retainAll(peers.keySet());
            activeCard="";
            return;
        }
        if(h.guard.showGuest())members.add(Accounts.GUEST);
        if(peers.isEmpty()&&ViewerLink.fallback())members.add(ViewerLink.PEER);
    }
    void close(){if(mode==PHONE)h.phone.stop();if(mode==ACCOUNT&&h.screen!=null)h.screen.quick.dismiss(this);devices.leaveAll();back.clear();portraits.clear();members.clear();peers.clear();mode=index=0;if(h.screen!=null)h.screen.drawerChanged();h.refresh();if(h.floating())((QuickOverlay)h).dismiss();}
    void previous(){
        devices.leaving(mode);
        if(back.isEmpty()){close();return;}
        boolean profiles=mode==PROFILES;
        int[] pair=back.pop();
        if(pair[0]==AMBIENT)h.screen.beforeAmbient();
        if(profiles){if(pair[0]==ACCOUNT)h.screen.settingsView.keepProfiles();members.clear();portraits.clear();peers.clear();}
        if(pair[0]==PROFILES)listProfiles();
        boolean returnToQuick=(mode==SETTINGS||profiles)&&pair[0]==ACCOUNT;
        boolean inPlace=mode==QUICK_EDIT&&pair[0]==ACCOUNT;
        mode=pair[0];index=pair[1];build();h.screen.drawerChanged();
        if(inPlace)h.screen.drawerStart=0;
        if(returnToQuick)h.screen.quick.leave(profiles);
    }
    boolean editing(){return mode==LAYOUT||mode==LIBRARY_LAYOUT||mode==TOP_TABS||mode==APPEARANCE;}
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
        alert(id,name,note,icon,"",press);
    }
    void alert(String id,String name,String note,String icon,String badge,Runnable press){
        if(cleared.contains(id))return;
        value(name,note,press);icon(icon);rows.get(rows.size()-1).pkg=id;rows.get(rows.size()-1).badge=badge;alertCount++;
    }
    String currentQuickKey(){
        if(index<8||index>=rows.size())return "";
        if(index>=rows.size()-2)return "footer"+(rows.size()-index);
        return rows.get(index).pkg;
    }
    void restoreQuickKey(String key){
        if(key.isEmpty())return;
        if(key.startsWith("footer")){index=rows.size()-(key.endsWith("1")?1:2);return;}
        for(int i=8;i<9+alertCount&&i<rows.size()-2;i++)if(key.equals(rows.get(i).pkg)){index=i;return;}
    }
    void quick(){
        lastStatus=android.os.SystemClock.elapsedRealtime();
        h.remoteBattery.check();
        heading=h.accounts.name;
        option("Settings",()->push(SETTINGS));
        option("Switch account",()->push(PROFILES));
        String link=tv.connection();
        dashboard.tiles();
        alertCount=0;
        h.apps.notices(this);
        if(h.updates.available())alert("release."+h.updates.version(),"Software update",h.updates.summary(),"download",h.getPackageName(),()->push(UPDATE));
        if(link.equals("Offline"))alert("offline","No connection","Open network settings","wifi",()->push(NETWORK));
        else cleared.remove("offline");
        if(h.profileApps.showPlex()&&h.lib.profile.needsLink(h.pref))alert("plex","Connect Plex","Use your own Plex account on this profile","library",PLEX,()->{
            if(h.floating()){((QuickOverlay)h).route(LINK_PLEX);return;}
            close();h.shortcut("library");
        });
        else cleared.remove("plex");
        if(h.profileApps.visible(Home.YOUTUBE)&&h.tube.relink())alert("youtube","Reconnect YouTube","Refresh your connection","play",Home.YOUTUBE,()->push(YOUTUBE));
        else cleared.remove("youtube");
        try{
            if(android.provider.Settings.Global.getInt(h.getContentResolver(),android.provider.Settings.Global.ADB_ENABLED,0)==1){
                alert("debug","ADB debugging is on","About this device","code",()->push(DEVICE));
            }else cleared.remove("debug");
        }catch(RuntimeException ignored){}
        if(alertCount>0){
            Option clear=new Option("Clear all","",()->{
                h.apps.clear();
                for(int i=0;i<alertCount;i++)cleared.add(rows.get(9+i).pkg);
                index=6+quickTile;
            });
            clear.pkg="clear";clear.icon="trash";rows.add(8,clear);
        }
        option("Simply TV",()->{push(UPDATE);if(!h.floating())h.updates.manual();});icon("download");
        option("Remote shortcuts",()->push(REMOTE));icon("remote");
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
        if(peers.containsKey(id))return peers.get(id).image;
        if(id.equals(h.accounts.active))return h.accounts.photo;
        if(!portraits.containsKey(id))portraits.put(id,h.accounts.picture(id));
        return portraits.get(id);
    }
    void key(int key){
        if(mode==VIEWER_STORE){h.viewerStore.key(key);return;}
        if(mode==PHONE){
            if(key==BACK||key==LEFT||key==MENU)close();
            else if(key==OK&&!h.phone.message.isEmpty())h.phone.start();
            return;
        }
        if(mode==PROMPT){
            if(key==BACK||key==MENU)h.updates.later();
            else if(key==LEFT||key==UP)index=0;
            else if(key==RIGHT||key==DOWN)index=1;
            else if(key==OK){if(index==0)h.updates.select();else h.updates.later();}
            return;
        }
        if(mode==PASSWORD){devices.passwordKey(key);return;}
        if(mode==PLAYER_NAME){h.plezy.key(key);return;}
        if(!devices.nearby.busyText().isEmpty()||mode==UPDATE&&h.updates.busy()||
            mode==WATCH&&h.lib.sections.isEmpty()&&(h.lib.busy||h.lib.browsing)){
            if(key==BACK||key==LEFT||key==MENU)previous();
            return;
        }
        if(mode==QUICK_EDIT){dashboard.editKey(key);return;}
        if(mode==MOVE){mover.key(key);return;}
        if(mode==SETTINGS){tv.key(key);return;}
        if(editing()){editor.key(key);return;}
        if(mode==WALLPAPERS){h.wallpapers.key(key);return;}
        if(key==BACK){previous();return;}
        if(mode==PROFILES){
            if(key==LEFT||key==RIGHT)index=clamp(index+(key==LEFT?-1:1),rows.size());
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
        if(!h.all.containsKey(pkg))return;
        if(h.fav.contains(pkg)){
            if(h.homeApps().size()==1){h.toast("Keep at least one favourite app");return;}
            h.fav.remove(pkg);h.unpinned.add(pkg);
        }else{h.unpinned.remove(pkg);h.fav.add(pkg);}
        h.save();
    }
    void build(){
        rows.clear();sub="";
        boolean linked=h.accounts.linked();
        switch(mode){
            case ACCOUNT:quick();break;
            case PLAYER_PROFILE:h.plezy.menu(this);break;
            case PLAYER_NAME:heading="Plezy profile name";break;
            case QUICK_EDIT:case QUICK_APPS:case QUICK_CONTROLS:dashboard.build();break;
            default:if(devices.current())devices.build();break;
            case MOVE:case PROMPT:case PHONE:case VIEWER_STORE:return;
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
            case DRIVE:case RESTORE_LAYOUT:case REPLACE_LAYOUT:h.layouts.menu(this);break;
            case SHORTCUTS:
                heading="Quick actions";
                sub=devices.accessPanel.fire?"This remote’s microphone works with Alexa.":"Voice input isn’t available on this device.";
                option("Search this TV",h::typeSearch);icon("search");
                if(h.profileApps.showPlex()&&!h.lib.recent.isEmpty()){
                    option("What’s new on Plex",()->h.jump("Recently added"));icon("play");
                }
                if(h.profileApps.showPlex()&&!h.lib.resume.isEmpty()){
                    option("Continue watching",()->h.jump("Continue watching"));icon("history");
                }
                if(h.tube.visible()&&h.services.shown(Home.YOUTUBE)){
                    option("YouTube",()->h.jump(Catalog.NEW_VIDEO_ROW));icon("play");
                }
                option("Your apps",()->h.jump(Catalog.APPS_ROW));icon("dots");
                option("Use phone microphone",h.phone::start);icon("phone");
                break;
            case ACCOUNT_LOCK:h.guard.settings(this);break;
            case LOCK_TIME:h.guard.delayOptions(this);break;
            case PROFILES:
                heading="Switch account";
                for(String id:members){
                    ViewerCards.Card peer=peers.get(id);
                    if(peer!=null){option(peer.name,()->ViewerLink.request(h,peer));continue;}
                    if(ViewerLink.PEER.equals(id)){
                        option(memberName(id),()->ViewerLink.request(h));continue;
                    }
                    option(memberName(id),()->h.guard.choose(id));
                }
                if(!h.guard.locked&&!storePicker())option("Add account",h.google::start);
                break;
            case MANAGE_ACCOUNTS:
                heading="Manage accounts";
                ArrayList<String> accounts=new ArrayList<>(h.accounts.ids());
                accounts.sort(Comparator.comparing((String id)->!id.equals(h.accounts.active))
                    .thenComparing(h.accounts::displayName,String.CASE_INSENSITIVE_ORDER));
                for(String id:accounts){
                    boolean current=id.equals(h.accounts.active);
                    value(h.accounts.displayName(id),current?"Active":"Switch to manage",()->{
                        if(id.equals(h.accounts.active))push(PROFILE_DETAILS);
                        else h.guard.choose(id);
                    });
                    rows.get(rows.size()-1).account=id;
                }
                option("Add Google account",h.google::start);icon("add");
                break;
            case PROFILE_DETAILS:
                heading=h.accounts.name;
                if(!linked){option("Back",this::previous);break;}
                option("Apps on this profile",()->push(PROFILE_APPS));icon("dots");
                option("Your services",()->push(SOURCES));icon("services");
                h.guard.pinOptions(this);
                option("Remove from this TV",()->push(REMOVE));icon("trash");
                break;
            case REMOVE:
                heading="Remove profile?";
                sub="Clears this profile’s Plex and YouTube links, watchlist and preferences on this TV. Other profiles keep their connections.";
                option("Keep profile",this::previous);
                option("Remove from this TV",h.guard::confirmRemove);break;
            case HOME_BUTTON:
                heading="Home button";sub="Choose the tab that opens when you press Home.";
                for(int id:new int[]{FOR_YOU,APPS,LIBRARY,SEARCH,MOVIES,SHOWS}){
                    if(!h.tabs.visible(id))continue;
                    if(h.landing==id)index=rows.size();
                    value(Navigation.NAMES[id],h.landing==id?"Current":"",()->{
                        h.landing=h.tabs.landing(id);
                        h.pref.edit().putInt(h.personal("landing"),h.landing).apply();
                        previous();
                    });
                }
                break;
            case LIBRARY_LAYOUT:heading="Customise Library";break;
            case RESET_LIBRARY:
                heading="Reset Library rows?";sub="Show all available rows in their original order. Your watchlist and services stay as they are.";
                option("Cancel",this::previous);
                option("Reset rows",()->{h.catalog.resetLibrary();previous();editor.start(0);});break;
            case TOP_TABS:heading="Top tabs";break;
            case APPEARANCE:heading="Appearance";break;
            case LAYOUT:
                heading="Customise home";break;
            case RESET:
                heading="Reset home layout?";sub="Restores the default app order, colours and rows. Keeps your accounts and watchlist.";
                option("Keep my layout",this::previous);
                option("Reset layout",()->{
                    h.tabs.flags=Navigation.DEFAULT;h.landing=FOR_YOU;h.theme=0;h.size=1;h.spotlight=0;h.showClock=h.reduceMotion=h.appsFirst=false;
                    h.showBadges=false;
                    h.showSpotlight=h.showRecent=h.showResume=h.rotate=true;h.tube.setPicks(true);
                    h.wallpapers.reset();h.unpinned.clear();h.simple=false;h.pref.edit().remove(h.personal("simpleMode")).remove(h.profileApps.key("homeUnpinned")).remove(h.profileApps.key("fav")).remove(h.profileApps.key("appOrder")).remove(h.profileApps.key("appsHidden"))
                        .remove(h.accounts.prefix()+"recentApps").remove(h.accounts.prefix()+"appLaunches").apply();h.fav.clear();h.scan();h.catalog.resetRows();h.save();h.resetHome();h.toast("Layout restored");
                });break;
            case SEARCH_SERVICES:
                heading="Search services";
                sub="Include shows from BBC iPlayer, Prime Video, Netflix and other supported apps. TVmaze receives a title only when you submit it. Listings can vary by region and subscription.";
                toggle("Search TVmaze",h.finder.listings.enabled(),h.finder.listings::toggle);
                if(!h.simple){option("Use phone microphone",h.phone::start);icon("phone");}
                option("Done",this::previous);
                break;
            case SOURCES:
                heading="Your services";
                sub=h.lib.profile.needsLink(h.pref)?"Link Plex again to keep each profile’s library separate.":
                    linked?"For "+h.accounts.name+" only. Streaming apps manage their own sign-ins.":"Everyone using Guest can see these rows.";
                option(h.lib.linked()?"Refresh Plex":"Connect Plex",()->{close();h.shortcut("library");});icon("library");appIcon(Home.PLEX);
                if(h.lib.linked()){option("Continue watching",()->push(WATCH));icon("library");}
                if(h.plezy.available()){
                    value("Plezy profile",h.plezy.label(),()->push(PLAYER_PROFILE));icon("person");appIcon(Home.PLEZY);
                }
                if(h.all.containsKey(Home.YOUTUBE)||h.tube.hasSetup()||!h.tube.visible()){
                    value("YouTube",!h.tube.visible()?"Off":h.tube.hasSetup()?h.tube.busy?"Syncing…":"Connected":"Options",
                        ()->push(YOUTUBE));icon("play");appIcon(Home.YOUTUBE);
                }
                toggle("UK programme guide",h.discover.guideOn(),()->{
                    h.pref.edit().putBoolean(h.discover.local("guide"),!h.discover.guideOn()).apply();h.discover.sync(true);h.loaded();
                });icon("guide");
                value("Search services",h.finder.listings.enabled()?"TVmaze on":"TVmaze off",()->push(SEARCH_SERVICES));icon("search-apps");
                for(String id:new String[]{NETFLIX,PRIME})if(h.services.shown(id)){
                    toggle(h.services.label(id)+" releases",h.services.enabled(id),()->h.services.toggle(id));
                    icon("play");appIcon(id);
                }
                if(h.tube.visible())for(int i=0;i<Discover.CHANNELS.length;i++){
                    int n=i;toggle(Discover.CHANNELS[n],h.discover.enabled(n),()->h.discover.toggleChannel(Discover.IDS[n],Discover.CHANNELS[n]));icon("play");appIcon(Home.YOUTUBE);
                }
                if(h.tube.visible())for(Map.Entry<String,String> channel:h.discover.personal.entrySet())
                    {toggle(channel.getValue(),true,()->h.discover.toggleChannel(channel.getKey(),channel.getValue()));icon("play");appIcon(Home.YOUTUBE);}
                if(h.lib.linked()){option("Disconnect Plex",()->push(DISCONNECT));icon("undo");}
                option("Refresh all services",()->{close();h.discover.sync(true);h.tube.sync(true);h.lib.sync();h.toast("Refreshing your services");});icon("refresh");
                break;
            case YOUTUBE:
                heading="YouTube";
                toggle("Show YouTube on this profile",h.tube.visible(),h.tube::toggleVisible);
                if(!h.tube.visible()){
                    sub="YouTube rows, search and sync are off. The app is still available in Apps.";
                    if(h.pref.contains(h.accounts.prefix()+"yt.grant")||h.pref.getBoolean(h.accounts.prefix()+"yt.expired",false))
                        option("Disconnect YouTube",()->push(YT_REMOVE));
                    break;
                }
                boolean connected=h.tube.hasSetup();
                sub=connected?h.tube.status()+"\nPicks come from your subscriptions. YouTube Home stays in the app.":
                    "Allow this Google profile to show uploads from your subscriptions. Anyone using this profile can see them.";
                if(!linked)option("Choose a Google profile",()->push(PROFILES));
                else if(!connected)option("Allow with Google",()->h.google.start(true));
                toggle("YouTube in top picks",h.tube.picks(),()->{h.tube.setPicks(!h.tube.picks());h.loaded();});
                if(h.pref.contains("nativeSearch")&&h.services.shown(Home.YOUTUBE))
                    toggle(CHART_TOGGLE,h.services.chartOn(),h.services::toggleChart);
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
                heading="Disconnect Plex?";sub="Removes Plex and saved Plex titles from this profile only. Other profiles keep their libraries.";
                option("Keep connected",this::previous);
                option("Disconnect",()->{h.lib.disconnect();h.catalog.forgetLibrary();h.finder.clear();h.resultsScreen.clear();h.resetHome();});break;
            case PROFILE_APPS:h.profileApps.menu(this);break;
            case MANAGE_APPS:h.apps.list(this);break;
            case APP_INFO:h.apps.details(this);break;
            case APP_UPDATES:SetupStore.updates(this,h);break;
            case PINS:
                heading="Favourite apps";sub="Choose Home shortcuts for this profile.";
                ArrayList<String> apps=h.profileApps.visible(h.profileApps.installed());
                if(apps.isEmpty()){option("Choose apps",()->push(PROFILE_APPS));icon("add");}
                for(String id:apps){toggle(h.all.get(id).name,h.fav.contains(id),()->pin(id));appIcon(id);}
                break;
            case APP:
                heading=h.all.containsKey(app)?h.all.get(app).name:"App";
                option("Open",()->{close();h.launch(app);});icon("play");
                if(h.page==APPS||h.page==FOR_YOU&&h.fav.contains(app)){option("Move",()->mover.start(app));icon("reorder");}
                boolean pinned=h.fav.contains(app);
                option(pinned?"Unpin from home":"Pin to home",()->{pin(app);close();});icon(pinned?"unpin":"pin");
                if(h.all.containsKey(app)&&!h.all.get(app).shop().isEmpty()){
                    option("Check for updates",()->SetupStore.update(h,app));icon("download");
                }else if(StoreData.shop(app)){option("App updates",()->push(APP_UPDATES));icon("download");}
                break;
            case TITLE:
                heading=media.title;sub=media.sub;
                option(h.watchText(media),()->{close();h.play(media);});icon("play");
                if(media.kind.equals("clip"))break;
                if(media.origin==Title.VIDEO&&h.services.shown(Home.YOUTUBE)){
                    option("Open YouTube Home",()->{close();h.shortcut("youtube-home");});icon("home");
                }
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
                heading="Privacy and preferences";sub=h.layouts.lists.enabled()?
                    "Your watchlist and likes sync with this profile’s Google Drive. Searches and playback history stay on this TV.":
                    "Your searches, watchlist and likes are saved on this TV for the active profile.";
                option("Clear recent searches",()->{h.catalog.searchHistory(null);h.finder.clear();h.resultsScreen.clear();h.toast("Search history cleared");});
                if(linked)option("YouTube activity on this TV",()->push(YOUTUBE));
                option("Reset recommendations",()->push(TASTE));
                if(linked)option("Remove this profile",()->push(REMOVE));break;
            case TASTE:
                heading="Reset recommendations?";sub=h.layouts.lists.enabled()?
                    "Clears likes on all TVs synced to this Google account. Hidden titles reset here. Your watchlist stays as it is.":
                    "This clears your likes and hidden titles. Your watchlist stays as it is.";
                option("Keep my preferences",this::previous);
                option("Reset recommendations",()->{h.catalog.clearPreferences();previous();});break;
            case REMOTE:
                heading="Remote shortcuts";
                sub="Home opens "+Navigation.NAMES[h.landing]+". Change it in Settings → Home screen → Home button.\n\nHold Menu for quick settings. Hold Select on a shortcut to edit it.\n\nTap Menu on Library to arrange rows. On a tile, Menu opens its actions.\n\nPlay opens the selected title or submits a search. Back returns to the previous view.\n\nFor voice search, choose the microphone in Search. On Fire TV you can use your phone.";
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
                sub="This removes every profile, PIN, sign-in, watchlist, preference and downloaded file in Simply TV on this device.\n\nOther apps, online accounts, Drive backups and the Home helper stay in place. Device permissions may remain enabled.";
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

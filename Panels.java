package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** Remote-operated account, quick settings and context sheets. */
final class Panels {
    static final int ACCOUNT=1,LAYOUT=2,PINS=3,APP=4,PROFILES=5,RESET=6,DISCONNECT=7,REMOVE=8,
        SOURCES=9,TITLE=10,ABOUT=11,TASTE=12,PRIVACY=13,VISIBLE=14,YOUTUBE=16,SUBS=17,YT_REMOVE=18,CLEAR=19,ENTERTAINMENT=20,AUDIO=21,AMBIENT=22,SETTINGS=23,MANAGE_ACCOUNTS=24,WALLPAPERS=25,REMOTE=26;
    long drawMinute=-1;
    int quickTile=1;
    static final class Option {
        final String name,value;
        final Runnable press;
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
    Panels(Home home){h=home;tv=new TvSettings(this);editor=new HomeEditor(this);}
    void open(int next){
        back.clear();push(next);
        back.clear();
    }
    void push(int next){
        if(mode!=0)back.push(new int[]{mode,index});
        mode=next;index=0;
        if(next==ACCOUNT)quickTile=1;
        if(next==LAYOUT)editor.open();
        if(next==SETTINGS)tv.reset();
        if(next==PROFILES){
            managing=false;members.clear();portraits.clear();members.addAll(h.accounts.ids());
            members.sort((a,b)->h.accounts.displayName(a).compareToIgnoreCase(h.accounts.displayName(b)));
            members.add(Accounts.GUEST);
            index=Math.max(0,members.indexOf(h.accounts.active));
        }
        if(next==SUBS)directory.load(h.tube.subscriptions,true);
        build();
        h.screen.drawerChanged();h.refresh();
    }
    void close(){back.clear();portraits.clear();members.clear();mode=index=0;if(h.screen!=null)h.screen.drawerChanged();h.refresh();}
    void previous(){
        if(back.isEmpty()){close();return;}
        if(mode==PROFILES){members.clear();portraits.clear();}
        int[] pair=back.pop();mode=pair[0];index=pair[1];build();h.screen.drawerChanged();
    }
    void app(String pkg){app=pkg;open(APP);}
    void title(Title t){if(t==null)return;media=t;open(TITLE);}
    void option(String text,Runnable cb){rows.add(new Option(text,"",cb));}
    void value(String text,String value,Runnable cb){rows.add(new Option(text,value,cb));}
    void toggle(String label,boolean on,Runnable cb){
        Option row=new Option(label,"",cb);row.toggle=true;row.enabled=on;rows.add(row);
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
        if(mode==SETTINGS){tv.key(key);return;}
        if(mode==LAYOUT){editor.key(key);return;}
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
        if(rows.isEmpty()){close();return;}
        if(mode==ACCOUNT){
            if(key==UP||key==DOWN){
                if(key==DOWN)index=index==0?quickTile:index<=2?3:clamp(index+1,rows.size());
                else index=index==3?quickTile:index<=2?0:index-1;
                return;
            }
            if((index==1||index==2)&&(key==LEFT||key==RIGHT)){
                if(index==1&&key==LEFT){previous();return;}
                index=quickTile=key==LEFT?1:2;return;
            }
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
    void move(int delta){
        int from=h.fav.indexOf(app);if(from<0)return;
        int to=clamp(from+delta,h.fav.size());
        Collections.swap(h.fav,from,to);h.save();close();
    }
    void build(){
        rows.clear();sub="";
        boolean linked=h.accounts.linked();
        switch(mode){
            case ACCOUNT:
                heading=h.accounts.name;
                sub=linked?"Google profile on this TV":"Guest profile on this TV";
                option("Switch account",()->push(PROFILES));
                option("Settings",()->push(SETTINGS));
                option("Ambient mode",()->push(AMBIENT));
                option("Customise home",()->push(LAYOUT));
                option("Your services",()->push(SOURCES));
                option("Edit favourite apps",()->push(PINS));
                option("Live TV guide",h::live);
                option("Privacy and preferences",()->push(PRIVACY));
                option("Fire TV settings",h::settings);
                break;
            case WALLPAPERS:
                heading="Wallpapers";return;
            case AMBIENT:
                heading="Ambient mode";break;
            case ENTERTAINMENT:case AUDIO:
                heading=mode==AUDIO?"Music & audio":"Entertainment";
                for(String pkg:h.all.keySet()){
                    if(h.hiddenApps.contains(pkg))continue;
                    boolean audio=pkg.equals(SPOTIFY)||pkg.equals(Home.YOUTUBE)||pkg.equals("com.amazon.bueller.music");
                    if(mode==AUDIO?!audio:audio&&!pkg.equals(Home.YOUTUBE))continue;
                    option(h.all.get(pkg).name,()->{close();h.launch(pkg);});
                }
                if(rows.isEmpty()){sub="No matching apps are visible.";option("Show or hide apps",()->push(VISIBLE));}
                break;
            case SETTINGS:
                heading="Settings";tv.build();break;
            case PROFILES:
                heading="Switch account";
                for(String id:members){
                    String label=id.equals(Accounts.GUEST)?"Guest":h.accounts.displayName(id);
                    option(label,()->{
                        if(id.equals(h.accounts.active)){h.resetHome();return;}
                        h.accounts.activate(id,true);h.accountChanged();
                    });
                }
                option("+ Add account",()->h.google.start());break;
            case MANAGE_ACCOUNTS:
                heading="Manage accounts";sub="Your watchlist and recommendations stay on this TV. Streaming apps share their own sign-ins.";
                for(String id:h.accounts.ids())value(h.accounts.displayName(id),id.equals(h.accounts.active)?"Active":"",()->{
                    h.accounts.activate(id,true);h.accountChanged();
                });
                value("Guest",linked?"":"Active",()->{h.accounts.activate(Accounts.GUEST,true);h.accountChanged();});
                option("Add Google account",()->h.google.start());
                if(linked)option("Remove this profile",()->push(REMOVE));
                break;
            case REMOVE:
                heading="Remove profile?";
                sub="Clears this profile, YouTube connection, recently opened videos and preferences from this TV. Your Google account stays intact.";
                option("Keep profile",this::previous);
                option("Remove from this TV",()->{h.tube.purge(h.accounts.active);h.accounts.remove();h.accountChanged();h.toast("Profile removed");});break;
            case LAYOUT:
                heading="Customise home";break;
            case RESET:
                heading="Reset home layout?";sub="Restores the default app order, colours and rows. Keeps your accounts and watchlist.";
                option("Keep my layout",this::previous);
                option("Reset layout",()->{
                    h.tabs.flags=Navigation.DEFAULT;h.theme=0;h.size=1;h.spotlight=0;h.showClock=h.reduceMotion=h.appsFirst=false;
                    h.showRecent=h.showResume=h.rotate=h.youtubePicks=true;
                    h.wallpapers.reset();h.hiddenApps=new LinkedHashSet<>(UTILITY);h.pref.edit().remove("fav").apply();h.scan();h.catalog.resetRows();h.save();h.resetHome();h.toast("Layout restored");
                });break;
            case SOURCES:
                heading="Your services";sub="Choose what appears on For you. Press Menu on a video to add its channel.";
                value("YouTube",h.tube.relink()?"Reconnect":h.tube.hasSetup()?h.tube.busy?"Syncing…":"Connected":"Connect",()->push(YOUTUBE));
                toggle("YouTube in top picks",h.youtubePicks,()->{h.youtubePicks=!h.youtubePicks;h.save();});
                toggle("UK programme guide",h.discover.guideOn(),()->{
                    h.pref.edit().putBoolean(h.discover.local("guide"),!h.discover.guideOn()).apply();h.discover.sync(true);h.loaded();
                });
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
                heading="Show or hide apps";sub="Only visible apps appear in Apps and search. Hiding an app also unpins it.";
                ArrayList<String> visible=new ArrayList<>(h.all.keySet());
                visible.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
                for(String id:visible)toggle(h.all.get(id).name,!h.hiddenApps.contains(id),()->visibility(id));
                break;
            case PINS:
                heading="Favourite apps";sub="Select an app to pin it. Use Menu on a home tile to move it.";
                ArrayList<String> apps=new ArrayList<>(h.all.keySet());
                apps.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
                apps.removeAll(h.hiddenApps);
                for(String id:apps)toggle(h.all.get(id).name,h.fav.contains(id),()->pin(id));
                break;
            case APP:
                heading=h.all.containsKey(app)?h.all.get(app).name:"App";
                option("Open",()->{close();h.launch(app);});
                if(Home.YOUTUBE.equals(app))option("YouTube subscriptions",()->push(YOUTUBE));
                if(h.fav.contains(app)){
                    if(h.fav.indexOf(app)>0)option("Move left",()->move(-1));
                    if(h.fav.indexOf(app)<h.fav.size()-1)option("Move right",()->move(1));
                    option("Unpin from home",()->{pin(app);close();});
                }else option("Pin to home",()->{pin(app);close();});
                option("Hide from Apps",()->{visibility(app);close();});
                option("Edit favourite apps",()->push(PINS));break;
            case TITLE:
                heading=media.title;sub=Title.words(media.provider,media.sub);
                option(h.watchText(media),()->{close();h.play(media);});
                if(media.kind.equals("clip"))break;
                if(media.origin==Title.VIDEO&&h.tube.hasRecent(media.id))
                    option("Remove from recently opened",()->{close();h.tube.forget(media.id);});
                if(media.origin==Title.VIDEO&&h.discover.validId(media.channelId)){
                    option(h.discover.added(media.channelId)?"Remove channel from home":"Add channel to home",()->{
                        close();h.discover.toggleChannel(media.channelId,media.feed);
                    });
                }
                option(h.catalog.saved.containsKey(media.key())?"Remove from watchlist":"Add to watchlist",()->{close();h.catalog.toggle(media,true);});
                option(h.catalog.likes.containsKey(media.key())?"Remove like":"More like this",()->{close();h.catalog.toggle(media,false);});
                option("Not for me",()->{close();h.catalog.hide(media);if(h.detail==media)h.backDetail();});
                option("Search YouTube",()->{close();h.youtube(media.title);});
                option("Search Google",()->{close();h.googleSearch(media.title);});
                if(h.all.containsKey(SPOTIFY)&&media.origin!=Title.VIDEO)option("Find soundtrack on Spotify",()->{close();h.spotify(media.title+" soundtrack");});
                break;
            case PRIVACY:
                heading="Privacy and preferences";sub="Search history and your TV watchlist are saved locally for the active profile.";
                option("Clear recent searches",()->{h.catalog.searchHistory(null);h.finder.clear();h.resultsScreen.clear();h.toast("Search history cleared");});
                toggle("Wikipedia pictures",h.pref.getBoolean("sourcePictures",true),()->{
                    h.pref.edit().putBoolean("sourcePictures",!h.pref.getBoolean("sourcePictures",true)).apply();h.resultsScreen.clear();
                });
                if(linked)option("YouTube activity on this TV",()->push(YOUTUBE));
                option("Reset recommendations",()->push(TASTE));
                if(linked)option("Remove this profile",()->push(REMOVE));break;
            case TASTE:
                heading="Reset recommendations?";sub="This clears your likes and hidden titles. Your watchlist stays as it is.";
                option("Keep my preferences",this::previous);
                option("Reset recommendations",()->{h.catalog.clearPreferences();previous();});break;
            case REMOTE:
                heading="Remote shortcuts";
                sub="Home returns to For you with the Home helper.\n\nHold Menu to open Search. Select the field to type.\n\nTap Menu on the top bar for quick settings, or on a tile for its actions.\n\nPlay opens the selected title. Back returns to the previous view.\n\nFire TV manages the microphone and holding Home.";
                option("Done",this::previous);break;
            case ABOUT:
                heading="Simply TV";
                sub="Version 1.0.0  ·  Fire TV\n\nIndependent launcher. Google verifies your profile. Optional read-only YouTube access and recently opened videos are encrypted on this TV.\n\nProgramme data from TVmaze.com, CC BY-SA. Videos from YouTube. Artwork from your services.\n\nWallpapers by Romain Guy  ·  CC0\nGoogle Sans  ·  SIL OFL\nZXing  ·  Apache 2.0";
                option("Done",this::previous);break;
        }
        index=clamp(index,rows.size());
    }
}

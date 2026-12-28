package uk.plexpoint.tvhome;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.Toast;
import java.util.*;

public final class Home extends Activity {
    static final String PLEZY="com.edde746.plezy";
    static final String NETFLIX="com.netflix.ninja";
    static final String INITIAL="com.spotify.tv.android,com.amazon.firetv.youtube,"+PLEZY+","+NETFLIX+",com.amazon.firebat,uk.co.bbc.iplayer,com.plexapp.android";
    static final String YOUTUBE="com.amazon.firetv.youtube", SPOTIFY="com.spotify.tv.android",
        BBC="uk.co.bbc.iplayer", PLEX="com.plexapp.android", PRIME="com.amazon.firebat";
    static final int SEARCH=Navigation.SEARCH,FOR_YOU=Navigation.FOR_YOU,MOVIES=Navigation.MOVIES,
        SHOWS=Navigation.SHOWS,APPS=Navigation.APPS,LIBRARY=Navigation.LIBRARY,PROFILE=Navigation.PROFILE;
    final Navigation tabs=new Navigation();
    static final int OK=23,UP=19,DOWN=20,LEFT=21,RIGHT=22,BACK=4,MENU=82;
    static final String[] themes={"Glacier","Sky","Apricot","Lilac"};
    static final int[] accents={0xffe5f1ff,0xffb2dafb,0xffffd6b0,0xffe4cfff};
    final Map<String,App> all=new LinkedHashMap<>();
    final ArrayList<String> fav=new ArrayList<>();
    static final Set<String> UTILITY=new HashSet<>(Arrays.asList("com.amazon.tv.launcher","com.amazon.gamehub",
        "com.amazon.ssm","com.amazon.ftv.profilepicker","com.amazon.ftv.screensaver","com.amazon.vizzini.ftvcds",
        "com.amazon.bueller.music","com.amazon.bueller.photos","com.amazon.cloud9","com.amazon.hedwig",
        "com.amazon.smarthomemapviewapp","com.amazon.spiderpork","com.amazon.tahoe","com.amazon.venezia",
        "com.android.documentsui","com.android.providers.downloads.ui","com.esaba.downloader"));
    Set<String> hiddenApps=new LinkedHashSet<>();
    SharedPreferences pref;
    Accounts accounts;
    Library lib;
    Artwork art;
    Wallpapers wallpapers;
    Discover discover;
    Catalog catalog;
    Screen screen;
    Panels panels;
    Finder finder;
    GoogleResults resultsScreen;
    GoogleLogin google;
    YouTubeFeed tube;
    android.widget.FrameLayout frame;
    WebResults web;
    boolean notifyReady,active;
    String pin;
    int page=FOR_YOU,theme,nav=FOR_YOU,row=0,hero,size,spotlight,heroButton;
    boolean showClock,rotate,showRecent,showResume,appsFirst,youtubePicks,reduceMotion;
    long lastSync,lastInput,lastScan,nextRotation,lastMinute=-1;
    long returnStart,frontMs,resetMs,firstFrameMs,buildMs;
    Title detail;
    final Details details=new Details(this);
    private boolean okDown,okHeld;
    private long lastArrow;
    private String notice="";
    long noticeUntil;
    final Handler handler=new Handler(Looper.getMainLooper());
    private static java.lang.ref.WeakReference<Home> current=new java.lang.ref.WeakReference<>(null);
    public static final class ReturnHome extends BroadcastReceiver {
        @Override public void onReceive(Context context,Intent i){
            if(!"uk.plexpoint.tvhome.FRONT".equals(i.getAction()))return;
            Home home=current.get();
            try{
                for(android.app.ActivityManager.AppTask task:context.getSystemService(android.app.ActivityManager.class).getAppTasks()){
                    android.app.ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                    if(info.baseIntent==null||!new ComponentName(context,Home.class).equals(info.baseIntent.getComponent()))continue;
                    long at=SystemClock.uptimeMillis();
                    task.moveToFront();
                    if(home!=null&&!home.isFinishing()&&!home.isDestroyed()){
                        home.returnStart=at;home.frontMs=SystemClock.uptimeMillis()-at;
                        home.resetHome();home.resetMs=SystemClock.uptimeMillis()-at-home.frontMs;
                    }
                    return;
                }
            }catch(RuntimeException unavailable){ /* Helper retains its normal launch fallback. */ }
        }
    }
    class App {
        String pkg,name;
        Drawable icon,banner;
        App(ResolveInfo info){
            PackageManager pm=getPackageManager();
            pkg=info.activityInfo.packageName;
            name=info.loadLabel(pm).toString();
            icon=info.loadIcon(pm);
            banner=info.activityInfo.loadBanner(pm);
            if(banner==null)banner=info.activityInfo.applicationInfo.loadBanner(pm);
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        pref=getSharedPreferences("tv",MODE_PRIVATE);
        tabs.flags=pref.getInt("topTabs",Navigation.DEFAULT);
        theme=clamp(pref.getInt("theme",0),4);size=clamp(pref.getInt("size",1),3);
        spotlight=clamp(pref.getInt("spotlight",0),4);
        showClock=pref.getBoolean("clock",false);rotate=pref.getBoolean("rotate",true);
        showRecent=pref.getBoolean("recent",true);showResume=pref.getBoolean("resume",true);
        appsFirst=pref.getBoolean("appsFirst",false);youtubePicks=pref.getBoolean("youtubePicks",true);
        reduceMotion=pref.getBoolean("motion",false);
        lib=new Library(this);accounts=new Accounts(this);google=new GoogleLogin(this);
        art=new Artwork(this);wallpapers=new Wallpapers(this);tube=new YouTubeFeed(this);discover=new Discover(this);
        panels=new Panels(this);finder=new Finder(this);resultsScreen=new GoogleResults(this);
        hiddenApps.addAll(pref.getStringSet("hiddenApps",UTILITY));
        if(!pref.getBoolean("tv5",false)){
            hiddenApps.addAll(UTILITY);
            LinkedHashSet<String> wanted=new LinkedHashSet<>(Arrays.asList(pref.getString("fav",INITIAL).split(",")));
            wanted.addAll(Arrays.asList(INITIAL.split(",")));wanted.removeAll(UTILITY);wanted.remove("");
            hiddenApps.removeAll(wanted);
            pref.edit().putBoolean("tv5",true).putString("fav",String.join(",",wanted))
                .putStringSet("hiddenApps",new LinkedHashSet<>(hiddenApps)).apply();
        }
        scan();catalog=new Catalog(this);catalog.build();
        frame=new android.widget.FrameLayout(this);
        screen=new Screen(this);frame.addView(screen);
        setContentView(frame);getWindow().setBackgroundDrawable(null);
        current=new java.lang.ref.WeakReference<>(this);
        immersive();
        checkPair(getIntent());lib.restore();tube.restore();
    }
    void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();else{cancelMenu();cancelSelect();}}
    void checkPair(Intent i){
        if(i==null)return;
        String channel=i.getStringExtra("profile_channel");i.removeExtra("profile_channel");
        if(channel!=null)accounts.pair(channel);
    }
    void accountChanged(){
        panels.directory.clear();tube.profile();discover.profile();catalog.profile();finder.clear();resultsScreen.clear();
        screen.clearScene();hero=0;resetHome();discover.sync(true);tube.restore();
    }
    void scan(){
        lastScan=SystemClock.elapsedRealtime();
        Map<String,App> previous=new LinkedHashMap<>(all);all.clear();
        for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            for(ResolveInfo ri:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)){
                String pkg=ri.activityInfo.packageName;
                if(pkg.equals(getPackageName())||pkg.equals("uk.plexpoint.homekey")||all.containsKey(pkg)||!ri.activityInfo.exported)continue;
                try{all.put(pkg,previous.containsKey(pkg)?previous.get(pkg):new App(ri));}catch(RuntimeException ignored){}
            }
        }
        fav.clear();
        for(String pkg:pref.getString("fav",INITIAL).split(","))if(all.containsKey(pkg)&&!fav.contains(pkg)&&!hiddenApps.contains(pkg))fav.add(pkg);
        if(fav.isEmpty())for(String pkg:all.keySet())if(!hiddenApps.contains(pkg)){
            fav.add(pkg);if(fav.size()>=7)break;
        }
    }
    void save(){
        pref.edit().putInt("topTabs",tabs.flags).putString("fav",android.text.TextUtils.join(",",fav)).putInt("theme",theme).putInt("size",size)
            .putBoolean("clock",showClock).putBoolean("rotate",rotate).putBoolean("recent",showRecent)
            .putBoolean("resume",showResume).putBoolean("appsFirst",appsFirst).putInt("spotlight",spotlight)
            .putStringSet("hiddenApps",new LinkedHashSet<>(hiddenApps))
            .putBoolean("youtubePicks",youtubePicks).putBoolean("motion",reduceMotion).apply();
        loaded();
    }
    void interacted(){lastInput=SystemClock.elapsedRealtime();nextRotation=lastInput+12000;}
    final Runnable tick=new Runnable(){public void run(){
        long now=SystemClock.elapsedRealtime();
        if(!active)return;
        wallpapers.tick(now);
        if(rotate&&page!=SEARCH&&hasWindowFocus()&&!overlay()&&row==0&&page==nav&&now>=nextRotation&&catalog.features.size()>1){
            cycle(1);nextRotation=now+12000;
        }
        long minute=System.currentTimeMillis()/60000;
        if(!overlay()&&lastMinute!=minute){
            lastMinute=minute;
            if(lib.linked()&&now-lastSync>600000){lib.sync();lastSync=now;}
            discover.sync(false);tube.sync(false);
            if(showClock||!discover.guide.isEmpty())refresh();
        }
        if(google.step==GoogleLogin.Step.SCAN)refresh();
        if((panels.mode==Panels.AMBIENT||panels.mode==Panels.ACCOUNT)&&panels.drawMinute!=minute){
            panels.drawMinute=minute;refresh();
        }
        handler.postDelayed(this,1000);
    }};
    void cycle(int dir){
        int n=catalog.features.size();if(n==0)return;
        hero=(hero+dir+n)%n;screen.changeFeature();refresh();
    }
    @Override protected void onResume(){
        super.onResume();active=true;notifyReady=true;interacted();refresh();
        wallpapers.sync();
        if(panels.mode==Panels.SETTINGS)panels.tv.build();
        if(web!=null)web.resume();
        if(lib.linked()&&(lastSync==0||lastInput-lastSync>75000)){lastSync=lastInput;lib.sync();}
        if(lastInput-lastScan>30000)handler.postDelayed(()->{if(active){scan();loaded();}},420);
        handler.removeCallbacks(tick);handler.post(tick);
    }
    @Override protected void onPause(){
        cancelMenu();cancelSelect();active=false;notifyReady=false;handler.removeCallbacks(tick);
        wallpapers.sync();
        if(web!=null)web.pause();
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(current.get()==this)current.clear();
        closeWeb();accounts.close();google.destroy();resultsScreen.destroy();tube.close();lib.cancel();lib.io.shutdownNow();discover.close();art.close();wallpapers.close();
        handler.removeCallbacksAndMessages(null);super.onDestroy();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_UI_HIDDEN||level==TRIM_MEMORY_RUNNING_LOW||level==TRIM_MEMORY_RUNNING_CRITICAL){
            if(screen!=null)screen.tiles.evictAll();
            art.lowMemory();wallpapers.trim();
        }
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);checkPair(i);resetHome();}
    @Override public void onBackPressed(){navigate(BACK);}
    void resetHome(){
        cancelMenu();
        closeWeb();resultsScreen.close();google.stop();panels.close();
        if(pin!=null)lib.cancel();
        details.clear();cancelSelect();
        if(page==SEARCH)finder.leave();
        row=0;nav=page=FOR_YOU;heroButton=0;
        notifyReady=true;interacted();catalog.build();
        for(Catalog.Rail r:catalog.rails){r.pos=0;r.track=0;}
        screen.reset();refresh();
    }
    void ready(){
        if(!notifyReady)return;notifyReady=false;
        if(returnStart!=0){firstFrameMs=SystemClock.uptimeMillis()-returnStart;returnStart=0;}
        screen.postOnAnimation(()->{if(active&&!isDestroyed())sendBroadcast(new Intent("uk.plexpoint.homekey.READY").setPackage("uk.plexpoint.homekey"));});
    }
    void loaded(){
        if(catalog==null)return;
        long start=SystemClock.uptimeMillis();catalog.invalidate();catalog.build();if(page==SEARCH)finder.rebuild();
        buildMs=SystemClock.uptimeMillis()-start;
        if(screen!=null)screen.reconcile();
        if(detail!=null)details.request();
        refresh();
    }
    void refresh(){if(screen!=null&&active)screen.postInvalidateOnAnimation();}
    void results(String q,int request,ArrayList<Title> rows){finder.results(q,request,rows);}
    @Override public void dump(String prefix, java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args){
        super.dump(prefix,fd,out,args);
        int logos=0;for(Title t:catalog.all.values())if(t.plex()&&!t.logo.isEmpty())logos++;
        out.println(prefix+"Home status: google="+accounts.linked()+" photo="+(accounts.photo!=null)+" deviceAuth="+pref.contains("deviceAuth")+" qr="+google.status+" linked="+lib.linked()+" pairing="+(pin!=null)
            +" busy="+lib.busy+" recent="+lib.recent.size()+" resume="+lib.resume.size()+" films="+lib.movies.size()+" shows="+lib.shows.size()
            +" native="+pref.contains("nativeSearch")+" guide="+discover.guide.size()+" videos="+discover.videos().size()+" channels="+discover.personal.size()+" rails="+catalog.rails.size()+" apps="+all.size()+" pins="+fav.size()
            +" visible="+(all.size()-(int)all.keySet().stream().filter(hiddenApps::contains).count())+" yt="+tube.diagnostic()+" ytQR="+google.withYouTube+" ytCache="+tube.cacheState
            +" saved="+catalog.saved.size()+" metaLogos="+logos+" loads="+art.heroLoads+"/"+art.cardLoads+"/"+art.logoLoads
            +" page="+page+" nav="+nav+" row="+row+" pos="+(rail()==null?0:rail().pos)+" menu="+panels.mode+" choice="+panels.index+" settings="+panels.tv.section+"/"+panels.tv.action+"/"+panels.tv.inside+" directory="+panels.directory.index+"/"+panels.directory.channels.size()+"/"+panels.directory.letter+"/"+panels.directory.letters+" detail="+(detail!=null)+" titleView="+details.diagnostic()
            +" tabs="+tabs.flags+" editor="+panels.editor.diagnostic()
            +" search="+finder.area+"/"+finder.list.size()+" key="+finder.keys.row+"/"+finder.keys.col+"/"+finder.service+" results="+resultsScreen.mode+"/"+resultsScreen.status+"/"+resultsScreen.list.size()+"/"+resultsScreen.thumbs.size()
            +" images="+resultsScreen.availableImages+"/"+resultsScreen.availableSources+"/"+resultsScreen.imageStatus+"/"+resultsScreen.sources
            +" paper="+wallpapers.diagnostic()+" homeMs="+frontMs+"/"+resetMs+"/"+firstFrameMs+" buildMs="+buildMs
            +" web="+(web==null?"off":web.state)+" stage="+lib.stage+" err="+lib.failure);
    }
    static int clamp(int i,int count){return Math.max(0,Math.min(i,count-1));}
    Catalog.Rail rail(){
        return catalog==null||row<1||row>catalog.rails.size()?null:catalog.rails.get(row-1);
    }
    boolean overlay(){return detail!=null||panels.mode!=0||pin!=null||google.step!=GoogleLogin.Step.OFF||web!=null||resultsScreen.showing;}
    Title feature(){return catalog.features.isEmpty()?null:catalog.features.get(clamp(hero,catalog.features.size()));}
    Title selected(){
        if(detail!=null)return detail;
        if(page==SEARCH)return finder.current();
        Catalog.Rail r=rail();
        if(r!=null&&r.title())return r.item();
        return feature();
    }
    private final Runnable clearNotice=()->{noticeUntil=0;notice="";refresh();};
    void toast(String msg){
        handler.removeCallbacks(clearNotice);notice=msg;noticeUntil=SystemClock.uptimeMillis()+2300;
        handler.postAtTime(clearNotice,noticeUntil);refresh();
    }
    String notice(){
        if(SystemClock.uptimeMillis()<noticeUntil)return notice;
        noticeUntil=0;return "";
    }
    void launch(String pkg){
        try{
            Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if(intent==null)intent=getPackageManager().getLaunchIntentForPackage(pkg);
            if(intent==null)throw new ActivityNotFoundException();
            startActivity(intent);
        }catch(Exception e){toast("Couldn’t open this app");}
    }
    boolean open(Intent intent){
        try{startActivity(intent);return true;}catch(Exception err){return false;}
    }
    boolean openApp(String pkg,Uri uri){return open(new Intent(Intent.ACTION_VIEW,uri).setPackage(pkg));}
    private Intent availableSettings(Intent intent){
        ResolveInfo resolved=getPackageManager().resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY);
        ActivityInfo a=resolved==null?null:resolved.activityInfo;
        if(a==null||!a.exported||!a.enabled||a.name.contains("DummyIntent")||
            (a.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)==0)return null;
        if(a.permission!=null&&checkSelfPermission(a.permission)!=PackageManager.PERMISSION_GRANTED)return null;
        return intent.setClassName(a.packageName,a.name);
    }
    Intent deviceIntent(String amazonAction){
        return availableSettings(new Intent("com.amazon.device.settings.action."+amazonAction).setPackage("com.amazon.tv.settings.v2"));
    }
    void devicePanel(String amazonAction,String fallback){
        Intent target=deviceIntent(amazonAction);
        if(target==null||!open(target))settingsPage(fallback);
    }
    void settingsPage(String action){
        Intent page=availableSettings(new Intent("android.settings."+action));
        if(page==null||!open(page))settings();
    }
    void settings(){
        panels.close();
        if(!open(new Intent().setClassName("com.amazon.tv.launcher","com.amazon.tv.launcher.ui.MainSettingsActivity"))&&!open(new Intent(android.provider.Settings.ACTION_SETTINGS)))
            toast("Fire TV settings aren’t available");
    }
    void live(){
        panels.close();
        if(!openApp("com.amazon.tv.livetv",Uri.parse("livetv://showEpg")))toast("Live TV guide unavailable");
    }
    void youtube(String q){
        if(pref.contains("nativeSearch")){resultsScreen.open(q,GoogleResults.YOUTUBE_RESULTS);return;}
        if(!openApp(YOUTUBE,Uri.parse("youtube://search").buildUpon().appendQueryParameter("query",q).build()))
            toast("YouTube is unavailable");
    }
    void googleSearch(String q){
        if(pref.contains("nativeSearch"))resultsScreen.open(q,GoogleResults.KNOWLEDGE);
        else searchWeb(q);
    }
    void spotify(String q){
        if(!open(new Intent(Intent.ACTION_SEARCH).setPackage(SPOTIFY).putExtra(android.app.SearchManager.QUERY,q))
           &&!openApp(SPOTIFY,Uri.parse("https://open.spotify.com/search").buildUpon().appendPath(q).build()))
            toast("Spotify is unavailable");
    }
    void searchWeb(String text){
        closeWeb();
        try{web=new WebResults(this);web.show(text);}
        catch(Throwable err){closeWeb();toast("Google results aren’t available on this device");}
    }
    void closeWeb(){
        if(web==null)return;
        WebResults old=web;web=null;old.close();screen.requestFocus();immersive();refresh();
    }
    void shortcut(String what){
        switch(what){
            case "edit":panels.open(Panels.PINS);break;
            case "search-apps":finder.clear();selectPage(SEARCH);finder.appOnly=true;finder.enter();break;
            case "entertainment":panels.open(Panels.ENTERTAINMENT);break;
            case "audio":panels.open(Panels.AUDIO);break;
            case "services":panels.open(Panels.SOURCES);break;
            case "appearance":panels.open(Panels.LAYOUT);break;
            case "privacy":panels.open(Panels.PRIVACY);break;
            case "visible":panels.open(Panels.VISIBLE);break;
            case "manage":panels.open(Panels.SETTINGS);panels.tv.openApps();break;
            case "settings":settings();break;
            case "guide":live();break;
            case "youtube-home":
                if(!openApp(YOUTUBE,Uri.parse("https://www.youtube.com/")))launch(YOUTUBE);
                break;
            case "youtube-channels":panels.open(Panels.SUBS);break;
            case "youtube-link":panels.open(Panels.YOUTUBE);break;
            case "plezy":launch(PLEZY);break;
            case "plex":launch(PLEX);break;
            case "search":selectPage(SEARCH);finder.enter();break;
            case "library":
                if(lib.linked()){lastSync=SystemClock.elapsedRealtime();lib.sync();toast("Refreshing your library");}
                else lib.pair();
                break;
        }
    }
    String watchText(Title t){
        if(t.origin==Title.VIDEO)return "Watch on YouTube";
        if(t.origin==Title.GUIDE)return t.provider.startsWith("BBC")&&all.containsKey(BBC)?"Open BBC iPlayer":"TV guide";
        if(!all.containsKey(PLEZY)&&all.containsKey(PLEX))return "Open in Plex";
        return t.progress>0&&t.progress<.98f?"Resume":t.kind.equals("show")?"Open in Plezy":"Watch now";
    }
    void play(Title t){
        if(t==null)return;
        switch(t.origin){
            case Title.PLEX:
                if(!lib.linked()||lib.server.isEmpty()||!t.server.equals(lib.server)){toast("Connect your library first");return;}
                Uri link=Uri.parse("plezy://play").buildUpon().appendQueryParameter("server",lib.server).appendQueryParameter("id",t.id).build();
                if(!openApp(PLEZY,link)){
                    Uri target=Uri.parse("plex://watch/video").buildUpon().appendQueryParameter("uri",
                        "server://"+lib.server+"/com.plexapp.plugins.library/library/metadata/"+t.id).build();
                    if(!openApp(PLEX,target)){
                        if(all.containsKey(PLEX))launch(PLEX);
                        else toast("Install Plezy or Plex to watch this title");
                    }
                }
                break;
            case Title.VIDEO:
                if(!openApp(YOUTUBE,Uri.parse("https://www.youtube.com/watch").buildUpon().appendQueryParameter("v",t.id).build()))toast("YouTube is unavailable");
                else tube.opened(t);
                break;
            case Title.CHANNEL:resultsScreen.openChannel(t);break;
            case Title.GUIDE:
                if(t.provider.startsWith("BBC")&&all.containsKey(BBC))launch(BBC);
                else live();
                break;
            case Title.APP:launch(t.id);break;
            case Title.SHORTCUT:shortcut(t.id);break;
        }
    }
    void showDetail(Title t){details.show(t);}
    void backDetail(){details.back();}
    void selectPage(int target){
        if(!tabs.visible(target))target=FOR_YOU;
        if(page==target&&nav==target){row=0;return;}
        if(page==SEARCH)finder.leave();
        nav=target;row=0;heroButton=0;
        if(target!=PROFILE&&target!=page){
            page=target;hero=0;art.generation++;catalog.build();
            if(page==SEARCH)finder.rebuild();
            screen.enterPage();
        }
        refresh();
    }
    void context(){
        if(detail!=null){panels.title(details.target());return;}
        Catalog.Rail r=rail();
        if(r!=null&&r.style==Catalog.Rail.CHANNELS)panels.open(Panels.YOUTUBE);
        else if(r!=null&&r.apps())panels.app(r.item().id);
        else if(r!=null&&r.title())panels.title(r.item());
        else if(page==SEARCH&&finder.current()!=null&&finder.area==Finder.RESULTS){
            Title t=finder.current();if(t.origin==Title.APP)panels.app(t.id);
            else if(t.origin==Title.CHANNEL)panels.open(Panels.YOUTUBE);else panels.title(t);
        }else panels.open(Panels.ACCOUNT);
    }
    void navigate(int key){
        interacted();refresh();
        if(google.step!=GoogleLogin.Step.OFF){
            if(key==BACK)google.stop();
            else if(key==OK){if(google.step==GoogleLogin.Step.FAILED)google.retry();else google.stop();}
            return;
        }
        if(pin!=null){if(key==BACK)lib.cancel();return;}
        if(panels.mode!=0){panels.key(key);return;}
        if(resultsScreen.showing){resultsScreen.key(key);return;}
        if(key==MENU){context();return;}
        if(detail!=null){details.key(key);return;}
        if(page==SEARCH&&finder.area!=Finder.NAV){finder.key(key);return;}
        if(key==BACK){
            if(row!=0){row=0;heroButton=0;screen.reconcile();}
            else if(nav!=FOR_YOU)selectPage(FOR_YOU);
            else resetHome();
            return;
        }
        if(row==0){
            if(key==LEFT||key==RIGHT){
                selectPage(tabs.next(nav,key==LEFT?-1:1));
            }else if(key==DOWN||key==OK){
                if(nav==PROFILE){panels.open(Panels.ACCOUNT);return;}
                if(page==SEARCH){finder.enter();return;}
                if(feature()!=null&&page!=APPS&&page!=LIBRARY){
                    row=-1;heroButton=0;
                }else if(!catalog.rails.isEmpty())row=1;
            }
        }else if(row<0){
            if(key==UP)row=0;
            if(key==DOWN&&!catalog.rails.isEmpty())row=1;
            if(key==LEFT||key==RIGHT)cycle(key==LEFT?-1:1);
            if(key==OK)showDetail(feature());
        }else{
            Catalog.Rail r=rail();if(r==null){row=0;return;}
            switch(key){
                case UP:
                    if(row==1&&feature()!=null)row=-1;
                    else{row--;if(row>=1&&page==APPS&&r.apps()&&rail().apps())rail().pos=clamp(r.pos,rail().list.size());}
                    break;
                case DOWN:
                    if(row<catalog.rails.size()){
                        row++;if(page==APPS&&r.apps()&&rail().apps())rail().pos=clamp(r.pos,rail().list.size());
                    }
                    break;
                case LEFT:case RIGHT:r.pos=clamp(r.pos+(key==LEFT?-1:1),r.list.size());break;
                case OK:showDetail(r.item());break;
            }
        }
        screen.reconcile();
    }
    // The system microphone stays with Fire OS. This shortcut handles only the
    // Menu key received by this activity, including remotes without key repeats.
    private boolean menuDown,menuHeld;
    private final Runnable holdMenu=()->{
        if(menuDown&&!menuHeld&&active&&hasWindowFocus()&&pin==null&&google.step==GoogleLogin.Step.OFF){
            menuHeld=true;
            openGoogleKeyboard();
        }
    };
    private void cancelMenu(){
        handler.removeCallbacks(holdMenu);menuDown=menuHeld=false;
    }
    private void openGoogleKeyboard(){
        boolean preserve=page==SEARCH&&nav==SEARCH&&!finder.query.isEmpty();
        if(web!=null)closeWeb();
        resultsScreen.close();panels.close();details.clear();
        cancelSelect();row=0;
        if(!preserve)finder.clear();
        else{finder.keys.row=finder.keys.col=finder.keys.anchor=0;finder.keys.shift=finder.keys.symbols=false;}
        finder.appOnly=false;finder.service=finder.tool=0;
        selectPage(SEARCH);finder.enter();interacted();refresh();
    }
    // Fire remotes differ in whether they repeat Select while held. A timer and
    // the platform long-press flag converge here, so there is only one commit.
    private final Runnable holdSelect=()->{
        if(!okDown||okHeld||!active||!hasWindowFocus())return;
        okHeld=true;
        if(!overlay()&&page==SEARCH&&finder.area==Finder.KEYS){interacted();finder.commitKey(true);}
        else if(panels.mode==0&&pin==null&&google.step==GoogleLogin.Step.OFF)navigate(MENU);
    };
    private void cancelSelect(){
        handler.removeCallbacks(holdSelect);okDown=okHeld=false;
    }
    private boolean menuButton(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            if(!menuDown&&event.getRepeatCount()==0){
                cancelSelect();menuDown=true;menuHeld=false;interacted();handler.postDelayed(holdMenu,500);
            }else if(event.isLongPress()||event.getEventTime()-event.getDownTime()>=500)holdMenu.run();
        }else if(event.getAction()==KeyEvent.ACTION_UP){
            if(menuDown&&!event.isCanceled()){
                if(event.getEventTime()-event.getDownTime()>=500)holdMenu.run();
                if(!menuHeld&&web==null)navigate(MENU);
            }
            cancelMenu();
        }
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int key=e.getKeyCode();
        boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        if(key==MENU)return menuButton(e);
        if(panels.mode==Panels.AMBIENT&&key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN&&key!=KeyEvent.KEYCODE_VOLUME_MUTE){
            if(down&&e.getRepeatCount()==0){
                interacted();
                if(key==LEFT||key==RIGHT)wallpapers.advance(key==LEFT?-1:1);
                else panels.previous();
                refresh();
            }
            return true;
        }
        if(web!=null){
            if(key==BACK){if(down&&e.getRepeatCount()==0)closeWeb();return true;}
            if(web.handle(e))return true;
            return super.dispatchKeyEvent(e);
        }
        if(panels.mode==Panels.SUBS&&google.step==GoogleLogin.Step.OFF&&
                (key==KeyEvent.KEYCODE_MEDIA_REWIND||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)){
            if(down&&e.getRepeatCount()==0){
                interacted();panels.directory.jump(key==KeyEvent.KEYCODE_MEDIA_REWIND?-1:1);refresh();
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)key=OK;
        if(key==OK){
            if(down){
                if(e.getRepeatCount()==0){
                    cancelSelect();okDown=true;interacted();
                    handler.postDelayed(holdSelect,500);
                }else if(e.isLongPress()||e.getEventTime()-e.getDownTime()>=500)holdSelect.run();
            }else if(e.getAction()==KeyEvent.ACTION_UP){
                if(okDown&&!okHeld&&!e.isCanceled()){
                    if(e.getEventTime()-e.getDownTime()>=500)holdSelect.run();
                    if(!okHeld)navigate(OK);
                }
                cancelSelect();
            }
            return true;
        }
        if(key==BACK||key>=UP&&key<=RIGHT){
            if(down&&(e.getRepeatCount()==0||key!=BACK&&e.getEventTime()-lastArrow>72)){
                cancelSelect();lastArrow=e.getEventTime();navigate(key);
            }
            return true;
        }
        if(!overlay()&&page==SEARCH&&nav==SEARCH&&finder.area==Finder.KEYS){
            if(key==KeyEvent.KEYCODE_MEDIA_REWIND||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){
                if(down&&e.getRepeatCount()==0){
                    interacted();finder.type(key==KeyEvent.KEYCODE_MEDIA_REWIND?-1:' ');
                }
                return true;
            }
            if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY){
                if(down&&e.getRepeatCount()==0){interacted();finder.activate(finder.service);}
                return true;
            }
        }
        if(!overlay()&&page==SEARCH&&nav==SEARCH&&(e.isPrintingKey()||key==KeyEvent.KEYCODE_DEL||key==KeyEvent.KEYCODE_SPACE)){
            if(down){interacted();finder.type(key==KeyEvent.KEYCODE_DEL?-1:e.getUnicodeChar());}return true;
        }
        if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY){
            if(resultsScreen.showing){
                GoogleResults.Result hit=resultsScreen.focus();
                if(hit!=null&&hit.video!=null&&down&&e.getRepeatCount()==0&&panels.mode==0)play(hit.video);
                return true;
            }
            if(down&&e.getRepeatCount()==0&&panels.mode==0&&pin==null&&google.step==GoogleLogin.Step.OFF)
                play(detail!=null?details.target():rail()!=null?rail().item():selected());
            return true;
        }
        if(key==KeyEvent.KEYCODE_SEARCH){
            if(down&&e.getRepeatCount()==0){if(pin==null&&google.step==GoogleLogin.Step.OFF)openGoogleKeyboard();}
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}

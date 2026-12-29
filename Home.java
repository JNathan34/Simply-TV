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

public class Home extends Activity {
    boolean floating(){return false;}
    static Home launcher(){return current.get();}
    String switchingViewer;
    private String viewerTicket;
    private ViewerCards.Choice arrivingChoice,resumedChoice;
    final ViewerStore viewerStore=new ViewerStore(this);
    long viewerSince;
    final Runnable viewerTimeout=()->{
        ViewerLink.end(this);
        toast("Switch unavailable. Check Simply TV Viewers on the PC.");
    };
    static final String PLEZY="com.edde746.plezy";
    static final String NETFLIX="com.netflix.ninja";
    static final String LIVE="com.amazon.tv.livetv";
    static final String INITIAL="com.spotify.tv.android,com.amazon.firetv.youtube,"+PLEZY+","+LIVE+","+NETFLIX+",com.amazon.firebat,uk.co.bbc.iplayer,com.plexapp.android,"+StoreData.AMAZON+","+StoreData.PLAY;
    static final String YOUTUBE="com.amazon.firetv.youtube", SPOTIFY="com.spotify.tv.android",
        BBC="uk.co.bbc.iplayer", PLEX="com.plexapp.android", PRIME="com.amazon.firebat";
    static final int SEARCH=Navigation.SEARCH,FOR_YOU=Navigation.FOR_YOU,MOVIES=Navigation.MOVIES,
        SHOWS=Navigation.SHOWS,APPS=Navigation.APPS,LIBRARY=Navigation.LIBRARY,PROFILE=Navigation.PROFILE;
    final Navigation tabs=new Navigation();
    static final int OK=23,UP=19,DOWN=20,LEFT=21,RIGHT=22,BACK=4,MENU=82;
    static final String[] themes={"White","Sky","Apricot","Lilac"};
    static final int[] accents={0xfffafafa,0xffb2dafb,0xffffd6b0,0xffe4cfff};
    final Map<String,App> all=new LinkedHashMap<>();
    final ArrayList<String> fav=new ArrayList<>();
    final ProfileApps profileApps=new ProfileApps(this);
    final AppOpening appOpening=new AppOpening(this);
    // Home choices never remove a launchable app from Apps or search.
    final Set<String> unpinned=new LinkedHashSet<>();
    SharedPreferences pref;
    Accounts accounts;
    Library lib;
    final PlezyProfiles plezy=new PlezyProfiles(this);
    Artwork art;
    Wallpapers wallpapers;
    Discover discover;
    Catalog catalog;
    Screen screen;
    Panels panels;
    Finder finder;
    final SpotifySearch spotifySearch=new SpotifySearch(this);
    final VoiceInput voice=new VoiceInput(this);
    final PhoneInput phone=new PhoneInput(this);
    GoogleResults resultsScreen;
    GoogleLogin google;
    Welcome welcome;
    LayoutSync layouts;
    YouTubeFeed tube;
    android.widget.FrameLayout frame;
    Updates updates;
    ProfileGuard guard;
    boolean returningFromStore;
    TouchRemote touch;
    final NavigationAudio sounds=new NavigationAudio(this);
    final AppManager apps=new AppManager(this);
    final Weather weather=new Weather(this);
    final RemoteBattery remoteBattery=new RemoteBattery(this);
    ServiceRows services;
    boolean notifyReady,active,tvDisplay,hidePersonal;
    String pin;
    int landing=FOR_YOU,page=FOR_YOU,theme,nav=FOR_YOU,row=0,hero,size,spotlight;
    boolean showBadges,highContrast,navSound,clock12,showSpotlight,showClock,rotate,showRecent,showResume,appsFirst,reduceMotion,simple;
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
    private static final String TRANSITION="uk.plexpoint.homekey.started";
    public static final class ReturnHome extends BroadcastReceiver {
        @Override public void onReceive(Context context,Intent i){
            if("uk.plexpoint.tvhome.QUICK".equals(i.getAction())){
                Home front=current.get();
                if(front!=null&&front.active||QuickOverlay.visible())return;
                context.sendBroadcast(new Intent("uk.plexpoint.homekey.SHOW_QUICK")
                    .setPackage("uk.plexpoint.homekey").putExtra(TRANSITION,i.getLongExtra(TRANSITION,0))
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),"uk.plexpoint.homekey.READY");
                return;
            }
            if(!"uk.plexpoint.tvhome.FRONT".equals(i.getAction()))return;
            Home home=current.get();
            boolean warm=home!=null&&!home.isFinishing()&&!home.isDestroyed();
            long start=i.getLongExtra(TRANSITION,0);
            try{
                for(android.app.ActivityManager.AppTask task:context.getSystemService(android.app.ActivityManager.class).getAppTasks()){
                    android.app.ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                    if(info.baseIntent==null||!new ComponentName(context,Home.class).equals(info.baseIntent.getComponent()))continue;
                    long at=SystemClock.uptimeMillis();
                    task.moveToFront();
                    if(warm){
                        home.screen.skipIntro();
                        home.returnStart=at;home.frontMs=SystemClock.uptimeMillis()-at;
                        home.guard.home();if(home.active)home.updates.foreground();home.resetMs=SystemClock.uptimeMillis()-at-home.frontMs;
                    }
                    return;
                }
            }catch(RuntimeException unavailable){ /* Helper retains its normal launch fallback. */ }
            // No task to bring forward. Tell the signed helper now instead of
            // waiting for its recovery timer. Old helpers ignore this signal.
            if(start>0)context.sendBroadcast(new Intent("uk.plexpoint.homekey.LAUNCH")
                .setPackage("uk.plexpoint.homekey").putExtra(TRANSITION,start)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        }
    }
    class App {
        String pkg,real,name,source,installer;
        boolean tvEntry;
        Drawable icon,banner;
        Bitmap channelTile,wordmark;
        private ResolveInfo pending;
        String shop(){
            if(installer!=null)return installer;
            installer="";
            if(!StoreData.shop(real)&&!LIVE.equals(real)){
                try{
                    String from=getPackageManager().getInstallerPackageName(real);
                    if(StoreData.shop(from))installer=from;
                }catch(RuntimeException ignored){}
            }
            return installer;
        }
        App(ResolveInfo info){
            PackageManager pm=getPackageManager();
            source=info.activityInfo.applicationInfo.sourceDir;
            real=info.activityInfo.packageName;
            pkg=StoreData.canonical(real);
            name=info.loadLabel(pm).toString();
            if(pkg.equals(LIVE))name="Live TV";
            else if(pkg.equals(StoreData.AMAZON))name="Appstore";
            else{
                if(pkg.equals(StoreData.PLAY))name="Google Play Store";
                pending=info;
            }
        }
        // Decode the banner off the UI thread only once for each installation.
        void prepare(){
            ResolveInfo info=pending;
            if(info==null)return;
            pending=null;
            art.loadIcon(()->{
                PackageManager pm=getPackageManager();
                Drawable tile=null,badge=null;
                try{
                    tile=info.activityInfo.loadBanner(pm);
                    if(tile==null)tile=info.activityInfo.applicationInfo.loadBanner(pm);
                }catch(RuntimeException unavailable){}
                try{badge=info.loadIcon(pm);}catch(RuntimeException unavailable){}
                Drawable result=tile,small=badge;
                Bitmap channel=StoreData.channel(pkg)?ChannelTile.render(badge,tile):null;
                Bitmap mark=ProviderMark.load(Home.this,pkg,tile,badge);
                handler.post(()->{
                    if(!isDestroyed()&&all.get(pkg)==this){banner=result;icon=small;channelTile=channel;wordmark=mark;refresh();}
                });
            });
        }
    }
    String personal(String field){return accounts.prefix()+field;}
    void appearance(){
        tabs.restore(pref.getInt(personal("topTabs"),Navigation.DEFAULT));
        landing=tabs.landing(pref.getInt(personal("landing"),FOR_YOU));
        simple=pref.getBoolean(personal("simpleMode"),false);
        nav=page=simple?APPS:landing;
        theme=clamp(pref.getInt(personal("theme"),0),4);size=clamp(pref.getInt(personal("size"),1),3);
        spotlight=clamp(pref.getInt(personal("spotlight"),0),4);
        highContrast=pref.getBoolean(personal("contrast"),false);navSound=pref.getBoolean(personal("navSound"),true);
        clock12=pref.getBoolean(personal("clock12"),!android.text.format.DateFormat.is24HourFormat(this));
        showSpotlight=pref.getBoolean(personal("showSpotlight"),true);
        showBadges=pref.getBoolean(personal("badges"),false);showClock=pref.getBoolean(personal("clock"),false);rotate=pref.getBoolean(personal("rotate"),true);
        showRecent=pref.getBoolean(personal("recent"),true);showResume=pref.getBoolean(personal("resume"),true);
        appsFirst=pref.getBoolean(personal("appsFirst"),false);
        reduceMotion=pref.getBoolean(personal("motion"),false);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        pref=getSharedPreferences("tv",MODE_PRIVATE);
        updates=new Updates(this);
        tvDisplay=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_TYPE_MASK)
            ==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION||
            getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        // Remember an unfinished first run, but never put the wizard in front of an upgrade.
        if(!pref.contains("welcome.pending"))
            pref.edit().putBoolean("welcome.pending",!pref.contains("tv5")&&!pref.contains("identity.profiles")).apply();
        accounts=new Accounts(this);
        ProfileSettings.migrate(pref,accounts);
        appearance();
        lib=new Library(this);guard=new ProfileGuard(this);google=new GoogleLogin(this);
        art=new Artwork(this);wallpapers=new Wallpapers(this);tube=new YouTubeFeed(this);discover=new Discover(this);
        services=new ServiceRows(this);panels=new Panels(this);finder=new Finder(this);resultsScreen=new GoogleResults(this);
        // Discard the obsolete hide list once. Keep existing app order.
        if(pref.contains("hiddenApps")||!pref.contains("tv5"))
            pref.edit().remove("hiddenApps").putBoolean("tv5",true).apply();
        profileApps.migrate();
        scan();catalog=new Catalog(this);catalog.build();if(page==SEARCH)finder.rebuild();
        if(simple&&!catalog.rails.isEmpty())row=1;
        frame=new android.widget.FrameLayout(this);
        screen=new Screen(this);frame.addView(screen);
        if(!floating()&&updates.production()){
            // Record the current boot even with reduced motion, recreation or setup.
            // Starting the app, returning from playback or waking a Stick is not a boot.
            int boot=-1;
            try{boot=android.provider.Settings.Global.getInt(getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
            catch(SecurityException ignored){}
            int seen=pref.getInt("intro.boot",-1);
            if(boot>=0&&seen!=boot)pref.edit().putInt("intro.boot",boot).apply();
            if(state==null&&SessionPolicy.bootIntro(seen,boot,SystemClock.elapsedRealtime()))screen.beginIntro();
        }
        layouts=new LayoutSync(this);
        welcome=new Welcome(this);
        if(!floating()&&getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)){
            touch=new TouchRemote(this);
            if(!welcome.visible&&!pref.getBoolean("touchHint",false)&&!guard.pinned(accounts.active)){
                pref.edit().putBoolean("touchHint",true).apply();
                handler.postDelayed(()->{if(active&&!overlay())toast("Swipe to move   ·   Tap to select   ·   Hold for Menu");},1700);
            }
        }
        setContentView(frame);
        if(floating()){
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            getWindow().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        }else getWindow().setBackgroundDrawable(null);
        if(floating()){immersive();return;}
        current=new java.lang.ref.WeakReference<>(this);
        immersive();screen.post(panels.devices::restoreMode);
        checkPair(getIntent());readViewerIntent(getIntent());
        Object previous=getLastNonConfigurationInstance();
        if(previous instanceof ViewerCards.Choice){
            ViewerCards.Choice selected=(ViewerCards.Choice)previous;
            if(selected.fresh(selected.nonce)&&(viewerTicket==null||viewerTicket.equals(selected.nonce)))
                resumedChoice=selected;
        }
        lib.restore();tube.restore();
    }
    // Fire OS may recreate Home immediately after changing Android users.
    // Retain just the unexpired in-memory request for this relaunch. The
    // new Activity must repeat all identity and PIN checks before opening Amazon.
    @Override public Object onRetainNonConfigurationInstance(){
        return !floating()&&arrivingChoice!=null&&arrivingChoice.shop!=null&&
            (viewerStore.waiting()||guard.pendingStore())?arrivingChoice:null;
    }
    void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);}
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus)immersive();
        else{
            appOpening.cancel();cancelMenu();cancelSelect();
            if(panels!=null&&panels.mode==Panels.PASSWORD)panels.devices.mask();
        }
    }
    private final Runnable endPresentation=()->{hidePersonal=false;refresh();};
    void checkPair(Intent i){
        if(i==null)return;
        // A local, temporary presentation mode. It only masks public-facing
        // artwork and network labels. Normal launches restore the profile.
        handler.removeCallbacks(endPresentation);
        hidePersonal=i.getBooleanExtra("hide_personal_info",false);
        if(hidePersonal)handler.postDelayed(endPresentation,45000);
        i.removeExtra("hide_personal_info");
        String channel=i.getStringExtra("profile_channel");i.removeExtra("profile_channel");
        if(channel!=null)accounts.pair(channel);
    }
    void accountChanged(){
        layouts.profile();returningService="";lastSync=0;
        weather.clear();appearance();wallpapers.profile();
        if(active)weather.refresh();
        appOrderChanged=false;profileApps.load();
        panels.cleared.remove("plex");panels.cleared.remove("youtube");
        panels.directory.clear();panels.media=null;screen.channelNames=Collections.emptyMap();
        services.clear();lib.profile();tube.profile();discover.profile();catalog.profile();finder.clear();resultsScreen.clear();
        art.profile();hero=0;resetHome();lib.restore();tube.restore();
        if(!simple){
            discover.sync(true);tube.checkProfile();
            if(lib.linked()){lastSync=SystemClock.elapsedRealtime();lib.sync();}
        }
        welcome.activated();layouts.resume();plezy.identify();
    }
    void layoutRestored(){
        appearance();wallpapers.reload();wallpapers.request();
        fav.clear();scan();catalog.profile();screen.clearScene();hero=0;
        resetHome();
    }
    App reuse(Map<String,App> old,ResolveInfo info){
        String id=info.activityInfo.packageName;
        App cached=old.get(StoreData.canonical(id));
        return cached!=null&&id.equals(cached.real)&&Objects.equals(cached.source,info.activityInfo.applicationInfo.sourceDir)?cached:new App(info);
    }
    boolean scan(){
        lastScan=SystemClock.elapsedRealtime();
        Map<String,App> previous=new LinkedHashMap<>(all);all.clear();
        for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            for(ResolveInfo ri:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)){
                String pkg=ri.activityInfo.packageName;
                String slot=StoreData.canonical(pkg);
                if(pkg.equals(getPackageName())||pkg.equals("uk.plexpoint.homekey")||StoreData.systemShortcut(pkg)||
                    !ri.activityInfo.exported||!ri.activityInfo.enabled||!ri.activityInfo.applicationInfo.enabled)continue;
                if(all.containsKey(slot)){
                    if(pkg.equals(all.get(slot).real)||all.containsKey(pkg))continue;
                    if(pkg.equals(slot)){
                        App alias=all.remove(slot);alias.pkg=alias.real;all.put(alias.real,alias);
                    }else slot=pkg;
                }
                try{
                    App entry=reuse(previous,ri);entry.pkg=slot;
                    entry.tvEntry=Intent.CATEGORY_LEANBACK_LAUNCHER.equals(category);all.put(slot,entry);
                }catch(RuntimeException ignored){}
            }
        }
        if(!all.containsKey(StoreData.AMAZON)){
            ResolveInfo shop=getPackageManager().resolveActivity(fireStore(),PackageManager.MATCH_DEFAULT_ONLY);
            if(shop!=null&&shop.activityInfo!=null&&shop.activityInfo.exported&&shop.activityInfo.enabled&&
                StoreData.AMAZON.equals(shop.activityInfo.packageName))all.put(StoreData.AMAZON,reuse(previous,shop));
        }
        // Fire TV's guide exposes a channel-guide intent, not a normal launcher activity.
        ResolveInfo guide=getPackageManager().resolveActivity(guideIntent(),PackageManager.MATCH_DEFAULT_ONLY);
        if(guide!=null&&guide.activityInfo!=null&&guide.activityInfo.exported&&guide.activityInfo.enabled&&
           LIVE.equals(guide.activityInfo.packageName)&&
           (guide.activityInfo.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0){
            try{all.put(LIVE,reuse(previous,guide));}catch(RuntimeException ignored){}
        }
        boolean changed=!all.equals(previous);
        if(!changed&&!fav.isEmpty())return false;
        profileApps.load();
        for(App app:all.values())app.prepare();
        return true;
    }
    boolean recentApps(){return pref.getBoolean(accounts.prefix()+"recentApps",false);}
    ArrayList<String> sortedApps(Collection<String> manual){
        if(!recentApps())return new ArrayList<>(manual);
        List<String> history=Arrays.asList(pref.getString(accounts.prefix()+"appLaunches","").split(","));
        return Navigation.order(history,manual,Collections.emptySet());
    }
    ArrayList<String> homeApps(){return sortedApps(profileApps.visible(fav));}
    void sortHomeApps(boolean recent){
        SharedPreferences.Editor editor=pref.edit().putBoolean(accounts.prefix()+"recentApps",recent);
        if(!recent)editor.remove(accounts.prefix()+"appLaunches");
        editor.apply();loaded();
    }
    private void rememberApp(String id){
        Home owner=floating()?launcher():this;
        if(owner!=null&&(YOUTUBE.equals(id)||PLEX.equals(id)||PLEZY.equals(id)))owner.returningService=id;
        // Record successful launcher opens only. No Android usage permission or timestamps.
        if(!recentApps()||!all.containsKey(id))return;
        String key=accounts.prefix()+"appLaunches",existing=pref.getString(key,"");
        if(existing.equals(id)||existing.startsWith(id+","))return;
        pref.edit().putString(key,Navigation.recentOpen(existing,all.keySet(),id)).apply();
        // Rebuild on return, never shuffle an app underneath the user's press.
        catalog.invalidate();appOrderChanged=true;
        Home base=launcher();
        if(floating()&&base!=null){base.catalog.invalidate();base.appOrderChanged=true;}
    }
    private boolean appOrderChanged;
    private String returningService="";
    void save(){
        landing=tabs.landing(landing);
        pref.edit().putInt(personal("landing"),landing).putInt(personal("topTabs"),tabs.flags).putString(profileApps.key("fav"),android.text.TextUtils.join(",",fav)).putInt(personal("theme"),theme).putInt(personal("size"),size)
            .putBoolean(personal("contrast"),highContrast).putBoolean(personal("navSound"),navSound).putBoolean(personal("clock12"),clock12)
            .putBoolean(personal("badges"),showBadges).putBoolean(personal("showSpotlight"),showSpotlight).putBoolean(personal("clock"),showClock).putBoolean(personal("rotate"),rotate).putBoolean(personal("recent"),showRecent)
            .putBoolean(personal("resume"),showResume).putBoolean(personal("appsFirst"),appsFirst).putInt(personal("spotlight"),spotlight)
            .putStringSet(profileApps.key("homeUnpinned"),new LinkedHashSet<>(unpinned))
            .putBoolean(personal("motion"),reduceMotion).apply();
        loaded();
    }
    void interacted(){lastInput=SystemClock.elapsedRealtime();nextRotation=lastInput+12000;}
    final Runnable tick=new Runnable(){public void run(){
        long now=SystemClock.elapsedRealtime();
        if(!active)return;
        guard.tick(now);updates.maybeShow();syncIdle();
        if(!floating())layouts.lists.tick(now);
        wallpapers.tick(now);
        if(showSpotlight&&rotate&&page!=SEARCH&&hasWindowFocus()&&!overlay()&&row==0&&page==nav&&now>=nextRotation&&catalog.features.size()>1){
            cycle(1);nextRotation=now+12000;
        }
        long minute=System.currentTimeMillis()/60000;
        if(!overlay()&&lastMinute!=minute){
            lastMinute=minute;weather.refresh();
            if(!simple){
                if(lib.linked()&&now-lastSync>600000){lib.sync();lastSync=now;}
                discover.sync(false);tube.sync(false);
                services.refresh();
            }
            if(simple||showClock||!discover.guide.isEmpty())refresh();
        }
        if(google.step==GoogleLogin.Step.SCAN&&google.withYouTube||panels.mode==Panels.PHONE)refresh();
        if((panels.mode==Panels.ACCOUNT||panels.mode==Panels.BLUETOOTH||panels.mode==Panels.REMOTES)&&now-panels.lastStatus>=5000){panels.build();refresh();}
        if((panels.mode==Panels.AMBIENT||panels.mode==Panels.WALLPAPERS||panels.mode==Panels.ACCOUNT||panels.mode==Panels.SETTINGS||panels.mode==Panels.TIME)
                &&panels.drawMinute!=minute){
            if(panels.mode==Panels.TIME)panels.build();
            panels.drawMinute=minute;refresh();
        }
        handler.postDelayed(this,1000);
    }};
    void cycle(int dir){
        int n=catalog.features.size();if(n==0)return;
        hero=(hero+dir+n)%n;screen.changeFeature();refresh();
    }
    private void syncIdle(){
        boolean keep=SessionPolicy.ownsIdle(tvDisplay,active,wallpapers.delay,panels.mode==Panels.AMBIENT,
            google.step==GoogleLogin.Step.SCAN||pin!=null);
        if(screen.getKeepScreenOn()!=keep)screen.setKeepScreenOn(keep);
    }
    private boolean watchingApps;
    private final Runnable rescan=()->{
        if(!active||welcome.visible||guard.handles()||panels.mode==Panels.MOVE)return;
        if(scan()){
            loaded();if(!floating())services.refresh();
            if(panels.mode==Panels.APP&&!all.containsKey(panels.app))panels.close();
            if(panels.mode==Panels.APP_INFO&&!all.containsKey(panels.app))panels.previous();
            if(panels.mode==Panels.APP_UPDATES||panels.mode==Panels.PINS||panels.mode==Panels.PROFILE_APPS||panels.mode==Panels.QUICK_APPS||panels.mode==Panels.QUICK_EDIT||panels.mode==Panels.MANAGE_APPS||panels.mode==Panels.APP_INFO||panels.mode==Panels.ACCOUNT)panels.build();
        }
        if(panels.mode==Panels.VIEWER_STORE)viewerStore.refresh();
        apps.refresh();
    };
    private final BroadcastReceiver installs=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent i){
            if(i.getData()==null||getPackageName().equals(i.getData().getSchemeSpecificPart()))return;
            handler.removeCallbacks(rescan);handler.postDelayed(rescan,420);
        }
    };
    private void watchApps(){
        if(watchingApps)return;
        IntentFilter filter=new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        try{
            if(Build.VERSION.SDK_INT>=33)registerReceiver(installs,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(installs,filter);
            watchingApps=true;
        }catch(RuntimeException unavailable){ /* Resume will still check installed apps. */ }
    }
    @Override protected void onResume(){
        super.onResume();active=true;
        if(floating()){
            interacted();immersive();sounds.enable();watchApps();remoteBattery.listen();
            ((QuickOverlay)this).showPanel();return;
        }
        notifyReady=true;guard.resume();
        if(viewerTicket!=null||resumedChoice!=null)arrive();
        else if(ViewerCards.armed())guard.viewerArrival(null);
        voice.resume();interacted();refresh();sounds.enable();plezy.identify();
        weather.refresh();
        if(appOrderChanged){
            appOrderChanged=false;loaded();
            if(simple&&!guard.handles()&&!catalog.rails.isEmpty()){
                row=1;rail().pos=0;rail().track=0;screen.reconcile();
            }
        }
        if(returningFromStore){returningFromStore=false;if(welcome.step!=Welcome.INSTALL&&scan())loaded();viewerStore.returned();}
        welcome.resume();syncIdle();QuickOverlay.receive(this);viewerStore.resume();
        updates.foreground();layouts.resume();scheduleRows();
        String returned=returningService;returningService="";
        if(!simple&&!guard.inaccessible()){
            if(!returned.isEmpty())services.shared.refresh(true);
            if(YOUTUBE.equals(returned))tube.sync(false);
            else tube.checkProfile();
        }
        services.refresh();
        wallpapers.sync();panels.devices.nearby.links.watch();remoteBattery.listen();
        if(panels.devices.current()||panels.mode==Panels.ACCOUNT||panels.mode==Panels.UPDATE||panels.mode==Panels.SETTINGS)panels.build();
        long interval=PLEX.equals(returned)||PLEZY.equals(returned)?15000:75000;
        if(!simple&&lib.linked()&&(lastSync==0||lastInput-lastSync>interval)){lastSync=lastInput;lib.sync();}
        watchApps();
        if(lastInput-lastScan>1500)handler.postDelayed(rescan,420);else apps.refresh();
        handler.removeCallbacks(tick);handler.post(tick);
    }
    @Override protected void onPause(){
        viewerStore.pause();
        if(switchingViewer!=null){
            ViewerLink.end(this);
            guard.protectViewer();
        }
        appOpening.cancel();
        screen.hideScrollBar();screen.stopSaverFade();
        screen.settingsView.cancelArrival();handler.removeCallbacks(endPresentation);hidePersonal=false;
        if(panels.mode==Panels.PHONE)panels.close();
        handler.removeCallbacks(rescan);
        if(watchingApps){unregisterReceiver(installs);watchingApps=false;}
        screen.skipIntro();
        screen.setKeepScreenOn(false);
        remoteBattery.release();
        handler.removeCallbacks(warmRows);
        voice.pause();sounds.release();guard.pause();panels.devices.nearby.links.stop();panels.devices.paused();cancelMenu();cancelSelect();active=false;notifyReady=false;handler.removeCallbacks(tick);
        wallpapers.sync();
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(current.get()==this)current.clear();
        weather.clear();phone.stop();welcome.destroy();viewerStore.destroy();layouts.close();remoteBattery.release();
        voice.stop();finder.listings.clear();spotifySearch.cancel();sounds.release();guard.cancel();services.clear();panels.devices.close();updates.close();accounts.close();google.destroy();resultsScreen.destroy();tube.close();lib.cancel();lib.io.shutdownNow();discover.close();art.close();wallpapers.close();
        handler.removeCallbacksAndMessages(null);super.onDestroy();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_UI_HIDDEN||level==TRIM_MEMORY_RUNNING_LOW||level==TRIM_MEMORY_RUNNING_CRITICAL){
            if(screen!=null)screen.tiles.evictAll();
            art.lowMemory();wallpapers.trim();
        }
    }
    private boolean readViewerIntent(Intent i){
        if(i==null||!i.hasExtra("viewer_ticket"))return false;
        viewerTicket=i.getStringExtra("viewer_ticket");i.removeExtra("viewer_ticket");
        return viewerTicket!=null;
    }
    private void arrive(){
        String ticket=viewerTicket;viewerTicket=null;
        ViewerCards.Choice choice=resumedChoice!=null?resumedChoice:ViewerCards.consume(ticket);
        resumedChoice=null;
        if(choice!=null&&!choice.fresh(choice.nonce))choice=null;
        arrivingChoice=choice;
        guard.viewerArrival(choice==null?null:choice.resolve(pref),choice==null?null:choice.shop);
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        if(floating())return;
        screen.skipIntro();checkPair(i);
        if(readViewerIntent(i)){
            if(active)arrive();
        }else{
            guard.home();
            if(i.getBooleanExtra("viewer_arrival",false))guard.protectViewer();
        }
        if(active){updates.foreground();QuickOverlay.receive(this);}
    }
    @Override public void onBackPressed(){if(voice.showing())voice.stop();else navigate(BACK);}
    // An accessibility preference for this viewer. Preserve the full
    // layout and landing tab so leaving Simple mode is a single action.
    void simpleMode(boolean on){
        simple=on;
        pref.edit().putBoolean(personal("simpleMode"),on).apply();
        catalog.invalidate();screen.clearScene();resetHome();
        if(!on){
            discover.sync(false);tube.sync(false);
            if(lib.linked())lib.sync();
        }
    }
    void resetHome(){
        viewerStore.cancel();
        appOpening.cancel();
        cancelMenu();
        resultsScreen.close();google.stop();panels.close();
        if(pin!=null)lib.cancel();
        details.clear();cancelSelect();
        voice.stop();
        if(page==SEARCH)finder.leave();
        row=0;nav=page=simple?APPS:tabs.landing(landing);
        notifyReady=true;interacted();catalog.build();
        if(simple&&!catalog.rails.isEmpty())row=1;
        if(page==SEARCH)finder.clear();
        if(active&&!guard.handles())services.refresh();
        for(Catalog.Rail r:catalog.rails){r.pos=0;r.track=0;}
        screen.reset();scheduleRows();refresh();
    }
    void ready(){
        if(!notifyReady)return;notifyReady=false;
        if(returnStart!=0){firstFrameMs=SystemClock.uptimeMillis()-returnStart;returnStart=0;}
        screen.postOnAnimation(()->{if(active&&!isDestroyed())sendBroadcast(new Intent("uk.plexpoint.homekey.READY")
            .putExtra("reducedMotion",reduceMotion).setPackage("uk.plexpoint.homekey"));});
    }
    private final Runnable warmRows=()->{
        if(SystemClock.elapsedRealtime()-lastInput>=1450)art.prepareRows();
    };
    void scheduleRows(){
        if(floating())return;
        handler.removeCallbacks(warmRows);
        if(active&&page==FOR_YOU&&row==0)handler.postDelayed(warmRows,1900);
    }
    void loaded(){
        if(catalog==null)return;
        long start=SystemClock.uptimeMillis();catalog.invalidate();catalog.build();if(page==SEARCH)finder.rebuild();
        buildMs=SystemClock.uptimeMillis()-start;
        if(screen!=null)screen.reconcile();
        if(detail!=null)details.request();
        scheduleRows();refresh();
    }
    void refresh(){if(screen!=null&&active)screen.postInvalidateOnAnimation();}
    void results(String q,int request,ArrayList<Title> rows){finder.results(q,request,rows);}
    @Override public void dump(String prefix, java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args){
        super.dump(prefix,fd,out,args);
        int logos=0;for(Title t:catalog.all.values())if(t.plex()&&!t.logo.isEmpty())logos++;
        out.println(prefix+"Home status: google="+accounts.linked()+" photo="+(accounts.photo!=null)+" pixels="+(accounts.photo==null?0:accounts.photo.getWidth())+" weather="+weather.status()+" homeOrder="+(recentApps()?"recent":"manual")+" plexFeed="+catalog.plexFeed()+" deviceAuth="+pref.contains("deviceAuth")+" backup="+layouts.diagnostic()+" driveCompare="+layouts.comparison+" keep="+screen.getKeepScreenOn()+" setup="+welcome.visible+" qr="+google.status+" linked="+lib.linked()+" pairing="+(pin!=null)
            +" listSync="+layouts.lists.diagnostic()+" cloudCounts="+catalog.saved.size()+"/"+catalog.likes.size()
            +" watch="+lib.enabledSections().size()+"/"+lib.sections.size()+"/"+lib.watching.size()+" busy="+lib.busy+" recent="+lib.recent.size()+" resume="+lib.resume.size()+" films="+lib.movies.size()+" shows="+lib.shows.size()
            +" native="+pref.contains("nativeSearch")+" guide="+discover.guide.size()+" videos="+discover.videos().size()+" channels="+discover.personal.size()+" counts="+catalog.counts()+" masked="+hidePersonal+" rails="+catalog.rails.size()+" apps="+all.size()+" pins="+homeApps().size()
            +" visible="+profileApps.visible(all.keySet()).size()+" spotify="+all.containsKey(SPOTIFY)+"/"+fav.contains(SPOTIFY)+" yt="+tube.diagnostic()+" ytQR="+google.withYouTube+" ytCache="+tube.cacheState
            +" published="+services.shared.counts()+" ytChecked="+pref.getBoolean(accounts.prefix()+"yt.checked",false)+" intro="+screen.opening()
            +" ytPermission="+(tube.hasSetup()?"granted":tube.mayReuse()?"unchecked":"inactive")+" plexQR="+(lib.pairingQR!=null)
            +" profiles="+accounts.ids().size()+" ytEnabled="+tube.visible()+" userPlex="+(lib.linked()?"linked":lib.profile.needsLink(pref)?"relink":"off")
            +" homePositions="+catalog.homePositions()
            +" saved="+catalog.saved.size()+" metaLogos="+logos+" loads="+art.heroLoads+"/"+art.cardLoads+"/"+art.logoLoads
            +" viewers="+(switchingViewer!=null?"switching":!ViewerLink.connected()?"off":ViewerLink.secondary()?"second":"main")
            +" viewerApps="+viewerStore.status()
            +" household="+(ViewerLink.cards()==null?-1:ViewerLink.cards().people.size())
            +" picker="+panels.members.size()+"/"+panels.peers.size()+"/"+panels.profileIndex()
            +" wizard="+(welcome.visible?welcome.step+"/"+welcome.choice:"off")
            +" alerts="+panels.alertCount+" panel="+(floating()?"overlay":"main")+" page="+page+" nav="+nav+" row="+row+" pos="+(rail()==null?0:rail().pos)+" menu="+panels.mode+" choice="+panels.index+" settings="+panels.tv.section+"/"+panels.tv.action+"/"+panels.tv.inside+" directory="+panels.directory.index+"/"+panels.directory.channels.size()+"/"+panels.directory.letter+"/"+panels.directory.letters+" detail="+(detail!=null)+" titleView="+details.diagnostic()
            +" simple="+simple+" clockStyle="+(clock12?12:24)+" sounds="+sounds.loaded()+" store="+(all.containsKey(StoreData.AMAZON)?"amazon":all.containsKey(StoreData.PLAY)?"play":"none")+" gate="+guard.state()+" saver="+wallpapers.delay+" intensity="+wallpapers.brightness+" idleLock="+guard.delay()+" guest="+guard.showGuest()+" landing="+landing+" tabs="+tabs.flags+" editor="+panels.editor.diagnostic()
            +" listings="+finder.listings.enabled()+"/"+finder.listings.state+"/"+finder.listings.results.size()+" queryRevision="+finder.request+" search="+finder.area+"/"+finder.list.size()+" key="+finder.keys.row+"/"+finder.keys.col+"/"+finder.preview+" videoRow="+finder.youtube.size()+"/"+finder.youtubeBusy+"/"+!finder.videoIssue.isEmpty()+" musicRow="+finder.music.size()+"/"+spotifySearch.status+" voice="+voice.state()+" results="+resultsScreen.mode+"/"+resultsScreen.status+"/"+resultsScreen.list.size()+"/"+resultsScreen.thumbs.size()
            +" images="+resultsScreen.availableImages+"/"+resultsScreen.imageStatus
            +" chart="+services.chartOn()+"/"+(panels.mode==Panels.SOURCES&&panels.index<panels.rows.size()&&panels.index>=0&&Panels.CHART_TOGGLE.equals(panels.rows.get(panels.index).name))
            +" services="+services.diagnostic()+" providerRows="+catalog.serviceRows()+" badges="+showBadges+" slides="+showSpotlight+"/"+rotate+" update="+updates.state+" checks="+updates.checks+" searchRows="+finder.browse.size()+" shelf="+finder.shelf+" live="+all.containsKey(LIVE)+" paper="+wallpapers.diagnostic()+" homeMs="+frontMs+"/"+resetMs+"/"+firstFrameMs+" buildMs="+buildMs
            +" stage="+lib.stage+" err="+lib.failure);
    }
    static int clamp(int i,int count){return Math.max(0,Math.min(i,count-1));}
    Catalog.Rail rail(){
        return catalog==null||row<1||row>catalog.rails.size()?null:catalog.rails.get(row-1);
    }
    boolean overlay(){return welcome!=null&&welcome.visible||voice.showing()||guard.entering()||guard.locked||detail!=null||panels.mode!=0||pin!=null||google.step!=GoogleLogin.Step.OFF||resultsScreen.showing;}
    Title feature(){return catalog.features.isEmpty()?null:catalog.features.get(clamp(hero,catalog.features.size()));}
    Title selected(){
        if(detail!=null)return detail;
        if(page==SEARCH)return finder.current();
        Catalog.Rail r=rail();
        if(r!=null&&r.title())return r.item();
        return showSpotlight?feature():null;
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
    String installedId(String id){App app=all.get(id);return app==null?id:app.real;}
    Intent fireStore(){
        // The Fire TV LAUNCHER entry opens the installed-app grid. Request the storefront itself.
        return new Intent("com.amazon.venezia.ade.FEATURED_LAUNCH").setPackage(StoreData.AMAZON);
    }
    void launch(String pkg){
        if(LIVE.equals(pkg)){live();return;}
        if(PLEZY.equals(pkg)&&plezy.available()){
            Uri link=plezy.link(null);
            if(link==null){panels.open(Panels.PLAYER_PROFILE);return;}
            if(link.getQueryParameter("profile")!=null){
                appOpening.run(pkg,()->{if(!openApp(PLEZY,link))toast("Check your Plezy profile in Your services");});
                return;
            }
        }
        launchPlayerApp(pkg);
    }
    void launchPlayerApp(String pkg){
        appOpening.run(pkg,()->launchNow(pkg));
    }
    private void launchNow(String pkg){
        if(StoreData.AMAZON.equals(pkg)&&viewerStore.independent()){
            panels.open(Panels.VIEWER_STORE);return;
        }
        returningFromStore=StoreData.shop(pkg);
        if(StoreData.AMAZON.equals(pkg)){
            if(open(fireStore())||open(new Intent("com.amazon.venezia.ade.SHORTCUT_LAUNCH").setPackage(pkg))||
                open(new Intent(Intent.ACTION_VIEW,Uri.parse("amzn://apps/android")).setPackage(pkg))){rememberApp(pkg);return;}
        }
        try{
            String real=installedId(pkg);
            Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(real);
            if(intent==null)intent=getPackageManager().getLaunchIntentForPackage(real);
            if(intent==null)throw new ActivityNotFoundException();
            appOpening.open(intent);rememberApp(pkg);
        }catch(Exception e){returningFromStore=false;toast("Couldn’t open this app");}
    }
    boolean open(Intent intent){
        try{appOpening.open(intent);return true;}catch(Exception err){return false;}
    }
    boolean openApp(String pkg,Uri uri){
        if(!open(new Intent(Intent.ACTION_VIEW,uri).setPackage(installedId(pkg))))return false;
        rememberApp(pkg);return true;
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==VoiceInput.REQUEST)voice.result(result,data);
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==VoiceInput.PERMISSION){voice.permission();return;}
        if(panels!=null)panels.devices.permissionResult(request);
    }
    void settings(){
        panels.close();
        if(!open(new Intent().setClassName("com.amazon.tv.launcher","com.amazon.tv.launcher.ui.MainSettingsActivity"))&&!open(new Intent(android.provider.Settings.ACTION_SETTINGS)))
            toast("Fire TV settings aren’t available");
    }
    Intent guideIntent(){return new Intent(Intent.ACTION_VIEW,Uri.parse("livetv://showEpg")).setPackage(LIVE);}
    void live(){
        appOpening.run(LIVE,()->{
            panels.close();
            if(!open(guideIntent()))toast("Live TV guide unavailable");else rememberApp(LIVE);
        });
    }
    void youtube(String q){
        if(pref.contains("nativeSearch")){resultsScreen.open(q,GoogleResults.YOUTUBE_RESULTS);return;}
        if(!openApp(YOUTUBE,Uri.parse("youtube://search").buildUpon().appendQueryParameter("query",q).build()))
            toast("YouTube is unavailable");
    }
    void shortcut(String what){
        if(what.startsWith(SpotifySearch.PREFIX)){spotifySearch.play(new Title(Title.SHORTCUT,what,""));return;}
        if(what.startsWith(ServiceRows.MUSIC)){services.openMusic(what);return;}
        switch(what){
            case "profile-apps":panels.open(Panels.PROFILE_APPS);break;
            case "library-rows":panels.open(Panels.LIBRARY_LAYOUT);break;
            case "edit":panels.open(Panels.PINS);break;
            case "services":panels.open(Panels.SOURCES);break;
            case "appearance":panels.open(Panels.APPEARANCE);break;
            case "privacy":panels.open(Panels.PRIVACY);break;
            case "visible":panels.open(Panels.PINS);break;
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
    String guideApp(String station){
        String service=ServiceData.service(station);
        for(StoreData.Entry e:StoreData.APPS)if(e.label.equalsIgnoreCase(service)&&all.containsKey(e.service))return e.service;
        for(App app:all.values())if(app.name.trim().equalsIgnoreCase(service))return app.pkg;
        return LIVE;
    }
    String watchText(Title t){
        if(t.origin==Title.VIDEO)return "Watch on YouTube";
        if(t.origin==Title.GUIDE){
            String id=guideApp(t.provider);
            return id.equals(LIVE)?"TV guide":"Open "+all.get(id).name;
        }
        if(!profileApps.visible(PLEZY)&&profileApps.visible(PLEX))return "Open in Plex";
        return t.progress>0&&t.progress<.98f?"Resume":t.kind.equals("show")?"Open in Plezy":"Watch now";
    }
    void play(Title t){
        if(t==null)return;
        String app=null;
        if(t.origin==Title.PREVIEW)app=t.feed;
        else if(t.plex()&&lib.linked()&&t.server.equals(lib.server)&&plezy.link(t)!=null)app=profileApps.visible(PLEZY)?PLEZY:PLEX;
        else if(t.origin==Title.VIDEO)app=YOUTUBE;
        else if(t.origin==Title.GUIDE)app=guideApp(t.provider);
        else if(t.origin==Title.SHORTCUT&&(t.id.startsWith(SpotifySearch.PREFIX)||t.id.startsWith(ServiceRows.MUSIC)))app=SPOTIFY;
        if(app==null)playNow(t);else appOpening.run(app,()->playNow(t));
    }
    private void playNow(Title t){
        switch(t.origin){
            case Title.PREVIEW:services.shared.open(t);break;
            case Title.PLEX:
                if(!lib.linked()||lib.server.isEmpty()||!t.server.equals(lib.server)){toast("Connect your library first");return;}
                Uri link=plezy.link(t);
                if(link==null){panels.open(Panels.PLAYER_PROFILE);return;}
                if(!profileApps.visible(PLEZY)||!openApp(PLEZY,link)){
                    if(link.getQueryParameter("profile")!=null){toast("Check your Plezy profile in Your services");return;}
                    Uri target=Uri.parse("plex://watch/video").buildUpon().appendQueryParameter("uri",
                        "server://"+lib.server+"/com.plexapp.plugins.library/library/metadata/"+t.id).build();
                    if(!profileApps.visible(PLEX)||!openApp(PLEX,target)){
                        if(profileApps.visible(PLEX))launch(PLEX);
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
                String provider=guideApp(t.provider);
                if(NETFLIX.equals(provider)&&t.streamId.matches("[0-9]{5,12}")&&
                    openApp(NETFLIX,Uri.parse("https://www.netflix.com/title/"+t.streamId)))break;
                if(PRIME.equals(provider)&&!t.title.isEmpty()&&openApp(PRIME,Uri.parse("https://app.primevideo.com/search")
                    .buildUpon().appendQueryParameter("phrase",t.title).build()))break;
                launch(provider);
                break;
            case Title.APP:launch(t.id);break;
            case Title.SHORTCUT:shortcut(t.id);break;
        }
    }
    void showDetail(Title t){details.show(t);}
    void backDetail(){details.back();}
    void selectPage(int target){
        if(simple)target=APPS;
        // A direct shortcut (voice search or My apps) can open a hidden page
        // once. The D-pad, saved Home target and tab bar skip hidden pages.
        if(target<SEARCH||target>PROFILE)target=tabs.landing(landing);
        if(target==LIBRARY)layouts.lists.request(false);
        if(page==target&&nav==target){row=0;return;}
        if(page==SEARCH)finder.leave();
        nav=target;row=0;
        if(target!=PROFILE&&target!=page){
            page=target;hero=0;art.generation++;catalog.build();
            if(page==SEARCH)finder.rebuild();
            services.refresh();
            screen.enterPage();
        }
        refresh();
    }
    void context(){
        if(detail!=null){panels.title(details.target());return;}
        if(nav==PROFILE&&row==0)return;
        if(nav==SEARCH&&(finder.area==Finder.NAV||finder.area==Finder.FIELD)){panels.open(Panels.SEARCH_SERVICES);return;}
        if(nav==LIBRARY&&row==0){panels.open(Panels.LIBRARY_LAYOUT);return;}
        Catalog.Rail r=rail();
        if(r!=null&&page!=SEARCH&&profileApps.empty()){panels.open(Panels.PROFILE_APPS);return;}
        if(r!=null&&r.style==Catalog.Rail.MUSIC)panels.app(SPOTIFY);
        else if(r!=null&&r.style==Catalog.Rail.CHANNELS)panels.open(Panels.YOUTUBE);
        else if(r!=null&&r.item()!=null&&r.item().origin==Title.SHORTCUT)panels.open(Panels.SOURCES);
        else if(r!=null&&r.item()!=null&&r.item().origin==Title.APP)panels.app(r.item().id);
        else if(r!=null&&r.item()!=null&&r.item().origin==Title.PREVIEW)panels.app(r.item().feed);
        else if(r!=null&&r.title())panels.title(r.item());
        else if(page==SEARCH&&finder.current()!=null&&finder.area==Finder.RESULTS){
            Title t=finder.current();if(t.origin==Title.APP)panels.app(t.id);
            else if(t.origin==Title.CHANNEL)panels.open(Panels.YOUTUBE);else panels.title(t);
        }else panels.open(Panels.ACCOUNT);
    }
    void navigate(int key){
        if(switchingViewer!=null)return;
        if(viewerStore.waiting()){viewerStore.cancel();refresh();return;}
        if(appOpening.running()){
            if(key==BACK){appOpening.cancel();refresh();}
            return;
        }
        boolean vertical=key==UP||key==DOWN;
        if(!vertical)screen.hideScrollBar();
        if(guard.handles()){guard.key(key);return;}
        guard.touch();interacted();refresh();
        sounds.play(key);
        if(google.step!=GoogleLogin.Step.OFF){
            if(key==BACK)google.stop();
            else if(key==OK){if(google.step==GoogleLogin.Step.FAILED)google.retry();else google.stop();}
            return;
        }
        if(pin!=null){
            if(key==BACK)lib.cancel();
            else if(key==OK&&pin.isEmpty())lib.pair();
            return;
        }
        if(panels.mode==Panels.WALLPAPERS){wallpapers.key(key);return;}
        if(welcome.visible&&!panels.contains(Panels.VIEWER_STORE)){if(vertical)screen.showScrollBar();welcome.key(key);return;}
        if(panels.mode!=0){if(vertical)screen.showScrollBar();panels.key(key);return;}
        if(resultsScreen.showing){resultsScreen.key(key);return;}
        if(key==MENU){context();return;}
        if(detail!=null){details.key(key);return;}
        if(page==SEARCH&&finder.area!=Finder.NAV){
            int previous=finder.area==Finder.RESULTS?finder.shelf:-1;
            finder.key(key);
            if(vertical&&finder.area==Finder.RESULTS&&finder.shelf!=previous)screen.showScrollBar();
            return;
        }
        if(simple&&page==APPS){
            if(key==BACK){
                row=catalog.rails.isEmpty()?0:1;
                if(rail()!=null)rail().rewind();
                screen.reconcile();return;
            }
            if(row==0){
                if(key==OK){panels.open(Panels.ACCOUNT);panels.index=1;}
                else if(key==DOWN&&!catalog.rails.isEmpty()){row=1;screen.reconcile();}
                return;
            }
        }
        if(key==BACK){
            if(row!=0){
                if(page!=APPS&&rail()!=null)rail().rewind();
                row=0;
                screen.reconcile();
            }
            else if(nav!=landing)selectPage(landing);
            else resetHome();
            return;
        }
        int previousRow=row;
        if(row==0){
            if(key==LEFT||key==RIGHT){
                selectPage(tabs.next(nav,key==LEFT?-1:1));
            }else if(key==DOWN||key==OK){
                if(nav==PROFILE){
                    if(key==OK){panels.open(Panels.ACCOUNT);panels.index=1;return;}
                    // Down follows the visible page, even when its tab is optional.
                    nav=page;
                }
                if(page==SEARCH){finder.enter();return;}
                if(key==OK&&profileApps.empty()){panels.open(Panels.PROFILE_APPS);return;}
                if(!catalog.rails.isEmpty())row=1;
                else if(page==APPS)welcome.catalogue();
            }
        }else{
            Catalog.Rail r=rail();if(r==null){row=0;return;}
            switch(key){
                case UP:
                    row--;if(row>=1&&page==APPS)rail().pos=clamp(r.pos,rail().list.size());
                    break;
                case DOWN:
                    if(row<catalog.rails.size()){
                        row++;if(page==APPS)rail().pos=clamp(r.pos,rail().list.size());
                    }
                    break;
                case LEFT:case RIGHT:r.pos=clamp(r.pos+(key==LEFT?-1:1),r.list.size());break;
                case OK:showDetail(r.item());break;
            }
            if(previousRow!=row&&page!=APPS)r.rewind();
        }
        if(vertical&&row!=previousRow&&row>0&&catalog.rails.size()>1)screen.showScrollBar();
        screen.reconcile();
    }
    // A tap keeps its normal context action. Long presses work even without key repeats.
    private boolean menuDown,menuHeld;
    private final Runnable holdMenu=()->{
        if(menuDown&&!menuHeld&&active&&hasWindowFocus()){
            menuHeld=true;openDashboard();
        }
    };
    void openDashboard(){
        if(guard.handles()||guard.locked||welcome.visible||pin!=null||google.step!=GoogleLogin.Step.OFF||
            voice.showing()||panels.mode==Panels.PASSWORD||panels.mode==Panels.PLAYER_NAME||panels.mode==Panels.PROMPT||panels.mode==Panels.MODE_TEST||
            panels.mode==Panels.ACCOUNT||panels.mode==Panels.MOVE||panels.mode==Panels.QUICK_EDIT)return;
        interacted();panels.open(Panels.ACCOUNT);
    }
    private void cancelMenu(){
        handler.removeCallbacks(holdMenu);menuDown=menuHeld=false;
    }
    void jump(String name){
        if(guard.handles()||simple)return;
        resultsScreen.close();panels.close();details.clear();cancelSelect();
        if(Catalog.APPS_ROW.equals(name)){
            selectPage(APPS);row=catalog.rails.isEmpty()?0:1;screen.reconcile();refresh();return;
        }
        selectPage(FOR_YOU);
        Catalog.Rail target=catalog.editable.get(name);
        if(target!=null&&!target.list.isEmpty()){
            int position=catalog.rails.indexOf(target);
            if(position<0)for(int i=0;i<catalog.rails.size();i++)
                if(name.equals(catalog.rails.get(i).name)){position=i;break;}
            if(position>=0){
                row=position+1;rail().rewind();screen.reconcile();refresh();return;
            }
            // Show a hidden collection on demand without editing the saved layout.
            selectPage(SEARCH);finder.openShelf(name);return;
        }
        if(name.equals("Recently added")&&!lib.linked()&&profileApps.visible(PLEX))launch(PLEX);
        else if(name.equals(Catalog.NEW_VIDEO_ROW)&&profileApps.visible(YOUTUBE))launch(YOUTUBE);
        else toast("Nothing to show yet");
    }
    void typeSearch(){
        panels.close();details.clear();resultsScreen.close();
        selectPage(SEARCH);finder.enter();finder.openKeyboard();refresh();
    }
    private void openVoiceSearch(){
        if(simple){panels.open(Panels.ACCOUNT);return;}
        boolean preserve=page==SEARCH&&nav==SEARCH&&!finder.query.isEmpty();
        resultsScreen.close();panels.close();details.clear();
        cancelSelect();row=0;
        if(!preserve)finder.clear();
        else{finder.keys.row=finder.keys.col=finder.keys.anchor=0;finder.keys.shift=finder.keys.symbols=false;}
        selectPage(SEARCH);finder.enter();interacted();refresh();voice.start();
    }
    // Fire remotes differ in whether they repeat Select while held. A timer and
    // the platform long-press flag converge here, so there is only one commit.
    private final Runnable holdSelect=()->{
        if(!okDown||okHeld||!active||!hasWindowFocus()||guard.handles())return;
        okHeld=true;
        if(panels.mode==Panels.ACCOUNT&&panels.index>=2&&panels.index<8){
            panels.push(Panels.QUICK_EDIT);
        }
        else if(panels.mode==Panels.PASSWORD){panels.devices.passwordPress(true);refresh();}
        else if(panels.mode==Panels.PLAYER_NAME){plezy.input.press(true);refresh();}
        else if(!overlay()&&page==SEARCH&&finder.area==Finder.KEYS){interacted();finder.commitKey(true);}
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
                if(!menuHeld)navigate(MENU);
            }
            cancelMenu();
        }
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(e.getAction()==KeyEvent.ACTION_DOWN)screen.skipIntro();
        int key=e.getKeyCode();
        if(key==KeyEvent.KEYCODE_BUTTON_A)key=OK;
        else if(key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE)key=BACK;
        else if(key==KeyEvent.KEYCODE_BUTTON_X)key=MENU;
        boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        boolean volume=key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN||key==KeyEvent.KEYCODE_VOLUME_MUTE;
        if(!volume&&switchingViewer!=null)return true;
        if(appOpening.running()&&!volume){
            if(down&&key==BACK)navigate(BACK);
            return true;
        }
        if(down&&!volume){screen.settingsView.cancelArrival();guard.touch();}
        if(guard.handles()&&!volume){
            if(down&&(e.getRepeatCount()==0||key>=UP&&key<=RIGHT&&e.getEventTime()-lastArrow>85)){
                cancelMenu();cancelSelect();lastArrow=e.getEventTime();
                guard.key(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER?OK:key);
            }
            return true;
        }
        if(welcome.visible&&!volume&&panels.mode!=Panels.AMBIENT&&panels.mode!=Panels.WALLPAPERS){
            boolean browse=welcome.step==Welcome.START&&!welcome.apps.ready()&&(key==LEFT||key==RIGHT);
            if(down&&(e.getRepeatCount()==0||browse&&e.getEventTime()-lastArrow>=106)){
                if(browse)lastArrow=e.getEventTime();
                if(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)key=OK;
                if(key==OK||key==BACK||key>=UP&&key<=RIGHT||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)navigate(key);
            }
            return true;
        }
        if((panels.mode==Panels.PASSWORD||panels.mode==Panels.PLAYER_NAME)&&key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN&&key!=KeyEvent.KEYCODE_VOLUME_MUTE){
            if(key==KeyEvent.KEYCODE_DEL||e.isPrintingKey()){
                if(down){
                    TvKeys input=panels.mode==Panels.PASSWORD?panels.devices.input:plezy.input;
                    input.type(key==KeyEvent.KEYCODE_DEL?-1:e.getUnicodeChar());refresh();
                }
                return true;
            }
        }
        if(panels.mode==Panels.AMBIENT&&key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN&&key!=KeyEvent.KEYCODE_VOLUME_MUTE){
            if(down&&e.getRepeatCount()==0){
                interacted();
                if(key==LEFT||key==RIGHT)wallpapers.advance(key==LEFT?-1:1);
                else if(key==MENU&&!guard.locked&&!guard.entering()){
                    cancelMenu();cancelSelect();wallpapers.editAmbient();
                }
                else panels.previous();
                refresh();
            }
            return true;
        }
        // Do not treat repeats or the release of the button that opened the
        // microphone as a second press. Some Fire remotes repeat until key-up.
        if(key==MENU&&menuHeld){
            if(!down)cancelMenu();
            return true;
        }
        if(voice.showing()&&!volume){
            if(voice.key(key,down,e.getRepeatCount()))return true;
            return super.dispatchKeyEvent(e);
        }
        if(key==MENU)return menuButton(e);
        if(panels.mode==Panels.SUBS&&google.step==GoogleLogin.Step.OFF&&
                (key==KeyEvent.KEYCODE_MEDIA_REWIND||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)){
            if(down&&e.getRepeatCount()==0){
                interacted();panels.directory.jump(key==KeyEvent.KEYCODE_MEDIA_REWIND?-1:1);refresh();
            }
            return true;
        }
        if((key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)&&
            !overlay()&&page==SEARCH&&nav==SEARCH&&finder.keyboard()){
            if(down&&e.getRepeatCount()==0){interacted();cancelSelect();finder.runQuery();}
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
        if(!overlay()&&page==SEARCH&&nav==SEARCH&&finder.keyboard()){
            if(key==KeyEvent.KEYCODE_MEDIA_REWIND||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){
                if(down&&e.getRepeatCount()==0){
                    interacted();finder.type(key==KeyEvent.KEYCODE_MEDIA_REWIND?-1:' ');
                }
                return true;
            }
            if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY){
                if(down&&e.getRepeatCount()==0){interacted();finder.runQuery();}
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
            if(down&&e.getRepeatCount()==0&&panels.mode==0&&pin==null&&google.step==GoogleLogin.Step.OFF){
                Title target=detail!=null?details.target():page==SEARCH?finder.current():rail()!=null?rail().item():null;
                if(target!=null)play(target);
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_SEARCH){
            if(down&&e.getRepeatCount()==0){if(pin==null&&google.step==GoogleLogin.Step.OFF)openVoiceSearch();}
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}

package uk.plexpoint.tvhome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import okhttp3.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.*;
import static uk.plexpoint.tvhome.Home.*;
import java.nio.file.Files;

/** Fixture only. The instrumented APK has no network permissions, accounts or Home filters. */
public class ProfileCheck extends Instrumentation {
    private Home h;
    private Throwable failure;
    private final Bundle status=new Bundle();
    private static volatile boolean offline;
    private static volatile String feature,secondClient,backup;
    private static volatile CountDownLatch requestStarted,releaseResponse;
    private static final String TEST="tv.simply.profilecheck";
    private boolean testFocus;
    public static final class FocusedHome extends Home {
        private String extra;
        @Override public boolean hasWindowFocus(){return true;}
        @Override boolean open(Intent intent){throw new AssertionError("test tried to open another app");}
        @Override boolean scan(){
            boolean changed=super.scan();
            if(extra!=null&&!all.isEmpty())all.put(extra,all.values().iterator().next());
            return changed;
        }
    }
    public void onCreate(Bundle b){super.onCreate(b);start();}
    interface Step{void go() throws Exception;}
    void main(Step step)throws Throwable{
        failure=null;
        runOnMainSync(()->{try{step.go();}catch(Throwable t){failure=t;}});
        if(failure!=null)throw failure;
    }
    void create(boolean clean)throws Throwable{
        main(()->{
            Context context=getTargetContext();
            check(TEST.equals(context.getPackageName()),"test identity");
            if(clean)context.getSharedPreferences("tv",0).edit().clear().commit();
            SharedPreferences prefs=context.getSharedPreferences("tv",0);
            boolean legacy=!prefs.getBoolean("profileAppSelection",false)&&prefs.contains("identity.active");
            Intent i=new Intent(context,Home.class);
            ActivityInfo info=context.getPackageManager().getActivityInfo(i.getComponent(),0);
            h=(Home)newActivity(testFocus?FocusedHome.class:Home.class,new ContextThemeWrapper(context,info.getThemeResource()),new Binder(),
                (Application)context.getApplicationContext(),i,info,"Offline Test",null,"test",null);
            h.setTheme(info.getThemeResource());
            callActivityOnCreate(h,null);
            h.all.remove("uk.plexpoint.tvhome");
            // Supply just the app directory entries on a bare test emulator. No
            // real intents leave the fixture. The real TV keeps its own entries.
            for(String name:new String[]{PLEZY,YOUTUBE,SPOTIFY,NETFLIX,BBC})if(!h.all.containsKey(name)){
                ResolveInfo slot=new ResolveInfo();slot.activityInfo=info;
                slot.nonLocalizedLabel=BBC.equals(name)?"BBC iPlayer":NETFLIX.equals(name)?"Netflix":YOUTUBE.equals(name)?"YouTube":SPOTIFY.equals(name)?"Spotify":"Plezy";
                h.all.put(name,h.new App(slot));
                if(legacy)for(String owner:h.accounts.ids()){
                    String key="local."+owner+".appsSelected";
                    Set<String> installed=new HashSet<>(prefs.getStringSet(key,Collections.emptySet()));
                    installed.add(name);prefs.edit().putStringSet(key,installed).apply();
                }
            }
            h.profileApps.load();
            h.reduceMotion=true;
            h.active=true;h.notifyReady=false;
            h.screen.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
            h.screen.layout(0,0,1280,720);
        });
    }
    void quit() throws Throwable{main(()->{h.active=false;callActivityOnDestroy(h);});}
    void keys(int... keys)throws Throwable{main(()->{for(int k:keys)h.navigate(k);});}
    void until(String label,java.util.concurrent.Callable<Boolean> check)throws Throwable{
        boolean[] done=new boolean[1];
        for(int i=0;i<100;i++){
            main(()->done[0]=check.call());
            if(done[0]){status.putString(label,"PASS");return;}
            SystemClock.sleep(100);
        }
        main(()->{throw new IllegalStateException(label+" "+h.google.status+"/"+h.welcome.step+"/"+h.layouts.message+" yt="+h.tube.diagnostic()+"/"+h.tube.cacheState+" plex="+h.lib.stage+" "+h.lib.failure+" resume="+h.lib.resume.size()+" movies="+h.lib.movies.size()+" snapshot="+h.lib.profile.snapshot.exists()+" status="+h.lib.status);});
    }
    void shot(String name)throws Throwable{
        // A newly added viewer may have motion on even if the previous one didn't.
        // Let the wizard finish its entrance before sampling it.
        if(name.equals("picker")||name.equals("link")||name.equals("adding")||name.equals("ready"))SystemClock.sleep(360);
        main(()->{
            check(h.google.step==GoogleLogin.Step.OFF,"not on credential screen");
            Bitmap b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
            h.screen.draw(new Canvas(b));
            if("opening".equals(name)){
                final int[] calls={0};
                h.reduceMotion=false;
                h.appOpening.run(SPOTIFY,()->calls[0]++);
                check(h.appOpening.running(),"launch transition missing");
                h.appOpening.frame(h.screen,.45f);
                h.navigate(BACK);
                check(!h.appOpening.running()&&calls[0]==0,"Back didn't cancel launch");
                h.reduceMotion=true;
                h.appOpening.run(SPOTIFY,()->calls[0]++);
                check(!h.appOpening.running()&&calls[0]==1,"reduced motion should launch immediately");
                status.putString("appOpening","PASS");
            }
            try(FileOutputStream stream=h.openFileOutput(name+".png",0)){b.compress(Bitmap.CompressFormat.PNG,100,stream);}
            b.recycle();
        });
    }

    static final String A=String.join("",Collections.nCopies(64,"a"));
    static final String FIRST="00000000-1111-2222-3333-444444444444";
    static final String ONLY="shared-server";
    private String b;
    private File original;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static Response respond(Interceptor.Chain chain)throws IOException{
        Request r=chain.request();
        String path=r.url().encodedPath(),client=r.header("X-Plex-Client-Identifier");
        String token=r.header("X-Plex-Token"),body;
        if(offline)throw new IOException("Offline");
        if(path.equals("/start")){
            feature=((FormBody)r.body()).value(0);
            body="{\"device_code\":\"sample\",\"verification_url\":\"https://google.com/device\",\"user_code\":\"TEST-ONLY\",\"expires_in\":120}";
        }else if(path.equals("/token"))body="{\"access_token\":\"tv-test\",\"scope\":\"openid profile\"}";
        else if(path.equals("/refresh"))body="{\"access_token\":\"test-read\",\"scope\":\""+GoogleAuth.YOUTUBE+" "+GoogleAuth.DRIVE+"\"}";
        else if(backup!=null&&path.equals("/drive/v3/files")){
            body="{\"files\":[{\"id\":\"draft\",\"version\":\"1\",\"size\":"+backup.getBytes("UTF-8").length+
                ",\"ownedByMe\":true,\"shared\":false,\"trashed\":false,\"mimeType\":\"application/json\",\"appProperties\":{\"simplyTvLayout\":\"1\"}}]}";
        }
        else if(backup!=null&&path.equals("/drive/v3/files/draft"))body=backup;
        else if(path.endsWith("/userinfo"))body="{\"sub\":\"second-viewer\",\"name\":\"Sam\"}";
        else if(path.equals("/api/v2/user")){
            check("second".equals(token)&&client.equals(secondClient),"wrong account lookup");
            body="{\"uuid\":\"0123456789abcdef\",\"title\":\"unused\"}";
        }
        else if(path.equals("/api/v2/pins")){
            secondClient=client;
            body="{\"id\":1234,\"code\":\"TEST\",\"expiresIn\":300}";
        }else if(path.equals("/api/v2/pins/1234")){
            check(client.equals(secondClient)&&!FIRST.equals(client),"separate PIN client");
            if(requestStarted!=null){
                requestStarted.countDown();
                try{check(releaseResponse.await(30,TimeUnit.SECONDS),"waiting for profile change");}
                catch(InterruptedException e){throw new IOException("Interrupted fixture",e);}
            }
            body="{\"authToken\":\"second\"}";
        }else if(path.equals("/api/v2/resources")){
            check("first".equals(token)&&FIRST.equals(client)||"second".equals(token)&&client.equals(secondClient),"mixed client and grant");
            body="[{\"provides\":\"server\",\"clientIdentifier\":\""+ONLY+"\",\"accessToken\":\""+token+"\",\"connections\":[{\"uri\":\"https://fixture.invalid\"}]}]";
        }else if(r.url().host().equals("fixture.invalid")){
            boolean first="first".equals(token);
            check(first?FIRST.equals(client):"second".equals(token)&&client.equals(secondClient),"wrong server token");
            if(path.equals("/library/sections"))
                body="{\"MediaContainer\":{\"Directory\":[{\"key\":\"1\",\"type\":\"movie\",\"title\":\"Movies\"},{\"key\":\"2\",\"type\":\"show\",\"title\":\"Shows\"}]}}";
            else if(path.startsWith("/hubs/sections/"))body="{\"MediaContainer\":{\"Hub\":[]}}";
            else body="{\"MediaContainer\":{\"Metadata\":[{\"ratingKey\":\"123\",\"type\":\"movie\",\"title\":\"Shared movie\",\"librarySectionID\":\"1\",\"art\":\"/library/key/art\",\"duration\":100000,\"viewOffset\":"+
                    (first?21000:82000)+"}]}}";
        }else throw new IOException("No fixture");
        return new Response.Builder().request(r).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(200).body(ResponseBody.create(body,MediaType.parse("application/json"))).build();
    }
    private void seedYouTube(String owner,String label)throws Exception{
        Title channel=new Title(Title.CHANNEL,"UC"+String.join("",Collections.nCopies(22,label)),"Channel "+label);
        Title clip=new Title(Title.VIDEO,String.join("",Collections.nCopies(11,label)),"Clip "+label);
        clip.channelId=channel.id;clip.feed=channel.title;clip.air=System.currentTimeMillis()-5000;
        String prefix="local."+owner+".yt.";
        String sealed=GoogleAuth.signIn(h).grant(h,owner,"test-"+label);
        String history=new JSONObject().put("owner",owner).put("items",Title.pack(Collections.singleton(clip)))
            .put("times",new JSONObject().put(clip.id,System.currentTimeMillis())).toString();
        h.pref.edit().putString(prefix+"grant",sealed).putString(prefix+"opened",h.lib.protect(history)).apply();
        YouTubeSnapshot snap=new YouTubeSnapshot(Collections.singleton(channel),Collections.singleton(clip),false,System.currentTimeMillis());
        File file=new File(h.getCacheDir(),"subscriptions-v1-"+owner);
        Files.write(file.toPath(),h.lib.protect(snap.encode(owner)).getBytes("UTF-8"));
    }
    void verifyProgress(float expected){
        for(int page:new int[]{FOR_YOU,LIBRARY}){
            h.page=h.nav=page;h.row=0;h.catalog.build();
            boolean found=false;
            for(Catalog.Rail r:h.catalog.rails)if("Continue watching".equals(r.name)){
                check(r.list.size()==1&&r.list.get(0).progress==expected,"resume position on "+page);
                found=true;
            }
            check(found,"missing resume on "+page);
        }
    }
    void empty(){
        check(!h.lib.linked()&&h.lib.base==null&&h.lib.access==null&&h.lib.server.isEmpty(),"previous Plex session");
        check(h.lib.resume.isEmpty()&&h.lib.recent.isEmpty()&&h.lib.sections.isEmpty()&&h.lib.movies.isEmpty(),"previous Plex items");
        check(h.tube.subscriptions.isEmpty()&&h.tube.recent.isEmpty()&&h.tube.uploads.isEmpty(),"previous YouTube");
        check(h.catalog.saved.isEmpty()&&h.catalog.likes.isEmpty()&&h.catalog.queries.isEmpty(),"previous saves");
        check(h.finder.query.isEmpty()&&h.finder.remote.isEmpty()&&h.detail==null,"old search/detail");
        check(!h.accounts.allowDeviceChannels(),"unattributed previews");
        for(int page:new int[]{FOR_YOU,LIBRARY,SEARCH,MOVIES,SHOWS}){
            h.page=h.nav=page;h.row=0;h.catalog.build();
            for(Catalog.Rail r:h.catalog.rails)for(Title t:r.list)
                check(!t.plex()&&t.origin!=Title.VIDEO&&t.origin!=Title.CHANNEL&&t.origin!=Title.PREVIEW,"previous media row");
            check(h.catalog.features.isEmpty(),"old spotlight");
        }
        h.resetHome();
    }
    void appChoices(String b)throws Throwable{
        final String oldQuick="app:"+YOUTUBE+",network,display,bluetooth,sound,access,0,0";
        main(()->{
            h.pref.edit().clear().putBoolean("welcome.pending",false).putString("identity.active",A)
                .putStringSet("identity.profiles",new HashSet<>(Arrays.asList(A,b)))
                .putString("identity.name."+A,"Alex").putString("identity.name."+b,"Sam")
                .putString("fav",YOUTUBE+","+PLEZY+","+SPOTIFY)
                .putString("appOrder",YOUTUBE+","+PLEZY+","+SPOTIFY+","+NETFLIX)
                .putStringSet("homeUnpinned",Collections.singleton(NETFLIX))
                .putString("quick.tiles",oldQuick).commit();
        });
        quit();create(false);
        main(()->{
            check(!h.pref.contains("fav")&&!h.pref.contains("quick.tiles"),"app prefs still shared");
            check(YOUTUBE.equals(h.homeApps().get(0))&&!h.homeApps().contains(NETFLIX),"old home layout");
            h.guard.choose(b);
            check(!h.homeApps().contains(NETFLIX)&&h.catalog.gridOrder().contains(NETFLIX),"copied unpins");
            h.panels.open(Panels.PROFILE_APPS);
            h.reduceMotion=true;
            h.panels.index=1+h.profileApps.installed().indexOf(YOUTUBE);
            check(h.panels.rows.get(h.panels.index).pkg.equals(YOUTUBE),"app list order");
            h.navigate(OK);
            check(!h.homeApps().contains(YOUTUBE)&&!h.catalog.gridOrder().contains(YOUTUBE),"hidden tile");
            check(!h.panels.rows.get(h.panels.index).enabled&&h.all.containsKey(YOUTUBE),"uninstalled app");
            check(h.catalog.appList(Collections.singleton(YOUTUBE)).isEmpty(),"still listed in search");
            check(!h.services.supports(YOUTUBE),"hidden app in service rows");
            check(!h.profileApps.include(new Title(Title.VIDEO,"vid","Hidden clip")),"hidden video in search");
        });
        // Let the real banner loader finish before drawing this sample.
        SystemClock.sleep(1200);
        shot("apps");
        main(()->{
            h.panels.close();
            h.panels.pin(NETFLIX);
            h.selectPage(APPS);h.panels.mover.start(SPOTIFY);
            h.navigate(LEFT);h.navigate(OK);
            check(SPOTIFY.equals(h.catalog.gridOrder().get(0)),"move with hidden slot");
            h.panels.open(Panels.QUICK_EDIT);
            h.panels.dashboard.editKey(OK);h.panels.dashboard.editKey(OK);
            h.panels.dashboard.editKey(RIGHT);h.panels.dashboard.editKey(OK);
            h.panels.close();
            check(!oldQuick.equals(h.pref.getString(h.profileApps.key("quick.tiles"),"")),"tile didn't move");
            h.guard.choose(A);
            check(h.homeApps().get(0).equals(YOUTUBE)&&!h.homeApps().contains(NETFLIX),"other favourites");
            check(h.catalog.gridOrder().get(0).equals(YOUTUBE)&&h.catalog.gridOrder().get(1).equals(PLEZY),"other grid");
            h.panels.dashboard.load();
            check(oldQuick.equals(h.panels.dashboard.layout.encode()),"quick controls leaked");
            h.guard.choose(b);
        });
        quit();create(false);
        main(()->{
            check(h.accounts.active.equals(b)&&h.homeApps().contains(NETFLIX),"restart lost user pins");
            h.simple=true;
            check(SPOTIFY.equals(h.catalog.gridOrder().get(0))&&!h.catalog.gridOrder().contains(YOUTUBE),"simple mode restart");
            h.profileApps.toggle(YOUTUBE);
            check(h.catalog.gridOrder().get(0).equals(YOUTUBE)&&h.catalog.gridOrder().get(1).equals(SPOTIFY),"restore hidden slot");
            check(h.homeApps().contains(YOUTUBE),"restore hidden pin");
            status.putString("appChoices","PASS");
        });
    }
    void viewerSettings()throws Throwable{
        main(()->{
            h.simpleMode(false);
            h.panels.open(Panels.PROFILE_APPS);h.navigate(OK);
            check(h.homeApps().isEmpty()&&h.catalog.gridOrder().isEmpty(),"empty choice not saved");
            check(h.panels.rows.size()==h.all.size()+1,"installed choices lost");
            h.panels.close();h.resetHome();h.navigate(MENU);
            check(h.panels.mode==Panels.ACCOUNT,"empty Home top menu should open Quick Settings");
            h.panels.close();h.navigate(DOWN);h.navigate(MENU);
            check(h.panels.mode==Panels.PROFILE_APPS,"empty Home tile menu should open app choices");
            h.panels.close();
            for(Catalog.Rail r:h.catalog.rails)check("profile-apps".equals(r.item().id),"empty Home had recommendations");
            h.navigate(OK);check(h.panels.mode==Panels.PROFILE_APPS,"empty chooser not reachable");
            h.panels.close();
            h.profileApps.toggle(BBC);
            h.selectPage(LIBRARY);
            for(Catalog.Rail r:h.catalog.rails)for(Title item:r.list)
                check(!"library".equals(item.id)&&!item.plex(),"unselected Plex in Library");
            h.selectPage(FOR_YOU);h.profileApps.toggle(BBC);
            check(h.profileApps.empty(),"last app cannot be removed");
            h.all.put("simply.test.later",h.all.get(YOUTUBE));
            h.profileApps.load();check(!h.profileApps.visible("simply.test.later"),"app installed for somebody else appeared");
            h.all.remove("simply.test.later");
            h.size=2;h.theme=3;h.highContrast=false;h.clock12=true;h.showClock=true;h.showBadges=true;h.navSound=false;
            h.pref.edit().putInt(h.personal("session.after"),10).putBoolean(h.personal("feeds.guide"),false)
                .putBoolean(h.personal("recentApps"),true).apply();
            h.reduceMotion=true;h.wallpapers.index=1;h.wallpapers.delay=10;h.wallpapers.brightness=3;
            h.wallpapers.onHome=true;h.wallpapers.save();h.wallpapers.request();h.save();
            h.simpleMode(true);
        });
        until("wallpaperLoaded",()->h.wallpapers.shown==1);
        shot("empty");
        main(()->{
            h.navigate(OK);check(h.panels.mode==Panels.PROFILE_APPS,"Simple mode missing chooser");
            h.panels.close();h.panels.open(Panels.WALLPAPERS);
            for(int i=0;i<Wallpapers.FILES.length;i++)h.wallpapers.small(i);
        });
        until("gallery",()->!Arrays.asList(h.wallpapers.thumbnails).contains(null));
        shot("wallpaper");
        main(()->{
            h.panels.close();h.guard.choose(A);
            check(!h.simple&&h.theme==0&&h.size==1&&!h.showBadges&&h.navSound&&!h.showClock,"other viewer's appearance");
            check(h.guard.delay()!=10&&!h.recentApps()&&h.discover.guideOn(),"personal controls crossed profiles");
            check(h.wallpapers.index==0&&h.wallpapers.brightness==7&&!h.wallpapers.onHome,"other viewer's wallpaper");
            check(!h.profileApps.visible("simply.test.later")&&h.profileApps.visible(YOUTUBE),"other viewer's app selection");
            h.guard.choose(b);
            check(h.guard.delay()==10&&h.recentApps()&&!h.discover.guideOn(),"personal controls lost on switch");
            check(h.simple&&h.page==APPS&&h.profileApps.empty(),"Simple mode lost on switch");
        });
        quit();create(false);
        main(()->{
            check(h.simple&&h.page==APPS&&h.catalog.gridOrder().isEmpty()&&h.row==1,"empty Simple mode restart");
            check(h.theme==3&&h.showClock&&h.clock12&&h.showBadges&&!h.navSound&&h.size==2,"appearance lost on restart");
            check(h.wallpapers.index==1&&h.wallpapers.delay==10&&h.wallpapers.brightness==3&&h.wallpapers.onHome,"wallpaper lost on restart");
            h.profileApps.toggle(SPOTIFY);h.profileApps.toggle(BBC);
            check(h.homeApps().size()==2&&!h.profileApps.visible(YOUTUBE),"independent visible apps");
            h.resetHome();h.row=1;h.rail().pos=0;h.wallpapers.request();
        });
        until("simplePhoto",()->h.wallpapers.shown==1);
        shot("simple");shot("opening");
        main(()->{
            h.reduceMotion=false;
            h.appOpening.run(SPOTIFY,()->{throw new AssertionError("cross-profile launch");});
            h.guard.choose(A);
            check(!h.appOpening.running(),"transition survived switch");
            h.reduceMotion=true;h.selectPage(LIBRARY);
            check(!h.simple&&h.catalog.libraryMuted.contains("Spotify")&&h.catalog.libraryRows.containsKey("Spotify"),"Spotify not optional");
            h.catalog.setRow(true,"Spotify",true);
            check(h.catalog.rails.stream().anyMatch(r->r.name.equals("Spotify")),"Spotify cannot be re-enabled");
            h.guard.choose(b);h.guard.choose(A);h.selectPage(LIBRARY);
            check(!h.catalog.libraryMuted.contains("Spotify"),"Spotify preference lost on switch");
            h.catalog.resetLibrary();check(h.catalog.libraryMuted.contains("Spotify"),"Spotify not off after reset");
            h.guard.choose(b);check(h.homeApps().size()==2,"app selections crossed profiles");
            h.simpleMode(false);
            status.putString("personalSettings","PASS");
        });
    }
    void lateApproval()throws Throwable{
        offline=false;requestStarted=new CountDownLatch(1);releaseResponse=new CountDownLatch(1);
        main(()->{check(b.equals(h.accounts.active),"wrong test owner");h.lib.pair();});
        check(requestStarted.await(45,TimeUnit.SECONDS),"Plex poll didn't start");
        try{
            main(()->{
                check(h.pin!=null&&h.lib.pairingQR!=null,"Plex QR not active");
                h.guard.choose(A);
                check(h.pin==null&&h.lib.pairingQR==null&&A.equals(h.accounts.active),"QR survived switch");
            });
        }finally{releaseResponse.countDown();}
        until("cancelledPairing",()->((ThreadPoolExecutor)h.lib.io).getActiveCount()==0);
        main(()->{
            check(!h.lib.linked()&&!h.pref.contains("local."+A+".plex.account"),"late QR linked another viewer");
            h.guard.choose(b);
            check(!h.lib.linked(),"cancelled QR silently linked original viewer");
        });
    }
    void setupAndCommands()throws Throwable{
        main(()->{
            check(!h.lib.linked(),"unexpected player session");
            h.simpleMode(false);h.reduceMotion=true;
            h.profileApps.choose(Collections.emptySet());
            h.pref.edit().putBoolean(h.personal("welcome.review"),true).apply();
        });
        quit();create(false);
        main(()->{
            check(h.welcome.visible&&h.welcome.step==Welcome.START,"unfinished app selection not resumed");
            check(h.welcome.apps.picked.isEmpty(),"review copied another viewer's apps");
            h.welcome.apps.focus=h.welcome.apps.items.indexOf(PLEZY);
            check(h.welcome.apps.focus>=0,"missing app in interrupted setup");
            h.navigate(OK);
            check(h.homeApps().isEmpty(),"draft changed live selection");
        });
        quit();create(false);
        main(()->{
            check(h.welcome.apps.picked.equals(Collections.singleton(PLEZY)),"draft lost on restart");
            check(h.homeApps().isEmpty(),"draft published on restart");
            h.navigate(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            check(h.welcome.step==Welcome.PLEX_LINK,"missing optional Plex step");
            h.navigate(DOWN);h.navigate(OK);
            check(h.welcome.step==Welcome.READY&&h.pin==null,"skip Plex changed sign-in");
            h.navigate(OK);
            check(!h.welcome.visible&&!h.pref.contains(h.personal("welcome.review"))
                &&!h.pref.contains(h.personal("welcome.picks")),"finish setup");
            check(h.homeApps().equals(Collections.singletonList(PLEZY)),"draft not applied");
            status.putString("setupReview","PASS");
            h.selectPage(LIBRARY);h.wallpapers.request();h.screen.reconcile();
            check(h.catalog.rails.size()==1&&h.catalog.rails.get(0).style==Catalog.Rail.COMMANDS,"missing Library actions");
            check(h.screen.height(h.catalog.rails.get(0))==56,"different action heights");
        });
        until("commandsWallpaper",()->h.wallpapers.shown>=0);
        shot("commands");keys(DOWN,RIGHT);
        main(()->check("library".equals(h.rail().item().id),"Connect Plex not reachable"));
        shot("commands-focus");keys(LEFT,OK);
        main(()->{
            check(h.page==SEARCH,"Find a title did not open Search");
            status.putString("commandActions","PASS");
        });
        quit();create(false);
        main(()->{
            check(!h.welcome.visible,"completed viewer asked to set up again");
            h.profileApps.choose(Collections.emptySet());
            String current=h.accounts.active;
            byte[] same=new JSONObject().put("id",current).put("name","Returning").put("photo","")
                .toString().getBytes("UTF-8");
            h.welcome.open(true);
            h.welcome.signed(h.accounts.accept(same,"",false),false);
            h.guard.imported(current,"Signed in");
            check(!h.welcome.visible&&h.homeApps().isEmpty(),"existing empty profile was asked to set up again");
            status.putString("returningUser","PASS");
        });
    }
    void restoredSelection()throws Throwable{
        main(()->{
            String id=String.join("",Collections.nCopies(64,"c"));
            byte[] profile=new JSONObject().put("id",id).put("name","New viewer").put("photo","")
                .toString().getBytes("UTF-8");
            h.welcome.open(true);
            String imported=h.accounts.accept(profile,"",false);
            Map<String,Object> saved=new HashMap<>();
            saved.put("fixture.appsSelected",new HashSet<>(Arrays.asList(BBC,"app.other.device")));
            backup=LayoutData.capture(saved,"fixture.",true,System.currentTimeMillis()).toString();
            h.layouts.connect(imported,GoogleAuth.signIn(h).grant(h,imported,"test-restore"));
            h.welcome.signed(imported,true);h.guard.imported(imported,"Signed in");
        });
        until("driveReview",()->h.welcome.step==Welcome.RESTORE);
        keys(OK);
        main(()->{
            check(h.welcome.visible&&h.welcome.step==Welcome.START,"restored viewer bypassed app selection");
            check(h.welcome.apps.picked.equals(Collections.singleton(BBC)),"restored apps missing from review");
            h.welcome.apps.focus=h.welcome.apps.items.indexOf(BBC);h.navigate(OK);
            h.welcome.apps.focus=h.welcome.apps.items.indexOf(SPOTIFY);h.navigate(OK);
            h.navigate(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            check(h.welcome.step==Welcome.READY,"unexpected service request");
            h.navigate(OK);
            check(h.catalog.gridOrder().equals(Collections.singletonList(SPOTIFY)),"edited restore did not persist");
            check(h.pref.getStringSet(h.personal("appsSelected"),Collections.emptySet()).contains("app.other.device"),
                "review discarded an unavailable app from another device");
            h.guard.choose(b);
            check(h.catalog.gridOrder().isEmpty()&&!h.welcome.visible,"restore affected previous viewer");
            status.putString("restoreAndEdit","PASS");
        });
    }
    // Exercise the same anonymous pipe, isolated in the test process. The
    // fixture has no exported provider and cannot actually switch or install.
    private static final String PIPE="content://uk.plexpoint.tvhome.viewers/v1/";
    private static final String NONCE="0123456789abcdef0123456789abcdef";
    private BufferedReader viewerPipe(String suffix)throws Exception{
        android.net.Uri uri=android.net.Uri.parse(PIPE+suffix);
        check(ViewerLink.valid(uri,"r",2000),"valid viewer request");
        BufferedReader reader=new BufferedReader(new InputStreamReader(
            new ParcelFileDescriptor.AutoCloseInputStream(ViewerLink.connect(uri)),"US-ASCII"));
        check(("READY "+NONCE).equals(reader.readLine()),"session acknowledgement");
        return reader;
    }
    private void viewerChecks()throws Throwable{
        android.net.Uri mainUri=android.net.Uri.parse(PIPE+"main/"+NONCE);
        check(!ViewerLink.valid(mainUri,"rw",2000)&&!ViewerLink.valid(mainUri,"r",12345),"caller or mode");
        for(String path:new String[]{"main/"+NONCE+"/bbc","second/"+NONCE+"/unknown",
            "second/"+NONCE+"/bbc/plex","other/"+NONCE,"main/"+NONCE+"?user=0","main/abc","main/"+NONCE+"%0A"}){
            check(!ViewerLink.valid(android.net.Uri.parse(PIPE+path),"r",2000),"invalid viewer offer");
        }
        status.putString("viewerBoundary","PASS");
        testFocus=true;create(true);
        main(()->{
            h.panels.open(Panels.PROFILES);
            check(!h.panels.members.contains(ViewerLink.PEER),"phantom viewer");
        });
        try(BufferedReader reader=viewerPipe("main/"+NONCE)){
            until("viewerArrived",()->h.panels.members.contains(ViewerLink.PEER));
            main(()->{
                check(!ViewerLink.secondary()&&!ViewerLink.offered(BBC),"main cannot add apps");
                h.panels.index=h.panels.members.indexOf(ViewerLink.PEER);
                h.panels.key(OK);
                check("Second viewer".equals(h.switchingViewer),"wrong switch destination");
            });
            check(("SWITCH "+NONCE).equals(reader.readLine())&&reader.readLine()==null,"one-shot viewer switch");
            shot("viewer-change");
        }
        main(()->{
            ViewerLink.end(h);
            check(!h.panels.members.contains(ViewerLink.PEER),"stale peer");
            h.panels.close();h.welcome.open(false);
        });
        final ArrayList<String> available=new ArrayList<>();
        main(()->{
            for(StoreData.Entry entry:StoreData.APPS)if(!h.all.containsKey(entry.service)){
                available.add(entry.mark);
            }
            check(available.size()>1,"fixture needs two uninstalled catalogue apps");
        });
        String first=available.get(0),second=available.get(1);
        String pkg=StoreData.featured(first).service,other=StoreData.featured(second).service;
        try(BufferedReader reader=viewerPipe("second/"+NONCE+"/"+first+"."+second)){
            SystemClock.sleep(360);shot("viewer-welcome");
            main(()->{
                check(ViewerLink.secondary()&&ViewerLink.offered(pkg),"second viewer offer");
                check(!ViewerLink.addApp(h,pkg),"add outside confirmation");
                h.welcome.key(DOWN);h.welcome.key(OK);
                check(h.welcome.step==Welcome.START&&h.welcome.apps.items.contains(pkg)
                    &&h.welcome.apps.items.contains(other),"fresh app picker");
                h.welcome.apps.picked.clear();h.welcome.apps.picked.add(pkg);h.welcome.apps.picked.add(other);
                h.welcome.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                check(h.welcome.step==Welcome.INSTALL,"add confirmation missing");
            });
            SystemClock.sleep(360);shot("viewer-add");
            main(()->h.welcome.key(OK));
            check(("ADD "+first+" "+NONCE).equals(reader.readLine())&&reader.readLine()==null,"one-shot local app selection");
        }
        // Simulate only an in-memory catalogue update. The real first app
        // broadcast may arrive just before the next PC connection is ready.
        main(()->{
            check(!ViewerLink.connected(),"reader stayed alive after add");
            ((FocusedHome)h).extra=pkg;
            h.all.put(pkg,h.all.values().iterator().next());
            h.welcome.installed();
            check(h.welcome.step==Welcome.INSTALL,"lost local app queue");
        });
        try(BufferedReader reader=viewerPipe("second/"+NONCE+"/"+second)){
            main(()->{
                h.welcome.installed();
                check(h.welcome.localChoice(other),"missing second confirmation");
                h.welcome.key(OK);
            });
            check(("ADD "+second+" "+NONCE).equals(reader.readLine()),"next app fell through to store");
        }
        status.putString("viewerAppQueue","PASS");
        status.putString("viewerAppChoice","PASS");
        main(()->{h.welcome.key(BACK);h.welcome.key(BACK);});
        try(BufferedReader reader=viewerPipe("second/"+NONCE)){
            main(()->{
                h.welcome.key(DOWN);h.welcome.key(DOWN);h.welcome.key(OK);
                check("Main viewer".equals(h.switchingViewer),"return from setup");
            });
            check(("SWITCH "+NONCE).equals(reader.readLine()),"return event");
        }
        main(()->ViewerLink.end(h));
        try(BufferedReader reader=viewerPipe("second/"+NONCE)){
            check(ViewerLink.secondary(),"missing new session");
        }
        until("viewerDisconnect",()->!ViewerLink.connected());
        screensaverChecks();
        quit();
    }
    private void press(int code){
        h.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        h.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
    }
    private void screensaverChecks()throws Throwable{
        main(()->{
            h.welcome.open(false);
            h.wallpapers.reset();h.guard.touch();
            h.panels.open(Panels.AMBIENT);
            press(MENU);
            check(h.panels.mode==Panels.WALLPAPERS&&h.panels.index==0,"Menu did not edit the saver");
            h.navigate(OK);
            check(h.panels.mode==Panels.AMBIENT&&h.panels.back.isEmpty(),"preview stacked a second saver");
            press(MENU);
            h.navigate(DOWN);h.navigate(RIGHT);
            check(h.wallpapers.delay==5,"idle timer");
            h.navigate(DOWN);h.navigate(LEFT);
            check(h.wallpapers.period().equals("1 min"),"photo interval");
            h.navigate(DOWN);
            for(int i=0;i<12;i++)h.navigate(LEFT);
            check(h.wallpapers.brightness==0,"brightness minimum");
            for(int i=0;i<13;i++)h.navigate(RIGHT);
            check(h.wallpapers.brightness==10,"brightness maximum");
            for(int i=0;i<4;i++)h.navigate(LEFT);
            for(int i=0;i<Wallpapers.FILES.length;i++)h.wallpapers.small(i);
        });
        until("ambientEditor",()->h.wallpapers.shown==0&&!Arrays.asList(h.wallpapers.thumbnails).contains(null));
        shot("saver-light");
        keys(DOWN,RIGHT,DOWN,RIGHT,RIGHT,RIGHT,RIGHT,RIGHT,RIGHT,RIGHT,RIGHT);
        until("ambientBrowse",()->h.wallpapers.shown==7);
        main(()->{
            check(h.wallpapers.candidate()==7&&h.wallpapers.index==0&&h.wallpapers.interval==1&&h.wallpapers.onHome,"hover saved a photo");
            check(h.pref.getInt(h.personal("paper"),-1)==0,"preview changed saved wallpaper");
        });
        shot("saver-gallery");keys(BACK);
        until("ambientRevert",()->h.wallpapers.shown==0&&h.panels.mode==Panels.AMBIENT);
        main(()->{
            press(MENU);
            for(int i=0;i<Wallpapers.OPTIONS;i++)h.navigate(DOWN);
            h.navigate(RIGHT);h.navigate(OK);
            check(h.wallpapers.index==1&&h.wallpapers.interval==0&&h.wallpapers.brightness==6,
                "photo selection did not stop rotation");
            h.navigate(BACK);press(BACK);
            check(h.welcome.visible&&h.panels.mode==0,"leaving the saver changed setup");
            h.welcome.cancelForLock();h.panels.open(Panels.PROFILES);h.guard.locked=true;
            h.panels.push(Panels.AMBIENT);press(MENU);
            check(h.guard.locked&&h.panels.mode==Panels.PROFILES,"saver editor exposed a locked profile");
            status.putString("ambientLock","PASS");
        });
    }
    void test()throws Throwable{
        reportAppProfiles();
        create(true);
        main(()->{
            h.pref.edit().clear().putBoolean("welcome.pending",false).putString("identity.active",A)
                .putStringSet("identity.profiles",Collections.singleton(A)).putString("identity.name."+A,"Alex")
                .putBoolean("motion",true).putInt("paper",3).putInt("paperBrightness",2)
                .putBoolean("clock",true).putInt("size",2).putInt("displayMode",17)
                .putBoolean("session.hideGuest",false).putBoolean("guide",false)
                .putString("account",h.lib.protect("first")).putString("uuid",FIRST)
                .putStringSet("local."+A+".watchSections."+ONLY,Collections.singleton("1")).apply();
            seedYouTube(A,"a");
        });
        quit();create(false);
        main(()->{
            check(h.lib.linked()&&h.lib.profile.client.equals(FIRST)&&!h.pref.contains("account")&&!h.pref.contains("uuid"),"migration");
            check(h.all.containsKey(PLEX)||h.all.containsKey(PLEZY),"Plex player fixture required");
            h.lib.sync();
        });
        until("upgrade",()->h.lib.resume.size()==1&&h.lib.movies.size()>0&&h.lib.profile.snapshot.exists()&&h.tube.uploads.size()==1&&h.tube.recent.size()==1);
        main(()->{
            verifyProgress(.21f);original=h.lib.profile.snapshot;
            check(h.catalog.libraryRows.containsKey("YouTube")&&!h.catalog.libraryRows.containsKey("New from your subscriptions  ·  YouTube"),"old YouTube label");
            check(h.catalog.rails.stream().noneMatch(r->r.name.equals("Spotify")),"Spotify default");
            Set<String> originalApps=new LinkedHashSet<>(h.catalog.gridOrder());
            h.profileApps.choose(Collections.singleton(BBC));
            h.selectPage(SEARCH);h.finder.query="Shared movie";h.finder.search();
            check(!h.finder.queued&&!h.finder.waiting&&h.finder.list.stream().noneMatch(Title::plex),
                "searching a service excluded from this profile");
            h.profileApps.choose(originalApps);h.selectPage(LIBRARY);
            status.putString("searchScope","PASS");
            Title film=h.lib.resume.get(0);
            h.catalog.saved.put(film.key(),film);h.catalog.likes.put(film.key(),film);h.catalog.persist();
            h.catalog.searchHistory("Alex only");h.finder.query="Alex only";h.finder.remote.add(film);
            h.google.start();
        });
        keys(DOWN,OK);shot("adding");keys(UP,OK);
        until("profileOnly",()->h.welcome.step==Welcome.START);
        main(()->{
            check("layout".equals(feature),"YouTube permission requested after opt-out");
            b=h.accounts.active;check(!A.equals(b)&&h.accounts.linked(),"second Google profile");
            check(!h.tube.visible()&&!h.tube.mayReuse()&&!h.services.chartOn(),"hidden YouTube");
            empty();
            check(!h.showClock&&h.size==1&&h.wallpapers.index==0&&h.wallpapers.brightness==7,"inherited appearance");
            check(h.homeApps().isEmpty()&&h.catalog.gridOrder().isEmpty()&&h.welcome.apps.picked.isEmpty(),"new profile inherited apps");
            check(h.pref.getInt("displayMode",0)==17,"display preference not shared");
            h.welcome.apps.focus=h.welcome.apps.items.indexOf(PLEZY);check(h.welcome.apps.focus>=0,"installed app missing in setup");
        });
        shot("picker");keys(OK,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        main(()->{
            check(h.welcome.step==Welcome.PLEX_LINK,"Plex link step");
            check(h.homeApps().equals(Collections.singletonList(PLEZY))&&h.catalog.gridOrder().equals(h.homeApps()),"selection not applied");
        });
        shot("link");keys(OK);
        until("qr",()->h.lib.pairingQR!=null);
        until("secondPlex",()->h.lib.linked()&&h.lib.resume.size()==1&&h.lib.movies.size()>0&&h.lib.profile.snapshot.isFile());
        until("personalPlayer",()->h.plezy.link(null)!=null&&"0123456789abcdef".equals(h.plezy.link(null).getQueryParameter("profile")));
        main(()->check(h.welcome.visible&&h.welcome.step==Welcome.READY,"new profile skipped setup finish"));
        shot("ready");keys(OK);
        main(()->{
            check(!h.welcome.visible&&!h.pref.contains(h.personal("welcome.review")),"setup persisted after completion");
            verifyProgress(.82f);
            check(h.lib.enabledSections().size()==2&&!h.lib.profile.snapshot.equals(original),"shared cache or filters");
            check(!h.lib.profile.client.equals(FIRST),"same client");
            android.net.Uri link=h.plezy.link(h.lib.resume.get(0));
            check("0123456789abcdef".equals(link.getQueryParameter("profile"))&&"123".equals(link.getQueryParameter("id"))
                &&ONLY.equals(link.getQueryParameter("server"))&&link.getQueryParameterNames().size()==3,"private player link");
            h.panels.open(Panels.PLAYER_PROFILE);
        });
        keys(DOWN,OK);
        main(()->{
            check(h.panels.mode==Panels.PLAYER_NAME,"name input");
            h.plezy.input.set("Sam & Co");
            h.plezy.input.row=3;h.plezy.input.col=6;
        });
        shot("player");keys(OK);
        main(()->{
            check("Sam & Co".equals(h.plezy.link(h.lib.resume.get(0)).getQueryParameter("profile")),"encoded player profile");
            h.panels.open(Panels.SOURCES);
        });
        shot("services");main(()->h.panels.push(Panels.YOUTUBE));shot("hidden");
        main(()->{
            seedYouTube(b,"b");
            h.panels.key(OK);
        });
        until("secondYouTube",()->h.tube.recent.size()==1&&h.tube.uploads.size()==1);
        main(()->{
            check(h.tube.recent.get(0).title.equals("Clip b")&&h.tube.subscriptions.get(0).title.equals("Channel b"),"wrong channel");
            h.tube.setPicks(false);
            h.panels.key(OK);
            check(!h.tube.visible()&&!h.tube.hasSetup()&&h.tube.uploads.isEmpty()&&!h.tube.recording(),"YouTube paused");
            h.panels.close();h.guard.choose(Accounts.GUEST);empty();
            offline=true;h.guard.choose(A);
        });
        until("firstOffline",()->h.lib.resume.size()==1&&h.tube.recent.size()==1&&h.tube.uploads.size()==1);
        main(()->{
            verifyProgress(.21f);check(h.tube.picks()&&h.tube.recent.get(0).title.equals("Clip a"),"first videos");
            check(h.showClock&&h.size==2&&h.wallpapers.index==3&&h.wallpapers.brightness==2,"original settings lost");
            check(h.plezy.link(h.lib.resume.get(0))==null,"offline inherited player profile");
            check(h.lib.enabledSections().size()==1&&h.catalog.saved.size()==1&&h.catalog.likes.size()==1,"restored filter and saves");
            h.reduceMotion=true;h.wallpapers.request();
        });
        until("libraryPhoto",()->h.wallpapers.shown==3);
        shot("library");
        main(()->{
            int old=h.lib.epoch;
            h.guard.choose(b);h.lib.ui(old,()->{throw new AssertionError("stale callback accepted");});
            h.guard.choose(A);h.guard.choose(b);
        });
        until("rapidSwitch",()->h.lib.resume.size()==1);
        main(()->{
            verifyProgress(.82f);check(!h.tube.visible()&&!h.tube.picks(),"second preferences lost");
            check(h.homeApps().equals(Collections.singletonList(PLEZY))&&!h.showClock&&h.size==1,"rapid switch mixed settings");
            check("Sam & Co".equals(h.plezy.link(null).getQueryParameter("profile")),"offline player profile");
            h.panels.open(Panels.DISCONNECT);h.panels.key(DOWN);h.panels.key(OK);
            check(!h.lib.linked()&&original.isFile(),"disconnect deleted wrong cache");
            check(h.pref.contains("local."+A+".plex.account"),"disconnect erased other account");
            for(String k:h.pref.getAll().keySet())check(!k.startsWith("local."+b+".plex."),"orphaned Plex data");
            h.guard.confirmRemove();
            check(!h.accounts.ids().contains(b),"profile removal");
            for(String k:h.pref.getAll().keySet())check(!k.startsWith("local."+b+"."),"remaining credential");
            h.guard.choose(A);
        });
        until("disconnectAndRemove",()->h.lib.resume.size()==1&&h.tube.uploads.size()==1);
        main(()->{
            verifyProgress(.21f);
            check(h.catalog.saved.size()==1&&h.catalog.likes.size()==1&&h.catalog.queries.size()==1,"disconnect erased other watchlist");
            check(!h.accounts.allowDeviceChannels(),"provider history resurfaced after removal");
        });
        main(()->{
            // An old shared account without a proven owner must stay invisible.
            h.pref.edit().clear().putBoolean("welcome.pending",false).putString("identity.active",b)
                .putStringSet("identity.profiles",new HashSet<>(Arrays.asList(A,b)))
                .putString("account",h.lib.protect("unknown")).putString("uuid",FIRST).commit();
        });
        quit();create(false);
        main(()->{
            check(!h.lib.linked()&&h.lib.profile.needsLink(h.pref),"ambiguous automatic import");
            h.panels.open(Panels.ACCOUNT);
            check(h.panels.rows.stream().anyMatch(row->row.pkg.equals("plex")),"missing relink notification");
            h.panels.close();
            h.guard.choose(A);check(!h.lib.linked(),"ambiguous fallback");
            h.pref.edit().clear().putBoolean("welcome.pending",false).putString("account",h.lib.protect("guest"))
                .putString("uuid",FIRST).commit();
        });
        quit();create(false);
        main(()->{
            check(h.lib.linked()&&"guest".equals(h.lib.unprotect(h.lib.profile.sealed)),"guest-only upgrade");
            h.pref.edit().putStringSet("identity.profiles",Collections.singleton(A)).apply();
            h.guard.choose(A);
            check(!h.lib.linked(),"new profile inherited guest");
            status.putString("legacyProfiles","PASS");
        });
        appChoices(b);
        viewerSettings();
        lateApproval();
        setupAndCommands();
        restoredSelection();
        quit();
        viewerChecks();
    }
    /** Read-only device capability check. No profile IDs, names or account data. */
    private void reportAppProfiles(){
        Context ctx=getTargetContext();
        PackageManager pm=ctx.getPackageManager();
        android.app.admin.DevicePolicyManager policy=ctx.getSystemService(android.app.admin.DevicePolicyManager.class);
        LauncherApps launcher=ctx.getSystemService(LauncherApps.class);
        status.putBoolean("managedUsers",pm.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS));
        status.putInt("visibleProfiles",launcher.getProfiles().size());
        try{
            status.putBoolean("canProvision",policy!=null&&policy.isProvisioningAllowed(
                android.app.admin.DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE));
        }catch(RuntimeException unsupported){status.putString("canProvision","unavailable");}
        int plex=0,youtube=0;
        for(UserHandle user:launcher.getProfiles()){
            try{
                if(launcher.isPackageEnabled(PLEX,user))plex++;
                if(launcher.isPackageEnabled(YOUTUBE,user))youtube++;
            }catch(RuntimeException inaccessible){ /* Ignore unavailable profiles. */ }
        }
        status.putInt("plexInstalls",plex);status.putInt("youtubeInstalls",youtube);
    }
    public void onStart(){
        try{test();finish(Activity.RESULT_OK,status);}
        catch(Throwable t){
            status.putString("error",t.getClass().getSimpleName()+": "+t.getMessage());
            StringBuilder trace=new StringBuilder();
            for(StackTraceElement frame:t.getStackTrace()){trace.append(frame.toString()).append("|");if(trace.length()>610)break;}
            status.putString("frames",trace.toString());finish(Activity.RESULT_CANCELED,status);
        }
    }
}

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
    private static volatile LibraryDriveFixture syncDrive;
    private static volatile String feature,secondClient,backup;
    private static volatile CountDownLatch requestStarted,releaseResponse;
    private static final String TEST="tv.simply.profilecheck";
    private boolean testFocus;
    // Backups rescan the device. Keep the simulated installed packages in
    // that scan too, even on a new Fire OS user without any installed apps.
    public static class FixtureHome extends Home {
        final Map<String,App> simulated=new LinkedHashMap<>();
        @Override boolean scan(){
            boolean changed=super.scan();
            all.remove("uk.plexpoint.tvhome");
            if(!simulated.isEmpty()){
                all.putAll(simulated);
                profileApps.load();
            }
            return changed;
        }
    }
    public static final class FocusedHome extends FixtureHome {
        private String extra;
        @Override public boolean hasWindowFocus(){return true;}
        @Override boolean open(Intent intent){throw new AssertionError("test tried to open another app");}
        @Override boolean scan(){
            boolean changed=super.scan();
            if(extra!=null&&!all.isEmpty())all.put(extra,all.values().iterator().next());
            return changed;
        }
    }
    private boolean streamImages;
    public void onCreate(Bundle b){super.onCreate(b);streamImages=b!=null&&"1".equals(b.getString("frames"));start();}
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
            h=(Home)newActivity(testFocus?FocusedHome.class:FixtureHome.class,new ContextThemeWrapper(context,info.getThemeResource()),new Binder(),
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
                ((FixtureHome)h).simulated.put(name,h.all.get(name));
                if(legacy)for(String owner:h.accounts.ids()){
                    String key="local."+owner+".appsSelected";
                    Set<String> installed=new HashSet<>(prefs.getStringSet(key,Collections.emptySet()));
                    installed.add(name);prefs.edit().putStringSet(key,installed).apply();
                }
            }
            h.profileApps.load();
            h.reduceMotion=true;
            h.active=true;h.notifyReady=false;
            if(h.welcome.visible&&h.welcome.step==Welcome.START)h.welcome.resume();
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
        if(name.equals("library-sync"))SystemClock.sleep(620);
        if(name.equals("picker")||name.equals("link")||name.equals("adding")||name.equals("ready"))SystemClock.sleep(360);
        main(()->{
            check(h.google.step==GoogleLogin.Step.OFF,"not on credential screen");
            if(name.equals("library-sync"))h.noticeUntil=0;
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
        // Some Fire OS builds have run-as for the owner only. Send the
        // synthetic frames through instrumentation, never a public directory.
        if(streamImages)try(InputStream f=h.openFileInput(name+".png")){
            byte[] chunk=new byte[24576];
            int len;
            while((len=f.read(chunk))>0){
                Bundle packet=new Bundle();
                packet.putString("frame",name+"."+android.util.Base64.encodeToString(chunk,0,len,android.util.Base64.NO_WRAP));
                sendStatus(2,packet);
            }
        }
    }

    static final String A=String.join("",Collections.nCopies(64,"a"));
    static final String FIRST="00000000-1111-2222-3333-444444444444";
    static final String ONLY="shared-server";
    private String b;
    private File original;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static ArrayList<String> choices(List<String> ids){
        ArrayList<String> optional=new ArrayList<>(ids);
        optional.removeIf(StoreData::shop);
        return optional;
    }
    private void permanentStore(){
        for(String id:Arrays.asList(StoreData.AMAZON,StoreData.PLAY)){
            if(!h.all.containsKey(id))continue;
            check(h.catalog.gridOrder().contains(id),"store missing from this viewer");
            h.profileApps.toggle(id);
            check(h.profileApps.visible(id)&&!h.profileApps.optionalApps().contains(id),"store was removable");
            check(!h.welcome.apps.items.contains(id)&&!h.welcome.apps.picked.contains(id),"optional store during setup");
        }
    }
    static Response respond(Interceptor.Chain chain)throws IOException{
        Request r=chain.request();
        String path=r.url().encodedPath(),client=r.header("X-Plex-Client-Identifier");
        String token=r.header("X-Plex-Token"),body;
        if(offline)throw new IOException("Offline");
        if(syncDrive!=null&&path.contains("/drive/v3/files"))return syncDrive.answer(chain);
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
            h.panels.index=1+h.profileApps.optionalApps().indexOf(YOUTUBE);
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
            check(choices(h.homeApps()).isEmpty()&&choices(h.catalog.gridOrder()).isEmpty(),"empty choice not saved");
            permanentStore();
            check(h.panels.rows.size()==h.profileApps.optionalApps().size()+1,"installed choices lost");
            for(Panels.Option row:h.panels.rows)check(!StoreData.shop(row.pkg),"store checkbox");
            status.putString("fixedStore","PASS");
            h.panels.close();h.resetHome();h.navigate(MENU);
            check(h.panels.mode==Panels.ACCOUNT,"empty Home top menu should open Quick Settings");
            h.panels.close();h.navigate(DOWN);h.navigate(MENU);
            check(h.panels.mode==Panels.PROFILE_APPS,"empty Home tile menu should open app choices");
            h.panels.close();
            for(Catalog.Rail r:h.catalog.rails)check("profile-apps".equals(r.item().id),"empty Home had recommendations");
            if(!h.profileApps.store().isEmpty()){
                h.navigate(RIGHT);check(StoreData.shop(h.rail().item().id),"empty profile has no store");
                h.navigate(LEFT);
            }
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
            check(h.simple&&h.page==APPS&&choices(h.catalog.gridOrder()).isEmpty()&&h.row==1,"empty Simple mode restart");
            permanentStore();
            check(h.theme==3&&h.showClock&&h.clock12&&h.showBadges&&!h.navSound&&h.size==2,"appearance lost on restart");
            check(h.wallpapers.index==1&&h.wallpapers.delay==10&&h.wallpapers.brightness==3&&h.wallpapers.onHome,"wallpaper lost on restart");
            h.profileApps.toggle(SPOTIFY);h.profileApps.toggle(BBC);
            check(choices(h.homeApps()).size()==2&&!h.profileApps.visible(YOUTUBE),"independent visible apps");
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
            h.guard.choose(b);check(choices(h.homeApps()).size()==2,"app selections crossed profiles");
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
            check(choices(h.homeApps()).isEmpty(),"draft changed live selection");
        });
        quit();create(false);
        main(()->{
            check(h.welcome.apps.picked.equals(Collections.singleton(PLEZY)),"draft lost on restart");
            check(choices(h.homeApps()).isEmpty(),"draft published on restart");
            h.navigate(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            check(h.welcome.step==Welcome.PLEX_LINK,"missing optional Plex step");
            h.navigate(DOWN);h.navigate(OK);
            check(h.welcome.step==Welcome.READY&&h.pin==null,"skip Plex changed sign-in");
            h.navigate(OK);
            check(!h.welcome.visible&&!h.pref.contains(h.personal("welcome.review"))
                &&!h.pref.contains(h.personal("welcome.picks")),"finish setup");
            check(choices(h.homeApps()).equals(Collections.singletonList(PLEZY)),"draft not applied");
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
            check(!h.welcome.visible&&choices(h.homeApps()).isEmpty(),"existing empty profile was asked to set up again");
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
            check(choices(h.catalog.gridOrder()).equals(Collections.singletonList(SPOTIFY)),"edited restore did not persist");
            check(h.pref.getStringSet(h.personal("appsSelected"),Collections.emptySet()).contains("app.other.device"),
                "review discarded an unavailable app from another device");
            h.guard.choose(b);
            check(choices(h.catalog.gridOrder()).isEmpty()&&!h.welcome.visible,"restore affected previous viewer");
            status.putString("restoreAndEdit","PASS");
        });
    }
    // Exercise the same anonymous pipe, isolated in the test process. The
    // fixture has no exported provider and cannot actually switch or install.
    private static final String PIPE="content://uk.plexpoint.tvhome.viewers/v1/";
    private static final String NONCE="0123456789abcdef0123456789abcdef";
    private static String viewerAction(BufferedReader reader)throws IOException{
        // Rendering several screenshots on a Stick can take longer than one
        // heartbeat. Ignore just that keepalive, exactly as the PC does.
        String line;
        do{line=reader.readLine();}while(".".equals(line));
        return line;
    }
    private BufferedReader viewerPipe(String suffix)throws Exception{
        android.net.Uri uri=android.net.Uri.parse(PIPE+suffix);
        check(ViewerLink.valid(uri,"r",2000),"valid viewer request");
        BufferedReader reader=new BufferedReader(new InputStreamReader(
            new ParcelFileDescriptor.AutoCloseInputStream(ViewerLink.connect(uri)),"US-ASCII"));
        check(("READY "+NONCE).equals(reader.readLine()),"session acknowledgement");
        return reader;
    }
    // All portraits, PIN markers and credentials here are synthetic, with
    // separate private stores in the disposable test package.
    private String demoPicture(String asset)throws Exception{
        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=16;
        try(InputStream input=h.getAssets().open("wallpapers/"+asset+".jpg")){
            Bitmap b=BitmapFactory.decodeStream(input,null,options);
            int side=Math.min(b.getWidth(),b.getHeight());
            Bitmap crop=Bitmap.createBitmap(b,(b.getWidth()-side)/2,(b.getHeight()-side)/2,side,side);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            crop.compress(Bitmap.CompressFormat.JPEG,95,bytes);crop.recycle();b.recycle();
            return android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
        }
    }
    private static final String ROOT="content://uk.plexpoint.tvhome.viewers/";
    private void relay(String op,SharedPreferences src,SharedPreferences dst)throws Exception{
        android.net.Uri uri=android.net.Uri.parse(ROOT+op+"/"+NONCE);
        check(ViewerCards.valid(uri,"r",2000)&&ViewerCards.valid(uri,"w",2000),"relay unavailable");
        check(!ViewerCards.valid(uri,"r",12345)&&!ViewerCards.valid(uri,"rw",2000)&&
            !ViewerCards.valid(android.net.Uri.parse(uri+"?user=0"),"r",2000),"untrusted card request");
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(ViewerCards.pipe(src,uri,"r"));
            OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(ViewerCards.pipe(dst,uri,"w"))){
            byte[] block=new byte[4096];int count;
            while((count=in.read(block))!=-1)out.write(block,0,count);
        }
    }
    private void householdChecks()throws Throwable{
        create(true);
        String B=String.join("",Collections.nCopies(64,"b"));
        String C=String.join("",Collections.nCopies(64,"c"));
        String portrait=demoPicture("golden-gate-afternoon"),lake=demoPicture("tufa-at-night");
        SharedPreferences remote=h.getSharedPreferences("mockhousehold",0);
        remote.edit().clear().putStringSet("identity.profiles",new HashSet<>(Arrays.asList(B,C)))
            .putString("identity.name."+B,"Casey").putString("identity.image."+B,portrait)
            .putString("identity.name."+C,"Sam").putString("local."+C+".pin","never-transfer")
            .putString("local."+B+".yt.grant","fixture-token").commit();
        ByteArrayOutputStream payload=new ByteArrayOutputStream();
        ViewerCards.send(remote,NONCE,new DataOutputStream(payload));
        String plain=payload.toString("ISO-8859-1");
        check(!plain.contains("fixture-token")&&!plain.contains("never-transfer")&&!plain.contains(B)&&
            !plain.contains(C),"account details in exchange");
        try{
            ViewerCards.receive("wrong",new DataInputStream(new ByteArrayInputStream(payload.toByteArray())));
            throw new AssertionError("accepted another session");
        }catch(IOException expected){}
        main(()->{
            h.pref.edit().putBoolean("welcome.pending",false)
                .putStringSet("identity.profiles",new LinkedHashSet<>(Arrays.asList(A,B)))
                .putString("identity.name."+A,"Alex").putString("identity.image."+A,lake)
                .putString("identity.name."+B,"Casey").apply();
            h.accounts.activate(A,true);h.welcome.cancelForLock();h.resetHome();
            h.panels.open(Panels.PROFILES);
        });
        android.net.Uri joined=android.net.Uri.parse(ROOT+"v2/main/"+NONCE);
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                new ParcelFileDescriptor.AutoCloseInputStream(ViewerLink.connect(joined)),"US-ASCII"))){
            check(("READY "+NONCE).equals(reader.readLine()),"household handshake");
            check(("LIST "+NONCE).equals(viewerAction(reader)),"cold profile request");
            relay("cards",remote,h.pref);
            until("householdReady",()->h.panels.peers.size()==2);
            main(()->{
                Panels p=h.panels;
                check(p.members.size()==3&&p.rows.size()==4&&!p.members.contains(B)&&
                    !p.members.contains(ViewerLink.PEER)&&p.rows.get(0).name.equals("Alex")&&
                    p.rows.get(1).name.equals("Casey")&&p.rows.get(2).name.equals("Sam")&&
                    p.memberPinned(p.members.get(2))&&p.picture(p.members.get(1))!=null,
                    "household order, deduplication, photos or locks");
                check(h.accounts.ids().contains(B),"merged card deleted original profile");
                p.key(RIGHT);
                check(p.index==1&&p.currentProfile()==0,"current marker followed focus");
                status.putString("currentMarker","PASS");
            });
            shot("household");
            main(()->{
                h.reduceMotion=false;
                h.panels.key(OK);
                check("Casey".equals(h.switchingViewer),"selected the wrong profile");
            });
            check(("PICK "+NONCE).equals(viewerAction(reader))&&reader.readLine()==null,"targeted handoff");
            SystemClock.sleep(500);
            shot("household-change");
            relay("choice",h.pref,remote);
            android.net.Uri ready=android.net.Uri.parse(ROOT+"ready/"+NONCE);
            try(BufferedReader result=new BufferedReader(new InputStreamReader(
                new ParcelFileDescriptor.AutoCloseInputStream(ViewerCards.pipe(remote,ready,"r")),"US-ASCII"))){
                check(("READY "+NONCE).equals(result.readLine()),"recipient not ready");
            }
            check(ViewerCards.armed()&&ViewerCards.take(remote,"wrong")==null,"ticket scope");
            String selected=ViewerCards.take(remote,NONCE);
            check(B.equals(selected)&&ViewerCards.take(remote,NONCE)==null&&!ViewerCards.armed(),"one-shot viewer");
            status.putString("householdSwitch","PASS");
            main(()->{
                ViewerLink.end(h);
                h.guard.viewerArrival(null);
                check(h.guard.locked&&h.panels.mode==Panels.PROFILES,"missing ticket revealed user");
                h.pref.edit().putString("local."+B+".pin","test-pin-marker").apply();
                h.guard.viewerArrival(B);
                check(h.guard.entering()&&h.guard.locked&&A.equals(h.accounts.active),"PIN bypass");
                h.guard.cancel();
                h.pref.edit().remove("local."+B+".pin").apply();
                h.guard.viewerArrival(selected);
                check(!h.guard.locked&&B.equals(h.accounts.active)&&h.panels.mode==0,"direct profile selection");
                status.putString("householdPin","PASS");
            });
        }
        quit();
    }
    private void storeChecks()throws Throwable{
        testFocus=true;create(true);
        String B=String.join("",Collections.nCopies(64,"b"));
        String uri=ROOT+"shelf/"+NONCE;
        check(ViewerShelf.valid(android.net.Uri.parse(uri+"/org.example.tv,air.ITVMobilePlayer"),"r",2000)
            &&ViewerShelf.valid(android.net.Uri.parse(uri),"w",2000),"shelf pipe");
        for(String tail:new String[]{"/com.amazon.venezia","/uk.plexpoint.tvhome","/a.a;id","/a.b,","/x","/a.a%2Cb.b","/a.a,a.a"})
            check(!ViewerShelf.valid(android.net.Uri.parse(uri+tail),"r",2000),"malformed shelf");
        check(!ViewerShelf.valid(android.net.Uri.parse(uri),"w",10000)&&
            !ViewerCards.destination("https://example.org")&&!ViewerCards.destination("update.a.b/extra"),"invalid store target");
        SharedPreferences remote=h.getSharedPreferences("mockhousehold",0);
        remote.edit().clear().putStringSet("identity.profiles",new HashSet<>(Arrays.asList(A,B)))
            .putString("identity.name."+B,"Casey").putString("local."+B+".pin","marker").commit();
        main(()->{
            h.pref.edit().putBoolean("welcome.pending",false).putStringSet("identity.profiles",Collections.singleton(A))
                .putString("identity.name."+A,"Alex").apply();
            h.accounts.activate(A,true);h.welcome.cancelForLock();h.resetHome();
            Set<String> choices=new HashSet<>(h.all.keySet());choices.removeAll(Arrays.asList(BBC,SPOTIFY,NETFLIX));
            h.profileApps.choose(choices);
        });
        String pkg="org.example.tv";
        android.net.Uri channel=android.net.Uri.parse(ROOT+"v2/second/"+NONCE);
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(
                ViewerLink.connect(channel)),"US-ASCII"))){
            check(("READY "+NONCE).equals(reader.readLine()),"shelf handshake");
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            DataOutputStream out=new DataOutputStream(buf);
            out.writeInt(0x53545641);out.writeUTF(NONCE);out.writeUTF(pkg);out.writeUTF("Example TV");out.writeInt(0);out.writeUTF("");
            ViewerLink.accept(ViewerShelf.receive(NONCE,new DataInputStream(new ByteArrayInputStream(buf.toByteArray()))));
            until("shelfReady",()->ViewerLink.shelf()!=null);
            main(()->{
                check(!ViewerLink.addLocal(h,pkg),"background add");
                h.launch(StoreData.AMAZON);
                check(h.panels.mode==Panels.VIEWER_STORE&&!h.returningFromStore,"secondary opened Amazon");
                check(h.viewerStore.local.contains(pkg)&&!h.viewerStore.popular.isEmpty(),"empty store");
                check(!ViewerLink.addLocal(h,pkg),"no selection");
                h.navigate(DOWN);
                for(int i=0;i<h.viewerStore.local.indexOf(pkg);i++)h.navigate(RIGHT);
                check(h.viewerStore.confirmed(pkg),"selection mismatch");
                h.navigate(OK);
            });
            check(("LOCAL ffF9mBokxa-7ueU0EXFUy_7kok0ewA5df6chOJIY-O4 "+NONCE).equals(viewerAction(reader))&&
                reader.readLine()==null,"unexpected local request");
            main(()->((FocusedHome)h).extra=pkg);
            until("viewerAdded",()->h.profileApps.visible(pkg));
            status.putString("independentStore","PASS");
        }
        main(()->{
            h.navigate(BACK);
            check(h.panels.mode==0&&h.viewerStore.independent(),"offline user returned to Amazon");
            ((FocusedHome)h).extra=null;h.all.remove(pkg);
        });
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(
                ViewerLink.connect(channel)),"US-ASCII"))){
            check(("READY "+NONCE).equals(reader.readLine()),"store reconnect");
            relay("cards",remote,h.pref);
            until("storeProfiles",()->ViewerLink.cards()!=null);
            main(()->{
                h.launch(StoreData.AMAZON);h.navigate(DOWN);
                check(h.viewerStore.confirmed(BBC),"local install order");
            });
            SystemClock.sleep(700);shot("viewer-store");
            main(()->{
                h.navigate(OK);
                check(h.profileApps.visible(BBC)&&!h.profileApps.visible(SPOTIFY),"local selection bled across apps");
                h.navigate(DOWN);h.navigate(OK);
                check(h.panels.storePicker()&&h.panels.rows.size()==1&&h.panels.memberPinned(h.panels.members.get(0))
                    &&!"store".equals(h.viewerStore.destination),"listing must require profile");
                h.navigate(BACK);h.navigate(UP);h.navigate(UP);h.navigate(OK);
                check(h.panels.storePicker()&&h.panels.rows.size()==1&&"store".equals(h.viewerStore.destination),"full catalogue");
            });
            shot("viewer-store-switch");
            main(()->h.navigate(OK));
            check(("PICK "+NONCE).equals(viewerAction(reader))&&reader.readLine()==null,"store selection");
            relay("choice",h.pref,remote);until("storeArrived",ViewerCards::armed);
            ViewerCards.Choice handoff=ViewerCards.consume(NONCE);
            check(handoff!=null&&"store".equals(handoff.shop)&&B.equals(handoff.resolve(remote))&&
                ViewerCards.consume(NONCE)==null,"store ticket reuse");
            main(()->{
                ViewerLink.end(h);
                h.pref.edit().putStringSet("identity.profiles",new HashSet<>(Arrays.asList(A,B)))
                    .putString("local."+B+".pin","marker").apply();
                h.guard.viewerArrival(B,handoff.shop);
                check(h.guard.locked&&h.guard.entering()&&A.equals(h.accounts.active),"store bypassed PIN");
                h.guard.cancel();h.guard.choose(A);
            });
            status.putString("amazonHandoff","PASS");
        }
        quit();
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
            check(("SWITCH "+NONCE).equals(viewerAction(reader))&&reader.readLine()==null,"one-shot viewer switch");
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
        main(()->{h.all.remove(PLEZY);((FixtureHome)h).simulated.remove(PLEZY);});
        try(BufferedReader reader=viewerPipe("second/"+NONCE+"/"+first+"."+second+".plezy")){
            SystemClock.sleep(360);shot("viewer-welcome");
            main(()->{
                check(ViewerLink.secondary()&&ViewerLink.offered(pkg),"second viewer offer");
                check(!ViewerLink.addApp(h,pkg),"add outside confirmation");
                h.welcome.key(DOWN);h.welcome.key(OK);
                check(h.welcome.step==Welcome.START&&h.welcome.apps.items.contains(pkg)
                    &&h.welcome.apps.items.contains(other),"fresh app picker");
                permanentStore();
                check(h.welcome.apps.items.contains(PLEZY)&&!h.all.containsKey(PLEZY),"local Plezy missing");
                h.welcome.apps.picked.clear();
                h.welcome.key(OK);h.welcome.key(RIGHT);h.welcome.key(RIGHT);h.welcome.key(OK);
            });
            SystemClock.sleep(520);shot("choose-apps");
            keys(DOWN);shot("continue");keys(UP);
            main(()->{
                SetupApps apps=h.welcome.apps;
                check(apps.focus==2&&apps.picked.size()==2,"lost app checks or cursor");
                h.reduceMotion=false;
                h.welcome.key(RIGHT);
                Bitmap frame=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(frame);canvas.scale(.5f,.5f);
                h.screen.draw(canvas);
                check(h.welcome.pickerScroll>0&&h.welcome.pickerScroll<1&&h.screen.more,"app slide jumped to end");
                for(int i=3;i<apps.items.indexOf(PLEZY);i++)h.welcome.key(RIGHT);
                h.reduceMotion=true;
                h.screen.draw(canvas);frame.recycle();
                check(apps.focus==apps.items.indexOf(PLEZY)&&h.welcome.pickerScroll==apps.start(),"reduced-motion app slide");
                status.putString("appStrip","PASS");
            });
            shot("plezy-offer");
            main(()->{
                h.welcome.apps.picked.clear();h.welcome.apps.picked.add(pkg);h.welcome.apps.picked.add(other);
                h.welcome.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                check(h.welcome.step==Welcome.INSTALL,"add confirmation missing");
            });
            SystemClock.sleep(360);shot("viewer-add");
            main(()->h.welcome.key(OK));
            check(("ADD "+first+" "+NONCE).equals(viewerAction(reader))&&reader.readLine()==null,"one-shot local app selection");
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
            check(("ADD "+second+" "+NONCE).equals(viewerAction(reader)),"next app fell through to store");
        }
        status.putString("viewerAppQueue","PASS");
        status.putString("viewerAppChoice","PASS");
        main(()->{h.welcome.key(BACK);h.welcome.key(BACK);});
        try(BufferedReader reader=viewerPipe("second/"+NONCE)){
            main(()->{
                h.welcome.key(DOWN);h.welcome.key(DOWN);h.welcome.key(OK);
                check("Main viewer".equals(h.switchingViewer),"return from setup");
            });
            check(("SWITCH "+NONCE).equals(viewerAction(reader)),"return event");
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
            h.reduceMotion=false;
            h.wallpapers.brightness=0;
        });
        SystemClock.sleep(400);
        main(()->{
            Bitmap b=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(b);canvas.scale(.25f,.25f);
            h.screen.draw(canvas);
            int normal=light(b);
            h.panels.open(Panels.AMBIENT);
            h.screen.draw(canvas);
            check(h.screen.more&&light(b)>0,"saver opened with no transition");
            h.screen.saverFade.target(true,true,SystemClock.uptimeMillis());
            h.screen.draw(canvas);
            check(light(b)==0,"dimmed saver failed to settle");
            press(BACK);
            h.screen.draw(canvas);
            check(h.screen.more&&light(b)<normal,"saver return cut straight to setup");
            h.reduceMotion=true;
            h.screen.draw(canvas);
            check(light(b)>0&&h.screen.saverFade.opacity(h.screen.now)==0,"reduced-motion return");
            h.wallpapers.reset();b.recycle();
            status.putString("ambientFade","PASS");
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
        photoDissolve();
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
    private void photoDissolve()throws Throwable{
        main(()->{
            h.reduceMotion=false;
            h.screen.saverFade.target(true,true,SystemClock.uptimeMillis());
            h.wallpapers.tick(SystemClock.elapsedRealtime()+3600000);
        });
        until("timedRotation",()->h.wallpapers.shown==1);
        main(()->{
            Wallpapers gallery=h.wallpapers;
            check(gallery.previousId==0&&gallery.prior!=null&&gallery.dissolve.duration==2000,
                "automatic rotation cut to the next picture");
            Bitmap frames=Bitmap.createBitmap(384,72,Bitmap.Config.ARGB_8888);
            Canvas oldCanvas=h.screen.c;
            long oldTime=h.screen.now;
            h.screen.c=new Canvas(frames);
            for(int i=0;i<3;i++){
                h.screen.now=gallery.dissolve.start+i*1000;
                h.screen.photo(i*128,0,128,72,0,true);
            }
            int contrast=0;
            for(int y=2;y<72;y+=6)for(int x=2;x<128;x+=6){
                int left=frames.getPixel(x,y),centre=frames.getPixel(x+128,y),right=frames.getPixel(x+256,y);
                for(int shift:new int[]{0,8,16}){
                    int a=left>>shift&255,b=centre>>shift&255,c=right>>shift&255;
                    check(Math.abs(a+c-2*b)<=5,"photo midpoint is not a crossfade");
                    contrast+=Math.abs(a-c);
                }
            }
            check(contrast>10000,"identical test photos");
            frames.eraseColor(0);
            h.screen.showScrollBar();h.screen.now=SystemClock.uptimeMillis();
            h.screen.scrollTrack(5,2,48);h.screen.scrollBar(15,2,48);
            check(Color.alpha(frames.getPixel(6,12))==16&&Color.alpha(frames.getPixel(16,12))==82,"scroll contrast");
            h.screen.hideScrollBar();h.screen.scrollBar(20,2,48);
            check(frames.getPixel(21,12)==0,"horizontal movement left a scrollbar");
            status.putString("scrollContrast","PASS");
            h.screen.c=oldCanvas;h.screen.now=oldTime;frames.recycle();
            gallery.dissolve.begin(SystemClock.uptimeMillis()-1000,SessionPolicy.PhotoFade.AUTO);
            Bitmap small=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
            check(h.screen.drawAmbientSurface(new Canvas(small)),"native layer skipped frame updates");
            small.recycle();
            press(LEFT);press(RIGHT);press(LEFT);
        });
        until("manualRotation",()->h.wallpapers.shown==0&&h.wallpapers.index==0);
        main(()->{
            Wallpapers gallery=h.wallpapers;
            check(gallery.previousId==1&&gallery.dissolve.duration==840,"manual rotation timing");
            h.reduceMotion=true;
            gallery.sync();
            check(gallery.prior==null&&gallery.mix(0)==1,"hidden photo still held");
            status.putString("photoDissolve","PASS");
        });
    }
    private static int light(Bitmap frame){
        int sum=0;
        for(int y=4;y<frame.getHeight();y+=8)for(int x=4;x<frame.getWidth();x+=8){
            int pixel=frame.getPixel(x,y);sum+=Color.red(pixel)+Color.green(pixel)+Color.blue(pixel);
        }
        return sum;
    }
    void syncSettings()throws Throwable{
        String other=String.join("",Collections.nCopies(64,"f"));
        LibraryDriveFixture model=new LibraryDriveFixture();
        syncDrive=model;offline=false;
        create(true);
        main(()->{
            h.pref.edit().clear().putBoolean("welcome.pending",false).putString("identity.active",A)
                .putStringSet("identity.profiles",new HashSet<>(Arrays.asList(A,other)))
                .putString("identity.name."+A,"Alex").putString("identity.name."+other,"Casey")
                .putBoolean("session.hideGuest",false).putBoolean("guide",false).apply();
        });
        quit();create(false);
        Title sample=new Title(Title.GUIDE,"101","Test series");
        sample.provider="BBC";
        main(()->{
            h.layouts.connect(A,GoogleAuth.signIn(h).grant(h,A,"fixture-a"));
            h.catalog.toggle(sample,true);h.catalog.toggle(sample,false);
            check(h.pref.getBoolean(h.personal("lists.dirty"),false),"event not persisted");
            h.guard.choose(other);
            check(h.catalog.saved.isEmpty()&&h.catalog.likes.isEmpty()&&!h.layouts.lists.enabled(),"local list leaked");
            h.guard.choose(A);
            check(h.catalog.likes.size()==1&&h.catalog.saved.size()==1,"offline profile switch");
            h.layouts.lists.request(true);
        });
        until("cloudSend",()->"synced".equals(h.layouts.lists.diagnostic())&&model.creates==1);
        main(()->{
            h.panels.open(Panels.DRIVE);
            h.layouts.message="";h.panels.build();h.panels.index=3;
        });
        shot("library-sync");
        keys(OK);
        main(()->{
            check(!h.layouts.lists.enabled(),"disable Library");
            h.catalog.toggle(sample,true);
            check(h.catalog.likes.size()==1&&h.catalog.saved.isEmpty(),"flags coupled");
            check(h.pref.getBoolean(h.personal("lists.dirty"),false),"offline removal lost");
            h.panels.close();
            h.guard.choose(Accounts.GUEST);h.catalog.toggle(sample,true);
            check(!h.pref.contains(h.personal("lists.dirty"))&&!h.layouts.lists.enabled(),"Guest tried to sync");
            h.guard.choose(A);
            check(!h.layouts.lists.enabled()&&model.patches==0,"profile setting lost");
            h.panels.open(Panels.DRIVE);h.panels.index=3;
            h.navigate(OK);h.panels.close();
            check(h.layouts.lists.enabled(),"enable Library");
        });
        until("cloudResume",()->"synced".equals(h.layouts.lists.diagnostic())&&model.patches==1);
        // A new app installation on a second TV, same signed-in account and
        // simulated Drive. Only disposable fixture preferences are replaced.
        quit();create(true);
        main(()->h.pref.edit().clear().putBoolean("welcome.pending",false).putString("identity.active",A)
            .putStringSet("identity.profiles",Collections.singleton(A)).putString("identity.name."+A,"Alex")
            .putBoolean("guide",false).apply());
        quit();create(false);
        main(()->{
            check(h.catalog.likes.isEmpty()&&h.catalog.saved.isEmpty(),"unclean install");
            h.layouts.connect(A,GoogleAuth.signIn(h).grant(h,A,"fixture-next"));
            h.layouts.lists.resume();
        });
        until("cloudRestore",()->"synced".equals(h.layouts.lists.diagnostic())&&h.catalog.likes.containsKey(sample.key()));
        main(()->{
            check(h.catalog.saved.isEmpty()&&model.creates==1,"read-only TV rewrote library");
            h.catalog.hide(sample);
            check(!h.catalog.likes.containsKey(sample.key()),"hide left a like");
            h.layouts.lists.request(true);
        });
        until("cloudHide",()->"synced".equals(h.layouts.lists.diagnostic())&&model.creates==2);
        Title film=new Title(Title.PLEX,"802","Fixture film");film.server=ONLY;film.kind="movie";
        main(()->{
            h.lib.server=ONLY;
            h.catalog.toggle(film,true);
            h.catalog.toggle(film,false);
            h.layouts.lists.request(true);
        });
        until("cloudPlex",()->"synced".equals(h.layouts.lists.diagnostic())&&model.patches==2);
        // There may be no sync pass in between unlinking Plex and reconnecting
        // to the same server. No manual refresh or second cloud write is needed.
        main(()->{
            h.lib.server="";
            h.catalog.forgetLibrary();
            check(!h.catalog.saved.containsKey(film.key())&&!h.catalog.likes.containsKey(film.key()),"unlink left cached Plex titles");
            h.lib.server=ONLY;
            h.layouts.lists.resume();
        });
        until("cloudRelink",()->"synced".equals(h.layouts.lists.diagnostic())&&h.catalog.saved.containsKey(film.key())
            &&h.catalog.likes.containsKey(film.key())&&model.patches==2);
        quit();syncDrive=null;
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
            permanentStore();
            check(choices(h.homeApps()).isEmpty()&&choices(h.catalog.gridOrder()).isEmpty()&&h.welcome.apps.picked.isEmpty(),"new profile inherited apps");
            check(h.pref.getInt("displayMode",0)==17,"display preference not shared");
            h.welcome.apps.focus=h.welcome.apps.items.indexOf(PLEZY);check(h.welcome.apps.focus>=0,"installed app missing in setup");
        });
        shot("picker");keys(OK,DOWN);
        main(()->check(h.welcome.apps.ready(),"one press did not reach Continue"));
        keys(UP);
        main(()->check(h.welcome.apps.focus==h.welcome.apps.items.indexOf(PLEZY),"lost focus on return from Continue"));
        keys(DOWN,OK);
        main(()->{
            check(h.welcome.step==Welcome.PLEX_LINK,"Plex link step");
            check(choices(h.homeApps()).equals(Collections.singletonList(PLEZY))&&choices(h.catalog.gridOrder()).equals(choices(h.homeApps())),"selection not applied");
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
            check(choices(h.homeApps()).equals(Collections.singletonList(PLEZY))&&!h.showClock&&h.size==1,"rapid switch mixed settings");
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
        householdChecks();
        storeChecks();
        syncSettings();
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

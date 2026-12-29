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
    private static volatile String feature,secondClient;
    private static volatile CountDownLatch requestStarted,releaseResponse;
    private static final String TEST="tv.simply.profilecheck";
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
            Intent i=new Intent(context,Home.class);
            ActivityInfo info=context.getPackageManager().getActivityInfo(i.getComponent(),0);
            h=(Home)newActivity(Home.class,new ContextThemeWrapper(context,info.getThemeResource()),new Binder(),
                (Application)context.getApplicationContext(),i,info,"Offline Test",null,"test",null);
            h.setTheme(info.getThemeResource());
            callActivityOnCreate(h,null);
            h.all.remove("uk.plexpoint.tvhome");
            // Supply just the app directory entries on a bare test emulator. No
            // real intents leave the fixture. The real TV keeps its own entries.
            for(String name:new String[]{PLEZY,YOUTUBE,SPOTIFY,NETFLIX})if(!h.all.containsKey(name)){
                ResolveInfo slot=new ResolveInfo();slot.activityInfo=info;
                slot.nonLocalizedLabel=NETFLIX.equals(name)?"Netflix":YOUTUBE.equals(name)?"YouTube":SPOTIFY.equals(name)?"Spotify":"Plezy";
                h.all.put(name,h.new App(slot));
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
        main(()->{
            check(h.google.step==GoogleLogin.Step.OFF,"not on credential screen");
            Bitmap b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);
            h.screen.draw(new Canvas(b));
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
        else if(path.equals("/refresh"))body="{\"access_token\":\"test-read\",\"scope\":\""+GoogleAuth.YOUTUBE+"\"}";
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
            h.panels.index=h.profileApps.installed().indexOf(YOUTUBE);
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
    void test()throws Throwable{
        create(true);
        main(()->{
            h.pref.edit().putBoolean("welcome.pending",false).putString("identity.active",A)
                .putStringSet("identity.profiles",Collections.singleton(A)).putString("identity.name."+A,"Alex")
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
            Title film=h.lib.resume.get(0);
            h.catalog.saved.put(film.key(),film);h.catalog.likes.put(film.key(),film);h.catalog.persist();
            h.catalog.searchHistory("Alex only");h.finder.query="Alex only";h.finder.remote.add(film);
            h.google.start();
        });
        keys(DOWN,OK);shot("adding");keys(UP,OK);
        until("profileOnly",()->h.welcome.step==Welcome.PLEX_LINK);
        main(()->{
            check("layout".equals(feature),"YouTube permission requested after opt-out");
            b=h.accounts.active;check(!A.equals(b)&&h.accounts.linked(),"second Google profile");
            check(!h.tube.visible()&&!h.tube.mayReuse()&&!h.services.chartOn(),"hidden YouTube");
            empty();
        });
        shot("link");keys(OK);
        until("qr",()->h.lib.pairingQR!=null);
        until("secondPlex",()->h.lib.linked()&&h.lib.resume.size()==1&&h.lib.movies.size()>0&&h.lib.profile.snapshot.isFile());
        until("personalPlayer",()->h.plezy.link(null)!=null&&"0123456789abcdef".equals(h.plezy.link(null).getQueryParameter("profile")));
        main(()->{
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
            check(h.plezy.link(h.lib.resume.get(0))==null,"offline inherited player profile");
            check(h.lib.enabledSections().size()==1&&h.catalog.saved.size()==1&&h.catalog.likes.size()==1,"restored filter and saves");
            int old=h.lib.epoch;
            h.guard.choose(b);h.lib.ui(old,()->{throw new AssertionError("stale callback accepted");});
            h.guard.choose(A);h.guard.choose(b);
        });
        until("rapidSwitch",()->h.lib.resume.size()==1);
        main(()->{
            verifyProgress(.82f);check(!h.tube.visible()&&!h.tube.picks(),"second preferences lost");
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
        lateApproval();
        quit();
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

package uk.plexpoint.tvhome;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;
import okhttp3.*;

/** One small GitHub request on foreground. No account or Plex client is shared with this client. */
final class Updates {
    final Home h;
    private final ExecutorService worker=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
    private volatile boolean closed;
    private volatile OkHttpClient http;
    private volatile Call running;
    volatile int received;
    private long installed;
    private String message="";
    private static final class ReleaseError extends IOException {
        final int status;
        ReleaseError(int code){status=code;}
    }
    String current="";
    String state="idle";
    int checks;
    UpdateMeta release;
    private boolean offer;
    Updates(Home home){
        h=home;
        try{PackageInfo pi=h.getPackageManager().getPackageInfo(h.getPackageName(),0);installed=code(pi);current=pi.versionName;}
        catch(Exception ignored){}
    }
    static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    boolean production(){return UpdateMeta.PACKAGE.equals(h.getPackageName())&&installed>0;}
    boolean busy(){return state.equals("checking")||state.equals("downloading");}
    boolean available(){return release!=null&&release.newer(installed);}
    String version(){return release==null?"":release.name;}
    String summary(){
        if("checking".equals(state))return "Checking for updates…";
        if("downloading".equals(state))return release!=null&&received>=release.bytes?"Verifying update…":"Downloading update…";
        if(available())return "Simply TV "+version()+" available";
        if("current".equals(state))return "You’re up to date";
        if("missing".equals(state))return "Update information is missing";
        if("invalid".equals(state))return "Couldn’t verify this release";
        if("retry".equals(state))return "GitHub is temporarily unavailable";
        if("offline".equals(state))return "Couldn’t connect to GitHub";
        return "Check for updates";
    }
    String detail(){
        return "Installed   ·   "+(current==null||current.isEmpty()?"Preview":current)+"\n\n"+summary()+
            (message.isEmpty()?"\n\nSimply TV checks GitHub when you open it.": "\n\n"+message);
    }
    String action(){return busy()?"Please wait…":available()?"Install now":"Check now";}
    void close(){closed=true;if(running!=null)running.cancel();worker.shutdownNow();}
    private OkHttpClient client(){
        if(http==null)http=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).connectTimeout(7,TimeUnit.SECONDS)
            .readTimeout(16,TimeUnit.SECONDS).callTimeout(95,TimeUnit.SECONDS).build();
        return http;
    }
    private Response fetch(String url)throws Exception{
        URI next=URI.create(url);
        for(int i=0;i<5&&!closed;i++){
            if(!UpdateMeta.allowed(next))throw new IOException("Unexpected host");
            Request req=new Request.Builder().url(next.toURL()).header("User-Agent","Simply-TV/"+current)
                .header("Accept","application/octet-stream").header("Cache-Control","no-cache").build();
            Call call=client().newCall(req);running=call;
            if(closed)throw new IOException("Closed");
            Response res=call.execute();
            if(res.code()==200&&res.body()!=null)return res;
            String loc=res.header("Location");res.close();
            if(!res.isRedirect()||loc==null)throw new ReleaseError(res.code());
            next=next.resolve(loc);
        }
        throw new IOException("Redirect limit");
    }
    void foreground(){if(!production()||closed)return;check(false);}
    void manual(){if(!production()){h.toast("Offline preview");return;}check(true);}
    void check(boolean manual){
        if(closed||busy()){
            if(manual&&"checking".equals(state))offer=false;
            return;
        }
        checks++;state="checking";message="";offer=!manual;
        changed();
        worker.execute(()->{
            try(Response res=fetch(UpdateMeta.FEED)){
                UpdateMeta found;
                try{found=new UpdateMeta(new String(Artwork.read(res,12288),StandardCharsets.UTF_8));}
                catch(Exception invalid){throw new ReleaseError(200);}
                if(!found.newer(installed)){
                    UpdateFile.file(h).delete();
                    new File(h.getCacheDir(),"update-pending.apk").delete();
                }
                h.handler.post(()->{
                    if(closed)return;
                    release=found;state=available()?"available":"current";
                    changed();maybeShow();
                });
            }catch(Exception e){h.handler.post(()->{
                if(closed)return;
                offer=false;release=null;
                if(e instanceof ReleaseError){
                    int code=((ReleaseError)e).status;
                    state=code==404?"missing":code==200?"invalid":"retry";
                    message=code==404?"The latest release has no update file yet. Try again shortly.":
                        code==200?"The update file looks incomplete. No app has been installed.":
                        "GitHub returned HTTP "+code+". Try again later.";
                }else{
                    state="offline";message="Check your connection and the date and time on this TV, then try again.";
                }
                changed();
            });}
        });
    }
    void maybeShow(){
        if(!offer||!available()||busy()||!h.active||!h.hasWindowFocus()||h.overlay())return;
        // Never steal an in-flight Select or interrupt typing when a check finishes.
        if(h.page==Home.SEARCH&&h.finder.area!=Finder.NAV||SystemClock.elapsedRealtime()-h.lastInput<750)return;
        offer=false;h.panels.open(Panels.PROMPT);
    }
    void later(){offer=false;h.panels.close();}
    private void changed(){
        if(h.panels.mode==Panels.UPDATE||h.panels.mode==Panels.SETTINGS||h.panels.mode==Panels.ACCOUNT)h.panels.build();
        h.refresh();
    }
    private void report(String note){
        if(closed)return;
        state="available";message=note;changed();
        if(h.active&&h.panels.mode!=Panels.UPDATE)h.toast("See Software update in System");
    }
    void select(){
        if(closed||busy())return;
        if(!available()){manual();return;}
        offer=false;
        if(h.panels.mode==Panels.PROMPT)h.panels.open(Panels.UPDATE);
        if(!production()){h.toast("Offline preview");return;}
        if(!h.panels.devices.accessPanel.installer()){
            h.panels.push(Panels.INSTALL_ALLOW);return;
        }
        UpdateMeta wanted=release;
        received=0;
        message="Downloading the signed app from GitHub…";state="downloading";changed();
        worker.execute(()->{
            File temp=new File(h.getCacheDir(),"update-pending.apk"),ready=UpdateFile.file(h);
            try{
                try(Response res=fetch(wanted.apk());FileOutputStream out=new FileOutputStream(temp)){
                    wanted.copy(res.body().byteStream(),out,n->received=n);out.getFD().sync();
                }
                validate(h.getPackageManager(),temp,wanted);
                if(closed||!temp.renameTo(ready))throw new IOException("Unavailable");
                h.handler.post(()->install(wanted));
            }catch(Exception error){
                temp.delete();h.handler.post(()->report("Couldn’t verify the download. Try again or use the Windows installer."));
            }
        });
    }
    @SuppressWarnings("deprecation")
    static int archiveFlags(int sdk){
        // Android 9's archive parser only collects certificates when GET_SIGNATURES
        // is set. Request both fields, but still compare the current signers on API 28+.
        return PackageManager.GET_SIGNATURES|(sdk>=28?PackageManager.GET_SIGNING_CERTIFICATES:0);
    }
    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p){
        if(Build.VERSION.SDK_INT<28)return p.signatures;
        return p.signingInfo==null?null:p.signingInfo.getApkContentsSigners();
    }
    @SuppressWarnings("deprecation")
    static void validate(PackageManager pm,File file,UpdateMeta meta)throws Exception{
        int flag=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),archiveFlags(Build.VERSION.SDK_INT));
        PackageInfo local=pm.getPackageInfo(UpdateMeta.PACKAGE,flag);
        if(apk==null||apk.applicationInfo==null||!UpdateMeta.PACKAGE.equals(apk.packageName)||
            !meta.newer(code(local))||code(apk)!=meta.code||!meta.name.equals(apk.versionName)||
            (apk.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0||apk.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)
            throw new IOException("Incompatible package");
        Signature[] before=signers(local),after=signers(apk);
        if(before==null||before.length==0||!Arrays.equals(before,after))throw new IOException("Wrong signer");
    }
    private void install(UpdateMeta wanted){
        if(closed)return;
        if(!h.active||h.panels.mode!=Panels.UPDATE||release!=wanted){
            report("Select Install now to continue.");return;
        }
        Intent action=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateFile.URI,UpdateFile.APK)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        action.setClipData(ClipData.newRawUri("Simply TV",UpdateFile.URI));
        try{
            for(ResolveInfo ri:h.getPackageManager().queryIntentActivities(action,PackageManager.MATCH_DEFAULT_ONLY)){
                ActivityInfo a=ri.activityInfo;
                if(a==null||!a.enabled||!a.exported||(a.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)==0)continue;
                if(a.permission!=null&&h.checkSelfPermission(a.permission)!=PackageManager.PERMISSION_GRANTED)continue;
                if(!a.packageName.contains("packageinstaller")&&!a.name.toLowerCase(java.util.Locale.ROOT).contains("install"))continue;
                if(h.open(action.setClassName(a.packageName,a.name))){
                    report("Finish installing on the device.");return;
                }
            }
        }catch(RuntimeException ignored){}
        report("This device couldn’t open the installer. Use Simply TV Setup on a PC.");
    }
}

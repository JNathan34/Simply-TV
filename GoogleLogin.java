package uk.plexpoint.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.Base64;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.Locale;
import okhttp3.*;
import org.json.JSONObject;

/** Google sign-in with granular consent. Existing profiles may add permissions later. */
final class GoogleLogin {
    private final Home home;
    private final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false)
        .followSslRedirects(false).callTimeout(12,TimeUnit.SECONDS).build();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    enum Step { OFF, CONNECTING, SCAN, FAILED }
    Step step=Step.OFF;
    boolean withYouTube,withDrive,driveOnly,secure;
    static final String YT_SCOPE=GoogleAuth.YOUTUBE;
    String code="",url="",why="",status="idle";
    Bitmap qr;
    long expires;
    volatile int serial;
    private volatile Future<?> work;
    GoogleLogin(Home h){home=h;}
    void stop(){
        serial++;
        if(work!=null)work.cancel(true);
        client.dispatcher().cancelAll();
        if(secure)home.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        secure=false;step=Step.OFF;driveOnly=withDrive=withYouTube=false;code=url=why="";qr=null;expires=0;status="idle";
        home.refresh();
    }
    void destroy(){stop();worker.shutdownNow();}
    void update(int job,Runnable action){
        home.runOnUiThread(()->{
            if(job==serial&&!home.isDestroyed()){action.run();home.refresh();}
        });
    }
    private void fail(int job,String msg){
        update(job,()->{step=Step.FAILED;status="failed";why=msg;code=url="";qr=null;});
    }
    static Bitmap makeQR(String destination)throws Exception{
        BitMatrix bits=new QRCodeWriter().encode(destination,BarcodeFormat.QR_CODE,1,1);
        int n=bits.getWidth();
        int[] pixels=new int[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)
            pixels[y*n+x]=bits.get(x,y)?0xff0b1017:0xffffffff;
        return Bitmap.createBitmap(pixels,n,n,Bitmap.Config.ARGB_8888);
    }

    private byte[] read(Response res,int max)throws IOException{
        try(InputStream in=res.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){
                if(out.size()+n>max)throw new IOException();
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }
    JSONObject post(Request request)throws Exception{
        try(Response res=client.newCall(request).execute()){
            return new JSONObject(new String(read(res,65536),StandardCharsets.UTF_8));
        }
    }
    private String portrait(String address){
        try{
            URL original=new URL(address);
            if(original.getQuery()==null&&original.getRef()==null&&original.getHost().endsWith(".googleusercontent.com")){
                String bigger=address.replaceFirst("=(?:s|w|h)[0-9]+(?:-[A-Za-z0-9]+)*$","")+"=s384-c";
                String hd=downloadPortrait(bigger);
                if(!hd.isEmpty()||bigger.equals(address))return hd;
            }
        }catch(Exception invalid){return "";}
        return downloadPortrait(address);
    }
    private String downloadPortrait(String address){
        try{
            URL url=new URL(address);
            if(!"https".equals(url.getProtocol())||!url.getHost().endsWith(".googleusercontent.com")
                ||url.getUserInfo()!=null||url.getPort()!=-1)return "";
            try(Response res=client.newCall(new Request.Builder().url(url).build()).execute()){
                if(!res.isSuccessful())return "";
                byte[] b=read(res,2000000);
                BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(b,0,b.length,opt);
                if(opt.outWidth<=0||opt.outHeight<=0||opt.outWidth>2048||opt.outHeight>2048)return "";
                opt.inJustDecodeBounds=false;opt.inSampleSize=1;
                while(Math.min(opt.outWidth,opt.outHeight)>=768*opt.inSampleSize)opt.inSampleSize*=2;
                Bitmap pic=BitmapFactory.decodeByteArray(b,0,b.length,opt);
                if(pic==null)return "";
                int side=Math.min(pic.getWidth(),pic.getHeight());
                pic=Bitmap.createBitmap(pic,(pic.getWidth()-side)/2,(pic.getHeight()-side)/2,side,side);
                if(side>384)pic=Bitmap.createScaledBitmap(pic,384,384,true);
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                for(int quality:new int[]{94,89,80,70,60}){
                    out.reset();
                    if(pic.compress(Bitmap.CompressFormat.JPEG,quality,out)&&out.size()<=75000)
                        return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
                }
                return "";
            }
        }catch(Exception ignored){return "";}
    }
    private JSONObject identity(String token,boolean profilePhoto)throws Exception{
        Request request=new Request.Builder().url("https://openidconnect.googleapis.com/v1/userinfo")
            .header("Authorization","Bearer "+token).build();
        JSONObject info;
        try(Response res=client.newCall(request).execute()){
            if(!res.isSuccessful())throw new IOException();
            info=new JSONObject(new String(read(res,65536),StandardCharsets.UTF_8));
        }
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(("plexpoint-tv-v1:"+info.getString("sub")).getBytes(StandardCharsets.UTF_8));
        StringBuilder subject=new StringBuilder();
        for(byte b:digest)subject.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!profilePhoto)return new JSONObject().put("id",subject.toString());
        String name=info.optString("name",info.optString("given_name","Google profile")).trim().replaceAll("\\s+"," ");
        if(name.isEmpty())name="Google profile";
        return new JSONObject().put("id",subject.toString()).put("name",name.substring(0,Math.min(100,name.length())))
            .put("photo",portrait(info.optString("picture")));
    }
    // Opportunistically replace a legacy thumbnail during an authorised sync.
    // Never request wider scopes, retain a bearer, or overwrite a different account.
    private final java.util.Set<String> checkedPhotos=new java.util.HashSet<>();
    void upgradePhoto(String owner,String bearer,String source){
        home.handler.post(()->{
            if(home.isDestroyed()||!owner.equals(home.accounts.active)||step!=Step.OFF||
                home.accounts.photo!=null&&home.accounts.photo.getWidth()>=384||!checkedPhotos.add(owner+source))return;
            worker.execute(()->{
                try{
                    JSONObject profile=identity(bearer,true);
                    if(!owner.equals(profile.optString("id")))return;
                    String data=profile.optString("photo");
                    if(data.isEmpty())return;
                    byte[] bytes=Base64.decode(data,Base64.NO_WRAP);
                    Bitmap pic=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    if(pic==null)return;
                    home.handler.post(()->{
                        if(home.isDestroyed()||!owner.equals(home.accounts.active)||!home.accounts.ids().contains(owner)
                            ||home.accounts.photo!=null&&home.accounts.photo.getWidth()>=pic.getWidth())return;
                        home.pref.edit().putString("identity.image."+owner,data).apply();
                        home.accounts.photo=pic;home.refresh();
                    });
                }catch(Exception ignored){ /* Keep the current picture when offline or permission is absent. */ }
            });
        });
    }
    void start(){home.welcome.open(true);}
    void profile(boolean drive){begin(false,drive,false);}
    void retry(){begin(withYouTube,withDrive,driveOnly);}
    void start(boolean youtube){begin(youtube,false,false);}
    void drive(){begin(false,true,true);}
    private void begin(boolean youtube,boolean drive,boolean existing){
        stop();
        if((youtube||existing)&&!home.accounts.linked()){home.toast("Choose a Google profile first");return;}
        final String profileId=home.accounts.active;
        // On a new TV the app picker follows sign-in. Ask Google once even if
        // YouTube will be installed during the next step of the same setup.
        final boolean includeYouTube=home.welcome.includeYouTube;
        final boolean combined=includeYouTube&&drive&&!existing&&!youtube&&(home.tvDisplay||home.all.containsKey(Home.YOUTUBE));
        withYouTube=youtube;withDrive=drive;driveOnly=existing;
        step=Step.CONNECTING;status="connecting";final int job=serial;
        int flag=android.view.WindowManager.LayoutParams.FLAG_SECURE;
        secure=(home.getWindow().getAttributes().flags&flag)==0;
        if(secure)home.getWindow().addFlags(flag);
        work=worker.submit(()->{
            try{
                if(!GoogleAuth.available(home)){fail(job,"Google sign-in is unavailable on this build. You can continue as a guest.");return;}
                GoogleAuth auth=GoogleAuth.signIn(home);
                String feature=youtube?"youtube":combined?"home":drive?"layout":"profile";
                JSONObject r=post(auth.start(feature));
                if(combined&&!r.has("device_code")&&
                    ("invalid_scope".equals(r.optString("error"))||"invalid_request".equals(r.optString("error")))){
                    feature="layout";r=post(auth.start(feature));
                }
                String scopes=GoogleAuth.scopes(feature);
                if(!r.has("device_code")){
                    fail(job,"Google couldn’t start sign-in. Try again in a moment.");return;
                }
                String verification=r.getString("verification_url"),userCode=r.getString("user_code");
                URL dest=new URL(verification);
                if(!"https".equals(dest.getProtocol())||!(dest.getHost().equals("google.com")||
                        dest.getHost().endsWith(".google.com"))||dest.getUserInfo()!=null||dest.getPort()!=-1||
                        !userCode.matches("[A-Za-z0-9 -]{4,24}"))throw new IOException();
                Bitmap bits=makeQR(verification);
                final long until=SystemClock.elapsedRealtime()+r.getLong("expires_in")*1000L;
                int wait=Math.max(5,r.optInt("interval",5));
                update(job,()->{step=Step.SCAN;qr=bits;code=userCode;url=verification;expires=until;status="scan";});
                Request poll=auth.poll(r.getString("device_code"));
                while(job==serial&&SystemClock.elapsedRealtime()<until){
                    Thread.sleep(wait*1000L);
                    if(job!=serial)return;
                    if(SystemClock.elapsedRealtime()>=until)break;
                    JSONObject result;
                    try{result=post(poll);}catch(IOException offline){wait=Math.min(60,wait+5);continue;}
                    if(result.has("access_token")){
                        update(job,()->{status="confirming";step=Step.CONNECTING;code=url="";qr=null;});
                        String bearer=result.getString("access_token");
                        JSONObject who=identity(bearer,!youtube&&!existing);
                        if((youtube||existing)&&!profileId.equals(who.getString("id"))){
                            fail(job,"Choose the same Google account as your TV profile. No changes were saved.");return;
                        }
                        if(youtube){
                            String refresh=result.optString("refresh_token","");
                            if(!YouTubeData.readOnly(result.optString("scope",scopes))||refresh.isEmpty()){
                                fail(job,"Allow read-only YouTube access on your phone to sync subscriptions.");return;
                            }
                            if(job!=serial)return;
                            String sealed=auth.grant(home,profileId,refresh);
                            update(job,()->{
                                if(!profileId.equals(home.accounts.active)){stop();return;}
                                stop();
                                home.tube.connected(sealed,bearer,result.optLong("expires_in",3600));
                            });
                            return;
                        }
                        String refresh=result.optString("refresh_token","");
                        // Store only features Google actually granted. Never infer YouTube from a profile token.
                        String approved=result.optString("scope","home".equals(feature)?"":scopes);
                        boolean consent=drive&&!refresh.isEmpty()&&GoogleAuth.hasScope(approved,GoogleAuth.DRIVE);
                        boolean videos="home".equals(feature)&&!refresh.isEmpty()&&YouTubeData.readOnly(approved);
                        String grant=consent||videos?auth.grant(home,who.getString("id"),refresh):"";
                        if(existing&&!consent){
                            fail(job,"Allow Drive access to sync your Simply TV layout, watchlist and likes.");return;
                        }
                        byte[] profile=who.toString().getBytes(StandardCharsets.UTF_8);
                        if(job!=serial)return;
                        update(job,()->{
                            try{
                                if(!profileId.equals(home.accounts.active)||home.guard.locked){stop();return;}
                                if(existing){
                                    stop();home.layouts.connect(profileId,grant);home.layouts.find(false);return;
                                }
                                String imported=home.accounts.accept(profile,videos?grant:"",includeYouTube);
                                if(consent)home.layouts.connect(imported,grant);
                                home.welcome.signed(imported,consent);
                                stop();
                                String note=drive&&!consent?"Signed in · Backup permission wasn’t granted":"Signed in with Google";
                                home.guard.imported(imported,note);
                            }catch(Exception error){fail(job,"Couldn’t save your profile. Please try again.");}
                        });
                        return;
                    }
                    String error=result.optString("error");
                    if(error.equals("authorization_pending")){update(job,()->status="waiting");continue;}
                    if(error.equals("slow_down")){wait+=5;continue;}
                    if(error.equals("expired_token"))break;
                    fail(job,error.equals("access_denied")?"Sign-in cancelled. Your existing profile hasn’t changed.":
                        "Google couldn’t approve this sign-in. Try again.");return;
                }
                fail(job,"This code has expired. Get a new one to continue.");
            }catch(InterruptedException cancelled){Thread.currentThread().interrupt();}
            catch(Exception ex){fail(job,"Can’t reach Google. Check your connection and try again.");}
        });
        home.refresh();
    }
}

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

/** Google device sign-in with explicit profile-only, combined and reconnect choices. */
final class GoogleLogin {
    private final Home home;
    private final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false)
        .followSslRedirects(false).callTimeout(12,TimeUnit.SECONDS).build();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    enum Step { OFF, CONNECTING, SCAN, FAILED }
    Step step=Step.OFF;
    boolean withYouTube,combined;
    static final String YT_SCOPE="https://www.googleapis.com/auth/youtube.readonly";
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
        step=Step.OFF;combined=withYouTube=false;code=url=why="";qr=null;expires=0;status="idle";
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
    JSONObject post(String path,FormBody body)throws Exception{
        Request request=new Request.Builder().url("https://oauth2.googleapis.com/"+path).post(body).build();
        try(Response res=client.newCall(request).execute()){
            return new JSONObject(new String(read(res,65536),StandardCharsets.UTF_8));
        }
    }
    private String portrait(String address){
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
                while(Math.max(opt.outWidth,opt.outHeight)>320*opt.inSampleSize)opt.inSampleSize*=2;
                Bitmap pic=BitmapFactory.decodeByteArray(b,0,b.length,opt);
                if(pic==null)return "";
                int side=Math.min(pic.getWidth(),pic.getHeight());
                pic=Bitmap.createBitmap(pic,(pic.getWidth()-side)/2,(pic.getHeight()-side)/2,side,side);
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                Bitmap.createScaledBitmap(pic,160,160,true).compress(Bitmap.CompressFormat.JPEG,88,out);
                return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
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
    void start(){home.panels.push(Panels.SIGN_IN);}
    void combined(){begin(false,true);}
    void retry(){begin(withYouTube&&!combined,combined);}
    void start(boolean youtube){begin(youtube,false);}
    private void begin(boolean youtube,boolean both){
        stop();
        if(youtube&&!home.accounts.linked()){home.toast("Choose a Google profile first");return;}
        final String profileId=home.accounts.active;
        withYouTube=youtube||both;combined=both;
        step=Step.CONNECTING;status="connecting";final int job=serial;
        work=worker.submit(()->{
            try{
                String stored=home.pref.getString("deviceAuth","");
                if(stored.isEmpty()){fail(job,"Open Simply TV Setup on your PC and choose Google setup.");return;}
                JSONObject config=new JSONObject(home.lib.unprotect(stored));
                String id=config.getString("client_id");
                String scopes=youtube?"openid "+YT_SCOPE:both?"openid profile "+YT_SCOPE:"openid profile";
                JSONObject r=post("device/code",new FormBody.Builder().add("client_id",id).add("scope",scopes).build());
                if(!r.has("device_code")){
                    fail(job,both?"Google couldn’t start combined sign-in. Press Back to try profile only.":"Google couldn’t start sign-in. Try again in a moment.");return;
                }
                String verification=r.getString("verification_url"),userCode=r.getString("user_code");
                URL dest=new URL(verification);
                if(!"https".equals(dest.getProtocol())||!(dest.getHost().equals("google.com")||
                        dest.getHost().endsWith(".google.com"))||dest.getUserInfo()!=null)throw new IOException();
                Bitmap bits=makeQR(verification);
                final long until=SystemClock.elapsedRealtime()+r.getLong("expires_in")*1000L;
                int wait=Math.max(5,r.optInt("interval",5));
                update(job,()->{step=Step.SCAN;qr=bits;code=userCode;url=verification;expires=until;status="scan";});
                FormBody poll=new FormBody.Builder().add("client_id",id).add("client_secret",config.getString("client_secret"))
                    .add("device_code",r.getString("device_code")).add("grant_type","urn:ietf:params:oauth:grant-type:device_code").build();
                while(job==serial&&SystemClock.elapsedRealtime()<until){
                    Thread.sleep(wait*1000L);
                    if(job!=serial)return;
                    if(SystemClock.elapsedRealtime()>=until)break;
                    JSONObject result;
                    try{result=post("token",poll);}catch(IOException offline){wait=Math.min(60,wait+5);continue;}
                    if(result.has("access_token")){
                        update(job,()->{status="confirming";step=Step.CONNECTING;code=url="";qr=null;});
                        String bearer=result.getString("access_token");
                        JSONObject who=identity(bearer,!youtube);
                        if(youtube){
                            if(!profileId.equals(who.getString("id"))){
                                fail(job,"Choose the same Google account as your TV profile. No changes were saved.");return;
                            }
                            String refresh=result.optString("refresh_token","");
                            if(!YouTubeData.readOnly(result.optString("scope",scopes))||refresh.isEmpty()){
                                fail(job,"Allow read-only YouTube access on your phone to sync subscriptions.");return;
                            }
                            if(job!=serial)return;
                            String sealed=home.lib.protect(new JSONObject().put("owner",profileId).put("refresh",refresh).toString());
                            update(job,()->{
                                if(!profileId.equals(home.accounts.active)){stop();return;}
                                stop();
                                home.tube.connected(sealed,bearer,result.optLong("expires_in",3600));
                            });
                            return;
                        }
                        String refresh=result.optString("refresh_token","");
                        boolean consent=both&&!refresh.isEmpty()&&YouTubeData.readOnly(result.optString("scope",scopes));
                        String grant=consent?home.lib.protect(new JSONObject().put("owner",who.getString("id"))
                            .put("refresh",refresh).toString()):"";
                        byte[] profile=who.toString().getBytes(StandardCharsets.UTF_8);
                        if(job!=serial)return;
                        update(job,()->{
                            try{
                                String imported=home.accounts.accept(profile,grant);
                                stop();
                                String note=consent?"Google and YouTube connected":both?"Google connected · No new YouTube access":"Signed in with Google";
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

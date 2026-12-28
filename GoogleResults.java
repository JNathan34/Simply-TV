package uk.plexpoint.tvhome;

import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Html;
import android.util.LruCache;
import okhttp3.*;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import static uk.plexpoint.tvhome.Home.*;

/** Public search with a project key restricted to the signed APK. No Google account
 * information, Plex URLs or tokens go with a query. Only YouTube video requests are supported. */
final class GoogleResults {
    static final int YOUTUBE_RESULTS=1,CHART=3;
    final Home h;
    final OkHttpClient api=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(5,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS).build();
    final ExecutorService io=Executors.newFixedThreadPool(2);
    final LruCache<String,ResponseData> cache=new LruCache<>(12);
    final LruCache<String,Bitmap> thumbs=new LruCache<String,Bitmap>(10*1024*1024){
        @Override protected int sizeOf(String key,Bitmap b){return b.getAllocationByteCount();}
    };
    final Set<String> requests=new HashSet<>(),failed=new HashSet<>();
    static final class ResponseData {
        final long when=SystemClock.elapsedRealtime();
        final ArrayList<Result> items=new ArrayList<>();
    }
    static final class Result {
        String name="",meta="",summary="",picture="",attribution="";
        Title video;
    }
    boolean showing,loading;
    Title channel;
    boolean fromDirectory;
    int mode,position;
    volatile int version;
    int availableImages;
    String imageStatus="idle";
    String query="",status="idle",error="";
    long changed;
    float offset;
    ArrayList<Result> list=new ArrayList<>();
    GoogleResults(Home owner){h=owner;}
    void clear(){
        close();cache.evictAll();thumbs.evictAll();failed.clear();
    }
    void close(){
        version++;channel=null;fromDirectory=false;showing=false;loading=false;list=new ArrayList<>();
        status="idle";error=query="";api.dispatcher().cancelAll();h.refresh();
    }
    void destroy(){close();io.shutdownNow();}
    void openChannel(Title target){
        close();channel=target;
        int ticket=++version;showing=true;mode=YOUTUBE_RESULTS;
        query=target.title;position=0;offset=0;availableImages=0;imageStatus="idle";
        changed=SystemClock.uptimeMillis();loading=true;status="loading";h.refresh();
        h.tube.browse(target,(videos,error)->{
            ResponseData result=new ResponseData();
            for(Title video:videos){
                Result r=new Result();r.video=video;r.name=video.title;r.meta=video.feed;r.picture=video.thumb;r.summary=video.summary;
                result.items.add(r);
            }
            apply(ticket,result,error.isEmpty()?"channel":"unavailable",error);
        });
    }
    void open(String term,int provider){
        channel=null;
        String q=term.trim();if(q.isEmpty())return;
        if(provider!=YOUTUBE_RESULTS)return;
        int token=++version;
        showing=true;mode=provider;query=q;
        position=0;offset=0;availableImages=0;imageStatus="idle";list=new ArrayList<>();changed=SystemClock.uptimeMillis();
        loading=true;error="";status="loading";h.refresh();
        String key=provider+":"+q.toLowerCase(Locale.ROOT);
        ResponseData cached=cache.get(key);
        if(cached!=null&&SystemClock.elapsedRealtime()-cached.when<600000){apply(token,cached,"ok","");return;}
        io.execute(()->{
            try{
                if(token!=version)return;
                JSONObject raw=request(q,provider);
                if(raw.has("error")){
                    JSONObject fail=raw.getJSONObject("error");
                    String reason="";
                    JSONArray details=fail.optJSONArray("details");
                    if(details!=null&&details.length()>0)reason=details.getJSONObject(0).optString("reason");
                    JSONArray errors=fail.optJSONArray("errors");
                    if(reason.isEmpty()&&errors!=null&&errors.length()>0)reason=errors.getJSONObject(0).optString("reason");
                    if(!reason.matches("[a-zA-Z_]{1,56}"))reason="api";
                    String label="http"+fail.optInt("code")+"-"+reason;
                    String message=reason.toLowerCase(Locale.ROOT).contains("quota")?"YouTube search has reached its quota.":
                        "This service is unavailable right now.";
                    h.handler.post(()->apply(token,null,label,message));return;
                }
                ResponseData found=videos(raw);
                h.handler.post(()->{if(token==version){cache.put(key,found);apply(token,found,"ok","");}});
            }catch(Exception ex){
                String code=ex.getClass().getSimpleName();
                h.handler.post(()->apply(token,null,code,"Can’t reach the service. Check the connection and try again."));
            }
        });
    }
    void apply(int token,ResponseData response,String state,String err){
        if(token!=version||!showing||h.isDestroyed())return;
        loading=false;status=state;error=err;
        if(response!=null)list=response.items;
        for(Result item:list)if(!item.picture.isEmpty())availableImages++;
        if(list.isEmpty()&&error.isEmpty())error="No matching videos.";
        changed=SystemClock.uptimeMillis();h.refresh();
    }
    @SuppressWarnings("deprecation")
    private JSONObject request(String q,int target)throws Exception{
        String key=h.lib.unprotect(h.pref.getString("nativeSearch",""));
        byte[] signature=h.getPackageManager().getPackageInfo(h.getPackageName(),PackageManager.GET_SIGNATURES).signatures[0].toByteArray();
        StringBuilder hash=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-1").digest(signature))hash.append(String.format(Locale.ROOT,"%02X",b&255));
        Uri.Builder url;
        if(target==CHART){
            url=Uri.parse("https://www.googleapis.com/youtube/v3/videos").buildUpon().appendQueryParameter("part","snippet")
                .appendQueryParameter("chart","mostPopular").appendQueryParameter("regionCode","GB")
                .appendQueryParameter("fields","items(id,snippet(title,channelId,channelTitle,publishedAt,thumbnails))")
                .appendQueryParameter("maxResults","24");
        }else if(target==YOUTUBE_RESULTS){
            url=Uri.parse("https://www.googleapis.com/youtube/v3/search").buildUpon().appendQueryParameter("part","snippet")
                .appendQueryParameter("type","video").appendQueryParameter("safeSearch","moderate").appendQueryParameter("regionCode","GB")
                .appendQueryParameter("q",q).appendQueryParameter("maxResults","20");
        }else throw new IOException("Unsupported video search");
        Request req=new Request.Builder().url(url.build().toString()).header("X-Goog-Api-Key",key)
            .header("X-Android-Package",h.getPackageName()).header("X-Android-Cert",hash.toString()).build();
        try(Response res=api.newCall(req).execute()){
            if(res.body()==null||res.body().contentLength()>2500000)throw new IOException();
            try(InputStream in=res.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] block=new byte[8192];int n;
                while((n=in.read(block))!=-1){if(n+out.size()>2500000)throw new IOException();out.write(block,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        }
    }
    private static String clean(String s){return Html.fromHtml(s,Html.FROM_HTML_MODE_COMPACT).toString().trim().replaceAll("\\s+"," ");}
    /** Fetch a shelf only after submit. Do not replace the launcher with a results activity. */
    void searchVideos(String term,int requestId){
        final String key=YOUTUBE_RESULTS+":"+term.toLowerCase(Locale.ROOT);
        final int owner=version;
        io.execute(()->{
            ArrayList<Title> hits=new ArrayList<>();
            String error="";
            try{
                if(owner!=version)throw new InterruptedIOException();
                ResponseData data=cache.get(key);
                if(data==null||SystemClock.elapsedRealtime()-data.when>=600000){
                    JSONObject response=request(term,YOUTUBE_RESULTS);
                    if(response.has("error"))throw new IOException();
                    data=videos(response);
                    if(owner==version)cache.put(key,data);
                }
                for(Result item:data.items)if(item.video!=null)hits.add(item.video);
            }catch(Exception unavailable){error="YouTube search unavailable";}
            String problem=error;
            h.handler.post(()->{
                if(!h.isDestroyed()&&h.finder.valid(term,requestId))h.finder.videos(term,requestId,hits,problem);
            });
        });
    }
    ArrayList<Title> trending()throws Exception{
        ResponseData list=videos(request("",CHART));
        ArrayList<Title> out=new ArrayList<>();
        for(Result result:list.items)if(result.video!=null){
            Title video=result.video;
            video.art="https://i.ytimg.com/vi/"+video.id+"/mqdefault.jpg";
            out.add(video);
        }
        return out;
    }
    private ResponseData videos(JSONObject data)throws Exception{
        ResponseData result=new ResponseData();
        JSONArray raw=data.optJSONArray("items");
        for(int i=0;raw!=null&&i<raw.length();i++){
            JSONObject item=raw.getJSONObject(i),sn=item.getJSONObject("snippet");
            String id=item.optJSONObject("id")==null?item.optString("id"):item.getJSONObject("id").optString("videoId");
            if(!id.matches("[A-Za-z0-9_-]{11}"))continue;
            Result r=new Result();
            r.name=clean(sn.optString("title"));r.meta=clean(sn.optString("channelTitle"));
            r.summary=SearchText.videoOverview(clean(sn.optString("description")));
            String date=sn.optString("publishedAt");
            try{date=OffsetDateTime.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.UK));}
            catch(Exception ignored){date="";}
            r.attribution=Title.words("YouTube",date);
            JSONObject sizes=sn.optJSONObject("thumbnails");
            if(sizes!=null)for(String resolution:new String[]{"high","medium","default"}){
                if(sizes.has(resolution)){r.picture=sizes.getJSONObject(resolution).optString("url");break;}
            }
            Title v=new Title(Title.VIDEO,id,r.name);
            v.channelId=sn.optString("channelId","");
            v.provider="YouTube";v.feed=r.meta;v.kind="video";v.sub=Title.words(r.meta,date);v.summary=r.summary;
            v.thumb=r.picture;v.art="https://i.ytimg.com/vi/"+id+"/maxresdefault.jpg";r.video=v;
            result.items.add(r);
        }
        return result;
    }
    Bitmap thumbnail(Result r){
        String url=r.picture;
        if(url.isEmpty()||failed.contains(url))return null;
        Bitmap hit=thumbs.get(url);if(hit!=null)return hit;
        if(requests.contains(url)||requests.size()>=12||io.isShutdown())return null;
        Uri uri=Uri.parse(url);String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1||host==null||
           !host.equals("i.ytimg.com")){
            failed.add(url);imageStatus="blocked";return null;
        }
        requests.add(url);
        int tag=version;
        io.execute(()->{
            Bitmap result=null;
            String outcome="no-bitmap";
            Request.Builder image=new Request.Builder().url(url);
            try(Response res=api.newCall(image.build()).execute()){
                outcome="http"+res.code();
                byte[] data=Artwork.read(res,1900000);
                BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,o);o.inJustDecodeBounds=false;o.inSampleSize=1;
                if(o.outWidth<1||o.outHeight<1||o.outWidth>4096||o.outHeight>4096)throw new IOException();
                while(o.outWidth/o.inSampleSize>720||o.outHeight/o.inSampleSize>720)o.inSampleSize*=2;
                result=BitmapFactory.decodeByteArray(data,0,data.length,o);
                if(result!=null)result.prepareToDraw();
            }catch(Exception ignored){}
            Bitmap loaded=result;
            final String check=outcome;
            h.handler.post(()->{
                requests.remove(url);
                if(version==tag){
                    imageStatus=loaded!=null?"ok":check;
                    if(loaded!=null)thumbs.put(url,loaded);
                    else{if(failed.size()>120)failed.clear();failed.add(url);}
                }
                if(!h.isDestroyed())h.refresh();
            });
        });
        return null;
    }

    Result focus(){return list.isEmpty()?null:list.get(clamp(position,list.size()));}
    void key(int k){
        if(k==BACK){
            boolean directory=fromDirectory;close();if(directory)h.panels.resumeDirectory();
            return;
        }
        Result item=focus();
        if(channel!=null){
            if(loading)return;
            if(item==null){if(k==OK){boolean from=fromDirectory;openChannel(channel);fromDirectory=from;}return;}
            if(k==UP)return;
        }
        if(k==UP){position=0;return;}
        if(item==null&&k==OK&&!loading&&channel==null){open(query,YOUTUBE_RESULTS);return;}
        if(item==null)return;
        if(k==LEFT||k==RIGHT){
            position=clamp(position+(k==LEFT?-1:1),list.size());changed=SystemClock.uptimeMillis();
        }else if(k==MENU&&item.video!=null)h.panels.title(item.video);
        else if(k==OK&&item.video!=null)h.play(item.video);
    }
}

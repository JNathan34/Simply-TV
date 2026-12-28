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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import static uk.plexpoint.tvhome.Home.*;

/** Public search with a project key restricted to the signed APK. No Google account
 * information, Plex URLs or tokens go with a query. The two services are opt-in. */
final class GoogleResults {
    static final int KNOWLEDGE=0,YOUTUBE_RESULTS=1,WEB=2,CHART=3;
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
        String matched="";
    }
    static final class Result {
        String name="",meta="",summary="",picture="",source="",attribution="",license="";
        Title video;
        SourceArt.Credit credit;
    }
    boolean showing,loading,toolbar,expanded,creditMode;
    Title channel;
    boolean fromDirectory;
    int mode,position,tab;
    volatile int version;
    int availableImages,availableSources;
    String imageStatus="idle",sources="idle";
    String query="",matched="",status="idle",error="";
    long changed;
    Bitmap sourceQR;
    float offset;
    ArrayList<Result> list=new ArrayList<>();
    GoogleResults(Home owner){h=owner;}
    void clear(){
        close();cache.evictAll();thumbs.evictAll();failed.clear();
    }
    void close(){
        version++;channel=null;fromDirectory=false;showing=false;loading=false;expanded=false;list=new ArrayList<>();sourceQR=null;
        status="idle";error=query=matched="";api.dispatcher().cancelAll();h.refresh();
    }
    void destroy(){close();io.shutdownNow();}
    void openChannel(Title target){
        close();channel=target;
        int ticket=++version;showing=true;mode=tab=YOUTUBE_RESULTS;toolbar=false;expanded=false;
        query=target.title;position=0;offset=0;availableImages=availableSources=0;imageStatus=sources="idle";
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
        if(provider==WEB){h.searchWeb(q);return;}
        int token=++version;
        showing=true;mode=tab=provider;toolbar=false;expanded=false;query=q;sourceQR=null;
        position=0;offset=0;availableImages=availableSources=0;imageStatus=sources="idle";list=new ArrayList<>();changed=SystemClock.uptimeMillis();
        loading=true;error=matched="";status="loading";h.refresh();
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
                    String message=reason.toLowerCase(Locale.ROOT).contains("quota")?(provider==YOUTUBE_RESULTS?"YouTube":"Google")+" search has reached its quota.":
                        "This service is unavailable right now.";
                    h.handler.post(()->apply(token,null,label,message));return;
                }
                ResponseData found=provider==YOUTUBE_RESULTS?videos(raw):knowledge(raw);
                if(provider==KNOWLEDGE&&found.items.isEmpty()&&token==version){
                    String simpler=SearchText.alternative(q);
                    if(!simpler.isEmpty())try{
                        ResponseData alternative=knowledge(request(simpler,KNOWLEDGE));
                        if(!alternative.items.isEmpty()){
                            found.items.addAll(alternative.items);
                            found.matched=simpler;
                        }
                    }catch(Exception unavailable){ /* Keep the original empty search. */ }
                }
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
        if(response!=null){list=response.items;matched=response.matched;}
        for(Result item:list){
            if(!item.picture.isEmpty())availableImages++;
            if(!item.source.isEmpty())availableSources++;
        }
        if(mode==KNOWLEDGE&&availableSources>0&&availableImages==0&&h.pref.getBoolean("sourcePictures",true)){
            sources="loading";
            List<Result> entries=new ArrayList<>(list);
            io.execute(()->{
                try{
                    Map<String,SourceArt.Credit> pictures=SourceArt.find(api,entries);
                    h.handler.post(()->{
                        if(token!=version||!showing)return;
                        sources="ok"+pictures.size();
                        for(Result r:entries){
                            SourceArt.Credit credit=pictures.get(SourceArt.title(SourceArt.article(r.source)));
                            if(credit!=null&&r.picture.isEmpty()){r.picture=credit.url;r.credit=credit;availableImages++;}
                        }
                        h.refresh();
                    });
                }catch(Exception ex){h.handler.post(()->{if(token==version)sources=ex.getClass().getSimpleName();});}
            });
        }
        if(list.isEmpty()){
            toolbar=true;
            if(error.isEmpty())error=mode==KNOWLEDGE?"No Knowledge Graph matches. Try YouTube or Web results.":"No matching videos.";
        }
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
        }else{
            url=Uri.parse("https://kgsearch.googleapis.com/v1/entities:search").buildUpon().appendQueryParameter("query",q)
                .appendQueryParameter("languages","en").appendQueryParameter("limit","14");
        }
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
    private static boolean isWiki(String u){
        Uri url=Uri.parse(u);
        return "https".equals(url.getScheme())&&"en.wikipedia.org".equals(url.getHost())&&url.getUserInfo()==null&&url.getPort()==-1&&
            url.getPath()!=null&&url.getPath().startsWith("/wiki/")&&u.length()<380;
    }
    private ResponseData knowledge(JSONObject data)throws Exception{
        ResponseData result=new ResponseData();
        JSONArray raw=data.optJSONArray("itemListElement");
        for(int i=0;raw!=null&&i<raw.length();i++){
            JSONObject item=raw.getJSONObject(i).optJSONObject("result");
            if(item==null)continue;
            Result r=new Result();r.name=item.optString("name");if(r.name.trim().isEmpty())continue;
            r.meta=item.optString("description");if(r.meta.isEmpty())r.meta="Google Knowledge Graph";
            JSONObject desc=item.optJSONObject("detailedDescription");
            if(desc!=null){
                r.summary=desc.optString("articleBody").replaceAll("\\s+"," ").trim();
                r.source=desc.optString("url","").replaceFirst("^http://","https://");
                if(!isWiki(r.source))r.source="";
                String license=desc.optString("license","");
                if(license.contains("creativecommons.org")&&license.contains("by-sa"))r.license="CC BY-SA "+(license.contains("4.0")?"4.0":"3.0");
                if(!r.source.isEmpty()&&r.license.isEmpty())r.license="CC BY-SA";
                if(!r.source.isEmpty())r.attribution=Title.words("Wikipedia",r.license);
            }
            JSONObject image=item.optJSONObject("image");
            if(image!=null)r.picture=image.optString("contentUrl").replaceFirst("^http://","https://");
            result.items.add(r);
        }
        return result;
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
           !(host.equals("i.ytimg.com")||host.matches("(encrypted-)?t(bn)?[0-9]\\.gstatic\\.com")||
             host.equals("lh3.googleusercontent.com")||host.equals("thumb.wikimedia.org")||host.equals("upload.wikimedia.org"))){
            failed.add(url);imageStatus="blocked";return null;
        }
        requests.add(url);
        int tag=version;
        io.execute(()->{
            Bitmap result=null;
            String outcome="no-bitmap";
            Request.Builder image=new Request.Builder().url(url);
            if(host.endsWith(".wikimedia.org"))image.header("User-Agent",SourceArt.AGENT);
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
            if(expanded)expanded=false;
            else{boolean directory=fromDirectory;close();if(directory)h.panels.resumeDirectory();}
            return;
        }
        Result item=focus();
        if(expanded){
            if((k==LEFT||k==RIGHT)&&item!=null&&item.credit!=null){
                creditMode=!creditMode;
                try{sourceQR=GoogleLogin.makeQR(creditMode?item.credit.page:item.source);}catch(Exception ignored){sourceQR=null;}
                return;
            }
            if(k==OK||k==DOWN||k==UP)expanded=false;
            return;
        }
        if(channel!=null){
            if(loading)return;
            if(item==null){if(k==OK){boolean from=fromDirectory;openChannel(channel);fromDirectory=from;}return;}
            if(k==UP)return;
        }
        if(toolbar){
            if(k==LEFT||k==RIGHT)tab=clamp(tab+(k==LEFT?-1:1),3);
            else if(k==DOWN&&item!=null){toolbar=false;tab=mode;}
            else if(k==OK){
                if(tab==WEB){h.searchWeb(query);return;}
                if(tab!=mode||item==null)open(query,tab);else toolbar=false;
            }
            return;
        }
        if(k==UP){toolbar=true;tab=mode;return;}
        if(item==null)return;
        if(k==LEFT||k==RIGHT){
            position=clamp(position+(k==LEFT?-1:1),list.size());changed=SystemClock.uptimeMillis();
        }else if(k==MENU&&item.video!=null)h.panels.title(item.video);
        else if(k==OK){
            if(item.video!=null){h.play(item.video);return;}
            sourceQR=null;creditMode=false;
            if(!item.source.isEmpty())try{sourceQR=GoogleLogin.makeQR(item.source);}catch(Exception ignored){}
            expanded=true;
        }
    }
}

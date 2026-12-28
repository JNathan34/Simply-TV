package uk.plexpoint.tvhome;

import android.net.Uri;
import android.text.Html;
import org.json.*;
import okhttp3.*;
import java.io.IOException;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Free page images from the Wikipedia articles already linked by the public
 * Knowledge Graph results. These requests carry no query text, app key, private
 * media, profile identifiers or other Google data. They only use page titles. */
final class SourceArt {
    static final String AGENT="SimplyTV/1.0 (https://github.com/JNathan34/Simply-TV)";
    static final class Credit {
        String url="",artist="",file="",license="",licenseUrl="",page="";
    }
    static class Page {
        String filename,src;
        Page(String file,String url){filename=file;src=url;}
    }
    static String text(String raw){
        return Html.fromHtml(raw,Html.FROM_HTML_MODE_COMPACT).toString().replaceAll("\\s+"," ").trim();
    }
    static String field(JSONObject meta,String key){
        JSONObject entry=meta.optJSONObject(key);
        return entry==null?"":text(entry.optString("value",""));
    }
    static String title(String v){return v.replace('_',' ').trim().toLowerCase(Locale.ROOT);}
    static JSONArray fetch(OkHttpClient client,Uri.Builder b)throws Exception{
        b.appendQueryParameter("format","json").appendQueryParameter("formatversion","2").appendQueryParameter("action","query");
        Request req=new Request.Builder().url(b.build().toString()).header("User-Agent",AGENT).build();
        try(Response r=client.newCall(req).execute()){
            JSONObject content=new JSONObject(new String(Artwork.read(r,900000),StandardCharsets.UTF_8));
            return content.getJSONObject("query").getJSONArray("pages");
        }
    }
    static String article(String source){
        if(source.isEmpty())return "";
        Uri u=Uri.parse(source);
        if(!"en.wikipedia.org".equals(u.getHost())||!"https".equals(u.getScheme()))return "";
        String path=u.getPath();
        if(path==null||!path.startsWith("/wiki/")||path.length()>165||path.contains("|")||path.contains(".."))return "";
        return path.substring(6).replace('_',' ');
    }
    static Map<String,Credit> find(OkHttpClient client,List<GoogleResults.Result> list)throws Exception{
        LinkedHashSet<String> titles=new LinkedHashSet<>();
        for(GoogleResults.Result r:list)if(r.picture.isEmpty()&&!article(r.source).isEmpty())titles.add(article(r.source));
        Map<String,Credit> out=new HashMap<>();
        if(titles.isEmpty())return out;
        JSONArray items=fetch(client,Uri.parse("https://en.wikipedia.org/w/api.php").buildUpon()
            .appendQueryParameter("prop","pageimages").appendQueryParameter("piprop","name|thumbnail")
            .appendQueryParameter("pilimit","20").appendQueryParameter("pithumbsize","500").appendQueryParameter("pilicense","free")
            .appendQueryParameter("titles",android.text.TextUtils.join("|",titles)));
        Map<String,Page> photos=new HashMap<>();
        Set<String> files=new LinkedHashSet<>();
        for(int i=0;i<items.length();i++){
            JSONObject entry=items.getJSONObject(i),thumb=entry.optJSONObject("thumbnail");
            if(thumb==null)continue;
            String file=entry.optString("pageimage"),src=thumb.optString("source");
            if(file.isEmpty()||file.contains("|")||file.length()>185||!src.contains("/wikipedia/commons/thumb/"))continue;
            if(!src.startsWith("https://thumb.wikimedia.org/")&&!src.startsWith("https://upload.wikimedia.org/"))continue;
            photos.put(title(entry.optString("title")),new Page(file,src));files.add("File:"+file);
        }
        if(files.isEmpty())return out;
        JSONArray media=fetch(client,Uri.parse("https://commons.wikimedia.org/w/api.php").buildUpon()
            .appendQueryParameter("prop","imageinfo").appendQueryParameter("iiprop","extmetadata")
            .appendQueryParameter("iiextmetadatafilter","Artist|Attribution|LicenseShortName|LicenseUrl|Restrictions")
            .appendQueryParameter("titles",android.text.TextUtils.join("|",files)));
        for(int i=0;i<media.length();i++){
            JSONObject f=media.getJSONObject(i);
            if(f.optJSONArray("imageinfo")==null)continue;
            JSONObject meta=f.getJSONArray("imageinfo").getJSONObject(0).optJSONObject("extmetadata");
            if(meta==null)continue;
            String artist=field(meta,"Attribution");
            if(artist.isEmpty())artist=field(meta,"Artist");
            String license=field(meta,"LicenseShortName"),licenseUrl=field(meta,"LicenseUrl").replaceFirst("^http:","https:");
            boolean pd=license.equalsIgnoreCase("public domain")||license.startsWith("CC0");
            boolean cc=license.matches("CC BY(-SA)? [1-4][.][0-9].*")&&licenseUrl.startsWith("https://creativecommons.org/licenses/");
            if((!pd&&(!cc||artist.isEmpty()))||artist.length()>104||!field(meta,"Restrictions").isEmpty())continue;
            String name=title(f.optString("title"));
            for(Map.Entry<String,Page> src:photos.entrySet()){
                Page p=src.getValue();
                if(!name.equals(title("File:"+p.filename)))continue;
                Credit c=new Credit();c.url=p.src;c.artist=artist;c.license=license;c.file=p.filename;
                c.licenseUrl=licenseUrl.startsWith("https://creativecommons.org/")?licenseUrl:"";
                c.page="https://commons.wikimedia.org/wiki/File:"+Uri.encode(p.filename);
                out.put(src.getKey(),c);
            }
        }
        return out;
    }
}

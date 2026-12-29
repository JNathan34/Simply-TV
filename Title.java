package uk.plexpoint.tvhome;

import android.text.Html;
import java.util.*;
import org.json.*;

/** Display metadata only. Never put authentication fields or server URLs in a title. */
final class Title {
    static final int PLEX=0, VIDEO=1, GUIDE=2, APP=3, SHORTCUT=4, CHANNEL=5, PREVIEW=6;
    int origin;
    String id="",title="",sub="",summary="",art="",thumb="",logo="",kind="",provider="",
        genre="",year="",server="",season="",tagline="",cast="",feed="",rating="";
    long air;
    String channelId="",section="",streamId="";
    float progress,score;
    int runtime;
    boolean episode,replacedStill;
    private String keyCache,serverCache,familyCache;
    private String[] tagsCache;
    Title(int source,String key,String label){
        origin=source;id=key;title=label;
    }
    static String words(String...parts){
        StringBuilder b=new StringBuilder();
        for(String s:parts)if(s!=null&&!s.trim().isEmpty()&&!s.equals("null")){
            if(b.length()>0)b.append("   •   ");
            b.append(s.trim());
        }
        return b.toString();
    }
    String key(){
        if(keyCache==null||serverCache!=server){serverCache=server;keyCache=origin+":"+server+":"+id;}
        return keyCache;
    }
    // Artwork requests run on every animation frame. Share keys until the source changes.
    private String imageServer;
    private String[] images;
    String imageKey(int mode,String path){
        if(images==null||imageServer!=server){images=new String[6];imageServer=server;}
        if(images[mode]!=path){
            images[mode]=path;
            images[mode+3]=mode+"|"+server+"|"+path;
        }
        return images[mode+3];
    }
    String family(){if(familyCache==null)familyCache=title.trim().toLowerCase(Locale.ROOT);return familyCache;}
    String[] genres(){if(tagsCache==null)tagsCache=genre.isEmpty()?new String[0]:genre.split(", ");return tagsCache;}
    boolean plex(){return origin==PLEX;}
    static String tags(JSONObject m,String name,int limit){
        JSONArray l=m.optJSONArray(name);StringBuilder b=new StringBuilder();
        for(int j=0;l!=null&&j<Math.min(limit,l.length());j++){
            JSONObject item=l.optJSONObject(j);
            if(item==null||item.optString("tag").isEmpty())continue;
            if(b.length()>0)b.append(", ");
            b.append(item.optString("tag"));
        }
        return b.toString();
    }
    static String time(int min){
        if(min<1)return "";
        return min<60?min+" min":min/60+" hr"+(min%60==0?"":" "+min%60+" min");
    }
    private static String privatePath(String path){
        if(path.startsWith("/library/")&&!path.contains("?")&&!path.contains("#")&&!path.contains(".."))return path;
        return "";
    }
    static Title plex(JSONObject m){
        Title a=new Title(PLEX,m.optString("ratingKey"),m.optString("title"));
        a.section=m.optString("librarySectionID","");
        a.kind=m.optString("type");a.episode=a.kind.equals("episode");
        a.year=m.optString("year");a.rating=m.optString("contentRating").toUpperCase(Locale.ROOT);
        a.provider="Plex";
        a.runtime=(int)(m.optLong("duration")/60000);
        a.genre=tags(m,"Genre",3);a.cast=tags(m,"Role",4);
        a.score=(float)m.optDouble("audienceRating",m.optDouble("rating",0));
        a.summary=m.optString("summary","").replaceAll("\\s+"," ").trim();
        a.tagline=m.optString("tagline","").trim();
        a.art=privatePath(m.optString("art"));
        if(a.art.isEmpty())a.art=privatePath(m.optString("grandparentArt"));
        if(a.art.isEmpty())a.art=privatePath(m.optString("parentArt"));
        a.thumb=privatePath(m.optString("thumb",a.art));
        JSONArray images=m.optJSONArray("Image");
        for(int i=0;images!=null&&i<images.length();i++){
            JSONObject img=images.optJSONObject(i);
            if(img==null)continue;
            String type=img.optString("type");
            if(a.logo.isEmpty()&&type.equalsIgnoreCase("clearLogo"))a.logo=privatePath(img.optString("url"));
            if(a.art.isEmpty()&&(type.equalsIgnoreCase("background")||type.equalsIgnoreCase("coverArt")))
                a.art=privatePath(img.optString("url"));
        }
        if(a.episode){
            a.season="S"+m.optInt("parentIndex")+" E"+m.optInt("index")+"   "+a.title;
            a.title=m.optString("grandparentTitle",a.title);
        }else if(a.kind.equals("season")){
            a.season=a.title;
            a.title=m.optString("parentTitle",a.title);
            if(m.optString("parentRatingKey").matches("[0-9]+"))a.id=m.optString("parentRatingKey");
            a.kind="show";
        }
        a.sub=words(a.season,a.episode?"":a.year,a.rating,a.kind.equals("movie")||a.episode?time(a.runtime):"",a.genre);
        long duration=m.optLong("duration");
        a.progress=duration<=0?0:Math.min(1,m.optLong("viewOffset")/(float)duration);
        return a;
    }
    static Title tv(JSONObject sh,JSONObject ep){
        int key=sh.optInt("id");
        Title t=new Title(GUIDE,String.valueOf(key),sh.optString("name"));
        t.kind="show";t.feed="TVmaze";
        JSONObject station=sh.optJSONObject("network");
        if(station==null)station=sh.optJSONObject("webChannel");
        t.provider=station==null?"TV":station.optString("name","TV");
        // The show image is normally a vertical print poster. Choose an episode
        // still here and let GuideArt resolve a wide series backdrop if needed.
        String premiere=sh.optString("premiered","");
        if(premiere.length()>=4)t.year=premiere.substring(0,4);
        t.genre=sh.optJSONArray("genres")==null?"":sh.optJSONArray("genres").toString()
            .replace("\"","").replace("[","").replace("]","").replace(",",", ");
        String desc=sh.optString("summary","");
        if(ep!=null){
            t.air=0;
            try{t.air=java.time.OffsetDateTime.parse(ep.getString("airstamp")).toInstant().toEpochMilli();}
            catch(Exception ignored){}
            t.runtime=ep.optInt("runtime");
            t.season=ep.optString("airtime");
            if(!ep.isNull("summary")&&!ep.optString("summary").isEmpty())desc=ep.optString("summary");
            t.art=ServiceData.still(ep);
        }
        if(t.art.isEmpty()){
            t.art=ServiceData.programmeImage(t.id);
            t.thumb=ServiceData.programmeAlternate(t.id);
        }
        t.summary=desc.equals("null")?"":Html.fromHtml(desc,Html.FROM_HTML_MODE_COMPACT).toString().trim().replaceAll("\\s+"," ");
        t.sub=words(t.season,t.provider,t.genre);
        return t;
    }
    JSONObject json()throws JSONException{
        return new JSONObject().put("o",origin).put("id",id).put("t",title).put("s",sub).put("d",summary)
            .put("a",art).put("th",thumb).put("l",logo).put("k",kind).put("p",provider).put("ep",episode)
            .put("g",genre).put("y",year).put("sv",server).put("se",season).put("tg",tagline)
            .put("cast",cast).put("f",feed).put("air",air).put("rt",runtime).put("r",rating)
            .put("sc",score).put("pr",progress).put("cid",channelId).put("section",section).put("streamId",streamId);
    }
    static Title load(JSONObject m)throws JSONException{
        Title t=new Title(m.getInt("o"),m.getString("id"),m.getString("t"));
        t.sub=m.optString("s");t.summary=m.optString("d");t.art=m.optString("a");t.thumb=m.optString("th");
        if(t.origin==VIDEO)t.summary=SearchText.videoOverview(t.summary);
        t.logo=m.optString("l");t.kind=m.optString("k");t.provider=m.optString("p");t.episode=m.optBoolean("ep");
        t.genre=m.optString("g");t.year=m.optString("y");t.server=m.optString("sv");t.season=m.optString("se");
        t.tagline=m.optString("tg");t.cast=m.optString("cast");t.feed=m.optString("f");t.air=m.optLong("air");
        t.runtime=m.optInt("rt");t.rating=m.optString("r");t.score=(float)m.optDouble("sc",0);
        t.progress=(float)m.optDouble("pr",0);t.channelId=m.optString("cid","");t.section=m.optString("section","");t.streamId=m.optString("streamId","");
        return t;
    }
    static JSONArray pack(Iterable<Title> titles)throws JSONException{
        JSONArray arr=new JSONArray();for(Title it:titles)arr.put(it.json());return arr;
    }
    static ArrayList<Title> unpack(JSONArray data){
        ArrayList<Title> titles=new ArrayList<>();
        for(int i=0;data!=null&&i<data.length();i++)try{titles.add(load(data.getJSONObject(i)));}catch(Exception ignored){}
        return titles;
    }
}

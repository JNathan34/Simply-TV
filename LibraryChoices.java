package uk.plexpoint.tvhome;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/**
 * A TV owns only its own file. A second TV can write while the first is
 * offline without either replacing the other's list or its Home layout.
 * Each decision is independent, including Watchlist vs Like for one film.
 */
final class LibraryChoices {
    static final int LIMIT=1024*1024,MAX_ITEMS=6000;
    static final String TAG="simplyTvLibrary",WRITER="simplyTvWriter";
    static String digest(String value){
        try{
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static String serverTag(String server){return digest("Simply TV Plex\n"+server);}
    static String account(String id){return digest("Simply TV Library\n"+id);}
    static boolean writer(String name){return name!=null&&name.matches("[a-f0-9]{32}");}
    static String key(boolean watch,int type,String source,String id){
        return (watch?"W":"L")+digest(type+"\n"+source+"\n"+id);
    }
    static String key(boolean watch,Title t){
        return key(watch,t.origin,t.plex()?serverTag(t.server):"",t.id);
    }
    private static String label(String value,int limit){
        if(value==null||value.length()>4096)return "";
        String clean=value.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
        if(clean.matches("(?i).*(://|x-plex-token|bearer |[?&](token|auth|key)=).*"))return "";
        if(clean.length()<=limit)return clean;
        return clean.substring(0,Character.isHighSurrogate(clean.charAt(limit-1))?limit-1:limit);
    }
    private static boolean portable(int type,String id){
        switch(type){
            case Title.PLEX:case Title.GUIDE:return id.matches("[0-9]{1,20}");
            case Title.VIDEO:return id.matches("[A-Za-z0-9_-]{11}");
            case Title.CHANNEL:return id.matches("UC[A-Za-z0-9_-]{22}");
            default:return false;
        }
    }
    static boolean supported(Title t){
        return t!=null&&portable(t.origin,t.id)&&(!t.plex()||!t.server.isEmpty());
    }
    private static String art(String value,int type){
        if(value.length()>300)return "";
        if(type==Title.PLEX)return value.matches("/library/metadata/[0-9]+/(?:thumb|art|clearLogo)(?:/[0-9]+)?")?value:"";
        if(type==Title.GUIDE)return ServiceData.image(value);
        return "";
    }
    // Deliberately no Title.json() round trip. A local Title can also hold
    // viewing progress, device URIs, service information and descriptions.
    private static JSONObject portableTitle(Title t)throws JSONException{
        JSONObject title=new JSONObject().put("o",t.origin).put("id",t.id).put("t",label(t.title,240));
        if(t.plex())title.put("source",serverTag(t.server));
        String provider=t.plex()?"Plex":t.origin==Title.VIDEO||t.origin==Title.CHANNEL?"YouTube":label(t.provider,64);
        for(String[] field:new String[][]{{"y",label(t.year,8)},{"k",label(t.kind,24)},{"g",label(t.genre,100)},
                {"p",provider},{"se",label(t.season,148)},{"r",label(t.rating,10)},
                {"a",art(t.art,t.origin)},{"th",art(t.thumb,t.origin)},{"l",art(t.logo,t.origin)}})
            if(!field[1].isEmpty())title.put(field[0],field[1]);
        if(t.runtime>0&&t.runtime<=1440)title.put("rt",t.runtime);
        if(t.origin==Title.GUIDE&&t.streamId.matches("[0-9]{5,12}"))title.put("streamId",t.streamId);
        if(t.origin==Title.VIDEO&&portable(Title.CHANNEL,t.channelId))title.put("cid",t.channelId);
        if(t.origin==Title.VIDEO)title.put("f",label(t.feed,100));
        if(t.episode)title.put("ep",true);
        return title;
    }
    private static Title unpack(JSONObject data,String server)throws JSONException{
        int type=data.getInt("o");String id=data.getString("id");
        Title t=new Title(type,id,label(data.getString("t"),240));
        t.server=t.plex()?server:"";
        t.kind=label(data.optString("k"),24);t.provider=label(data.optString("p"),64);
        t.season=label(data.optString("se"),148);t.year=label(data.optString("y"),8);
        t.genre=label(data.optString("g"),100);t.rating=label(data.optString("r"),10);
        t.episode=data.optBoolean("ep");t.runtime=Math.max(0,Math.min(1440,data.optInt("rt")));
        t.art=art(data.optString("a"),type);t.thumb=art(data.optString("th"),type);t.logo=art(data.optString("l"),type);
        if(t.plex())t.provider="Plex";
        if(type==Title.VIDEO||type==Title.CHANNEL){
            t.provider="YouTube";t.feed=label(data.optString("f"),100);
            if(type==Title.VIDEO){
                t.art="https://i.ytimg.com/vi/"+id+"/maxresdefault.jpg";
                t.thumb="https://i.ytimg.com/vi/"+id+"/hqdefault.jpg";
                if(portable(Title.CHANNEL,data.optString("cid")))t.channelId=data.getString("cid");
            }
        }
        if(type==Title.GUIDE){
            t.feed="TVmaze";
            if(t.art.isEmpty())t.art=ServiceData.programmeImage(id);
            if(data.optString("streamId").matches("[0-9]{5,12}"))t.streamId=data.getString("streamId");
        }
        t.sub=Title.words(t.season,t.episode?"":t.year,t.rating,Title.time(t.runtime),t.genre);
        return t;
    }
    static final class Event {
        final String id,writer;
        final long at;
        final JSONObject data;
        Event(String writer,String id,long at,JSONObject data){
            this.writer=writer;this.id=id;this.at=at;this.data=data;
        }
        static Event make(String writer,Title title,boolean watch,boolean add,long at)throws JSONException{
            if(!supported(title))return null;
            JSONObject portable=add?portableTitle(title):null;
            if(add&&portable.getString("t").isEmpty())return null;
            return new Event(writer,key(watch,title),at,portable);
        }
        JSONArray json(){
            JSONArray array=new JSONArray().put(id).put(at);
            if(data!=null)array.put(data);
            return array;
        }
        static Event read(String writer,JSONArray array,long now)throws Exception{
            if(array.length()!=2&&array.length()!=3)throw new IOException();
            String id=array.getString(0);long at=array.getLong(1);
            if(!id.matches("[WL][A-Za-z0-9_-]{43}")||at<1||at>now+86400000L)throw new IOException();
            JSONObject data=null;
            if(array.length()==3){
                data=array.getJSONObject(2);
                int type=data.getInt("o");String media=data.getString("id"),source=data.optString("source");
                if(!portable(type,media)||label(data.getString("t"),240).isEmpty()||
                    !(type==Title.PLEX?source.matches("[A-Za-z0-9_-]{43}"):source.isEmpty())||
                    !id.equals(key(id.charAt(0)=='W',type,source,media)))throw new IOException();
                // Strip unexpected keys and untrusted URLs even when re-saving our own file.
                data=portableTitle(unpack(data,""));
                if(type==Title.PLEX)data.put("source",source);
            }
            return new Event(writer,id,at,data);
        }
        boolean wins(Event other){
            if(other==null||at!=other.at)return other==null||at>other.at;
            if((data==null)!=(other.data==null))return data==null;
            return writer.compareTo(other.writer)>0;
        }
    }
    final Map<String,Event> latest=new TreeMap<>();
    void put(Event event){
        if(event!=null&&event.wins(latest.get(event.id)))latest.put(event.id,event);
    }
    void include(LibraryChoices other){for(Event item:other.latest.values())put(item);}
    byte[] bytes(String account,String writer)throws Exception{
        if(!writer(writer)||latest.size()>MAX_ITEMS)throw new IOException();
        JSONArray rows=new JSONArray();
        for(Event item:latest.values()){
            if(!writer.equals(item.writer))throw new IOException();
            rows.put(item.json());
        }
        byte[] bytes=new JSONObject().put("format",1).put("account",account).put("writer",writer)
            .put("choices",rows).toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LIMIT)throw new IOException();
        return bytes;
    }
    static LibraryChoices read(String account,String writer,JSONObject doc,long now)throws Exception{
        if(!writer(writer)||doc.getInt("format")!=1||!account.equals(doc.getString("account"))||
                !writer.equals(doc.getString("writer")))throw new IOException();
        LibraryChoices book=new LibraryChoices();
        JSONArray rows=doc.getJSONArray("choices");
        if(rows.length()>MAX_ITEMS)throw new IOException();
        for(int i=0;i<rows.length();i++){
            Event item=Event.read(writer,rows.getJSONArray(i),now);
            if(book.latest.put(item.id,item)!=null)throw new IOException();
        }
        return book;
    }
    // Prefer existing local metadata and progress. A title from another
    // Plex server cannot be opened by using the same numeric rating key.
    LinkedHashMap<String,Title> apply(boolean watch,String server,Collection<Title> local)throws JSONException{
        LinkedHashMap<String,Title> result=new LinkedHashMap<>();
        Map<String,Title> previous=new HashMap<>();
        for(Title t:local){
            String id=key(watch,t);
            if(!supported(t)||!latest.containsKey(id))result.put(t.key(),t);
            else previous.put(id,t);
        }
        List<Event> added=new ArrayList<>();
        for(Event item:latest.values())if(item.id.charAt(0)==(watch?'W':'L')&&item.data!=null)added.add(item);
        added.sort(Comparator.comparingLong((Event e)->e.at).thenComparing(e->e.id));
        String source=server.isEmpty()?"":serverTag(server);
        for(Event item:added){
            Title t=previous.get(item.id);
            if(t==null){
                if(item.data.getInt("o")==Title.PLEX&&!source.equals(item.data.optString("source")))continue;
                t=unpack(item.data,server);
            }
            result.put(t.key(),t);
        }
        return result;
    }
}

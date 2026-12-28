package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

/** Only carry display metadata across threads. Never follow a URL supplied by a hub. */
final class FilmInfo {
    final Title title;
    final ArrayList<Title> extras=new ArrayList<>(),similar=new ArrayList<>(),actorTitles=new ArrayList<>();
    String section="",actor="",actorId="",cast="";
    boolean fetched;
    FilmInfo(Title t){title=t;cast=t.cast;actor=firstActor(t.cast);}
    static String firstActor(String cast){
        int comma=cast.indexOf(", ");
        return (comma<0?cast:cast.substring(0,comma)).trim();
    }
    static String numeric(String value){return value.matches("[1-9][0-9]{0,18}")?value:"";}
    void read(JSONObject container){
        JSONArray metadata=container.optJSONArray("Metadata");
        JSONObject m=metadata==null?null:metadata.optJSONObject(0);
        if(m==null||!m.optString("ratingKey").equals(title.id))return;
        fetched=true;
        section=numeric(m.optString("librarySectionID",container.optString("librarySectionID")));
        String full=Title.tags(m,"Role",5);
        if(!full.isEmpty())cast=full;
        JSONArray roles=m.optJSONArray("Role");
        JSONObject lead=roles==null?null:roles.optJSONObject(0);
        if(lead!=null&&!lead.optString("tag").isEmpty()){
            actor=lead.optString("tag").trim();
            actorId=numeric(lead.optString("id"));
        }
        readExtras(m.optJSONObject("Extras"));
        readHubs(m.optJSONObject("Related"));
    }
    void readExtras(JSONObject container){
        JSONArray items=container==null?null:container.optJSONArray("Metadata");
        for(int i=0;items!=null&&i<items.length()&&extras.size()<18;i++){
            JSONObject m=items.optJSONObject(i);if(m==null)continue;
            String id=numeric(m.optString("ratingKey"));
            if(id.isEmpty()||id.equals(title.id)||!m.optString("type").equals("clip")||m.optString("title").isEmpty())continue;
            boolean duplicate=false;
            for(Title t:extras)if(t.id.equals(id)){duplicate=true;break;}
            if(duplicate)continue;
            Title clip=Title.plex(m);clip.server=title.server;
            String kind=m.optString("subtype","").toLowerCase(Locale.ROOT);
            if(kind.equals("trailer")||m.optInt("extraType")==1)kind="trailer";
            clip.feed=kind;
            if(clip.thumb.isEmpty())clip.thumb=title.art;
            clip.art=clip.thumb;
            clip.sub=Title.words(kind.isEmpty()?"Extra":kind.substring(0,1).toUpperCase(Locale.ROOT)+kind.substring(1).replace('-',' '),
                Title.time(clip.runtime));
            extras.add(clip);
        }
        extras.sort(Comparator.comparingInt(t->"trailer".equals(t.feed)?0:1));
    }
    void readHubs(JSONObject container){
        JSONArray hubs=container==null?null:container.optJSONArray("Hub");
        for(int i=0;hubs!=null&&i<hubs.length();i++){
            JSONObject hub=hubs.optJSONObject(i);if(hub==null)continue;
            String source=hub.optString("hubIdentifier","").toLowerCase(Locale.ROOT);
            boolean castHub=source.contains("actor")||source.contains("cast");
            if(castHub&&(actor.isEmpty()||!hub.optString("title").toLowerCase(Locale.ROOT).contains(actor.toLowerCase(Locale.ROOT))))continue;
            if(!castHub&&!source.isEmpty()&&!source.contains("similar")&&!source.contains("related"))continue;
            readTitles(hub.optJSONArray("Metadata"),castHub);
        }
    }
    void readTitles(JSONArray items,boolean byActor){
        ArrayList<Title> dest=byActor?actorTitles:similar;
        String targetKind=title.episode?"show":title.kind;
        for(int i=0;items!=null&&i<items.length()&&dest.size()<22;i++){
            JSONObject m=items.optJSONObject(i);
            if(m==null||!targetKind.equals(m.optString("type"))||numeric(m.optString("ratingKey")).isEmpty())continue;
            Title t=Title.plex(m);t.server=title.server;
            if(t.title.isEmpty()||t.id.equals(title.id)||t.family().equals(title.family()))continue;
            boolean duplicate=false;for(Title previous:dest)if(previous.id.equals(t.id)){duplicate=true;break;}
            if(!duplicate)dest.add(t);
        }
    }
    String actorPath(){
        if(actorId.isEmpty()||section.isEmpty()||actor.isEmpty())return "";
        return "/library/sections/"+section+"/all?type="+(title.kind.equals("movie")?1:2)+"&actor="+actorId+
            "&sort=year%3Adesc&X-Plex-Container-Start=0&X-Plex-Container-Size=22";
    }
    static boolean starring(Title t,String name){
        if(name.isEmpty()||t.cast.isEmpty())return false;
        for(String person:t.cast.split(", "))if(name.equalsIgnoreCase(person.trim()))return true;
        return false;
    }
    Title trailer(){return extras.isEmpty()||!"trailer".equals(extras.get(0).feed)?null:extras.get(0);}
}

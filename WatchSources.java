package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

/** Library IDs are only unique within a Plex server. A profile's explicit choices win. */
final class WatchSources {
    static LinkedHashMap<String,String> parse(JSONArray rows){return decode(rows,false);}
    static LinkedHashMap<String,String> restore(JSONArray rows){return decode(rows,true);}
    private static LinkedHashMap<String,String> decode(JSONArray rows,boolean local){
        LinkedHashMap<String,String> names=new LinkedHashMap<>();
        for(int i=0;rows!=null&&i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String id=row.optString("key",""),name=row.optString("title","").trim();
            if(!name.isEmpty()&&id.matches("[0-9]+")&&(local||row.optString("type").matches("movie|show|video")))names.put(id,name);
        }
        return names;
    }
    static Set<String> defaults(Map<String,String> names){
        Set<String> pair=new LinkedHashSet<>();
        boolean movies=false,shows=false;
        for(Map.Entry<String,String> entry:names.entrySet()){
            String name=entry.getValue().trim().toLowerCase(Locale.ROOT);
            if("movies".equals(name)){pair.add(entry.getKey());movies=true;}
            if("shows".equals(name)||"tv shows".equals(name)){pair.add(entry.getKey());shows=true;}
        }
        return movies&&shows?pair:new LinkedHashSet<>(names.keySet());
    }
    static ArrayList<Title> select(List<Title> source,Set<String> enabled){
        ArrayList<Title> out=new ArrayList<>();
        for(Title t:source)if(!t.section.isEmpty()&&enabled.contains(t.section))out.add(t);
        return out;
    }
    static JSONArray snapshot(Map<String,String> names)throws JSONException{
        JSONArray rows=new JSONArray();
        for(Map.Entry<String,String> row:names.entrySet())
            rows.put(new JSONObject().put("key",row.getKey()).put("title",row.getValue()));
        return rows;
    }
}

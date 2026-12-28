package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

/** Local recommendations from the linked Plex server only. Never mix global search into a movie row. */
final class HomePicks {
    static boolean mainLibrary(String name){
        if(name==null)return false;
        return name.trim().matches("(?i)movies|films");
    }
    static String movieSection(JSONArray sections){
        String first="";
        for(int i=0;i<sections.length();i++){
            JSONObject s=sections.optJSONObject(i);
            if(s==null||!"movie".equals(s.optString("type"))||!s.optString("key").matches("[0-9]+"))continue;
            if(mainLibrary(s.optString("title")))return s.optString("key");
            if(first.isEmpty())first=s.optString("key");
        }
        return first;
    }
    private static int rank(JSONObject hub){
        String type=(hub.optString("hubIdentifier","")+" "+hub.optString("title","")).toLowerCase(Locale.ROOT);
        if(type.contains("trending")||type.contains("popular")||type.contains("most watched")||type.contains("most played"))return 0;
        if(type.contains("toprated")||type.contains("top rated")||type.contains("highly rated"))return 1;
        if(type.contains("recentlyreleased")||type.contains("recently released")||type.contains("new releases"))return 2;
        return -1;
    }
    // Plex configurations differ. Ignore continue watching, collections and remote Discover links.
    static ArrayList<Title> recommended(JSONObject response,String server,String section){
        ArrayList<Title> out=new ArrayList<>();
        JSONObject container=response.optJSONObject("MediaContainer");
        JSONArray hubs=container==null?null:container.optJSONArray("Hub");
        if(hubs==null||section.isEmpty()||server.isEmpty())return out;
        Set<String> seen=new HashSet<>();
        for(int priority=0;priority<3;priority++)for(int i=0;i<hubs.length();i++){
            JSONObject hub=hubs.optJSONObject(i);
            if(hub==null||rank(hub)!=priority)continue;
            JSONArray titles=hub.optJSONArray("Metadata");
            for(int j=0;titles!=null&&j<titles.length();j++){
                JSONObject row=titles.optJSONObject(j);
                if(row==null||!"movie".equals(row.optString("type"))||!row.optString("ratingKey").matches("[0-9]+")
                        ||!section.equals(row.optString("librarySectionID",section)))continue;
                Title movie=Title.plex(row);
                if(movie.title.isEmpty()||movie.art.isEmpty()||!seen.add(movie.id))continue;
                movie.section=section;movie.server=server;out.add(movie);
                if(out.size()==32)return out;
            }
        }
        return out;
    }
    @SafeVarargs static ArrayList<Title> movies(String server,String section,Set<String> hidden,List<Title>... groups){
        ArrayList<Title> out=new ArrayList<>();
        if(server.isEmpty())return out;
        Set<String> seen=new HashSet<>();
        for(List<Title> group:groups)for(Title t:group){
            if(!t.plex()||!"movie".equals(t.kind)||t.episode||!server.equals(t.server)||t.title.isEmpty()
                    ||t.art.isEmpty()||hidden.contains(t.key())||!section.isEmpty()&&!section.equals(t.section)
                    ||!seen.add(t.family()))continue;
            out.add(t);
            if(out.size()==40)return out;
        }
        return out;
    }
    private HomePicks(){}
}

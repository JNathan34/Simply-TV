package uk.plexpoint.tvhome;

import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Public schedule classification and local Library ordering. */
final class ServiceData {
    static final List<String> CORE=Arrays.asList("Continue watching","Top picks for you","Recently added","Your apps");
    static final Pattern NETFLIX=Pattern.compile("https://(?:www\\.)?netflix\\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?title/([0-9]{5,12})/?(?:[?#].*)?");
    static String netflixId(String url){
        Matcher match=NETFLIX.matcher(url);
        return match.matches()?match.group(1):"";
    }
    static String webService(JSONObject show){
        if(show==null||show.optInt("id")<=0)return "";
        JSONObject channel=show.optJSONObject("webChannel");
        if(channel==null)return "";
        JSONObject region=channel.optJSONObject("country");
        if(region!=null&&!"GB".equals(region.optString("code")))return "";
        String name=channel.optString("name");
        if("Netflix".equals(name))return "Netflix";
        if("Prime Video".equals(name)||"Amazon Prime Video".equals(name))return "Prime Video";
        return "";
    }
    static ArrayList<Title> newest(Collection<Title> titles,Set<String> hidden){
        ArrayList<Title> out=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(Title t:titles)if(t.origin==Title.VIDEO&&!hidden.contains(t.key())&&seen.add(t.id))out.add(t);
        out.sort((a,b)->Long.compare(b.air,a.air));
        return out;
    }
}

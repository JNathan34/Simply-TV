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
    static boolean landscape(int width,int height){
        return height>0&&width>=height*1.30&&width<=height*2.85;
    }
    static String image(String url){
        return url!=null&&url.matches("https://static[.]tvmaze[.]com/uploads/images/[A-Za-z0-9_/-]+[.](jpg|jpeg|png|webp)")?url:"";
    }
    // An opaque typography file puts a second rectangle on the backdrop.
    // Only request formats that can carry a transparent title treatment.
    static String guideLogo(String url){
        return url!=null&&(url.endsWith(".png")||url.endsWith(".webp"))?image(url):"";
    }
    static String still(JSONObject episode){
        JSONObject picture=episode==null?null:episode.optJSONObject("image");
        if(picture==null)return "";
        String original=image(picture.optString("original"));
        return original.isEmpty()?image(picture.optString("medium")):original;
    }
    static String recentStill(JSONArray episodes){
        for(int i=episodes.length()-1;i>=0;i--){
            String image=still(episodes.optJSONObject(i));
            if(!image.isEmpty())return image;
        }
        return "";
    }
    // TVmaze stores show posters separately from wide backdrops. Prefer a
    // 16:9 HD background. Exclude portrait posters, strips and square artwork.
    static String art(JSONArray images,boolean logo){
        String best="";
        double quality=-Double.MAX_VALUE;
        for(int i=0;i<images.length();i++){
            JSONObject img=images.optJSONObject(i);
            if(img==null||!(logo?"typography":"background").equals(img.optString("type")))continue;
            JSONObject resolutions=img.optJSONObject("resolutions");
            JSONObject original=resolutions==null?null:resolutions.optJSONObject("original");
            if(original==null)continue;
            int w=original.optInt("width"),h=original.optInt("height");
            String url=logo?guideLogo(original.optString("url")):image(original.optString("url"));
            if(url.isEmpty()||!landscape(w,h))continue;
            double score=Math.min(1920,w)-800*Math.abs(w/(double)h-16.0/9)-(w>2800?350:0);
            if(img.optBoolean("main"))score+=25;
            if(score>quality){best=url;quality=score;}
        }
        return best;
    }
    private static String matchText(String text){
        return java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT),java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}","").replace("&"," and ").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static boolean relevant(String term,String name){
        String needle=matchText(term),title=matchText(name);
        if(needle.isEmpty()||title.isEmpty())return false;
        if(title.contains(needle))return true;
        for(String word:needle.split(" "))if(!(" "+title+" ").contains(" "+word+" "))return false;
        return true;
    }
    static String listingProvider(JSONObject show){
        String web=webService(show);
        if(!web.isEmpty())return web;
        if(show==null||show.optInt("id")<=0)return "";
        JSONObject station=show.optJSONObject("webChannel");
        if(station==null)station=show.optJSONObject("network");
        if(station==null)return "";
        JSONObject region=station.optJSONObject("country");
        if(region==null||!"GB".equals(region.optString("code")))return "";
        String name=station.optString("name");
        if(name.equals("BBC")||name.startsWith("BBC "))return "BBC iPlayer";
        if(name.startsWith("ITV"))return "ITVX";
        if(Arrays.asList("Channel 4","E4","More4","Film4").contains(name))return "Channel 4";
        return "";
    }
    static String rowName(String name){
        if("BBC iPlayer  ·  Today on the BBC".equals(name))return "BBC iPlayer";
        if("Recent releases  ·  Prime Video".equals(name))return "Prime Video";
        if("Recent releases  ·  Netflix".equals(name))return "Netflix";
        return name;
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

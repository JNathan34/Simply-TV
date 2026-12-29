package uk.plexpoint.tvhome;

import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Public schedule classification and local Library ordering. */
final class ServiceData {
    static final List<String> CORE=Collections.unmodifiableList(Arrays.asList(
        "Your apps","Continue watching","Recently added","Plex","Top picks for you"));
    // A layout made before linking Plex can be missing some or all of its rows.
    // Fill those gaps without changing the relative order of any saved rows.
    static List<String> homeOrder(List<String> saved){
        if(saved.isEmpty())return CORE;
        List<String> order=new ArrayList<>(saved);
        for(int i=1;i<=3;i++){
            String row=CORE.get(i);
            if(!order.contains(row))order.add(order.indexOf(CORE.get(i-1))+1,row);
        }
        return order;
    }
    // Verified landscape art for recurring shows with no background or
    // episode still in the guide. These are public series images, never a
    // URL supplied by a search result. Keep the downloader allowlist exact.
    private static final String NEWS="https://api-images.channel5.com/otis/images/episode/C5340360001/768x432.jpg",
        STEPBACK="https://m.media-amazon.com/images/S/pv-target-images/9cf1c544ccd4ac779335d3ee335e882f21f9bcb98762771e4978f2b63081858a._SX1080_FMjpg_.jpg",
        FOOTBALL="https://assets.aboutamazon.com/cf/d7/59f9605f41c29e343b961cc96053/about-amazon-hero-c1n00320.jpg";
    static String programmeImage(String show){
        switch(show){
            // The UK championship has its own entry with no episode stills.
            // These are the two wide backgrounds from Channel 4's Countdown.
            case "53870":return "https://static.tvmaze.com/uploads/images/original_untouched/333/834812.jpg";
            case "79168":case "79169":case "10330":case "10333":return NEWS;
            case "59591":return FOOTBALL;
            case "95317":return STEPBACK;
            default:return "";
        }
    }
    static String programmeAlternate(String show){
        return "53870".equals(show)?"https://static.tvmaze.com/uploads/images/original_untouched/320/801189.jpg":"";
    }
    static boolean publisherImage(String url){
        return NEWS.equals(url)||STEPBACK.equals(url)||FOOTBALL.equals(url);
    }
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
    static String recentStill(JSONArray episodes){return recentStill(episodes,"");}
    static String recentStill(JSONArray episodes,String skip){
        for(int i=episodes.length()-1;i>=0;i--){
            String image=still(episodes.optJSONObject(i));
            if(!image.isEmpty()&&!image.equals(skip))return image;
        }
        return "";
    }
    static int latestSeason(JSONArray seasons){
        int highest=-1,id=0;
        for(int i=0;i<seasons.length();i++){
            JSONObject row=seasons.optJSONObject(i);
            if(row==null||row.optInt("id")<=0||row.optInt("number")<=highest||row.optInt("episodeOrder",-1)==0)continue;
            highest=row.optInt("number");id=row.optInt("id");
        }
        return id;
    }
    // TVmaze stores show posters separately from wide backdrops. Prefer a
    // 16:9 HD background. Exclude portrait posters, strips and square artwork.
    static String art(JSONArray images,boolean logo){return art(images,logo,"");}
    static String art(JSONArray images,boolean logo,String skip){
        String best="";
        double quality=-Double.MAX_VALUE;
        for(int i=0;i<images.length();i++){
            JSONObject img=images.optJSONObject(i);
            if(img==null)continue;
            String type=img.optString("type");
            if(logo?!"typography".equals(type):!("background".equals(type)||"banner".equals(type)))continue;
            JSONObject resolutions=img.optJSONObject("resolutions");
            JSONObject original=resolutions==null?null:resolutions.optJSONObject("original");
            if(original==null)continue;
            int w=original.optInt("width"),h=original.optInt("height");
            String url=logo?guideLogo(original.optString("url")):image(original.optString("url"));
            if(url.isEmpty()||url.equals(skip)||!landscape(w,h)||!logo&&w<360)continue;
            double score=Math.min(1920,w)-800*Math.abs(w/(double)h-16.0/9)-(w>2800?350:0);
            if(img.optBoolean("main"))score+=25;
            if(!logo&&!"background".equals(type))score-=2100;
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
        if(service(name).equals("5"))return "5";
        return "";
    }
    static String rowName(String name){
        if("New from your subscriptions  ·  YouTube".equals(name))return "YouTube";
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
        if("Apple TV+".equals(name)||"Apple TV".equals(name))return "Apple TV";
        if("Disney+".equals(name)||"Paramount+".equals(name)||"Crunchyroll".equals(name)||
            "Tubi".equals(name)||"NOW".equals(name))return name;
        return "";
    }
    static String service(String station){
        if(station==null)return "";
        String n=station.trim().toLowerCase(Locale.ROOT);
        if(n.startsWith("bbc ")||n.equals("bbc"))return "BBC iPlayer";
        if(n.equals("itv")||n.startsWith("itv ")||n.equals("itvx")||
            n.equals("itv1")||n.equals("itv2")||n.equals("itv3")||n.equals("itv4")||n.equals("itvbe"))return "ITVX";
        switch(n){
            case "channel 4":case "more4":case "e4":case "film4":case "4seven":return "Channel 4";
            case "channel 5":case "5":case "5usa":case "5star":case "5action":return "5";
            case "amazon":case "amazon prime video":case "prime video":return "Prime Video";
            case "apple tv+":case "apple tv":return "Apple TV";
        }
        return station.trim();
    }
    static List<Title> programmes(String brand,Collection<Title> today,Collection<Title> recent,Set<String> hidden){
        ArrayList<Title> titles=new ArrayList<>();
        HashSet<String> ids=new HashSet<>();
        for(Collection<Title> source:Arrays.asList(today,recent)){
            for(Title t:source)if(t.origin==Title.GUIDE&&brand.equalsIgnoreCase(service(t.provider))&&
                    !hidden.contains(t.key())&&ids.add(t.key())){
                titles.add(t);if(titles.size()>=20)return titles;
            }
        }
        return titles;
    }
    static ArrayList<Title> newest(Collection<Title> titles,Set<String> hidden){
        ArrayList<Title> out=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(Title t:titles)if(t.origin==Title.VIDEO&&!hidden.contains(t.key())&&seen.add(t.id))out.add(t);
        out.sort((a,b)->Long.compare(b.air,a.air));
        return out;
    }
}

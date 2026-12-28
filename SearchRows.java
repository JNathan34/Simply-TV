package uk.plexpoint.tvhome;

import java.util.*;

/** A result belongs to its provider. Two services may have a title of the same name. */
final class SearchRows {
    static final String PLEX="Plex",YOUTUBE="YouTube",CHANNELS="YouTube channels",
        PRIME="Prime Video",NETFLIX="Netflix",BBC="BBC iPlayer",ITV="ITVX",FOUR="Channel 4",
        FIVE="5",LIVE="Live TV",APPS="Apps",SPOTIFY="Spotify";
    static final List<String> ORDER=Arrays.asList(PLEX,YOUTUBE,CHANNELS,PRIME,NETFLIX,BBC,ITV,FOUR,FIVE,LIVE,SPOTIFY,APPS);
    // Exact commands only. Don't redirect a title just because it contains a service name.
    static String command(String phrase){
        String q=query(phrase).toLowerCase(Locale.UK).replace("’","").replace("'","")
            .replaceFirst("[?.!]$","").replaceFirst("^what is ","whats ").replaceFirst("^show me ","");
        switch(q){
            case "whats new on plex":case "new on plex":case "recently added on plex":return "Recently added";
            case "whats new on youtube":case "new on youtube":return YOUTUBE;
            case "continue watching":case "continue watching on plex":return "Continue watching";
            case "my apps":case "open my apps":return "Your apps";
            default:return "";
        }
    }

    static String group(Title t){
        switch(t.origin){
            case Title.PLEX:return PLEX;
            case Title.VIDEO:return YOUTUBE;
            case Title.CHANNEL:return CHANNELS;
            case Title.APP:return APPS;
            case Title.SHORTCUT:return t.id.startsWith("music-result:")?SPOTIFY:"";
            case Title.GUIDE:
                String name=t.provider.trim().toLowerCase(Locale.ROOT);
                if(name.equals("netflix"))return NETFLIX;
                if(name.equals("prime video")||name.equals("amazon"))return PRIME;
                if(name.startsWith("bbc"))return BBC;
                if(name.startsWith("itv"))return ITV;
                if(name.equals("channel 4")||name.equals("e4")||name.equals("more4")||name.equals("film4"))return FOUR;
                if(ServiceData.service(name).equals(FIVE))return FIVE;
                return LIVE;
            default:return "";
        }
    }
    static String query(String text){
        if(text==null)return "";
        String s=text.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();
        if(s.length()<=96)return s;
        return s.substring(0,Character.isHighSurrogate(s.charAt(95))?95:96).trim();
    }
    static boolean spotifyLink(String link){
        return link!=null&&link.length()<128&&(
            link.matches("spotify:(artist|album|track|playlist|episode|show):[A-Za-z0-9]{22}")||
            link.matches("https://open[.]spotify[.]com/(artist|album|track|playlist|episode|show)/[A-Za-z0-9]{22}"));
    }
    static int rank(Title t,String needle){
        String name=t.family();
        if(name.equals(needle))return 0;
        if(name.startsWith(needle))return 1;
        return name.contains(needle)?2:3;
    }
    @SafeVarargs
    static LinkedHashMap<String,List<Title>> group(String term,Set<String> enabled,List<Title>... sources){
        String q=query(term).toLowerCase(Locale.ROOT);
        LinkedHashMap<String,List<Title>> result=new LinkedHashMap<>();
        if(q.isEmpty())return result;
        HashMap<String,List<Title>> bySource=new HashMap<>();
        HashSet<String> seen=new HashSet<>();
        for(List<Title> source:sources)for(Title t:source){
            if(t==null||t.title.isEmpty())continue;
            String name=group(t);
            if(!enabled.contains(name)||!seen.add(name+"|"+t.key()))continue;
            bySource.computeIfAbsent(name,k->new ArrayList<>()).add(t);
        }
        for(String name:ORDER){
            List<Title> hits=bySource.get(name);
            if(hits==null||hits.isEmpty())continue;
            // Keep the provider's order for equally relevant items.
            hits.sort(Comparator.comparingInt(t->rank(t,q)));
            result.put(name,hits);
        }
        return result;
    }
    private SearchRows(){}
}

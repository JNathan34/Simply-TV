package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

public final class LayoutBackupCheck {
    static final String A="local.ownerA.",B="local.ownerB.";
    static final long TIME=1800000000000L;
    static void check(boolean pass,String what){if(!pass)throw new AssertionError(what);}
    static void reject(JSONObject file,String name)throws Exception{
        try{LayoutData.decode(file,A);throw new AssertionError("Accepted "+name);}catch(JSONException good){}
    }
    static void corrupt(String key,Object value)throws Exception{
        JSONObject invalid=LayoutData.capture(Collections.emptyMap(),A,false,TIME);
        invalid.getJSONObject("layout").put(key,value);
        reject(invalid,key);
    }
    public static void main(String[] args)throws Exception{
        Map<String,Object> prefs=new HashMap<>();
        String forbidden="private_value_must_never_appear";
        for(String name:new String[]{"deviceAuth","identity.active","identity.profiles","account","wifiPassword",
                A+"layout.grant",A+"yt.grant",A+"yt.hidden",A+"yt.opened",A+"queries",A+"saved",A+"pin",A+"likes",A+"hidden",
                A+"plex.account",A+"plex.client",A+"plex.viewer",A+"plex.name",A+"plex.player",
                A+"watchSections.server",B+"plex.account",B+"youtubePicks",B+"appOrder",B+"fav",B+"homeUnpinned",
                "appOrder","fav","homeUnpinned",A+"appsHidden",A+"quick.tiles",
                A+"layout.revision",B+"compactOrder",B+"libraryHidden","profile.pin","appToken"}){
            prefs.put(name,forbidden);
            check(!LayoutData.watches(name,A),"unexpected watched field "+name);
        }
        prefs.put(A+"fav","com.mobileiq.demand5,com.amazon.audiohome,com.mobileiq.demand5,com.spotify.tv.android");
        prefs.put(A+"appOrder","com.spotify.tv.android,com.mobileiq.demand5");
        prefs.put(A+"homeUnpinned",new HashSet<>(Arrays.asList("com.example.app","com.amazon.shoptv.client")));
        prefs.put(A+"compactHidden",new HashSet<>(Arrays.asList("Your apps","Top picks for you")));
        prefs.put(A+"libraryOrder",new JSONArray(Arrays.asList("YouTube","Spotify","BBC iPlayer")).toString());
        prefs.put(A+"libraryHidden",Collections.singleton("Trending on YouTube"));
        prefs.put(A+"paper",7);prefs.put(A+"paperDelay",60);prefs.put(A+"paperBrightness",0);
        prefs.put(A+"landing",Navigation.LIBRARY);prefs.put(A+"topTabs",0);
        prefs.put("youtubePicks",true);prefs.put(A+"youtubePicks",false);
        String encoded=LayoutData.capture(prefs,A,true,TIME).toString();
        check(!new JSONObject(encoded).getJSONObject("layout").getBoolean("youtubePicks"),"use active profile picks");
        check(LayoutData.capture(prefs,"local.fresh.",true,TIME).getJSONObject("layout").getBoolean("youtubePicks"),"do not read another profile's preference");
        Map<String,Object> videoSettings=LayoutData.decode(new JSONObject(encoded),B);
        check(Boolean.FALSE.equals(videoSettings.get(B+"youtubePicks"))&&!videoSettings.containsKey("youtubePicks"),"restore per viewer");
        check(!encoded.contains(forbidden)&&!encoded.contains(A)&&!encoded.contains(B),"private data in layout");
        check(!encoded.contains("com.amazon.audiohome")&&!encoded.contains("shoptv"),"system surface leaked");
        Map<String,Object> restored=LayoutData.decode(new JSONObject(encoded),B);
        for(String k:restored.keySet())check(LayoutData.watches(k,B)&&!k.startsWith(A),"wrong profile");
        check(restored.get(B+"fav").equals("com.mobileiq.demand5,com.spotify.tv.android"),"favourites");
        check(restored.get(B+"appOrder").equals(prefs.get(A+"appOrder")),"app order");
        check(restored.get(B+"homeUnpinned").equals(Collections.singleton("com.example.app")),"unpinned apps");
        JSONObject legacy=new JSONObject(encoded);
        JSONObject old=legacy.getJSONObject("layout");
        old.put("hiddenApps",old.remove("homeUnpinned"));
        check(LayoutData.decode(legacy,B).get(B+"homeUnpinned").equals(Collections.emptySet()),"discard obsolete hidden apps");
        JSONObject next=new JSONObject(encoded);
        next.getJSONObject("layout").put("homeUnpinned",new JSONArray());
        old.getJSONArray("compactHidden").put("New on YouTube");
        next.getJSONObject("layout").getJSONArray("appOrder").put("com.amazon.cloud9");
        check(LayoutData.migrated(legacy,next,B),"old defaults with extra installed apps");
        check(!LayoutData.migrated(legacy,new JSONObject(next.toString()).put("saved",TIME+1),B),"other save time");
        check(!LayoutData.migrated(legacy,new JSONObject(encoded),B),"preserve explicit unpins");
        check(!LayoutData.migrated(next,next,B),"only older layouts");
        next.getJSONObject("layout").put("paper",2);
        check(!LayoutData.migrated(legacy,next,B),"another wallpaper");
        next.getJSONObject("layout").put("paper",7).put("fav",new JSONArray().put("com.spotify.tv.android"));
        check(!LayoutData.migrated(legacy,next,B),"favourite removed");
        check(restored.get(B+"compactHidden").equals(Collections.singleton("Top picks for you")),"required apps row");
        check(restored.get(B+"libraryOrder").equals(prefs.get(A+"libraryOrder")),"library order");
        check(restored.get(B+"libraryHidden").equals(prefs.get(A+"libraryHidden")),"hidden library row");
        check(restored.get(B+"landing").equals(Navigation.FOR_YOU),"hidden landing fallback");
        check(restored.get(B+"clock12").equals(true)&&restored.get(B+"paperBrightness").equals(0),"appearance");
        check(!LayoutData.watches("paper",A)&&!LayoutData.watches(B+"simpleMode",A)&&
            !LayoutData.watches(A+"session.after",A)&&!LayoutData.watches(A+"weatherEnabled",A),"non-portable or other profile");
        Map<String,Object> separate=new HashMap<>(prefs);
        separate.put(A+"appsSelected",Collections.singleton("com.spotify.tv.android"));
        separate.put(A+"simpleMode",true);separate.put(A+"recentApps",true);
        separate.put(B+"appsSelected",Collections.singleton("org.other.app"));
        JSONObject owned=LayoutData.capture(separate,A,false,TIME);
        check(!owned.toString().contains("org.other.app")&&!owned.toString().contains("com.mobileiq"),"other apps in backup");
        Map<String,Object> copy=LayoutData.decode(owned,B);
        check(copy.get(B+"simpleMode").equals(true)&&copy.get(B+"recentApps").equals(true),"restore viewer preferences");
        check(copy.get(B+"appsSelected").equals(separate.get(A+"appsSelected")),"restore chosen apps");
        separate.put(A+"appsSelected",Collections.emptySet());
        check(LayoutData.decode(LayoutData.capture(separate,A,true,TIME),B).get(B+"appsSelected").equals(Collections.emptySet()),"empty selection survives restore");
        JSONObject original=new JSONObject(encoded);
        original.getJSONObject("layout").remove("simpleMode");original.getJSONObject("layout").remove("recentApps");
        copy=LayoutData.decode(original,B);
        check(copy.get(B+"paper").equals(7)&&!copy.containsKey(B+"appsSelected")&&
            ((Set<?>)copy.get(B+"libraryHidden")).contains("Spotify"),"original layout remains portable");
        int combinations=0;
        for(int mask=0;mask<=Navigation.MASK;mask++){
            if(!Navigation.valid(mask))continue;
            Navigation nav=new Navigation();nav.restore(mask);
            prefs.put(A+"topTabs",nav.flags);
            for(int landing=1;landing<=6;landing++){
                combinations++;
                prefs.put(A+"landing",landing);
                restored=LayoutData.decode(LayoutData.capture(prefs,A,true,TIME),B);
                check(restored.get(B+"landing").equals(nav.landing(landing)),"inconsistent tabs");
            }
        }
        for(String key:new String[]{"identity.name","prefix","yt.grant","pin","layout.grant"})corrupt(key,"x");
        corrupt("paper",8);corrupt("paper",-1);corrupt("paperBrightness",11);corrupt("paperDelay",4);
        corrupt("paperTime",5);corrupt("landing",7);corrupt("topTabs",36);corrupt("topTabs",1);corrupt("clock","true");
        corrupt("fav",new JSONArray().put("../test"));corrupt("homeUnpinned",new JSONArray().put(false));
        corrupt("libraryOrder",new JSONArray().put("test\nrow"));
        corrupt("compactOrder",new JSONArray().put(String.join("",Collections.nCopies(181,"x"))));
        reject(new JSONObject(encoded).put("format",2),"future format");
        reject(new JSONObject(encoded).put("saved",-1),"bad date");
        reject(new JSONObject(encoded).put("pin","1234"),"extra key");
        for(String id:new String[]{"com.amazon.shoptv.firetv.client","com.amazon.shoptv.client",
            "com.amazon.firetv.troubleshooting","com.amazon.audiohome","com.amazon.dummy.music",
            "com.amazon.minitv.android.app","com.amazon.gamehub"})check(StoreData.systemShortcut(id),id);
        for(String id:new String[]{"com.amazon.bueller.music","com.amazon.tv.livetv","com.amazon.firebat",
            "com.mobileiq.demand5","com.channel4.ondemand","com.amazon.cloud9","com.amazon.spiderpork",
            "example.com.amazon.audiohome","com.amazon.gamehub.games"})
            check(!StoreData.systemShortcut(id),id);
        check(combinations==288,"48 tab layouts times six home destinations");
        System.out.println("Layout privacy, "+combinations+" tab destinations, restore validation and app filtering passed.");
    }
}

package uk.plexpoint.tvhome;

import java.net.URLEncoder;
import java.util.*;
import org.json.*;

/** Optional programme lookup. Only an explicit submit sends a title to TVmaze. */
final class GuideSearch {
    private final Home h;
    final ArrayList<Title> results=new ArrayList<>();
    private volatile int generation;
    private int lastRequest=-1;
    boolean busy;
    String state="idle";
    GuideSearch(Home home){h=home;}
    boolean enabled(){return h.pref.getBoolean(h.discover.local("searchGuide"),false);}
    void toggle(){
        h.pref.edit().putBoolean(h.discover.local("searchGuide"),!enabled()).apply();
        clear();
        if(h.page==Home.SEARCH)h.finder.rebuild();
    }
    void clear(){
        generation++;lastRequest=-1;busy=false;results.clear();state="idle";
    }
    void submit(String term,int request){
        if(term.length()<2||request==lastRequest||!enabled()||!h.updates.production()||h.discover.io.isShutdown())return;
        if(!h.services.enabled(Home.NETFLIX)&&!h.services.enabled(Home.PRIME)&&
            !h.services.shown(Home.BBC)&&!h.services.broadcaster("ITV1")&&
            !h.services.broadcaster("Channel 4")&&!h.services.broadcaster("Channel 5"))return;
        lastRequest=request;
        final int serial=++generation;
        busy=true;state="searching";
        h.discover.io.execute(()->{
            ArrayList<Title> items=new ArrayList<>();
            boolean ok=false;
            try{
                if(serial!=generation)return;
                String url="https://api.tvmaze.com/search/shows?q="+URLEncoder.encode(term,"UTF-8");
                JSONArray matches=new JSONArray(h.discover.get(url,1200000));
                for(int i=0;i<matches.length()&&i<15;i++){
                    JSONObject entry=matches.optJSONObject(i);
                    JSONObject show=entry==null?null:entry.optJSONObject("show");
                    String service=ServiceData.listingProvider(show);
                    if(service.isEmpty()||!ServiceData.relevant(term,show.optString("name")))continue;
                    Title t=Title.tv(show,null);
                    t.provider=service;t.sub=Title.words(t.year,t.provider,t.genre);
                    if("Netflix".equals(service))t.streamId=ServiceData.netflixId(show.optString("officialSite",""));
                    items.add(t);
                }
                ok=true;
            }catch(Exception ignored){}
            final boolean complete=ok;
            h.handler.post(()->{
                if(h.isDestroyed()||serial!=generation)return;
                busy=false;
                if(!enabled()||!h.finder.valid(term,request)){lastRequest=-1;state="idle";return;}
                if(!complete){lastRequest=-1;state="unavailable";h.refresh();return;}
                state="ok";results.clear();
                for(Title t:items){
                    String id=h.guideApp(t.provider);
                    if(!Home.LIVE.equals(id)&&h.services.shown(id)&&!h.catalog.hidden.contains(t.key()))results.add(t);
                }
                h.finder.rebuild();h.refresh();
            });
        });
    }
}

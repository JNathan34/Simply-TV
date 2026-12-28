package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** D-pad keyboard with on-device matching and a debounced search of the connected library. */
final class Finder {
    static final int NAV=0,KEYS=1,TOOLS=2,RESULTS=3,RECENT=4,FIELD=5;
    static final String[] SERVICES={"Google","YouTube","Spotify"};
    final TvKeys keys=new TvKeys();
    final Home h;
    int area,tool,pos,request;
    int service,recent;
    float scroll;
    String query="";
    boolean waiting,appOnly;
    ArrayList<Title> list=new ArrayList<>(),remote=new ArrayList<>();
    final Runnable submit;
    Finder(Home home){
        h=home;
        submit=()->{if(!appOnly&&h.page==SEARCH&&!query.isEmpty())h.lib.search(query,request);};
    }
    Title current(){return area==RESULTS&&!list.isEmpty()?list.get(clamp(pos,list.size())):null;}
    void clear(){
        h.handler.removeCallbacks(submit);request++;waiting=false;query="";list.clear();remote.clear();
        keys.reset();appOnly=false;tool=service=recent=pos=0;scroll=0;area=NAV;
        if(h.page==SEARCH)rebuild();
    }
    void leave(){if(appOnly){clear();return;}area=NAV;h.handler.removeCallbacks(submit);request++;waiting=false;}
    boolean keyboard(){return area==KEYS||area==TOOLS;}
    void enter(){area=FIELD;rebuild();if(!query.isEmpty())search();h.refresh();}
    int recentCount(){return !appOnly&&query.isEmpty()?Math.min(5,h.catalog.queries.size()):0;}
    void exitAppSearch(){
        h.selectPage(APPS);
        for(int i=0;i<h.catalog.rails.size();i++)
            if(h.catalog.rails.get(i).style==Catalog.Rail.COMMANDS){h.row=i+1;break;}
        h.screen.reconcile();h.refresh();
    }
    void rebuild(){
        if(appOnly){
            LinkedHashSet<String> order=new LinkedHashSet<>(h.fav);order.addAll(h.all.keySet());
            list=h.catalog.appList(order);
            String q=query.trim().toLowerCase(Locale.ROOT).replace(" ","");
            list.removeIf(t->!t.family().replace(" ","").contains(q));
        }else if(query.isEmpty()){
            list=h.catalog.combine(12,true,h.lib.resume,h.lib.movies,h.lib.shows,h.tube.uploads,h.discover.videos(),h.discover.programmesNow());
        }else list=h.catalog.matches(query,remote);
        pos=clamp(pos,list.size());if(area==RESULTS&&list.isEmpty())area=FIELD;
        if(area==RECENT&&recentCount()==0)area=FIELD;recent=clamp(recent,recentCount());
        tool=clamp(tool,toolCount());
    }
    void results(String q,int id,ArrayList<Title> titles){
        if(appOnly||!query.equals(q)||request!=id||h.page!=SEARCH)return;
        remote=titles;waiting=false;rebuild();h.refresh();
    }
    void search(){
        h.handler.removeCallbacks(submit);
        waiting=false;request++;pos=0;remote.clear();scroll=0;
        String q=query.trim();
        if(!appOnly&&q.length()>=2&&h.lib.linked()&&h.lib.base!=null){waiting=true;h.handler.postDelayed(submit,390);}
        rebuild();h.refresh();
    }
    void type(int cp){
        area=KEYS;keys.type(cp);syncText();
    }
    void syncText(){
        if(!query.equals(keys.query)){query=keys.query;search();}
        h.refresh();
    }
    void commitKey(boolean hold){
        if(keys.press(hold))activate(service);
        else syncText();
    }
    int toolCount(){return SERVICES.length;}
    void activate(int n){
        if(appOnly){
            if(!list.isEmpty()){area=RESULTS;pos=0;}
            h.refresh();return;
        }
        service=tool=clamp(n,toolCount());
        String q=query.trim();
        if(q.isEmpty()){area=KEYS;h.refresh();return;}
        h.catalog.searchHistory(q);
        if(n==0)h.googleSearch(q);
        if(n==1)h.youtube(q);
        if(n==2)h.spotify(q);
    }
    void key(int key){
        if(key==BACK){
            if(area!=FIELD){area=FIELD;tool=service;return;}
            if(appOnly){exitAppSearch();return;}
            area=NAV;return;
        }
        if(area==FIELD){
            if(key==OK){area=KEYS;tool=service;return;}
            if(key==UP){if(appOnly)exitAppSearch();else area=NAV;return;}
            if(key==DOWN)area=recentCount()>0?RECENT:list.isEmpty()?FIELD:RESULTS;
        }else if(area==KEYS){
            if(key==LEFT||key==RIGHT)keys.horizontal(key==LEFT?-1:1);
            if(key==UP&&keys.row==0){area=appOnly?FIELD:TOOLS;tool=service;return;}
            if(key==UP||key==DOWN)keys.vertical(key==UP?-1:1);
            if(key==OK)commitKey(false);
        }else if(area==TOOLS){
            if(key==LEFT||key==RIGHT)tool=clamp(tool+(key==RIGHT?1:-1),toolCount());
            if(key==UP)area=FIELD;
            if(key==DOWN){area=KEYS;service=tool;}
            if(key==OK)activate(tool);
        }else if(area==RESULTS){
            if(key==UP)area=recentCount()>0?RECENT:FIELD;
            if(key==LEFT||key==RIGHT)pos=clamp(pos+(key==LEFT?-1:1),list.size());
            if(key==OK&&current()!=null){
                if(!appOnly&&!query.trim().isEmpty())h.catalog.searchHistory(query.trim());
                h.showDetail(current());
            }
        }else if(area==RECENT){
            if(key==UP)area=FIELD;
            if(key==DOWN&&!list.isEmpty())area=RESULTS;
            if(key==LEFT||key==RIGHT)recent=clamp(recent+(key==LEFT?-1:1),recentCount());
            if(key==OK&&recent<recentCount()){keys.set(h.catalog.queries.get(recent));area=KEYS;syncText();}
        }
    }
}

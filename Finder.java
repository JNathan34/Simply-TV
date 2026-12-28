package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** D-pad keyboard with on-device matching and a debounced search of the connected library. */
final class Finder {
    static final int NAV=0,KEYS=1,TOOLS=2,RESULTS=3,RECENT=4,FIELD=5;
    static final String[] SERVICES={"Google","YouTube","Spotify"};
    final TvKeys keys=new TvKeys();
    final Home h;
    int area,tool,pos,request,shelf;
    final ArrayList<Catalog.Rail> browse=new ArrayList<>();
    final Map<String,List<Title>> grouped=new LinkedHashMap<>();
    final Map<String,Title> covers=new HashMap<>();
    String category="";
    float lift;
    long typingAt;
    void openKeyboard(){area=KEYS;typingAt=android.os.SystemClock.uptimeMillis();}
    boolean exploring(){return !appOnly&&query.isEmpty()&&!keyboard();}
    Title cover(Title t){return covers.get(t.title);}
    void add(String name,List<Title> items,int style){
        if(!items.isEmpty())browse.add(new Catalog.Rail(name,items,style));
    }
    void categories(){
        List<Title> all=h.catalog.combine(200,true,h.lib.rated,h.lib.movies,h.lib.shows,h.lib.recent,h.discover.programmesNow());
        grouped.clear();covers.clear();
        for(Title t:all)for(String genre:t.genres()){
            if(genre.trim().isEmpty())continue;
            grouped.computeIfAbsent(genre,id->new ArrayList<>()).add(t);
        }
        List<String> genres=new ArrayList<>(grouped.keySet());
        genres.sort((a,b)->Integer.compare(grouped.get(b).size(),grouped.get(a).size()));
        ArrayList<Title> tiles=new ArrayList<>();
        Set<String> art=new HashSet<>();
        for(String genre:genres){
            List<Title> items=grouped.get(genre);
            Title cover=items.get(0);
            for(Title t:items)if(!t.art.isEmpty()&&!art.contains(t.art)){cover=t;break;}
            if(art.contains(cover.art)&&items.size()<2)continue;
            art.add(cover.art);covers.put(genre,cover);
            tiles.add(new Title(Title.SHORTCUT,"genre",genre));
            if(tiles.size()>=14)break;
        }
        if(!category.isEmpty()&&!grouped.containsKey(category))category="";
        if(!category.isEmpty())add(category,grouped.get(category),Catalog.Rail.WIDE);
        else add("Explore by genre",tiles,Catalog.Rail.CATEGORIES);
    }
    void shelves(){
        List<Catalog.Rail> old=new ArrayList<>(browse);browse.clear();
        if(!query.isEmpty()||appOnly){shelf=0;category="";lift=0;return;}
        categories();
        if(category.isEmpty()){
            add("Suggestions for you",list,Catalog.Rail.WIDE);
            add("On YouTube",h.catalog.combine(18,true,h.tube.uploads,h.discover.videos()),Catalog.Rail.WIDE);
            add("On TV today",h.catalog.combine(18,true,h.discover.programmesNow()),Catalog.Rail.SMALL);
            Set<String> suggested=new HashSet<>();
            for(Title title:list)suggested.add(title.family());
            List<Title> added=h.catalog.combine(32,false,h.lib.recent);
            added.removeIf(title->suggested.contains(title.family()));
            add("Recently added",added,Catalog.Rail.WIDE);
            add("Your apps",h.catalog.appList(h.fav),Catalog.Rail.APPS);
        }
        for(Catalog.Rail r:browse)for(Catalog.Rail prev:old)if(r.name.equals(prev.name)){
            r.pos=clamp(prev.pos,r.list.size());r.track=prev.track;
        }
        shelf=clamp(shelf,browse.size());
    }
    Catalog.Rail active(){return browse.isEmpty()?null:browse.get(clamp(shelf,browse.size()));}
    void browseKey(int key){
        Catalog.Rail r=active();if(r==null){area=FIELD;return;}
        if(key==UP&&shelf==0){if(!category.isEmpty()){returnFromCategory();return;}area=recentCount()>0?RECENT:FIELD;}
        else if(key==UP||key==DOWN)shelf=clamp(shelf+(key==UP?-1:1),browse.size());
        else if(key==LEFT||key==RIGHT)r.pos=clamp(r.pos+(key==RIGHT?1:-1),r.list.size());
        else if(key==OK&&r.item()!=null){
            if(r.style==Catalog.Rail.CATEGORIES){category=r.item().title;shelf=0;shelves();lift=0;}
            else h.showDetail(r.item());
        }
    }
    void returnFromCategory(){
        String old=category;category="";shelf=0;shelves();lift=0;
        Catalog.Rail r=active();
        if(r!=null)for(int i=0;i<r.list.size();i++)if(old.equals(r.list.get(i).title))r.pos=i;
    }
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
    Title current(){
        if(area!=RESULTS)return null;
        if(exploring())return active()==null||active().style==Catalog.Rail.CATEGORIES?null:active().item();
        return list.isEmpty()?null:list.get(clamp(pos,list.size()));
    }
    void clear(){
        h.handler.removeCallbacks(submit);request++;waiting=false;query="";list.clear();remote.clear();
        keys.reset();browse.clear();covers.clear();grouped.clear();category="";shelf=0;lift=0;appOnly=false;tool=service=recent=pos=0;scroll=0;area=NAV;
        if(h.page==SEARCH)rebuild();
    }
    void leave(){if(appOnly){clear();return;}area=NAV;h.handler.removeCallbacks(submit);request++;waiting=false;}
    boolean keyboard(){return area==KEYS||area==TOOLS;}
    void enter(){area=FIELD;rebuild();if(!query.isEmpty())search();h.refresh();}
    int recentCount(){return category.isEmpty()&&!appOnly&&query.isEmpty()?Math.min(5,h.catalog.queries.size()):0;}
    void exitAppSearch(){
        h.selectPage(APPS);
        for(int i=0;i<h.catalog.rails.size();i++)
            if(h.catalog.rails.get(i).style==Catalog.Rail.CATEGORIES){h.row=i+1;break;}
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
        shelves();
        pos=clamp(pos,list.size());if(area==RESULTS&&list.isEmpty()&&browse.isEmpty())area=FIELD;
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
        if(area!=KEYS)openKeyboard();keys.type(cp);syncText();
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
            if(!category.isEmpty()){returnFromCategory();area=RESULTS;return;}
            if(area!=FIELD){area=FIELD;tool=service;shelf=0;return;}
            if(appOnly){exitAppSearch();return;}
            area=NAV;return;
        }
        if(area==FIELD){
            if(key==OK){openKeyboard();tool=service;return;}
            if(key==UP){if(appOnly)exitAppSearch();else area=NAV;return;}
            if(key==DOWN)area=recentCount()>0?RECENT:list.isEmpty()&&browse.isEmpty()?FIELD:RESULTS;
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
            if(exploring()){browseKey(key);return;}
            if(key==UP)area=recentCount()>0?RECENT:FIELD;
            if(key==LEFT||key==RIGHT)pos=clamp(pos+(key==LEFT?-1:1),list.size());
            if(key==OK&&current()!=null){
                if(!appOnly&&!query.trim().isEmpty())h.catalog.searchHistory(query.trim());
                h.showDetail(current());
            }
        }else if(area==RECENT){
            if(key==UP)area=FIELD;
            if(key==DOWN&&(!browse.isEmpty()||!list.isEmpty()))area=RESULTS;
            if(key==LEFT||key==RIGHT)recent=clamp(recent+(key==LEFT?-1:1),recentCount());
            if(key==OK&&recent<recentCount()){keys.set(h.catalog.queries.get(recent));openKeyboard();syncText();}
        }
    }
}

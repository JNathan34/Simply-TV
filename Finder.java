package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/** D-pad keyboard with on-device matching and a debounced search of the connected library. */
final class Finder {
    static final int NAV=0,KEYS=1,PREVIEW=2,RESULTS=3,RECENT=4,FIELD=5,VOICE=6,CLEAR=7;
    final TvKeys keys=new TvKeys();
    final Home h;
    final GuideSearch listings;
    int area,preview,request,shelf,recent;
    boolean waiting,youtubeBusy,submitted,focusWhenReady,queued;
    String query="",videoIssue="";
    ArrayList<Title> list=new ArrayList<>(),remote=new ArrayList<>(),youtube=new ArrayList<>();
    final ArrayList<Title> music=new ArrayList<>();
    final ArrayList<Catalog.Rail> browse=new ArrayList<>();
    final Map<String,List<Title>> grouped=new LinkedHashMap<>();
    final Map<String,Title> covers=new HashMap<>();
    String category="";
    float lift;
    long typingAt;
    void openKeyboard(){area=KEYS;typingAt=android.os.SystemClock.uptimeMillis();}
    boolean keyboard(){return area==KEYS||area==PREVIEW;}
    Title cover(Title t){return covers.get(t.title);}
    void add(String name,List<Title> items,int style){
        items=h.profileApps.filter(items);
        if(!items.isEmpty())browse.add(new Catalog.Rail(name,items,style));
    }
    void categories(){
        if(!category.isEmpty()){
            Catalog.Rail requested=h.catalog.editable.get(category);
            if(requested!=null&&requested.title()){
                add(category,requested.list,requested.style);
                return;
            }
        }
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
    boolean canYouTube(){
        return h.tube.visible()&&h.services.shown(YOUTUBE)&&h.pref.contains("nativeSearch")&&h.updates.production();
    }
    private void matches(){
        category="";
        Set<String> enabled=new HashSet<>();
        enabled.add(SearchRows.APPS);
        if(h.lib.linked()&&(h.services.shown(PLEX)||h.services.shown(PLEZY)))enabled.add(SearchRows.PLEX);
        if(h.tube.visible()&&h.services.shown(YOUTUBE)){enabled.add(SearchRows.YOUTUBE);enabled.add(SearchRows.CHANNELS);}
        if(h.services.enabled(PRIME))enabled.add(SearchRows.PRIME);
        if(h.services.enabled(NETFLIX))enabled.add(SearchRows.NETFLIX);
        if(h.services.shown(BBC))enabled.add(SearchRows.BBC);
        if(h.services.broadcaster("ITV1"))enabled.add(SearchRows.ITV);
        if(h.services.broadcaster("Channel 4"))enabled.add(SearchRows.FOUR);
        if(h.services.broadcaster("Channel 5"))enabled.add(SearchRows.FIVE);
        if(h.services.shown(LIVE))enabled.add(SearchRows.LIVE);
        if(h.services.shown(SPOTIFY))enabled.add(SearchRows.SPOTIFY);
        ArrayList<Title> local=h.catalog.matches(query,remote);
        for(Title t:local)if(t.origin==Title.GUIDE&&!enabled.contains(SearchRows.group(t))&&
            !SearchRows.group(t).equals(SearchRows.NETFLIX)&&!SearchRows.group(t).equals(SearchRows.PRIME)&&enabled.contains(SearchRows.LIVE)){
            // A channel without its own player can still open the device's live guide.
            enabled.add(SearchRows.group(t));
        }
        list.clear();
        for(Map.Entry<String,List<Title>> row:SearchRows.group(query,enabled,local,youtube,music,listings.results).entrySet()){
            String name=row.getKey();
            int style=name.equals(SearchRows.APPS)?Catalog.Rail.APPS:name.equals(SearchRows.CHANNELS)?Catalog.Rail.CHANNELS:
                name.equals(SearchRows.SPOTIFY)?Catalog.Rail.MUSIC:Catalog.Rail.WIDE;
            List<Title> visible=h.profileApps.filter(row.getValue());
            if(visible.isEmpty())continue;
            browse.add(new Catalog.Rail(name,visible,style));list.addAll(visible);
        }
    }
    void shelves(){
        Catalog.Rail before=area==RESULTS?active():null;
        List<Catalog.Rail> old=new ArrayList<>(browse);browse.clear();
        if(!query.isEmpty())matches();
        else categories();
        if(query.isEmpty()&&category.isEmpty()){
            add("Suggestions for you",list,Catalog.Rail.WIDE);
            if(h.tube.visible())add("On YouTube",h.catalog.combine(18,true,h.tube.uploads,h.discover.videos()),Catalog.Rail.WIDE);
            add("On TV today",h.catalog.combine(18,true,h.discover.programmesNow()),Catalog.Rail.SMALL);
            Set<String> suggested=new HashSet<>();
            for(Title title:list)suggested.add(title.family());
            List<Title> added=h.catalog.combine(32,false,h.lib.recent);
            added.removeIf(title->suggested.contains(title.family()));
            add("Recently added",added,Catalog.Rail.WIDE);
        }
        for(Catalog.Rail r:browse)for(Catalog.Rail prev:old)if(r.name.equals(prev.name)){
            r.pos=clamp(prev.pos,r.list.size());r.track=prev.track;
            if(prev==before){
                shelf=browse.indexOf(r);
                if(prev.item()!=null)for(int i=0;i<r.list.size();i++)if(prev.item().key().equals(r.list.get(i).key())){r.pos=i;break;}
            }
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
            else open(r.item());
        }
        if((key==UP||key==DOWN)&&(area!=RESULTS||r!=active()))r.rewind();
    }
    void returnFromCategory(){
        String old=category;category="";shelf=0;shelves();lift=0;
        Catalog.Rail r=active();
        if(r!=null)for(int i=0;i<r.list.size();i++)if(old.equals(r.list.get(i).title))r.pos=i;
    }
    final Runnable timeout,submit;
    Finder(Home home){
        h=home;listings=new GuideSearch(h);
        timeout=()->{
            if(waiting){waiting=queued=false;rebuild();h.refresh();}
        };
        submit=()->{queued=false;if(h.page==SEARCH&&!query.isEmpty()&&waiting){h.handler.postDelayed(timeout,19000);h.lib.search(query,request);}};
    }
    void open(Title t){
        if(!query.trim().isEmpty())h.catalog.searchHistory(query.trim());
        if(t.id.startsWith("music-result:")&&t.origin==Title.SHORTCUT)h.spotifySearch.play(t);
        else h.showDetail(t);
    }
    Title current(){
        if(area!=RESULTS||active()==null||active().style==Catalog.Rail.CATEGORIES)return null;
        return active().item();
    }
    void clear(){
        leave();h.handler.removeCallbacks(timeout);h.spotifySearch.cancel();listings.clear();
        request++;queued=waiting=youtubeBusy=submitted=false;videoIssue="";
        query="";list.clear();remote.clear();youtube.clear();music.clear();
        keys.reset();browse.clear();covers.clear();grouped.clear();category="";shelf=preview=recent=0;lift=0;
        if(h.page==SEARCH)rebuild();
    }
    // Focus may go to the tabs and back without changing a single character.
    // Keep responses, including late replies, until the query or profile changes.
    void leave(){
        area=NAV;focusWhenReady=false;
        if(queued)h.handler.removeCallbacks(submit);
    }
    void enter(){
        area=FIELD;
        if(query.isEmpty())rebuild();
        else if(queued){h.handler.removeCallbacks(submit);h.handler.postDelayed(submit,390);}
        h.refresh();
    }
    int recentCount(){return !h.hidePersonal&&category.isEmpty()&&query.isEmpty()?Math.min(5,h.catalog.queries.size()):0;}
    int previewCount(){return Math.min(5,list.size());}
    void rebuild(){
        if(query.isEmpty())list=h.catalog.combine(12,true,h.lib.resume,h.lib.movies,h.lib.shows,h.tube.uploads,h.discover.videos(),h.discover.programmesNow());
        shelves();
        if(area==RESULTS&&browse.isEmpty())area=FIELD;
        if(area==PREVIEW&&list.isEmpty())area=KEYS;
        if(area==RECENT&&recentCount()==0)area=FIELD;
        recent=clamp(recent,recentCount());preview=clamp(preview,previewCount());
        if(focusWhenReady&&!browse.isEmpty()){
            area=RESULTS;shelf=0;focusWhenReady=false;
        }
    }
    boolean valid(String q,int id){
        return !h.isDestroyed()&&query.equals(q)&&request==id&&!h.guard.locked;
    }
    void results(String q,int id,ArrayList<Title> titles){
        if(!valid(q,id))return;
        h.handler.removeCallbacks(timeout);remote=titles;waiting=false;rebuild();h.refresh();
    }
    void videos(String q,int id,ArrayList<Title> rows,String error){
        if(!valid(q,id))return;
        youtubeBusy=false;youtube=rows;videoIssue=error;
        if(!error.isEmpty()&&h.page==SEARCH&&h.active&&!h.overlay()&&area!=NAV&&!browse.isEmpty())h.toast(error);
        rebuild();h.refresh();
    }
    void search(){
        h.handler.removeCallbacks(submit);h.handler.removeCallbacks(timeout);h.spotifySearch.cancel();listings.clear();
        queued=waiting=youtubeBusy=submitted=focusWhenReady=false;videoIssue="";request++;
        remote.clear();youtube.clear();music.clear();browse.clear();shelf=preview=0;lift=0;
        if(query.trim().length()>=2&&h.profileApps.showPlex()&&h.lib.linked()&&h.lib.base!=null){
            queued=waiting=true;h.handler.postDelayed(submit,390);
        }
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
        if(keys.press(hold))runQuery();
        else syncText();
    }
    void accept(String spoken){
        String q=SearchRows.query(spoken);
        if(q.isEmpty()){area=FIELD;h.refresh();return;}
        keys.set(q);syncText();runQuery();
    }
    void openShelf(String name){
        clear();category=name;area=RESULTS;rebuild();h.refresh();
    }
    void runQuery(){
        String q=SearchRows.query(query);
        if(q.isEmpty()){openKeyboard();h.refresh();return;}
        String command=SearchRows.command(q);
        if(!command.isEmpty()){clear();h.jump(command);return;}
        if(!query.equals(q)){keys.set(q);syncText();}
        h.catalog.searchHistory(q);
        if(waiting&&queued){h.handler.removeCallbacks(submit);submit.run();}
        area=FIELD;shelf=0;lift=0;
        for(Catalog.Rail r:browse)r.rewind();
        focusWhenReady=true;rebuild();
        listings.submit(q,request);
        if(!submitted||!videoIssue.isEmpty()){
            submitted=true;videoIssue="";
            if(canYouTube()){
                youtubeBusy=true;
                h.resultsScreen.searchVideos(q,request);
            }
            if(h.services.shown(SPOTIFY)&&h.updates.production())h.spotifySearch.search(q,request);
            h.services.refresh();
        }
        h.refresh();
    }
    void key(int key){
        focusWhenReady=false;
        if(key==BACK){
            if(!category.isEmpty()){returnFromCategory();area=RESULTS;return;}
            if(area!=FIELD){if(active()!=null)active().rewind();area=FIELD;shelf=0;return;}
            area=NAV;return;
        }
        if(area==FIELD||area==VOICE||area==CLEAR){
            if(key==OK){
                if(area==VOICE){if(h.voice.available())h.voice.start();else h.phone.start();}
                else if(area==CLEAR){keys.reset();area=FIELD;syncText();}
                else openKeyboard();
                return;
            }
            if(key==RIGHT)area=area==FIELD&&!query.isEmpty()?CLEAR:h.voice.available()||h.updates.production()?VOICE:area;
            if(key==LEFT)area=area==VOICE&&!query.isEmpty()?CLEAR:FIELD;
            if(key==UP)area=NAV;
            if(key==DOWN)area=recentCount()>0?RECENT:browse.isEmpty()?FIELD:RESULTS;
        }else if(area==KEYS){
            if(key==LEFT||key==RIGHT)keys.horizontal(key==LEFT?-1:1);
            if(key==UP&&keys.row==0){area=list.isEmpty()?FIELD:PREVIEW;preview=clamp(keys.col/2,previewCount());return;}
            if(key==UP||key==DOWN)keys.vertical(key==UP?-1:1);
            if(key==OK)commitKey(false);
        }else if(area==PREVIEW){
            if(key==LEFT||key==RIGHT)preview=clamp(preview+(key==RIGHT?1:-1),previewCount());
            if(key==UP)area=FIELD;
            if(key==DOWN)area=KEYS;
            if(key==OK&&!list.isEmpty())open(list.get(preview));
        }else if(area==RESULTS)browseKey(key);
        else if(area==RECENT){
            if(key==UP)area=FIELD;
            if(key==DOWN&&!browse.isEmpty())area=RESULTS;
            if(key==LEFT||key==RIGHT)recent=clamp(recent+(key==LEFT?-1:1),recentCount());
            if(key==OK&&recent<recentCount())accept(h.catalog.queries.get(recent));
        }
    }
}

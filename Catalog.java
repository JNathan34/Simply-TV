package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;
import static uk.plexpoint.tvhome.Home.*;

/** Rail construction, device settings and per-profile personalisation. */
final class Catalog {
    static final class Rail {
        static final int WIDE=0,APPS=1,GRID=2,SMALL=3,COMMANDS=4,CHANNELS=5,CATEGORIES=6,MUSIC=7;
        final String name;
        final List<Title> list;
        final int style;
        int pos;
        float track;
        Rail(String label,List<Title> items,int kind){name=label;list=items;style=kind;}
        Title item(){return list.isEmpty()?null:list.get(clamp(pos,list.size()));}
        void rewind(){pos=0;}
        boolean apps(){return style==APPS||style==GRID;}
        boolean title(){return style==WIDE||style==SMALL;}
    }
    final Home h;
    final Library lib;
    final Discover discover;
    final LinkedHashMap<String,Title> saved=new LinkedHashMap<>();
    final LinkedHashMap<String,Title> likes=new LinkedHashMap<>();
    final Set<String> hidden=new HashSet<>();
    final ArrayList<String> queries=new ArrayList<>();
    final ArrayList<String> order=new ArrayList<>();
    final Set<String> muted=new HashSet<>();
    final ArrayList<String> libraryOrder=new ArrayList<>();
    final Set<String> libraryMuted=new HashSet<>();
    static final String GUIDE_ROW="On TV today  ·  UK", APPS_ROW="Your apps", CHANNELS_ROW="YouTube subscriptions",
        VIDEO_ROW="Picks from your subscriptions", RATED_ROW="Highly rated", LIKED_ROW="Favourites", FILMS_ROW="Movies for you", SERIES_ROW="Shows for you";
    static final String NEW_VIDEO_ROW="YouTube",LEGACY_VIDEO_ROW="New on YouTube",PLEX_ROW="Plex",
        HISTORY_ROW="Recently opened on this TV · YouTube";
    static final List<String> EXTRA_ROWS=Arrays.asList(CHANNELS_ROW,VIDEO_ROW,RATED_ROW,LIKED_ROW,FILMS_ROW,SERIES_ROW,
        GUIDE_ROW,HISTORY_ROW,"From your watchlist");
    final LinkedHashMap<String,Rail> editable=new LinkedHashMap<>();
    final LinkedHashMap<String,Rail> libraryRows=new LinkedHashMap<>();
    final ArrayList<Rail> rails=new ArrayList<>();
    final ArrayList<Title> features=new ArrayList<>();
    final Map<String,Title> all=new LinkedHashMap<>();
    private final Map<String,Float> affinity=new HashMap<>();
    private final IdentityHashMap<Title,Float> scoreMemo=new IdentityHashMap<>();
    private static class Page {
        final List<Rail> rails;
        final List<Title> features;
        Page(List<Rail> r,List<Title> f){rails=new ArrayList<>(r);features=new ArrayList<>(f);}
    }
    private final Page[] pages=new Page[PROFILE];
    void invalidate(){Arrays.fill(pages,null);scoreMemo.clear();}
    private int lastPage;
    Catalog(Home home){h=home;lib=h.lib;discover=h.discover;profile();}
    private String key(String k){return h.accounts.prefix()+k;}
    private JSONArray stored(String k){
        try{return new JSONArray(h.pref.getString(key(k),"[]"));}catch(Exception ignored){return new JSONArray();}
    }
    void profile(){
        invalidate();
        muted.clear();order.clear();editable.clear();
        // Keep the old layout intact for rollback. Start the compact layout once per profile.
        if(h.pref.contains(key("compactHidden")))muted.addAll(h.pref.getStringSet(key("compactHidden"),Collections.emptySet()));
        else{
            muted.addAll(EXTRA_ROWS);
            Set<String> old=h.pref.getStringSet(key("rowsOff"),Collections.emptySet());
            for(String row:ServiceData.CORE)if(old.contains(row)&&!row.equals(APPS_ROW))muted.add(row);
            if(!h.showResume)muted.add("Continue watching");
            if(!h.showRecent)muted.add("Recently added");
            h.pref.edit().putStringSet(key("compactHidden"),new HashSet<>(muted)).apply();
        }
        JSONArray sequence=stored("compactOrder");
        // Before service rows were available the default hid New on YouTube.
        // Keep explicit row edits, including an intentional hide on this release.
        if(muted.remove(LEGACY_VIDEO_ROW))muted.add(NEW_VIDEO_ROW);
        if(muted.contains(NEW_VIDEO_ROW)&&sequence.length()==0&&muted.containsAll(EXTRA_ROWS)
                &&!h.pref.contains(key("serviceRows"))){
            muted.remove(NEW_VIDEO_ROW);
            h.pref.edit().putStringSet(key("compactHidden"),new HashSet<>(muted)).apply();
        }
        if(!h.pref.contains(key("serviceRows")))h.pref.edit().putBoolean(key("serviceRows"),true).apply();
        for(int i=0;i<sequence.length();i++){
            String s=sequence.optString(i);
            if(LEGACY_VIDEO_ROW.equals(s))s=NEW_VIDEO_ROW;
            if(!s.isEmpty()&&!order.contains(s))order.add(s);
        }
        libraryRows.clear();libraryOrder.clear();libraryMuted.clear();
        for(String row:h.pref.getStringSet(key("libraryHidden"),Collections.singleton("Spotify")))libraryMuted.add(ServiceData.rowName(row));
        JSONArray library=stored("libraryOrder");
        for(int i=0;i<library.length();i++){
            String name=ServiceData.rowName(library.optString(i));
            if(!name.isEmpty()&&!libraryOrder.contains(name))libraryOrder.add(name);
        }
        saved.clear();likes.clear();hidden.clear();queries.clear();all.clear();rails.clear();features.clear();lastPage=-1;
        for(Title t:Title.unpack(stored("saved")))saved.put(t.key(),t);
        for(Title t:Title.unpack(stored("likes")))likes.put(t.key(),t);
        hidden.addAll(h.pref.getStringSet(key("hidden"),Collections.emptySet()));
        JSONArray arr=stored("queries");
        for(int i=0;i<arr.length()&&queries.size()<7;i++){
            String term=arr.optString(i).trim();
            if(!term.isEmpty()&&queries.stream().noneMatch(term::equalsIgnoreCase))queries.add(term);
        }
    }
    void searchHistory(String query){
        if(query!=null&&!query.isEmpty()){
            queries.removeIf(query::equalsIgnoreCase);queries.add(0,query);
            if(queries.size()>7)queries.remove(queries.size()-1);
        }else queries.clear();
        h.pref.edit().putString(key("queries"),new JSONArray(queries).toString()).apply();
    }
    void forgetLibrary(){
        // Only the active viewer's in-memory catalogue is being disconnected.
        if(h.layouts!=null)h.layouts.lists.plexDisconnected();
        saved.values().removeIf(t->t.plex()||t.origin==Title.PREVIEW);
        likes.values().removeIf(t->t.plex()||t.origin==Title.PREVIEW);
        hidden.removeIf(s->s.startsWith(Title.PLEX+":")||s.startsWith(Title.PREVIEW+":"));
        persist();profile();
    }
    void persist(){persist(Collections.emptyList(),true,false);}
    private void persist(Collection<Title> titles,boolean watch,boolean add){
        try{
            android.content.SharedPreferences.Editor edit=h.pref.edit().putString(key("saved"),Title.pack(saved.values()).toString())
            .putString(key("likes"),Title.pack(likes.values()).toString())
            .putStringSet(key("hidden"),new HashSet<>(hidden));
            if(h.layouts!=null&&!titles.isEmpty())h.layouts.lists.record(edit,titles,watch,add);
            edit.apply();
        }catch(Exception ignored){h.toast("Couldn’t save this change");}
    }
    Map<String,Rail> choices(boolean library){return library?libraryRows:editable;}
    Set<String> hiddenRows(boolean library){return library?libraryMuted:muted;}
    void arrange(boolean library){
        List<String> order=library?libraryOrder:ServiceData.homeOrder(this.order);
        Map<String,Rail> editable=choices(library);
        Set<String> muted=hiddenRows(library);
        if(!order.isEmpty()){
            rails.sort(Comparator.comparingInt(r->{int n=order.indexOf(r.name);return n<0?10000:n;}));
        }
        editable.clear();for(Rail r:rails)editable.put(r.name,r);
        rails.removeIf(r->muted.contains(r.name)&&r.style!=Rail.APPS);
    }
    void persistRows(boolean library){
        h.pref.edit().putString(key(library?"libraryOrder":"compactOrder"),new JSONArray(library?libraryOrder:order).toString())
            .putStringSet(key(library?"libraryHidden":"compactHidden"),new HashSet<>(hiddenRows(library))).apply();
        h.loaded();
    }
    void resetRows(){order.clear();muted.clear();muted.addAll(EXTRA_ROWS);persistRows(false);}
    void resetLibrary(){libraryOrder.clear();libraryMuted.clear();libraryMuted.add("Spotify");persistRows(true);}
    void setRow(boolean library,String name,boolean show){
        if(!choices(library).containsKey(name)||name.equals(APPS_ROW))return;
        if(show)hiddenRows(library).remove(name);else hiddenRows(library).add(name);
        persistRows(library);
    }
    void commitOrder(boolean library,List<String> visible){
        List<String> order=library?libraryOrder:this.order;
        List<String> current=Navigation.arrange(choices(library).keySet(),order,visible,hiddenRows(library));
        order.clear();order.addAll(current);persistRows(library);
    }
    void toggle(Title t,boolean watchlist){
        LinkedHashMap<String,Title> group=watchlist?saved:likes;
        boolean add=group.remove(t.key())==null;
        if(add){group.put(t.key(),t);hidden.remove(t.key());}
        h.toast(watchlist?(add?"Added to your watchlist":"Removed from your watchlist"):(add?"More like this":"Like removed"));
        persist(Collections.singleton(t),watchlist,add);h.loaded();
    }
    void hide(Title t){
        hidden.add(t.key());
        Title removed=likes.remove(t.key());
        if(removed!=null)persist(Collections.singleton(removed),false,false);else persist();
        h.loaded();h.toast("Hidden from recommendations");
    }
    void clearPreferences(){
        ArrayList<Title> old=new ArrayList<>(likes.values());
        hidden.clear();likes.clear();persist(old,false,false);h.loaded();h.toast("Recommendations reset");
    }
    void addInterests(Iterable<Title> items,float weight){
        for(Title t:items){
            for(String tag:t.genres())if(!tag.isEmpty())affinity.put(tag,weight+affinity.getOrDefault(tag,0f));
            if(t.origin==Title.VIDEO)affinity.put(t.feed,weight+affinity.getOrDefault(t.feed,0f));
        }
    }
    float score(Title t){
        Float known=scoreMemo.get(t);
        if(known!=null)return known;
        float s=t.score>0?t.score:6f;
        if(t.origin==Title.VIDEO)s=6.5f+affinity.getOrDefault(t.feed,0f);
        for(String tag:t.genres())s+=Math.min(2.5f,affinity.getOrDefault(tag,0f));
        if(t.art.isEmpty())s-=3;
        if(t.logo.length()>0)s+=.3f;
        if(t.episode)s-=1.4f;
        if(t.year.length()==4)try{s+=Math.max(0,Integer.parseInt(t.year)-2005)*.047f;}catch(NumberFormatException ignored){}
        if(saved.containsKey(t.key()))s+=.9f;
        if(likes.containsKey(t.key()))s+=.4f;
        scoreMemo.put(t,s);return s;
    }
    @SafeVarargs final ArrayList<Title> combine(int max,boolean personalise,List<Title>... groups){
        ArrayList<Title> out=new ArrayList<>();HashSet<String> used=new HashSet<>();
        for(List<Title> list:groups)for(Title t:list){
            if(t.title.isEmpty()||!h.profileApps.include(t)||(personalise&&hidden.contains(t.key()))||!used.add(t.family()))continue;
            out.add(t);
        }
        if(personalise)out.sort((a,b)->Float.compare(score(b),score(a)));
        if(out.size()>max)out.subList(max,out.size()).clear();
        return out;
    }
    ArrayList<Title> active(Map<String,Title> input){
        ArrayList<Title> out=new ArrayList<>();
        for(Title t:input.values()){
            if(t.plex()&&(!lib.linked()||!t.server.equals(lib.server)))continue;
            if((t.origin==Title.VIDEO||t.origin==Title.CHANNEL)&&!h.tube.visible())continue;
            if(t.origin==Title.PREVIEW&&!h.accounts.allowDeviceChannels())continue;
            out.add(all.getOrDefault(t.key(),t));
        }
        Collections.reverse(out);return out;
    }
    void rail(String name,List<Title> items,int type){
        items=h.profileApps.filter(items);
        if(!items.isEmpty())rails.add(new Rail(name,items,type));
    }
    void feature(List<Title> source){
        for(Title t:source){
            if(features.size()>=5)return;
            if(t.art.isEmpty()||hidden.contains(t.key())||!h.profileApps.include(t))continue;
            boolean duplicate=false;for(Title f:features)if(f.family().equals(t.family()))duplicate=true;
            if(!duplicate)features.add(t);
        }
    }
    ArrayList<Title> appList(Iterable<String> ids){
        ArrayList<Title> out=new ArrayList<>();
        for(String id:ids){
            Home.App a=h.all.get(id);
            if(a!=null&&h.profileApps.visible(id))out.add(new Title(Title.APP,id,a.name));
        }
        return out;
    }
    Title shortcut(String id,String label){return new Title(Title.SHORTCUT,id,label);}
    ArrayList<String> gridOrder(){
        ArrayList<String> grid=h.profileApps.visible(h.profileApps.grid());
        return h.simple?h.sortedApps(grid):grid;
    }
    void appPage(){
        List<Title> apps=appList(gridOrder());
        int count=Navigation.gridColumns(h.size);
        for(int i=0;i<apps.size();i+=count)
            rail(i==0?"Your apps":"",new ArrayList<>(apps.subList(i,Math.min(apps.size(),i+count))),Rail.GRID);
    }
    /** Build extra rows from available titles, without showing a film twice in this group. */
    void collections(List<Title> picks){
        Set<String> shown=new HashSet<>();
        for(Title t:picks.subList(0,Math.min(20,picks.size())))shown.add(t.family());
        for(Title t:lib.resume)shown.add(t.family());
        List<Title> pool=combine(240,true,lib.movies,lib.shows,lib.rated,lib.recent);
        String[] labels={"Action & adventure","Comedy favourites","Crime & mystery","Family movie night","Documentaries","Drama series"};
        String[][] tags={{"action","adventure"},{"comedy"},{"crime","mystery","thriller"},{"family","animation"},{"documentary","nature"},{"drama"}};
        int count=0;
        for(int i=0;i<tags.length&&count<4;i++){
            List<Title> row=new ArrayList<>();
            for(Title t:pool){
                if(shown.contains(t.family())||t.episode||t.art.isEmpty())continue;
                boolean match=false;
                if(i==5&&!"show".equals(t.kind))continue;
                for(String tag:t.genres())for(String want:tags[i])if(want.equalsIgnoreCase(tag))match=true;
                if(match)row.add(t);
                if(row.size()==14)break;
            }
            if(row.size()<4)continue;
            rail(labels[i],row,Rail.WIDE);count++;
            for(Title t:row)shown.add(t.family());
        }
    }
    void genres(List<Title> list){
        LinkedHashMap<String,ArrayList<Title>> groups=new LinkedHashMap<>();
        for(Title it:list){
            if(hidden.contains(it.key()))continue;
            for(String tag:it.genres())if(!tag.isEmpty())groups.computeIfAbsent(tag,k->new ArrayList<>()).add(it);
        }
        List<String> tags=new ArrayList<>(groups.keySet());
        tags.sort((a,b)->Integer.compare(groups.get(b).size(),groups.get(a).size()));
        int drawn=0;
        for(String tag:tags){
            List<Title> group=groups.get(tag);
            if(group.size()>=3&&drawn<6){rail(tag,group,Rail.WIDE);drawn++;}
        }
    }
    void appendVideo(){
        for(Map.Entry<String,String> channel:discover.selected().entrySet()){
            String name=channel.getValue();
            ArrayList<Title> list=discover.channels.get(channel.getKey());
            if(list==null)continue;
            ArrayList<Title> out=new ArrayList<>(list);out.removeIf(t->hidden.contains(t.key()));
            rail(name+" on YouTube",out,Rail.WIDE);
        }
    }
    void youtubeRows(List<Title> picks){
        if(!h.tube.visible()||!h.services.shown(YOUTUBE))return;
        YouTubeFeed tube=h.tube;
        ArrayList<Title> channels=new ArrayList<>();
        if(tube.hasSetup()){
            if(!tube.subscriptions.isEmpty())channels.add(shortcut("youtube-channels","All subscriptions"));
            channels.addAll(tube.subscriptions);
        }
        // A separate chronological row is available to people who explicitly enabled it.
        if(tube.hasSetup())rail(VIDEO_ROW,ServiceData.newest(tube.uploads,hidden),Rail.WIDE);
        rail(CHANNELS_ROW,channels,Rail.CHANNELS);
        // A service row is content, never an instruction to launch or pair an app.
        rail(NEW_VIDEO_ROW,picks,Rail.WIDE);
        rail(HISTORY_ROW,tube.recent,Rail.WIDE);
    }
    List<Title> visibleTitles(List<Title> input){
        ArrayList<Title> out=new ArrayList<>(input.size());
        for(Title t:input)if(!hidden.contains(t.key()))out.add(t);
        return out;
    }
    private void serviceRail(String pkg,List<Title> source){
        if(!h.services.enabled(pkg))return;
        String label=h.services.label(pkg);
        ArrayList<Title> items=new ArrayList<>(visibleTitles(source));
        // A provider stays reachable while its public listings load or if no
        // programmes are available. Never invent a programme or a login.
        if(items.isEmpty())items.add(new Title(Title.APP,pkg,"Open "+label));
        rail(label,items,Rail.WIDE);
    }
    private void providerRows(List<Title> today,boolean library){
        ServiceRows services=h.services;
        for(String pkg:services.providers()){
            if(!services.enabled(pkg)||!services.shown(pkg))continue;
            String label=services.label(pkg);
            if(!services.optional(pkg)&&!discover.guideOn()&&!library)continue;
            List<Title> current=ServiceRows.broadcast(pkg)||StoreData.brand(pkg)==null?today:Collections.emptyList();
            List<Title> titles=ServiceData.programmes(label,current,services.releases(pkg),hidden);
            if(library&&(PRIME.equals(pkg)||NETFLIX.equals(pkg)||BBC.equals(pkg)))serviceRail(pkg,titles);
            else rail(label,titles,Rail.WIDE);
        }
        if(services.shown(SPOTIFY))rail("Spotify",services.music(),Rail.MUSIC);
    }
    String serviceRows(){
        StringBuilder out=new StringBuilder();
        for(String name:new String[]{"Prime Video","BBC iPlayer","Netflix"}){
            if(out.length()>0)out.append('/');
            int pos=0,count=0;
            for(Rail r:rails)if(r.name.equals(name)){
                pos=rails.indexOf(r)+1;count=r.list.get(0).origin==Title.APP?0:r.list.size();break;
            }
            out.append(pos).append(':').append(count);
        }
        return out.toString();
    }
    String plexFeed(){
        Rail plex=editable.get(PLEX_ROW),tube=editable.get(NEW_VIDEO_ROW);
        int movies=0,uploads=0;
        for(Title t:features)if(t.plex()&&"movie".equals(t.kind)&&t.server.equals(lib.server))movies++;
        if(tube!=null)for(Title t:tube.list)if(t.origin==Title.VIDEO)uploads++;
        return movies+"/"+features.size()+"/"+lib.recommended.size()+"/"+(plex==null?0:plex.list.size())+"/"+uploads;
    }
    // Only the positions of the standard rows, without any titles or account data.
    String homePositions(){
        if(h.page!=FOR_YOU)return "-";
        StringJoiner positions=new StringJoiner("/");
        for(String name:ServiceData.CORE){
            int position=0;
            for(int i=0;i<rails.size();i++)if(name.equals(rails.get(i).name)){position=i+1;break;}
            positions.add(Integer.toString(position));
        }
        return positions.toString();
    }
    String counts(){
        StringBuilder counts=new StringBuilder();
        for(String name:Arrays.asList(APPS_ROW,NEW_VIDEO_ROW,"Prime Video","BBC iPlayer","Netflix","ITVX","Channel 4","5","Spotify")){
            int count=0;
            for(Rail rail:rails)if(name.equals(rail.name))count+=rail.list.size();
            if(counts.length()!=0)counts.append('/');
            counts.append(count);
        }
        return counts.toString();
    }
    private List<Title> emptyActions(){
        Title service=h.profileApps.showPlex()?shortcut("library",lib.linked()?"Refresh library":"Connect Plex")
            :shortcut("profile-apps","Choose apps");
        return Arrays.asList(shortcut("search","Find a title"),service);
    }
    void library(List<Title> programmes){
        ServiceRows services=h.services;
        rail("Watchlist",active(saved),Rail.WIDE);
        rail("Continue watching",lib.resume,Rail.WIDE);
        rail("Liked",active(likes),Rail.WIDE);
        if(services.supports(YOUTUBE)){
            rail(NEW_VIDEO_ROW,ServiceData.newest(h.tube.uploads,hidden),Rail.WIDE);
            if(services.chartOn())rail("What’s trending  ·  YouTube UK",visibleTitles(services.chart),Rail.WIDE);
        }
        List<Title> movies=combine(64,false,visibleTitles(lib.movies)),shows=combine(64,false,visibleTitles(lib.shows));
        if(services.supports(PLEX)){
            rail("Movies on Plex",movies,Rail.WIDE);
            rail("Shows on Plex",shows,Rail.WIDE);
        }
        providerRows(programmes,true);
        rail(GUIDE_ROW,visibleTitles(programmes),Rail.WIDE);
        if(services.supports(YOUTUBE)){
            rail(HISTORY_ROW,h.tube.recent,Rail.WIDE);
            if(h.tube.hasSetup()){
                ArrayList<Title> links=new ArrayList<>();
                if(!h.tube.subscriptions.isEmpty())links.add(shortcut("youtube-channels","All subscriptions"));
                links.addAll(h.tube.subscriptions);
                rail(CHANNELS_ROW,links,Rail.CHANNELS);
            }
            appendVideo();
        }
        if(services.supports(PLEX)){
            List<Title> rated=combine(20,true,lib.rated);
            rail("Highly rated on Plex",rated,Rail.WIDE);
            collections(rated);
        }
        arrange(true);
        if(rails.isEmpty()&&!libraryRows.isEmpty()){
            rail("Your library",Collections.singletonList(shortcut("library-rows","Choose Library rows")),Rail.COMMANDS);
        }else if(rails.isEmpty()){
            rail("Your library",emptyActions(),Rail.COMMANDS);
        }
    }
    void build(){
        int page=h.page;
        Page ready=pages[page];
        if(ready!=null){
            if(lastPage!=page){
                features.clear();features.addAll(ready.features);
                rails.clear();
                for(Rail r:ready.rails)rails.add(new Rail(r.name,r.list,r.style));
            }
            lastPage=page;
            h.hero=clamp(h.hero,features.size());
            return;
        }
        boolean preserve=lastPage==page;
        Rail focused=preserve?h.rail():null;
        List<Rail> old=preserve?new ArrayList<>(rails):Collections.emptyList();
        Title was=features.isEmpty()?null:features.get(clamp(h.hero,features.size()));
        features.clear();rails.clear();all.clear();
        ArrayList<Title> videos=discover.videos(),programmes=discover.programmesNow();
        for(List<Title> l:Arrays.asList(lib.recommended,lib.recent,lib.rated,lib.movies,lib.shows,videos,programmes,h.tube.uploads,h.tube.recent,h.services.chart,h.services.netflix,h.services.prime,lib.resume))
            for(Title it:l)all.put(it.key(),it);
        for(List<Title> group:h.services.other.values())for(Title item:group)all.putIfAbsent(item.key(),item);
        affinity.clear();
        addInterests(lib.resume,.16f);addInterests(active(saved),.5f);addInterests(active(likes),1.25f);
        if(page!=SEARCH&&h.profileApps.empty()){
            if(page==FOR_YOU)editable.clear();
            if(page==LIBRARY)libraryRows.clear();
            List<Title> actions=new ArrayList<>();
            actions.add(shortcut("profile-apps","Choose apps"));
            String store=h.profileApps.store();
            if(!store.isEmpty())actions.add(new Title(Title.APP,store,h.all.get(store).name));
            rail(APPS_ROW,actions,Rail.COMMANDS);
        }else if(page==APPS)appPage();
        else if(page==LIBRARY){
            library(programmes);
        }else if(page==MOVIES||page==SHOWS){
            boolean movie=page==MOVIES;
            List<Title> items=movie?lib.movies:lib.shows;
            ArrayList<Title> best=new ArrayList<>();
            for(Title t:lib.rated)if(t.kind.equals(movie?"movie":"show"))best.add(t);
            ArrayList<Title> picks=combine(18,true,best,items);
            feature(picks);
            rail(movie?"Movies for you":"Shows for you",picks,Rail.WIDE);
            rail(movie?"New to your library":"Recently added shows",items,Rail.WIDE);
            if(!movie)rail("On TV today  ·  UK",programmes,Rail.SMALL);
            genres(combine(110,false,items,best));
            if(movie&&discover.enabled(4)&&discover.channels.containsKey(Discover.IDS[4]))
                rail("New trailers on YouTube",discover.channels.get(Discover.IDS[4]),Rail.WIDE);
            if(!movie)appendVideo();
            if(features.isEmpty())feature(movie?videos:programmes);
            if(rails.isEmpty())rail("Explore",emptyActions(),Rail.COMMANDS);
        }else if(page==FOR_YOU){
            ArrayList<Title> picks=combine(120,true,lib.movies,lib.shows,lib.rated,lib.recent);
            ArrayList<Title> personalized=YouTubeData.picks(h.tube.subscriptions,h.tube.uploads,h.tube.recent,
                likes.values(),saved.values(),hidden);
            if(!h.tube.hasSetup()){
                // Only channels explicitly selected in Your services are eligible here.
                personalized=YouTubeData.picks(Collections.emptyList(),videos,h.tube.recent,
                    likes.values(),saved.values(),hidden);
            }
            if(!h.services.shared.videos().isEmpty()){
                LinkedHashMap<String,Title> feed=new LinkedHashMap<>();
                for(Title item:visibleTitles(h.services.shared.videos()))feed.put(item.key(),item);
                for(Title item:personalized)feed.put(item.key(),item);
                personalized=new ArrayList<>(feed.values());
            }
            ArrayList<Title> clips=combine(12,false,personalized);
            if(!clips.isEmpty()&&h.tube.visible()&&h.tube.picks()&&h.services.shown(YOUTUBE)){
                if(picks.isEmpty())picks.addAll(clips);
                else for(int j=0;j<Math.min(4,clips.size());j++)picks.add(Math.min(3+5*j,picks.size()),clips.get(j));
            }
            if(picks.isEmpty())picks.addAll(combine(12,true,programmes));
            rail(APPS_ROW,appList(h.homeApps()),Rail.APPS);
            if(lib.linked()){
                // Keep the automatic spotlight separate from mixed picks and focused card previews.
                ArrayList<Title> films=HomePicks.movies(lib.server,lib.movieSection,hidden,
                    lib.recommended,combine(140,true,lib.movies,lib.rated),lib.recent);
                if(h.spotlight!=0){
                    List<Title> preferred=h.spotlight==1?lib.resume:h.spotlight==2?lib.movies:lib.rated;
                    feature(HomePicks.movies(lib.server,lib.movieSection,hidden,preferred));
                }
                feature(films);
                rail(PLEX_ROW,films,Rail.WIDE);
            }else if(h.services.supports(PLEX))rail(PLEX_ROW,h.services.shared.plex(),Rail.WIDE);
            rail("Continue watching",lib.resume,Rail.WIDE);
            rail("Top picks for you",picks,Rail.WIDE);
            rail("Recently added",lib.recent,Rail.WIDE);
            youtubeRows(personalized);
            providerRows(programmes,false);
            rail("From your watchlist",active(saved),Rail.WIDE);
            rail(GUIDE_ROW,visibleTitles(programmes),Rail.SMALL);
            rail(RATED_ROW,combine(20,true,lib.rated),Rail.WIDE);
            rail(LIKED_ROW,active(likes),Rail.WIDE);
            rail(FILMS_ROW,combine(20,true,lib.movies),Rail.WIDE);
            rail(SERIES_ROW,combine(20,true,lib.shows),Rail.WIDE);
            if(rails.isEmpty())rail("Get started",Collections.singletonList(shortcut("services","Your services")),Rail.COMMANDS);
            arrange(false);
        }

        pages[page]=new Page(rails,features);lastPage=page;
        if(preserve){
            for(int i=0;i<rails.size();i++){
                Rail now=rails.get(i);
                for(int j=0;j<old.size();j++){
                    Rail prev=old.get(j);
                    if(!prev.name.equals(now.name)||prev.style!=now.style||(prev.name.isEmpty()&&i!=j))continue;
                    now.pos=clamp(prev.pos,now.list.size());
                    if((focused==prev||prev.pos>0)&&prev.item()!=null)for(int k=0;k<now.list.size();k++)
                        if(now.list.get(k).key().equals(prev.item().key())){now.pos=k;break;}
                    now.track=prev.track;
                    if(focused==prev)h.row=i+1;
                    break;
                }
            }
            if(was!=null&&h.hero!=0)for(int i=0;i<features.size();i++)if(features.get(i).key().equals(was.key()))h.hero=i;
        }
        if(h.row>rails.size())h.row=rails.size();
        if(h.row<0)h.row=0;
        h.hero=clamp(h.hero,features.size());
    }
    ArrayList<Title> related(Title item){
        ArrayList<Title> matches=new ArrayList<>();
        for(Title t:all.values()){
            if(hidden.contains(t.key())||t.family().equals(item.family())||t.origin!=item.origin)continue;
            if(t.origin==Title.VIDEO&&!t.feed.equals(item.feed))continue;
            if(t.kind.equals(item.kind)||t.episode&&item.kind.equals("show"))matches.add(t);
        }
        Set<String> tags=new HashSet<>(Arrays.asList(item.genres()));
        matches.sort((a,b)->Float.compare(similarity(b,tags),similarity(a,tags)));
        return combine(12,false,matches);
    }
    float similarity(Title t,Set<String> tags){
        float related=score(t);
        for(String g:t.genres())if(tags.contains(g))related+=4;
        return related;
    }
    ArrayList<Title> matches(String query,List<Title> remote){
        String q=query.trim().toLowerCase(Locale.ROOT);
        ArrayList<Title> found=new ArrayList<>();
        if(q.isEmpty())return found;
        for(Title t:appList(h.all.keySet()))if(t.family().contains(q))found.add(t);
        for(Title t:h.tube.subscriptions)if(t.family().contains(q))found.add(t);
        for(Title t:all.values())if(t.family().contains(q))found.add(t);
        found.addAll(remote);
        found.removeIf(t->!h.profileApps.include(t));
        return found;
    }
}

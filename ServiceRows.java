package uk.plexpoint.tvhome;

import android.net.Uri;
import android.os.SystemClock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;
import static uk.plexpoint.tvhome.Home.*;

/** A directory of real sources. A service appearing on the device never implies a signed-in account. */
final class ServiceRows {
    static final String MUSIC="music/";
    static final String[] NAMES={"Your library","Liked Songs","Top 50 · UK","New Music Friday","Hot Hits","Chill Hits"};
    static final String[] PATHS={"collection","collection/tracks","playlist/37i9dQZEVXbLnolsZ8PSNw",
        "playlist/37i9dQZF1DX4W3aJJYCDfV","playlist/37i9dQZF1DWY4lFlS4Pnso","playlist/37i9dQZF1DX4WYpdgoIcn6"};
    final Home h;
    final SharedChannels shared;
    final ArrayList<Title> chart=new ArrayList<>(),netflix=new ArrayList<>(),prime=new ArrayList<>();
    final Map<String,List<Title>> other=new LinkedHashMap<>();
    static final String ITV="uk.co.freeview.itv";
    private static final List<String> TV=Arrays.asList(BBC,ITV,StoreData.FOUR,StoreData.FIVE);
    private static final List<String> WEB=Arrays.asList("disney","appletv","paramount","now","tubi","crunchyroll");
    private String requestKey="";
    static boolean broadcast(String id){return TV.contains(id);}
    List<String> providers(){
        ArrayList<String> out=new ArrayList<>(Arrays.asList(PRIME,BBC,NETFLIX,ITV,StoreData.FOUR,StoreData.FIVE));
        for(StoreData.Entry app:StoreData.APPS)if(WEB.contains(app.mark))out.add(app.service);
        // Also recognise a broadcaster that publishes under the installed
        // app's exact display name. No package or profile data goes online.
        for(Home.App app:h.all.values()){
            if(out.contains(app.pkg)||StoreData.brand(app.pkg)!=null||StoreData.shop(app.pkg)||LIVE.equals(app.pkg))continue;
            for(Title t:h.discover.guide)if(t.provider.equalsIgnoreCase(app.name)&&
                app.name.equalsIgnoreCase(ServiceData.service(t.provider))){out.add(app.pkg);break;}
        }
        return out;
    }
    List<Title> releases(String id){
        if(PRIME.equals(id))return prime;
        if(NETFLIX.equals(id))return netflix;
        return other.getOrDefault(id,Collections.emptyList());
    }
    volatile int generation;
    long nextChart,nextSchedule;
    boolean chartBusy,loading;
    ServiceRows(Home home){h=home;shared=new SharedChannels(home);}
    void clear(){
        shared.clear();
        generation++;chart.clear();netflix.clear();prime.clear();other.clear();requestKey="";
        nextChart=nextSchedule=0;loading=chartBusy=false;
    }
    boolean shown(String id){return h.profileApps.visible(id);}
    boolean broadcaster(String station){
        String app=h.guideApp(station);
        return !LIVE.equals(app)&&shown(app);
    }
    String label(String pkg){
        switch(pkg){
            case PLEX:return "Plex";
            case YOUTUBE:return "YouTube";
            case SPOTIFY:return "Spotify";
            case LIVE:return "Live TV";
            case BBC:return "BBC iPlayer";
            case NETFLIX:return "Netflix";
            case PRIME:return "Prime Video";
            default:
                StoreData.Entry e=StoreData.brand(pkg);
                return e!=null?e.label:shown(pkg)?h.all.get(pkg).name:"";
        }
    }
    boolean supports(String pkg){
        if(PLEX.equals(pkg))return h.profileApps.showPlex()&&(h.lib.linked()||shown(PLEX)||shown(PLEZY));
        if(YOUTUBE.equals(pkg))return h.tube.visible()&&shown(YOUTUBE);
        return shown(pkg)&&!label(pkg).isEmpty();
    }
    boolean optional(String pkg){return NETFLIX.equals(pkg)||PRIME.equals(pkg);}
    boolean enabled(String pkg){
        return supports(pkg)&&(!optional(pkg)||h.pref.getBoolean(h.discover.local("use."+pkg),h.discover.guideOn()));
    }
    void toggle(String pkg){
        if(!optional(pkg)||!supports(pkg))return;
        boolean value=!enabled(pkg);
        h.pref.edit().putBoolean(h.discover.local("use."+pkg),value).apply();
        if(!value)(NETFLIX.equals(pkg)?netflix:prime).clear();
        generation++;chartBusy=loading=false;nextSchedule=nextChart=0;
        h.loaded();refresh();
    }
    String diagnostic(){return chart.size()+"/"+netflix.size()+"/"+prime.size();}
    void openMusic(String id){
        if(!shown(SPOTIFY))return;
        for(int i=0;i<PATHS.length;i++)if(id.equals(MUSIC+i)){
            if(!h.openApp(SPOTIFY,Uri.parse("https://open.spotify.com/"+PATHS[i])))h.launch(SPOTIFY);
            return;
        }
    }
    ArrayList<Title> music(){
        ArrayList<Title> out=new ArrayList<>();
        for(int i=0;i<PATHS.length;i++)out.add(new Title(Title.SHORTCUT,MUSIC+i,NAMES[i]));
        return out;
    }
    boolean chartOn(){return h.tube.visible()&&shown(YOUTUBE)&&h.pref.contains("nativeSearch")&&h.pref.getBoolean(h.discover.local("chart"),true);}
    void toggleChart(){
        h.pref.edit().putBoolean(h.discover.local("chart"),!chartOn()).apply();
        if(!chartOn())chart.clear();
        nextChart=0;h.loaded();if(h.page==LIBRARY)refresh();
    }
    // Public schedules follow the guide preference until customised per service.
    // Reuse them across launches. No user or search text is sent to TVmaze.
    boolean showing(){return h.page==LIBRARY||h.page==SEARCH||h.page==FOR_YOU;}
    void refresh(){
        if(!h.updates.production()||!showing()||!h.active||h.discover.io.isShutdown())return;
        if(h.page==FOR_YOU)shared.refresh(false);
        Set<String> streams=new LinkedHashSet<>(),catchUp=new LinkedHashSet<>();
        for(String pkg:providers()){
            if(!enabled(pkg))continue;
            if(optional(pkg))streams.add(label(pkg));
            else if(h.discover.guideOn()){
                if(broadcast(pkg))catchUp.add(label(pkg));
                else if(StoreData.brand(pkg)!=null)streams.add(label(pkg));
            }
        }
        LocalDate today=LocalDate.now(Discover.UK);
        String request=today+"/"+streams+"/"+catchUp;
        if(!requestKey.equals(request)){
            if(!requestKey.isEmpty()){generation++;loading=chartBusy=false;nextChart=0;}
            requestKey=request;nextSchedule=0;
            if(!streams.contains("Netflix"))netflix.clear();
            if(!streams.contains("Prime Video"))prime.clear();
            if(!h.discover.guideOn())other.clear();
        }
        final int serial=generation;
        long now=SystemClock.elapsedRealtime();
        if(h.page==LIBRARY&&chartOn()&&!chartBusy&&now>=nextChart){
            chartBusy=true;nextChart=now+600000;
            h.discover.io.execute(()->{
                ArrayList<Title> found=new ArrayList<>();
                try{found.addAll(h.resultsScreen.trending());}catch(Exception ignored){}
                h.handler.post(()->{
                    if(h.isDestroyed()||serial!=generation)return;
                    chartBusy=false;
                    if(!found.isEmpty()&&chartOn()){
                        chart.clear();chart.addAll(found);nextChart=SystemClock.elapsedRealtime()+3*3600000L;
                        if(showing())h.loaded();else h.catalog.invalidate();
                    }
                });
            });
        }
        if(loading||streams.isEmpty()&&catchUp.isEmpty()||now<nextSchedule)return;
        loading=true;nextSchedule=now+900000;
        String cache="provider-rows-"+today+"-"+Integer.toHexString(request.hashCode());
        h.discover.io.execute(()->schedule(serial,today,cache,streams,catchUp));
    }
    private boolean stale(int serial){
        return generation!=serial||Thread.currentThread().isInterrupted();
    }
    private void schedule(int serial,LocalDate today,String cache,Set<String> streams,Set<String> catchUp){
        ArrayList<Title> found=new ArrayList<>();
        boolean complete=true;
        try{
            long age=h.discover.age(cache);
            ArrayList<Title> cached=h.discover.cached(cache);
            if(!cached.isEmpty()){
                boolean fresh=age>=0&&age<6*3600000L;
                publish(serial,cached,fresh);
                if(fresh)return;
            }
            Set<String> seen=new HashSet<>();
            Map<String,Integer> counts=new HashMap<>();
            // The guide already has today. Add recent broadcasts on days with
            // little to show. Share each request across every installed service.
            for(int day=0;day<7;day++){
                if(stale(serial))return;
                boolean web=more(streams,counts,10);
                boolean tv=day>0&&day<=3&&more(catchUp,counts,9);
                if(!web&&!tv&&day>0)break;
                LocalDate date=today.minusDays(day);
                if(web)try{read(date,true,streams,found,seen,counts);}
                catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                catch(Exception unavailable){complete=false;streams.clear();}
                if(stale(serial))return;
                if(tv)try{read(date,false,catchUp,found,seen,counts);}
                catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                catch(Exception unavailable){complete=false;catchUp.clear();}
                if(day==1&&cached.isEmpty()&&!found.isEmpty())publish(serial,found,false);
            }
            if(complete&&!stale(serial))h.discover.save(cache,found);
        }finally{
            if(serial==generation)publish(serial,found,true);
        }
    }
    private static boolean more(Set<String> services,Map<String,Integer> counts,int limit){
        for(String s:services)if(counts.getOrDefault(s,0)<limit)return true;
        return false;
    }
    private void read(LocalDate date,boolean web,Set<String> allowed,ArrayList<Title> out,
                      Set<String> seen,Map<String,Integer> counts)throws Exception{
        String path="https://api.tvmaze.com/schedule"+(web?"/web?date=":"?country=GB&date=")+date;
        JSONArray result=new JSONArray(h.discover.get(path,5000000));
        String day=date.format(DateTimeFormatter.ofPattern("d MMM",Locale.UK));
        for(int i=0;i<result.length();i++){
            JSONObject ep=result.optJSONObject(i);
            if(ep==null)continue;
            JSONObject container=web?ep.optJSONObject("_embedded"):ep;
            if(container==null)continue;
            JSONObject show=container.optJSONObject("show");
            if(show==null||show.optInt("id")<=0)continue;
            JSONObject station=show.optJSONObject("network");
            String source=web?ServiceData.webService(show):station==null?"":ServiceData.service(station.optString("name"));
            if(!allowed.contains(source)||counts.getOrDefault(source,0)>=14)continue;
            Title t=Title.tv(show,ep);
            if(t.title.isEmpty()||t.air>System.currentTimeMillis()||t.air<=0||!seen.add(source+"/"+t.key()))continue;
            if(web)t.provider=source;
            t.season=day;t.sub=Title.words(day,t.provider,t.genre);
            if("Netflix".equals(source))t.streamId=ServiceData.netflixId(show.optString("officialSite",""));
            counts.put(source,counts.getOrDefault(source,0)+1);
            out.add(t);
        }
    }
    private void publish(int serial,List<Title> data,boolean done){
        ArrayList<Title> copy=new ArrayList<>(data);
        h.handler.post(()->{
            if(h.isDestroyed()||serial!=generation)return;
            if(done)loading=false;
            Map<String,List<Title>> groups=new LinkedHashMap<>();
            for(Title t:copy)if(t.origin==Title.GUIDE)
                groups.computeIfAbsent(ServiceData.service(t.provider),k->new ArrayList<>()).add(t);
            boolean any=false;
            for(String pkg:providers()){
                if(!enabled(pkg)||!optional(pkg)&&!h.discover.guideOn())continue;
                List<Title> titles=groups.get(label(pkg));
                if(titles==null||titles.isEmpty())continue;
                if(NETFLIX.equals(pkg)){netflix.clear();netflix.addAll(titles);}
                else if(PRIME.equals(pkg)){prime.clear();prime.addAll(titles);}
                else other.put(pkg,titles);
                any=true;
            }
            if(any){
                if(done)nextSchedule=SystemClock.elapsedRealtime()+6*3600000L;
                if(showing())h.loaded();else h.catalog.invalidate();
            }
        });
    }
}

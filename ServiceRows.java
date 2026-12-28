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
    final ArrayList<Title> chart=new ArrayList<>(),netflix=new ArrayList<>(),prime=new ArrayList<>();
    volatile int generation;
    long nextChart,nextSchedule;
    boolean chartBusy,loading;
    ServiceRows(Home home){h=home;}
    void clear(){
        generation++;chart.clear();netflix.clear();prime.clear();
        nextChart=nextSchedule=0;loading=chartBusy=false;
    }
    boolean shown(String id){return h.all.containsKey(id)&&!h.hiddenApps.contains(id);}
    String label(String pkg){
        switch(pkg){
            case PLEX:return "Plex";
            case YOUTUBE:return "YouTube";
            case SPOTIFY:return "Spotify";
            case LIVE:return "Live TV";
            case BBC:return "BBC iPlayer";
            case NETFLIX:return "Netflix";
            case PRIME:return "Prime Video";
            default:return "";
        }
    }
    boolean supports(String pkg){
        if(PLEX.equals(pkg)&&!h.hiddenApps.contains(pkg))return h.lib.linked()||shown(PLEX)||shown(PLEZY);
        if(YOUTUBE.equals(pkg))return shown(YOUTUBE)||h.tube.hasSetup()&&!h.hiddenApps.contains(pkg);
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
        h.loaded();if(h.page==LIBRARY)refresh();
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
    boolean chartOn(){return shown(YOUTUBE)&&h.pref.contains("nativeSearch")&&h.pref.getBoolean(h.discover.local("chart"),true);}
    void toggleChart(){
        h.pref.edit().putBoolean(h.discover.local("chart"),!chartOn()).apply();
        if(!chartOn())chart.clear();
        nextChart=0;h.loaded();if(h.page==LIBRARY)refresh();
    }
    // Public schedules follow the guide preference until customised per service.
    // Reuse them across launches. No user or search text is sent to TVmaze.
    void refresh(){
        if(!h.updates.production()||(h.page!=LIBRARY&&h.page!=SEARCH)||!h.active||h.discover.io.isShutdown())return;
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
                        if(h.page==LIBRARY||h.page==SEARCH)h.loaded();else h.catalog.invalidate();
                    }
                });
            });
        }
        boolean n=enabled(NETFLIX),p=enabled(PRIME);
        if(loading||(!n&&!p)||now<nextSchedule)return;
        loading=true;nextSchedule=now+900000;
        h.discover.io.execute(()->{
            ArrayList<Title> a=new ArrayList<>(),b=new ArrayList<>();
            Set<String> seen=new HashSet<>();
            LocalDate today=LocalDate.now(Discover.UK);
            final String cache="releases-"+(n?"n":"")+(p?"p":"")+"-"+today;
            long age=h.discover.age(cache);
            ArrayList<Title> cached=h.discover.cached(cache);
            if(!cached.isEmpty()){
                for(Title t:cached)if(t.origin==Title.GUIDE){
                    if(n&&"Netflix".equals(t.provider))a.add(t);
                    if(p&&"Prime Video".equals(t.provider))b.add(t);
                }
                if(!a.isEmpty()||!b.isEmpty()){
                    boolean fresh=age>=0&&age<6*3600000L;
                    publish(serial,a,b,fresh);
                    if(fresh)return;
                }
                a.clear();b.clear();
            }
            boolean complete=true;
            for(int day=0;day<7&&(n&&a.size()<10||p&&b.size()<10);day++){
                if(serial!=generation||Thread.currentThread().isInterrupted())return;
                try{
                    if(day>0)Thread.sleep(820);
                    if(serial!=generation)return;
                    String path="https://api.tvmaze.com/schedule/web?date="+today.minusDays(day);
                    JSONArray result=new JSONArray(h.discover.get(path,3800000));
                    for(int i=0;i<result.length();i++){
                        JSONObject ep=result.optJSONObject(i),embed=ep==null?null:ep.optJSONObject("_embedded");
                        JSONObject show=embed==null?null:embed.optJSONObject("show");
                        String source=ServiceData.webService(show);
                        if(!("Netflix".equals(source)&&n||"Prime Video".equals(source)&&p))continue;
                        List<Title> target="Netflix".equals(source)?a:b;
                        if(target.size()>=14)continue;
                        Title t=Title.tv(show,ep);
                        if(t.title.isEmpty()||t.air>System.currentTimeMillis()||t.air<=0||!seen.add(t.key()))continue;
                        t.provider=source;t.season=today.minusDays(day).format(DateTimeFormatter.ofPattern("d MMM",Locale.UK));
                        t.sub=Title.words(t.season,t.provider,t.genre);
                        t.streamId=ServiceData.netflixId(show.optString("officialSite",""));
                        target.add(t);
                    }
                    if(day==1&&cached.isEmpty()&&(!a.isEmpty()||!b.isEmpty()))publish(serial,a,b,false);
                }catch(InterruptedException stop){Thread.currentThread().interrupt();return;}catch(Exception ignored){complete=false;break;}
            }
            if(serial!=generation)return;
            if(complete){
                ArrayList<Title> publicSchedule=new ArrayList<>(a);publicSchedule.addAll(b);
                h.discover.save(cache,publicSchedule);
            }
            publish(serial,a,b,true);
        });
    }
    private void publish(int serial,List<Title> netflixData,List<Title> primeData,boolean done){
        ArrayList<Title> a=new ArrayList<>(netflixData),b=new ArrayList<>(primeData);
        h.handler.post(()->{
                if(h.isDestroyed()||serial!=generation)return;
                if(done)loading=false;
                if(!a.isEmpty()&&enabled(NETFLIX)){netflix.clear();netflix.addAll(a);}
                if(!b.isEmpty()&&enabled(PRIME)){prime.clear();prime.addAll(b);}
                if(!a.isEmpty()||!b.isEmpty())nextSchedule=SystemClock.elapsedRealtime()+6*3600000L;
                if(h.page==LIBRARY||h.page==SEARCH)h.loaded();else h.catalog.invalidate();
        });
    }
}

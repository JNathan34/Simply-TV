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
    static final String BROWSE="browse/", MUSIC="music/";
    static final String[] NAMES={"Your library","Liked Songs","Top 50 · UK","New Music Friday","Hot Hits","Chill Hits"};
    static final String[] PATHS={"collection","collection/tracks","playlist/37i9dQZEVXbLnolsZ8PSNw",
        "playlist/37i9dQZF1DX4W3aJJYCDfV","playlist/37i9dQZF1DWY4lFlS4Pnso","playlist/37i9dQZF1DX4WYpdgoIcn6"};
    final Home h;
    final Map<String,String> anchors=new LinkedHashMap<>();
    final ArrayList<Title> chart=new ArrayList<>(),netflix=new ArrayList<>(),prime=new ArrayList<>();
    volatile int generation;
    long nextChart,nextSchedule;
    boolean chartBusy,loading;
    ServiceRows(Home home){h=home;}
    void clear(){
        generation++;chart.clear();netflix.clear();prime.clear();anchors.clear();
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
        return supports(pkg)&&(!optional(pkg)||h.pref.getBoolean(h.discover.local("use."+pkg),false));
    }
    void toggle(String pkg){
        if(!optional(pkg)||!supports(pkg))return;
        boolean value=!enabled(pkg);
        h.pref.edit().putBoolean(h.discover.local("use."+pkg),value).apply();
        if(!value)(NETFLIX.equals(pkg)?netflix:prime).clear();
        generation++;chartBusy=loading=false;nextSchedule=nextChart=0;
        h.loaded();if(h.page==LIBRARY)refresh();
    }
    String diagnostic(){return anchors.size()+"/"+chart.size()+"/"+netflix.size()+"/"+prime.size();}
    void browse(String id){
        if(id.startsWith(MUSIC)){
            if(!shown(SPOTIFY))return;
            for(int i=0;i<PATHS.length;i++)if(id.equals(MUSIC+i)){
                if(!h.openApp(SPOTIFY,Uri.parse("https://open.spotify.com/"+PATHS[i])))h.launch(SPOTIFY);
                return;
            }
            return;
        }
        if(!id.startsWith(BROWSE)||h.page!=LIBRARY)return;
        String pkg=id.substring(BROWSE.length());
        if(!supports(pkg))return;
        if(optional(pkg)&&!enabled(pkg)){h.panels.streaming(pkg);return;}
        String target=anchors.get(pkg);
        for(int i=1;i<h.catalog.rails.size();i++)if(h.catalog.rails.get(i).name.equals(target)){
            h.row=i+1;h.screen.reconcile();h.refresh();return;
        }
        if(YOUTUBE.equals(pkg))h.panels.open(Panels.YOUTUBE);
        else if(PLEX.equals(pkg)&&!h.lib.linked())h.shortcut("library");
        else if(optional(pkg))h.panels.streaming(pkg);
        else if(LIVE.equals(pkg)&&!h.discover.guideOn())h.panels.open(Panels.SOURCES);
        else h.launch(pkg);
    }
    void menu(Title chip){
        if(chip.id.startsWith(MUSIC)){h.panels.app(SPOTIFY);return;}
        if(!chip.id.startsWith(BROWSE))return;
        String pkg=chip.id.substring(BROWSE.length());
        if(optional(pkg))h.panels.streaming(pkg);
        else if(YOUTUBE.equals(pkg))h.panels.open(Panels.YOUTUBE);
        else if(shown(pkg))h.panels.app(pkg);
        else h.panels.open(Panels.SOURCES);
    }
    ArrayList<Title> directory(){
        anchors.clear();ArrayList<Title> out=new ArrayList<>();
        for(String id:new String[]{PLEX,YOUTUBE,SPOTIFY,LIVE,BBC,NETFLIX,PRIME})
            if(supports(id))out.add(new Title(Title.SHORTCUT,BROWSE+id,label(id)));
        return out;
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
    // Only when Library is open. Reuse the feed workers and keep public lists in RAM.
    void refresh(){
        if(!h.updates.production()||h.page!=LIBRARY||!h.active||h.discover.io.isShutdown())return;
        final int serial=generation;
        long now=SystemClock.elapsedRealtime();
        if(chartOn()&&!chartBusy&&now>=nextChart){
            chartBusy=true;nextChart=now+600000;
            h.discover.io.execute(()->{
                ArrayList<Title> found=new ArrayList<>();
                try{found.addAll(h.resultsScreen.trending());}catch(Exception ignored){}
                h.handler.post(()->{
                    if(h.isDestroyed()||serial!=generation)return;
                    chartBusy=false;
                    if(!found.isEmpty()&&chartOn()){
                        chart.clear();chart.addAll(found);nextChart=SystemClock.elapsedRealtime()+3*3600000L;
                        if(h.page==LIBRARY)h.loaded();else h.catalog.invalidate();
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
                }catch(InterruptedException stop){Thread.currentThread().interrupt();return;}catch(Exception ignored){break;}
            }
            h.handler.post(()->{
                if(h.isDestroyed()||serial!=generation)return;
                loading=false;
                if(!a.isEmpty()&&enabled(NETFLIX)){netflix.clear();netflix.addAll(a);}
                if(!b.isEmpty()&&enabled(PRIME)){prime.clear();prime.addAll(b);}
                if(!a.isEmpty()||!b.isEmpty())nextSchedule=SystemClock.elapsedRealtime()+6*3600000L;
                if(h.page==LIBRARY)h.loaded();else h.catalog.invalidate();
                if(h.panels.mode==Panels.STREAM)h.panels.build();
            });
        });
    }
}

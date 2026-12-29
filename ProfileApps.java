package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import java.util.*;

/** Keep the package inventory device-wide. Only the viewer's shelves, app
 * grid and pinned shortcuts change when somebody switches profile. */
final class ProfileApps {
    private final Home h;
    private final Set<String> selected=new LinkedHashSet<>();
    private boolean empty;
    ProfileApps(Home h){this.h=h;}
    String key(String field){return h.accounts.prefix()+field;}

    // Only legacy installations have unscoped fields.
    void migrate(){
        SharedPreferences prefs=h.pref;
        SharedPreferences.Editor e=prefs.edit();
        Set<String> owners=h.accounts.ids();
        owners.add(h.accounts.active);
        for(String field:new String[]{"fav","appOrder","homeUnpinned","quick.tiles"}){
            if(!prefs.contains(field))continue;
            for(String owner:owners){
                String target="local."+owner+"."+field;
                if(prefs.contains(target))continue;
                if(field.equals("homeUnpinned"))
                    e.putStringSet(target,new LinkedHashSet<>(prefs.getStringSet(field,Collections.emptySet())));
                else e.putString(target,prefs.getString(field,""));
            }
            e.remove(field);
        }
        e.apply();
    }
    // Take a snapshot for all existing viewers at the same time. A package
    // installed later on somebody else's profile is never implicitly selected.
    private void migrateSelection(){
        if(h.all.isEmpty()||h.pref.getBoolean("profileAppSelection",false))return;
        SharedPreferences.Editor edit=h.pref.edit();
        Set<String> owners=h.accounts.ids();
        owners.add(h.accounts.active);
        for(String owner:owners){
            String prefix="local."+owner+".";
            if(h.pref.contains(prefix+"appsSelected"))continue;
            Set<String> chosen=new LinkedHashSet<>();
            if(!h.pref.getBoolean("welcome.pending",false)){
                chosen.addAll(h.all.keySet());
                chosen.removeAll(h.pref.getStringSet(prefix+"appsHidden",Collections.emptySet()));
            }
            edit.putStringSet(prefix+"appsSelected",chosen).remove(prefix+"appsHidden");
        }
        edit.putBoolean("profileAppSelection",true).apply();
    }
    ArrayList<String> installed(){
        ArrayList<String> list=new ArrayList<>(h.all.keySet());
        list.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
        return list;
    }
    ArrayList<String> optionalApps(){
        ArrayList<String> list=installed();
        list.removeIf(StoreData::shop);
        return list;
    }
    String store(){
        return h.all.containsKey(StoreData.AMAZON)?StoreData.AMAZON:
            h.all.containsKey(StoreData.PLAY)?StoreData.PLAY:"";
    }
    void load(){
        migrateSelection();
        selected.clear();selected.addAll(h.pref.getStringSet(key("appsSelected"),Collections.emptySet()));
        // Treat stores as device features, including for profiles and backups
        // created before they became permanent. Keep the empty-profile prompt.
        selected.removeIf(StoreData::shop);
        empty=Collections.disjoint(selected,h.all.keySet());
        h.unpinned.clear();h.unpinned.addAll(h.pref.getStringSet(key("homeUnpinned"),Collections.emptySet()));
        ArrayList<String> preferred=new ArrayList<>(Arrays.asList(h.pref.getString(key("fav"),Home.INITIAL).split(",")));
        preferred.addAll(Arrays.asList(h.pref.getString(key("appOrder"),"").split(",")));
        ArrayList<String> installed=installed();
        h.fav.clear();h.fav.addAll(Navigation.order(preferred,installed,h.unpinned));
        if(!empty&&Collections.disjoint(selected,h.fav)){
            for(String id:installed)if(visible(id)){
                h.fav.add(id);h.unpinned.remove(id);savePins();break;
            }
        }
        if(h.panels.mode!=Panels.QUICK_EDIT)h.panels.dashboard.layout=null;
    }
    boolean empty(){return empty;}
    boolean visible(String id){return (StoreData.shop(id)||selected.contains(id))&&h.all.containsKey(id);}
    boolean showPlex(){
        return visible(Home.PLEX)||visible(Home.PLEZY);
    }
    boolean include(Title item){
        if(item.plex())return showPlex();
        if(item.origin==Title.VIDEO||item.origin==Title.CHANNEL)return visible(Home.YOUTUBE);
        if(item.origin==Title.PREVIEW)return visible(item.feed);
        if(item.origin==Title.GUIDE)return visible(h.guideApp(item.provider));
        if(item.origin==Title.APP)return visible(item.id);
        if(item.origin==Title.SHORTCUT&&item.id.startsWith("youtube-"))return visible(Home.YOUTUBE);
        if(item.origin==Title.SHORTCUT&&(item.id.startsWith(ServiceRows.MUSIC)||item.id.startsWith(SpotifySearch.PREFIX)))
            return visible(Home.SPOTIFY);
        return true;
    }
    List<Title> filter(List<Title> items){
        for(Title item:items)if(!include(item)){
            ArrayList<Title> filtered=new ArrayList<>(items);
            filtered.removeIf(t->!include(t));return filtered;
        }
        return items;
    }
    ArrayList<String> visible(Collection<String> ids){
        ArrayList<String> list=new ArrayList<>(ids);
        list.removeIf(id->!visible(id));return list;
    }
    ArrayList<String> grid(){
        List<String> order=new ArrayList<>(Arrays.asList(h.pref.getString(key("appOrder"),"").split(",")));
        order.addAll(h.fav);
        return Navigation.order(order,installed(),Collections.emptySet());
    }
    // Moving the visible tiles must not discard hidden apps or change their
    // positions when the viewer chooses to bring them back.
    ArrayList<String> merge(List<String> full,List<String> ordered){
        ArrayList<String> result=new ArrayList<>(full);
        Iterator<String> next=ordered.iterator();
        for(int i=0;i<result.size()&&next.hasNext();i++)
            if(visible(result.get(i)))result.set(i,next.next());
        return result;
    }
    void savePins(){
        h.pref.edit().putString(key("fav"),String.join(",",h.fav))
            .putStringSet(key("homeUnpinned"),new LinkedHashSet<>(h.unpinned)).apply();
    }
    void choose(Collection<String> ids){
        Set<String> wanted=new LinkedHashSet<>(ids);
        wanted.removeIf(StoreData::shop);
        h.pref.edit().putStringSet(key("appsSelected"),wanted).apply();
        load();
        // A deselected service must disappear from search, spotlight and
        // quick tiles as well as the app grid, without revoking its login.
        // The schedule cache is public and refresh() already keys it by the
        // enabled providers. Toggling a local app need not reload every row.
        h.services.shared.clear();h.finder.clear();h.resultsScreen.clear();h.screen.clearScene();
        h.loaded();h.services.refresh();
    }
    void toggle(String id){
        if(!h.all.containsKey(id)||StoreData.shop(id))return;
        Set<String> wanted=new LinkedHashSet<>(selected);
        if(!wanted.remove(id))wanted.add(id);
        choose(wanted);
    }
    void pick(Collection<String> ids,boolean add){
        Set<String> wanted=add?new LinkedHashSet<>(selected):new LinkedHashSet<>();
        wanted.addAll(ids);
        choose(wanted);
    }
    void menu(Panels p){
        p.heading="Apps on this profile";
        p.sub="Choose apps for Home, Apps and Library. Other profiles stay the same.";
        ArrayList<String> options=optionalApps();
        if(!options.isEmpty()){
            boolean all=selected.containsAll(options);
            p.option(all?"Clear selection":"Select all",()->choose(all?Collections.emptySet():options));
            p.icon(all?"hide":"check");
        }
        for(String id:options){
            p.toggle(h.all.get(id).name,visible(id),()->toggle(id));p.appIcon(id);
        }
        if(p.rows.isEmpty()){p.sub="No other apps installed.";p.option("Back",p::previous);p.icon("left");}
    }
}

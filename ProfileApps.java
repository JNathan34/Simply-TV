package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import java.util.*;

/** Keep the package inventory device-wide. Only the viewer's shelves, app
 * grid and pinned shortcuts change when somebody switches profile. */
final class ProfileApps {
    private final Home h;
    private final Set<String> hidden=new LinkedHashSet<>();
    ProfileApps(Home h){this.h=h;}
    String key(String field){return h.accounts.prefix()+field;}

    // Take one independent copy of the existing layout for each existing viewer.
    // A new profile added afterwards starts with all installed apps.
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
    ArrayList<String> installed(){
        ArrayList<String> list=new ArrayList<>(h.all.keySet());
        list.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
        return list;
    }
    void load(){
        hidden.clear();hidden.addAll(h.pref.getStringSet(key("appsHidden"),Collections.emptySet()));
        h.unpinned.clear();h.unpinned.addAll(h.pref.getStringSet(key("homeUnpinned"),Collections.emptySet()));
        ArrayList<String> preferred=new ArrayList<>(Arrays.asList(h.pref.getString(key("fav"),Home.INITIAL).split(",")));
        preferred.addAll(Arrays.asList(h.pref.getString(key("appOrder"),"").split(",")));
        ArrayList<String> installed=installed();
        h.fav.clear();h.fav.addAll(Navigation.order(preferred,installed,h.unpinned));
        // A package can be uninstalled outside the launcher. Preserve a way in.
        if(!installed.isEmpty()&&hidden.containsAll(installed)){
            hidden.remove(installed.get(0));saveVisibility();
        }
        if(!installed.isEmpty()&&hidden.containsAll(h.fav)){
            for(String id:installed)if(visible(id)){
                h.fav.add(id);h.unpinned.remove(id);savePins();break;
            }
        }
        if(h.panels.mode!=Panels.QUICK_EDIT)h.panels.dashboard.layout=null;
    }
    boolean visible(String id){return h.all.containsKey(id)&&!hidden.contains(id);}
    boolean showPlex(){
        return (!hidden.contains(Home.PLEX)&&!hidden.contains(Home.PLEZY))||visible(Home.PLEX)||visible(Home.PLEZY);
    }
    boolean include(Title item){
        if(hidden.isEmpty())return true;
        if(item.plex())return showPlex();
        if(item.origin==Title.VIDEO||item.origin==Title.CHANNEL)return !hidden.contains(Home.YOUTUBE);
        if(item.origin==Title.PREVIEW)return !hidden.contains(item.feed);
        if(item.origin==Title.APP)return !hidden.contains(item.id);
        return true;
    }
    List<Title> filter(List<Title> items){
        if(hidden.isEmpty())return items;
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
    private void saveVisibility(){
        h.pref.edit().putStringSet(key("appsHidden"),new LinkedHashSet<>(hidden)).apply();
    }
    void toggle(String id){
        if(!h.all.containsKey(id))return;
        if(visible(id)){
            if(visible(h.all.keySet()).size()<=1){h.toast("Keep at least one app");return;}
            hidden.add(id);
        }else hidden.remove(id);
        saveVisibility();load();
        h.services.shared.clear();
        h.finder.clear();h.resultsScreen.clear();h.screen.clearScene();h.loaded();
    }
    void menu(Panels p){
        p.heading="Apps on this profile";
        p.sub="Choose which apps you see. Other profiles and installed apps stay the same.";
        for(String id:installed()){
            p.toggle(h.all.get(id).name,visible(id),()->toggle(id));p.appIcon(id);
        }
        if(p.rows.isEmpty()){p.sub="No apps available.";p.option("Back",p::previous);p.icon("left");}
    }
}

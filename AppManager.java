package uk.plexpoint.tvhome;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import java.util.*;
import static uk.plexpoint.tvhome.Panels.*;

/** The same launchable apps as the grid. Package metadata is read off the UI thread. */
final class AppManager {
    private static final String SEEN="appChanges.seen",NOTES="appChanges.notices";
    private static final int LIMIT=12;
    private final Home h;
    private int generation;
    private final Map<String,Entry> entries=new HashMap<>();
    private static final class Entry {
        final String name,version;
        final long installed,updated;
        final boolean system;
        Entry(PackageInfo p){
            name=p.packageName;
            version=p.versionName==null?"":p.versionName;
            installed=p.firstInstallTime;updated=p.lastUpdateTime;
            system=(p.applicationInfo.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
        }
        String record(){return name+":"+installed+":"+updated;}
    }
    AppManager(Home home){h=home;}
    /** First observation establishes a silent baseline. Keep only the latest notice per app. */
    static List<String> changes(Set<String> before,List<String> now,String saved){
        HashMap<String,String> previous=new HashMap<>();
        if(before!=null)for(String s:before)previous.put(id(s),s);
        ArrayList<String> result=new ArrayList<>();
        Set<String> present=new HashSet<>();
        for(String record:now){
            String pkg=id(record);
            present.add(pkg);
            String old=previous.get(pkg);
            if(before==null||record.equals(old))continue;
            boolean install=old==null||!old.substring(0,old.lastIndexOf(':')).equals(record.substring(0,record.lastIndexOf(':')));
            result.add((install?"+":"=")+record);
        }
        result.sort((a,b)->Long.compare(time(b),time(a)));
        for(String n:saved.split(","))if(n.length()>1&&present.contains(id(n.substring(1)))&&now.contains(n.substring(1))&&!result.contains(n))result.add(n);
        return result.subList(0,Math.min(LIMIT,result.size()));
    }
    private static String id(String value){int p=value.indexOf(':');return p<0?value:value.substring(0,p);}
    private static long time(String n){try{return Long.parseLong(n.substring(n.lastIndexOf(':')+1));}catch(RuntimeException ex){return 0;}}
    void refresh(){
        final int ticket=++generation;
        Map<String,String> ids=new LinkedHashMap<>();
        for(Home.App a:h.all.values())ids.put(a.pkg,a.real);
        ids.put(h.getPackageName(),h.getPackageName());
        h.lib.io.execute(()->{
            Map<String,Entry> data=new HashMap<>();
            PackageManager pm=h.getPackageManager();
            for(Map.Entry<String,String> pair:ids.entrySet()){
                if(Thread.currentThread().isInterrupted())return;
                try{data.put(pair.getKey(),new Entry(pm.getPackageInfo(pair.getValue(),0)));}
                catch(PackageManager.NameNotFoundException|RuntimeException missing){ /* Package is changing. */ }
            }
            h.handler.post(()->{
                if(ticket!=generation||h.isDestroyed()||!h.active)return;
                entries.clear();entries.putAll(data);
                if(data.size()==ids.size()&&data.size()>1){
                    List<String> now=new ArrayList<>();
                    for(Entry meta:data.values())now.add(meta.record());
                    String old=h.pref.getString(NOTES,"");
                    Set<String> before=h.pref.getStringSet(SEEN,null);
                    Set<String> seen=new LinkedHashSet<>(now);
                    if(!seen.equals(before)){
                        String notices=String.join(",",changes(before,now,old));
                        h.pref.edit().putStringSet(SEEN,seen).putString(NOTES,notices).apply();
                    }
                }
                Panels p=h.panels;
                if(p.mode==MANAGE_APPS||p.mode==APP_INFO||p.mode==ACCOUNT){
                    String previous=p.mode==ACCOUNT?p.currentQuickKey():"";
                    p.build();if(p.mode==ACCOUNT)p.restoreQuickKey(previous);h.refresh();
                }
            });
        });
    }
    void clear(){h.pref.edit().remove(NOTES).apply();}
    void notices(Panels p){
        for(String n:h.pref.getString(NOTES,"").split(",")){
            if(n.length()<2)continue;
            String real=id(n.substring(1));
            String text=n.startsWith("+")?"App installed":"App updated";
            if(real.equals(h.getPackageName())){
                p.alert("change:"+n,"Simply TV",text,"download",real,()->p.push(ABOUT));continue;
            }
            for(Home.App a:h.all.values())if(a.real.equals(real)&&h.profileApps.visible(a.pkg)){
                p.alert("change:"+n,a.name,text,n.startsWith("+")?"add":"download",a.pkg,()->show(p,a.pkg));
                break;
            }
        }
    }
    private void show(Panels p,String pkg){p.app=pkg;p.push(APP_INFO);}
    void list(Panels p){
        p.heading="Your apps";
        ArrayList<String> list=h.profileApps.installed();
        for(String pkg:list){
            Entry e=entries.get(pkg);
            String version=e==null?"":e.version;
            if(version.length()>13)version=version.substring(0,12)+"…";
            p.value(h.all.get(pkg).name,version,()->show(p,pkg));p.appIcon(pkg);
        }
        if(list.isEmpty()){p.sub="No apps available.";p.option("Back",p::previous);p.icon("left");}
    }
    void details(Panels p){
        String pkg=p.app;
        Home.App app=h.all.get(pkg);
        if(app==null){p.heading="App removed";p.option("Back",p::previous);p.icon("left");return;}
        p.heading=app.name;
        Entry e=entries.get(pkg);
        if(e!=null){
            p.sub=e.version.isEmpty()?"":"Version "+e.version;
            if(e.system)p.sub+=p.sub.isEmpty()?"System app":"   ·   System app";
        }
        p.option("Open",()->h.launch(pkg));p.icon("play");
        if(!app.shop().isEmpty()){
            p.option("Check for updates",()->SetupStore.update(h,pkg));p.icon("download");
        }else if(StoreData.shop(pkg)){
            p.option("App updates",()->p.push(APP_UPDATES));p.icon("download");
        }
        if(e!=null&&!e.system&&!StoreData.shop(pkg)&&!pkg.equals(Home.LIVE)&&e.name.equals(app.real)&&!pkg.equals(h.getPackageName())){
            p.sub+=(p.sub.isEmpty()?"":"   ·   ")+"Uninstalling affects all profiles";
            p.option("Uninstall",()->{
                if(!h.open(new Intent(Intent.ACTION_DELETE,Uri.fromParts("package",app.real,null))))
                    h.toast("Uninstall isn’t available for this app.");
            });p.icon("trash");
        }
    }
}

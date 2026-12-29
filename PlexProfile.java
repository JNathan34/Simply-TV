package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import android.util.AtomicFile;
import java.io.File;
import java.util.Set;
import java.util.UUID;

/** One Plex installation per Simply TV profile, even when two people use the same server.
 * Workers capture this object before leaving the UI thread. Reopening the same profile
 * creates a new instance, so an old request can never become current again. */
final class PlexProfile {
    final String owner,client,sealed,artPrefix;
    final File snapshot;
    private final String key;

    private static String prefix(String id){return "local."+id+".plex.";}
    private static String clientId(String stored){
        try{return UUID.fromString(stored).toString();}
        catch(IllegalArgumentException invalid){return UUID.randomUUID().toString();}
    }
    PlexProfile(Home h){
        owner=h.accounts.active;
        key=prefix(owner);
        client=clientId(h.pref.getString(key+"client",""));
        sealed=h.pref.getString(key+"account","");
        snapshot=file(h,client);
        artPrefix="p"+client+"-";
    }
    private static File file(Home h,String client){
        return new File(h.getCacheDir(),"library-v6-"+client+".json");
    }
    boolean linked(){return !sealed.isEmpty();}
    boolean needsLink(SharedPreferences prefs){return !linked()&&prefs.getBoolean(key+"relink",false);}
    void link(SharedPreferences prefs,String encrypted){
        prefs.edit().putString(key+"client",client).putString(key+"account",encrypted).remove(key+"relink").apply();
    }
    void forget(SharedPreferences prefs){
        SharedPreferences.Editor e=prefs.edit().remove(key+"account").remove(key+"client")
            .remove(key+"player").remove(key+"name").remove(key+"viewer");
        String filters="local."+owner+".watchSections.";
        for(String k:prefs.getAll().keySet())if(k.startsWith(filters))e.remove(k);
        e.apply();
        new AtomicFile(snapshot).delete();
    }

    // Earlier releases kept exactly one device-wide grant. Move it once, before
    // account creation is possible. Never guess between existing named profiles.
    static void migrate(Home h){
        SharedPreferences prefs=h.pref;
        if(!prefs.contains("account")&&!prefs.contains("uuid"))return;
        Set<String> profiles=h.accounts.ids();
        String owner=profiles.isEmpty()?Accounts.GUEST:profiles.size()==1?profiles.iterator().next():null;
        String grant=prefs.getString("account","");
        SharedPreferences.Editor edit=prefs.edit().remove("account").remove("uuid").remove("server");
        File old=new File(h.getCacheDir(),"library-v5.json");
        if(!grant.isEmpty()&&owner!=null&&!prefs.contains(prefix(owner)+"account")){
            String client=clientId(prefs.getString("uuid",""));
            edit.putString(prefix(owner)+"client",client).putString(prefix(owner)+"account",grant);
            if(old.isFile())old.renameTo(file(h,client));
        }else if(!grant.isEmpty()&&owner==null){
            for(String id:profiles)if(!prefs.contains(prefix(id)+"account"))
                edit.putBoolean(prefix(id)+"relink",true);
        }
        edit.apply();
        new AtomicFile(old).delete();
        new AtomicFile(new File(h.getCacheDir(),"library-v4.json")).delete();
    }
}

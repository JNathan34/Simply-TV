package uk.plexpoint.tvhome;

import android.net.Uri;
import android.os.SystemClock;
import org.json.JSONObject;
import static uk.plexpoint.tvhome.Home.*;

/** Plezy resolves the requested viewer and checks its own PIN before playback.
 * Never pass a Plex token, Google identity or display-name guess to a player. */
final class PlezyProfiles {
    private static final String AUTO="home",CURRENT="current",NAMED="name";
    private final Home h;
    final TvKeys input=new TvKeys(true);
    private PlexProfile looking;
    private long retry;
    PlezyProfiles(Home h){this.h=h;}
    void clear(){looking=null;retry=0;input.reset();}
    private String key(String name){return h.accounts.prefix()+"plex."+name;}
    private String mode(){
        return h.pref.getString(key("player"),h.accounts.linked()&&!h.accounts.allowDeviceChannels()?AUTO:CURRENT);
    }
    private String named(){return h.pref.getString(key("name"),"");}
    private String homeId(){return h.pref.getString(key("viewer"),"");}
    boolean available(){
        if(!h.profileApps.visible(PLEZY)||!h.lib.linked())return false;
        try{
            // Use only the documented profile-aware links, confirmed in Plezy 2.26.
            String version=h.getPackageManager().getPackageInfo(h.installedId(PLEZY),0).versionName;
            String[] parts=version.split("[.]");
            int major=Integer.parseInt(parts[0]);
            return major>2||major==2&&Integer.parseInt(parts[1])>=26;
        }catch(Exception unsupported){return false;}
    }
    String label(){
        if(NAMED.equals(mode()))return named();
        return CURRENT.equals(mode())?"Current in Plezy":"Plex Home";
    }
    void identify(){
        if(h.floating()||!AUTO.equals(mode())||!homeId().isEmpty()||looking!=null||
            SystemClock.elapsedRealtime()<retry||!available()||h.lib.io.isShutdown())return;
        final PlexProfile source=h.lib.profile;
        looking=source;
        h.lib.io.execute(()->{
            String id="";
            try{
                JSONObject user=new JSONObject(h.lib.json(source,Library.API+"user",h.lib.unprotect(source.sealed),false));
                String uuid=user.optString("uuid","");
                if(uuid.matches("(?i)([a-f0-9]{16}|[a-f0-9]{32}|[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12})"))id=uuid;
            }catch(Exception unavailable){ /* An offline TV can still use an explicitly chosen name. */ }
            final String viewer=id;
            h.handler.post(()->{
                if(h.isDestroyed()||source!=looking||source!=h.lib.profile||!h.lib.linked())return;
                looking=null;
                if(viewer.isEmpty())retry=SystemClock.elapsedRealtime()+60000;
                else h.pref.edit().putString(key("viewer"),viewer).apply();
                if(h.panels.mode==Panels.PLAYER_PROFILE){h.panels.build();h.refresh();}
            });
        });
    }
    // Null means the account is still unknown. Never silently send an unscoped
    // play request in place of one that should have selected a specific person.
    Uri link(Title title){
        Uri.Builder uri=Uri.parse(title==null?"plezy://open":"plezy://play").buildUpon();
        if(title!=null)uri.appendQueryParameter("server",title.server).appendQueryParameter("id",title.id);
        String mode=mode();
        if(!CURRENT.equals(mode)&&available()){
            String viewer=NAMED.equals(mode)?named():homeId();
            if(viewer.isEmpty()){identify();return null;}
            uri.appendQueryParameter("profile",viewer);
        }
        return uri.build();
    }
    private void use(String mode,String name){
        h.pref.edit().putString(key("player"),mode).putString(key("name"),name).apply();
        retry=0;identify();h.panels.previous();
    }
    void menu(Panels p){
        p.heading="Plezy profile";
        p.sub="Plex Home matches your linked account. For a local Plezy profile, enter its exact name.";
        String state=looking!=null?"Checking…":homeId().isEmpty()&&retry>0?"Retry":AUTO.equals(mode())?"Selected":"";
        p.value("Match Plex Home",state,()->use(AUTO,""));
        p.value("Enter profile name",named(),()->{
            input.reset();input.set(named());p.push(Panels.PLAYER_NAME);
        });
        p.value("Use current in Plezy",CURRENT.equals(mode())?"Selected":"",()->use(CURRENT,""));
        p.option("Open Plezy to check",()->{p.close();h.launchPlayerApp(PLEZY);});
    }
    void key(int key){
        if(key==BACK){input.reset();h.panels.previous();}
        else if(key==LEFT||key==RIGHT)input.horizontal(key==LEFT?-1:1);
        else if(key==UP||key==DOWN)input.vertical(key==UP?-1:1);
        else if(key==OK&&input.press(false)){
            String name=input.query.trim();
            if(name.isEmpty()){h.toast("Enter the name shown in Plezy");return;}
            use(NAMED,name);input.reset();
        }
    }
}

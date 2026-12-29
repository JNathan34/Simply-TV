package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.OkHttpClient;
import org.json.JSONObject;

/** Opt-in, per-profile, event-driven layout backup. There is no background service. */
final class LayoutSync implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int LOOKUP=0, MANUAL=1, AUTO=2, REPLACE=3;
    private final Home h;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    final LibrarySync lists;
    private final OkHttpClient http=new OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
    private volatile int generation;
    private Future<?> work;
    private boolean busy,applying,replaceAutomatic;
    private long changes,stamp;
    private String proposed="",pendingOwner="";
    private Map<String,Object> pending;
    String message="",comparison="unchecked";
    LayoutSync(Home home){
        h=home;
        // Cancelling a layout preview must never cancel a pending Library edit.
        lists=new LibrarySync(h,io,new OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build());
        h.pref.registerOnSharedPreferenceChangeListener(this);
    }
    private String key(String n){return h.accounts.prefix()+"layout."+n;}
    String profileGrant(){return h.pref.getString(key("grant"),"");}
    private boolean linked(){return h.accounts.linked()&&h.pref.contains(key("grant"));}
    private boolean automatic(){return linked()&&h.pref.getBoolean(key("auto"),false);}
    private boolean unlocked(){return !h.guard.locked&&!h.guard.entering();}
    private String date(long time){return DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(time));}
    String date(){return date(stamp);}
    String diagnostic(){
        if(!linked())return "off";
        if(busy)return "busy";
        if(!automatic())return "manual";
        if(h.pref.getBoolean(key("dirty"),false))return "pending";
        return h.pref.getLong(key("last"),0)>0?"saved":"auto";
    }
    String summary(){
        if(!h.accounts.linked())return "Sign in with Google";
        if(!linked())return "Google Drive";
        if(busy)return "Working…";
        long last=h.pref.getLong(key("last"),0);
        if(automatic())return last>0?"Saved "+date(last):"Automatic";
        return "Manual";
    }
    void connect(String id,String grant){
        if(grant.isEmpty()||!h.accounts.ids().contains(id))throw new IllegalArgumentException();
        if(id.equals(h.accounts.active))profile();
        String prefix="local."+id+".layout.";
        h.pref.edit().putString(prefix+"grant",grant).putBoolean(prefix+"auto",false).putBoolean(prefix+"fresh",true)
            .remove("local."+id+".yt.checked")
            .remove(prefix+"dirty").remove(prefix+"revision").remove(prefix+"last").apply();
    }
    private void disconnect(){
        profile();
        SharedPreferences.Editor e=h.pref.edit();
        for(String n:new String[]{"grant","auto","dirty","last","revision","fresh"})e.remove(key(n));
        e.apply();
        message="Disconnected on this TV. Your files are still in Google Drive.";
        refresh();
    }
    private void refresh(){
        if(h.panels.mode==Panels.DRIVE||h.panels.mode==Panels.SETTINGS)h.panels.build();
        h.refresh();
    }
    void cancelLookup(){
        generation++;
        if(work!=null)work.cancel(true);
        http.dispatcher().cancelAll();
        busy=false;work=null;pending=null;proposed=pendingOwner="";
        h.handler.removeCallbacks(later);
    }
    void profile(){cancelLookup();lists.profile();replaceAutomatic=false;message="";comparison="unchecked";changes=stamp=0;}
    void close(){
        h.pref.unregisterOnSharedPreferenceChangeListener(this);
        profile();io.shutdownNow();
    }
    private final Runnable later=this::syncChanges;
    private void syncChanges(){
        if(!automatic()||busy||!unlocked()||h.welcome.visible||!h.pref.getBoolean(key("dirty"),false))return;
        run(AUTO,false);
    }
    private void schedule(){
        h.handler.removeCallbacks(later);
        h.handler.postDelayed(later,5500);
    }
    void resume(){
        lists.resume();
        if(automatic()&&h.pref.getBoolean(key("dirty"),false))schedule();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences pref,String name){
        if(applying||!LayoutData.watches(name,h.accounts.prefix())||!automatic()||!unlocked())return;
        changes++;
        pref.edit().putBoolean(key("dirty"),true).apply();
        schedule();
    }
    void find(boolean setup){run(LOOKUP,setup);}
    private void run(int operation,boolean setup){
        if(busy||!unlocked())return;
        if(!linked()){
            message="Sign in with Google to connect Drive.";
            if(setup)h.welcome.result(false,true);
            return;
        }
        final int job=++generation;
        final String prefix=h.accounts.prefix(),owner=h.accounts.active;
        final String sealed=h.pref.getString(key("grant"),"");
        final String known=h.pref.getString(key("revision"),"");
        final long savedAt=h.pref.getLong(key("last"),0);
        final boolean fresh=h.pref.getBoolean(key("fresh"),false);
        final boolean resumeAfterSave=operation==REPLACE?replaceAutomatic:automatic();
        final String approved=operation==REPLACE?proposed:known;
        final long capturedChanges=changes;
        final boolean clock=h.clock12;
        final Map<String,?> prefs=h.pref.getAll();
        h.handler.removeCallbacks(later);
        busy=true;pending=null;proposed=pendingOwner="";
        message=operation==LOOKUP?"Checking your Google Drive…":"Backing up this TV…";
        refresh();
        work=io.submit(()->{
            try{
                JSONObject token=new JSONObject(h.lib.unprotect(sealed));
                if(!owner.equals(token.getString("owner")))throw new DriveLayout.Problem("Reconnect Google Drive.");
                DriveLayout drive=new DriveLayout(http,()->job==generation,GoogleAuth.refresh(h,token),
                    access->h.google.upgradePhoto(owner,access,"layout"));
                DriveLayout.File remote=drive.latest();
                String rev=remote==null?"":remote.revision;
                boolean matches=remote==null?approved.isEmpty():remote.matches(approved);
                boolean previous=remote!=null&&savedAt>0&&known.startsWith(remote.id+".");
                JSONObject read=null;
                boolean equivalent=false,migrated=false;
                if(operation==LOOKUP||!matches&&previous){
                    read=remote==null?null:drive.download(remote);
                    if(read!=null&&previous&&savedAt==read.optLong("saved")){
                        JSONObject local=LayoutData.capture(prefs,prefix,clock,savedAt);
                        equivalent=LayoutData.decode(read,prefix).equals(LayoutData.decode(local,prefix));
                        migrated=!equivalent&&LayoutData.migrated(read,local,prefix);
                    }
                    if(read!=null){
                        DriveLayout.File checked=drive.latest();
                        if(checked==null||!rev.equals(checked.revision))
                            throw new DriveLayout.Problem("The backup changed. Check again to see the latest layout.");
                    }
                }
                if(operation==LOOKUP){
                    JSONObject data=read;
                    Map<String,Object> layout=data==null?null:LayoutData.decode(data,prefix);
                    long when=data==null?0:data.getLong("saved");
                    final String relation=layout==null?"empty":matches?"same":equivalent?"metadata":migrated?"migrating":
                        when==savedAt&&previous?"older-schema":savedAt==0?"untracked":"different";
                    finish(job,owner,()->{
                        comparison=relation;
                        if("metadata".equals(relation))h.pref.edit().putString(key("revision"),rev).apply();
                        proposed=rev;pendingOwner=owner;pending=layout;stamp=when;
                        // A first backup can start once setup finishes. Persist this
                        // decision in case Fire OS reclaims our process inside the store.
                        if((setup||fresh)&&layout==null){
                            h.pref.edit().remove(key("fresh")).putBoolean(key("auto"),true).putBoolean(key("dirty"),true).apply();
                            message="Automatic backup is on.";
                            if(!setup)schedule();
                        }else message=layout==null?"No backup yet. Choose Back up now to save this TV.":"Backup from "+date()+" found.";
                        if(setup)h.welcome.result(layout!=null,false);
                        else if(layout!=null&&h.panels.mode==Panels.DRIVE)h.panels.push(Panels.RESTORE_LAYOUT);
                    });
                }else if(!matches&&!equivalent&&!(migrated&&operation==MANUAL)&&(remote!=null||operation!=MANUAL)){
                    finish(job,owner,()->{
                        h.pref.edit().putBoolean(key("auto"),false).remove(key("dirty")).apply();
                        message="Backup changed elsewhere. Check Drive before replacing it.";
                        if(operation==MANUAL&&remote!=null&&h.panels.mode==Panels.DRIVE){
                            replaceAutomatic=resumeAfterSave;proposed=rev;pendingOwner=owner;h.panels.push(Panels.REPLACE_LAYOUT);
                        }
                    });
                }else{
                    long now=System.currentTimeMillis();
                    byte[] data=LayoutData.capture(prefs,prefix,clock,now).toString().getBytes(StandardCharsets.UTF_8);
                    DriveLayout.File saved=drive.upload(remote,data);
                    finish(job,owner,()->{
                        boolean again=changes!=capturedChanges;
                        h.pref.edit().putString(key("revision"),saved.revision).putLong(key("last"),now)
                            .remove(key("fresh")).putBoolean(key("auto"),resumeAfterSave).putBoolean(key("dirty"),again).apply();
                        message="Layout saved to your Google Drive.";comparison="same";
                        if(again&&automatic())schedule();
                    });
                }
            }catch(Exception failure){
                final String problem=failure instanceof DriveLayout.Problem?failure.getMessage():
                    failure instanceof org.json.JSONException?"This layout can’t be read by this version of Simply TV.":
                    "Couldn’t reach Google Drive. Your layout on this TV hasn’t changed.";
                finish(job,owner,()->{message=problem;if(setup)h.welcome.result(false,true);});
            }
        });
    }
    private void finish(int job,String owner,Runnable task){
        h.handler.post(()->{
            if(job!=generation||h.isDestroyed()||!owner.equals(h.accounts.active))return;
            busy=false;work=null;
            if(!unlocked())return;
            task.run();refresh();
        });
    }
    @SuppressWarnings("unchecked")
    boolean restore(){
        if(!unlocked()||!linked()||pending==null||!pendingOwner.equals(h.accounts.active))return false;
        applying=true;
        try{
            SharedPreferences.Editor e=h.pref.edit();
            // Older backups only stored pins and grid order. Never use the
            // entire device inventory when restoring to a brand-new profile.
            if(h.profileApps.empty()&&!pending.containsKey(h.personal("appsSelected"))){
                Set<String> choices=new LinkedHashSet<>();
                for(String field:new String[]{"fav","appOrder"}){
                    String value=(String)pending.get(h.personal(field));
                    if(value!=null&&!value.isEmpty())Collections.addAll(choices,value.split(","));
                }
                e.putStringSet(h.personal("appsSelected"),choices);
            }
            for(Map.Entry<String,Object> item:pending.entrySet()){
                String name=item.getKey();Object value=item.getValue();
                if(!LayoutData.watches(name,h.accounts.prefix()))return false;
                if(value instanceof Integer)e.putInt(name,(Integer)value);
                else if(value instanceof Boolean)e.putBoolean(name,(Boolean)value);
                else if(value instanceof String)e.putString(name,(String)value);
                else if(value instanceof Set)e.putStringSet(name,new LinkedHashSet<>((Set<String>)value));
                else return false;
            }
            e.putString(key("revision"),proposed).putLong(key("last"),stamp).remove(key("dirty"))
                .remove(key("fresh")).putBoolean(key("auto"),h.welcome.visible||automatic()||h.pref.getBoolean(key("fresh"),false)).apply();
            pending=null;message="Layout restored.";
            h.layoutRestored();
            return true;
        }finally{applying=false;}
    }
    void menu(Panels p){
        if(p.mode==Panels.RESTORE_LAYOUT||p.mode==Panels.REPLACE_LAYOUT){
            boolean restore=p.mode==Panels.RESTORE_LAYOUT;
            p.heading=restore?"Restore layout?":"Replace Drive backup?";
            p.sub=restore?"Use the backup from "+date()+" for this profile’s appearance, apps and rows? Other profiles, PINs and watch history stay the same.":
                "This backup is different from the one on this TV. Saving now replaces the copy in Google Drive.";
            p.option("Cancel",p::previous);
            p.option(restore?"Restore layout":"Replace backup",()->{
                if(!pendingOwner.equals(h.accounts.active))return;
                if(restore){if(restore())h.toast("Layout restored");}
                else{p.previous();run(REPLACE,false);}
            });
            return;
        }
        p.heading="Google Drive";
        p.sub=message.isEmpty()?"Keep your layout and Library files private in My Drive. Sign in with the same Google account on another TV to see your saved titles.":message;
        if(busy){p.option("Cancel",()->{cancelLookup();message="";});return;}
        if(!h.accounts.linked()){p.option("Sign in with Google",h.google::start);return;}
        if(!linked()){p.option("Connect Google Drive",h.google::drive);return;}
        p.toggle("Automatic layout backup",automatic(),()->{
            boolean on=!automatic();
            h.pref.edit().remove(key("fresh")).putBoolean(key("auto"),on).putBoolean(key("dirty"),on).apply();
            message=on?"Changes are saved to Google Drive.":"Automatic backup is off.";
            if(on)run(MANUAL,false);else h.handler.removeCallbacks(later);
        });
        p.option("Back up layout now",()->run(MANUAL,false));
        p.option("Restore layout from Drive",()->find(false));
        lists.menu(p);
        p.option("Reconnect Google Drive",h.google::drive);
        p.option("Disconnect Drive",this::disconnect);
    }
}

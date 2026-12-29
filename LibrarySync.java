package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import okhttp3.*;

/** Watchlist and likes have their own per-profile sync policy, separate from layout restores. */
final class LibrarySync {
    private final Home h;
    private final OkHttpClient http;
    private final ExecutorService io;
    private Future<?> work;
    private volatile int epoch;
    private long change,lastCheck,nextAttempt;
    private int failures;
    private String lastServer="",message="";
    private boolean busy,queued,manual;
    private final Runnable start=this::start;
    LibrarySync(Home h,ExecutorService executor,OkHttpClient client){this.h=h;io=executor;http=client;}
    private String key(String field){return h.personal("lists."+field);}
    private boolean linked(){return !h.floating()&&h.accounts.linked()&&!h.layouts.profileGrant().isEmpty();}
    boolean enabled(){return linked()&&h.pref.getBoolean(key("on"),true);}
    String diagnostic(){
        if(!enabled())return "off";
        if(busy)return "busy";
        if(failures>0)return "retry";
        if(h.pref.getBoolean(key("dirty"),false))return "pending";
        return h.pref.contains(key("last"))?"synced":"new";
    }
    String summary(){
        if(!enabled())return "On this TV only";
        if(busy)return "Syncing…";
        if(!message.isEmpty())return message;
        if(h.pref.getBoolean(key("dirty"),false))return "Waiting to sync";
        return h.pref.contains(key("last"))?"Synced":"Automatic";
    }
    void menu(Panels p){
        p.toggle("Sync watchlist and likes",enabled(),()->{
            boolean on=!enabled();
            profile();
            h.pref.edit().putBoolean(key("on"),on).apply();
            h.layouts.message=on?"Your watchlist and likes sync with this Google account.":"Library sync paused. Your lists stay on this TV and in Drive.";
            if(on)request(true);
        });
        if(enabled())p.value("Sync Library now",summary(),()->request(true));
    }
    void profile(){
        epoch++;change=lastCheck=nextAttempt=0;failures=0;manual=false;queued=false;
        busy=false;lastServer=message="";
        h.handler.removeCallbacks(start);
        if(work!=null)work.cancel(true);
        http.dispatcher().cancelAll();work=null;
    }
    void plexDisconnected(){
        // Clearing the local Plex cache isn't an instruction to unlike titles
        // on every TV. Re-read even if the same server reconnects immediately.
        profile();
        h.pref.edit().remove(key("revision")).remove(key("source")).apply();
    }
    private String writer(){
        String value=h.pref.getString(key("writer"),"");
        if(LibraryChoices.writer(value))return value;
        value=UUID.randomUUID().toString().replace("-","");
        h.pref.edit().putString(key("writer"),value).apply();
        return value;
    }
    // Commit the pending action in the same preferences edit as its visible
    // local result. A restart or a second tap cannot drop an offline removal.
    void record(SharedPreferences.Editor edit,Collection<Title> titles,boolean watch,boolean add)throws JSONException{
        if(!h.accounts.linked()||titles.isEmpty())return;
        String writer=writer();
        long now=Math.max(System.currentTimeMillis(),h.pref.getLong(key("clock"),0)+1);
        boolean changed=false;
        for(Title title:titles){
            LibraryChoices.Event event=LibraryChoices.Event.make(writer,title,watch,add,now);
            if(event==null)continue;
            edit.putString(key("event."+event.id),event.json().toString());
            changed=true;
        }
        if(!changed)return;
        edit.putLong(key("clock"),now).putBoolean(key("dirty"),true);
        change++;message="";nextAttempt=0;
        if(enabled())schedule(1050);
    }
    void resume(){
        if(!enabled()||h.welcome==null||h.welcome.visible||h.guard.inaccessible())return;
        if(h.pref.getBoolean(key("dirty"),false)||lastCheck==0||SystemClock.elapsedRealtime()-lastCheck>15000)
            schedule(1150);
    }
    void tick(long now){
        if(busy||queued||h.welcome.visible||h.guard.inaccessible()||h.panels.mode==Panels.AMBIENT||
            !enabled()||now<nextAttempt)return;
        if(lastCheck==0||h.pref.getBoolean(key("dirty"),false)||!lastServer.equals(h.lib.server)||
            h.page==Home.LIBRARY&&!h.overlay()&&now-lastCheck>=90000)schedule(750);
    }
    void request(boolean explicit){
        if(!enabled()||busy||h.guard.inaccessible())return;
        if(explicit){manual=true;message="";nextAttempt=0;start();}
        else if(SystemClock.elapsedRealtime()-lastCheck>15000)schedule(150);
    }
    private void schedule(long delay){
        if(busy||queued||SystemClock.elapsedRealtime()<nextAttempt)return;
        queued=true;
        h.handler.postDelayed(start,delay);
    }
    private void refresh(){
        if(h.panels.mode==Panels.DRIVE||h.panels.mode==Panels.SETTINGS)h.panels.build();
        h.refresh();
    }
    private void start(){
        queued=false;h.handler.removeCallbacks(start);
        if(busy||!enabled()||h.guard.inaccessible()||h.welcome.visible||
            (!h.active&&!h.pref.getBoolean(key("dirty"),false)))return;
        final String owner=h.accounts.active,grant=h.layouts.profileGrant(),server=h.lib.server;
        final String writer=writer(),prefix=key("event.");
        final boolean first=!h.pref.getBoolean(key("migrated"),false);
        final Map<String,String> pending=new HashMap<>();
        if(h.pref.getBoolean(key("dirty"),false))for(Map.Entry<String,?> field:h.pref.getAll().entrySet())
            if(field.getKey().startsWith(prefix)&&field.getValue() instanceof String)pending.put(field.getKey(),(String)field.getValue());
        final String known=manual||!server.equals(h.pref.getString(key("source"),""))?"":h.pref.getString(key("revision"),"");
        final boolean notify=manual;manual=false;
        final ArrayList<Title> saved=new ArrayList<>(h.catalog.saved.values()),liked=new ArrayList<>(h.catalog.likes.values());
        final long edits=change;
        final int job=++epoch;
        busy=true;message="";refresh();
        work=io.submit(()->{
            try{
                JSONObject token=new JSONObject(h.lib.unprotect(grant));
                if(!owner.equals(token.getString("owner")))throw new DriveLayout.Problem("Reconnect Google Drive.");
                DriveLayout drive=new DriveLayout(http,()->job==epoch,GoogleAuth.refresh(h,token));
                LibraryTransfer.Result result=LibraryTransfer.sync(drive,owner,writer,known,first,saved,liked,
                    server,pending.values(),System.currentTimeMillis());
                h.handler.post(()->{
                    if(!valid(job,owner,grant))return;
                    if(edits!=change||!server.equals(h.lib.server)){
                        schedule(400);refresh();return;
                    }
                    SharedPreferences.Editor edit=h.pref.edit().putBoolean(key("migrated"),true)
                        .putString(key("revision"),result.revision).putString(key("source"),server)
                        .putLong(key("last"),System.currentTimeMillis()).remove(key("dirty"));
                    for(String name:pending.keySet())edit.remove(name);
                    if(result.latest>h.pref.getLong(key("clock"),0))edit.putLong(key("clock"),result.latest);
                    if(result.watch!=null){
                        edit.putString(h.personal("saved"),result.watchJson).putString(h.personal("likes"),result.likesJson);
                        h.catalog.saved.clear();h.catalog.saved.putAll(result.watch);
                        h.catalog.likes.clear();h.catalog.likes.putAll(result.likes);
                    }
                    edit.apply();
                    failures=0;nextAttempt=0;lastCheck=SystemClock.elapsedRealtime();lastServer=server;
                    if(result.watch!=null){h.loaded();if(h.panels.mode==Panels.TITLE)h.panels.build();}
                    if(notify)h.layouts.message="Watchlist and likes synced with Google Drive.";
                    refresh();
                });
            }catch(Exception failure){
                h.handler.post(()->{
                    if(!valid(job,owner,grant))return;
                    failures=Math.min(5,failures+1);
                    nextAttempt=SystemClock.elapsedRealtime()+(15000L<<(failures-1));
                    message="Will retry";
                    if(notify)h.layouts.message=failure instanceof DriveLayout.Problem?failure.getMessage():
                        "Couldn’t sync your Library. Your choices are saved on this TV.";
                    refresh();
                });
            }
        });
    }
    private boolean valid(int job,String owner,String grant){
        if(job!=epoch||h.isDestroyed())return false;
        busy=false;work=null;
        return owner.equals(h.accounts.active)&&enabled()&&grant.equals(h.layouts.profileGrant())&&!h.guard.inaccessible();
    }
}

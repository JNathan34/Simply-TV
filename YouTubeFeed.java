package uk.plexpoint.tvhome;

import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** Device-only, read-only YouTube sync. No browser cookies, watch-history API or background service. */
final class YouTubeFeed {
    final Home h;
    ArrayList<Title> subscriptions=new ArrayList<>(),uploads=new ArrayList<>(),recent=new ArrayList<>();
    final Map<String,Long> openedAt=new HashMap<>();
    String state="off",cacheState="idle";
    boolean busy,limited;
    int scanTotal,scanned,unavailable;
    private static final String MISSING_LIST="missing-list";
    long next,updated;
    private final ExecutorService control=Executors.newFixedThreadPool(2),pages=Executors.newFixedThreadPool(3);
    private final ExecutorService disk=Executors.newSingleThreadExecutor();
    private final OkHttpClient web=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(5,TimeUnit.SECONDS).callTimeout(13,TimeUnit.SECONDS).build();
    private static final class Session {
        final String owner,sealed;
        final Map<String,String> lists=new ConcurrentHashMap<>();
        String token="";
        long expires;
        Session(String owner,String grant){this.owner=owner;sealed=grant;}
        void access(String value,long seconds){
            token=value;expires=SystemClock.elapsedRealtime()+Math.max(1,Math.min(86400,seconds)-90)*1000;
        }
    }
    private volatile Session session;
    private boolean checkingProfile;
    private long retryProfile;
    private volatile int generation;
    private int writes;
    private static final class Failed extends IOException {
        final String reason;
        Failed(String why){reason=why;}
    }
    YouTubeFeed(Home owner){h=owner;}
    private String key(String suffix){return h.accounts.prefix()+"yt."+suffix;}
    boolean visible(){return !h.pref.getBoolean(key("hidden"),false);}
    boolean hasSetup(){return visible()&&h.accounts.linked()&&h.pref.contains(key("grant"));}
    boolean relink(){return visible()&&h.accounts.linked()&&h.pref.getBoolean(key("expired"),false);}
    boolean recording(){return visible()&&h.accounts.linked()&&h.pref.getBoolean(key("remember"),true);}
    boolean picks(){return h.pref.getBoolean(h.accounts.prefix()+"youtubePicks",h.pref.getBoolean("youtubePicks",true));}
    void setPicks(boolean on){h.pref.edit().putBoolean(h.accounts.prefix()+"youtubePicks",on).apply();}
    void toggleVisible(){
        boolean show=!visible();
        h.pref.edit().putBoolean(key("hidden"),!show).apply();
        // Hiding pauses this profile, retaining its grant and saved entries for a later opt-in.
        profile();h.panels.directory.clear();h.screen.channelNames=Collections.emptyMap();
        h.services.shared.clear();h.services.chart.clear();h.services.nextChart=0;
        h.finder.clear();h.resultsScreen.clear();h.screen.clearScene();
        if(show){restore();checkProfile();}
        h.discover.sync(true);h.loaded();h.services.refresh();h.panels.build();
    }
    String diagnostic(){return state+"/"+subscriptions.size()+"/"+uploads.size()+"/"+recent.size();}
    String status(){
        if(busy&&scanTotal>0)return "Checking "+scanned+" of "+scanTotal+" channels…";
        if(busy)return subscriptions.isEmpty()?"Syncing subscriptions…":"Syncing videos…";
        switch(state){
            case "expired":return "Reconnect to refresh";
            case "quota":return "YouTube daily limit reached";
            case "api":return "Check YouTube API access";
            case "channel":return "Choose a YouTube channel";
            case "offline":return "Offline · Try again";
            case "partial":return "Some uploads unavailable";
            case "ready":return subscriptions.size()+(limited?"+":"")+(subscriptions.size()==1?" subscription":" subscriptions")+
                (unavailable==0?"":" · "+unavailable+" without a public feed");
            default:return hasSetup()?"Connected":"Connect YouTube";
        }
    }
    void profile(){
        generation++;writes++;session=null;web.dispatcher().cancelAll();
        checkingProfile=false;retryProfile=0;
        subscriptions=new ArrayList<>();uploads=new ArrayList<>();recent=new ArrayList<>();openedAt.clear();
        next=updated=0;scanTotal=scanned=unavailable=0;busy=limited=false;state="off";cacheState="idle";
    }
    void close(){profile();control.shutdownNow();pages.shutdownNow();disk.shutdown();}
    private void post(Session current,Runnable r){
        h.handler.post(()->{if(current==session&&!h.isDestroyed()&&h.accounts.active.equals(current.owner))r.run();});
    }
    private void check(Session current)throws InterruptedIOException{
        if(current!=session||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    private File snapshot(String owner){
        if(!owner.matches("[a-f0-9]{64}"))throw new IllegalArgumentException();
        return new File(h.getCacheDir(),"subscriptions-v1-"+owner);
    }
    void purge(String owner){
        if(!owner.matches("[a-f0-9]{64}"))return;
        h.panels.directory.clear();
        h.art.clearChannelArt();
        disk.execute(()->new android.util.AtomicFile(snapshot(owner)).delete());
    }
    private void prepareDirectory(Session s,ArrayList<Title> rows){
        if(rows.isEmpty()){h.screen.channelNames=Collections.emptyMap();return;}
        final android.graphics.Typeface face=h.screen.medium;
        control.execute(()->{
            ChannelDirectory prepared=new ChannelDirectory();prepared.load(rows,true);
            Map<Title,Screen.ChannelName> names=Screen.prepareNames(rows,face);
            post(s,()->{
                if(subscriptions==rows){h.screen.channelNames=names;if(h.panels.mode==Panels.SUBS)h.refresh();}
                if(subscriptions==rows&&h.panels.mode!=Panels.SUBS&&!h.resultsScreen.fromDirectory&&
                        h.panels.directory.from!=rows)h.panels.directory=prepared;
            });
        });
    }
    private void saveSnapshot(Session s){
        final YouTubeSnapshot data=new YouTubeSnapshot(subscriptions,uploads,limited,System.currentTimeMillis());
        disk.execute(()->{
            try{
                check(s);
                byte[] bytes=h.lib.protect(data.encode(s.owner)).getBytes(StandardCharsets.UTF_8);
                check(s);
                android.util.AtomicFile file=new android.util.AtomicFile(snapshot(s.owner));
                FileOutputStream stream=file.startWrite();
                try{
                    stream.write(bytes);
                    if(s==session)file.finishWrite(stream);else file.failWrite(stream);
                }catch(Exception failure){file.failWrite(stream);throw failure;}
                post(s,()->cacheState="saved");
            }catch(Exception problem){post(s,()->cacheState="writeError");}
        });
    }
    private void loadSnapshot(Session s){
        busy=true;state="sync";
        disk.execute(()->{
            try{
                check(s);File file=snapshot(s.owner);
                if(!file.isFile()||file.length()>1700000)throw new IOException();
                String envelope=new String(new android.util.AtomicFile(file).readFully(),StandardCharsets.UTF_8);
                long now=System.currentTimeMillis();
                YouTubeSnapshot data=YouTubeSnapshot.decode(h.lib.unprotect(envelope),s.owner,now);
                post(s,()->{
                    busy=false;state="ready";cacheState="hit";subscriptions=data.channels;uploads=data.videos;limited=data.more;
                    prepareDirectory(s,subscriptions);
                    long age=Math.max(0,now-data.when);
                    updated=SystemClock.elapsedRealtime()-age;next=updated+YouTubeSnapshot.REFRESH;
                    changed();
                    if(age>=YouTubeSnapshot.REFRESH)sync(true);
                    else control.execute(()->{
                        // Check the refresh token even when fresh metadata saves the full feed fetch.
                        try{bearer(s);post(s,()->{if(cacheState.equals("hit"))cacheState="verified";});}
                        catch(Exception failure){
                            String reason=reason(failure);
                            post(s,()->{if(!busy&&reason.equals("expired"))failed(reason);else if(!busy)next=SystemClock.elapsedRealtime()+300000;});
                        }
                    });
                });
            }catch(Exception ignored){
                if(s==session)new android.util.AtomicFile(snapshot(s.owner)).delete();
                post(s,()->{busy=false;cacheState="miss";sync(true);});
            }
        });
    }
    void restore(){
        if(!visible()||!h.accounts.linked())return;
        final int version=generation;
        final String blob=h.pref.getString(key("opened"),"");
        final String owner=h.accounts.active;
        if(!blob.isEmpty()){
            final int serial=writes;
            disk.execute(()->{
                try{
                    JSONObject object=new JSONObject(h.lib.unprotect(blob));
                    if(!owner.equals(object.getString("owner")))return;
                    ArrayList<Title> data=Title.unpack(object.getJSONArray("items"));
                    JSONObject times=object.getJSONObject("times");
                    h.handler.post(()->{
                        if(version!=generation||serial!=writes||h.isDestroyed())return;
                        recent=YouTubeData.remember(data,null);
                        for(Title item:recent)openedAt.put(item.id,times.optLong(item.id,0));
                        prune();h.loaded();
                    });
                }catch(Exception ignored){}
            });
        }
        if(hasSetup()){
            session=new Session(owner,h.pref.getString(key("grant"),""));
            loadSnapshot(session);
        }else if(relink())state="expired";
    }
    // A previous Google sign-in may already include explicitly granted read-only
    // access. Never treat an ID token, a Drive scope or the presence of an app
    // as permission. A deliberate disconnect stays disconnected.
    boolean mayReuse(){
        return visible()&&h.accounts.linked()&&!hasSetup()&&!relink()&&!h.pref.getBoolean(key("off"),false)
            &&!h.pref.getBoolean(key("checked"),false)&&h.all.containsKey(Home.YOUTUBE);
    }
    void checkProfile(){
        if(checkingProfile||!h.active||h.floating()||h.guard.inaccessible()||h.welcome.visible||
            h.google.step!=GoogleLogin.Step.OFF||SystemClock.elapsedRealtime()<retryProfile||!mayReuse())return;
        final String owner=h.accounts.active,grant=h.layouts.profileGrant();
        if(grant.isEmpty())return;
        final int job=generation;
        checkingProfile=true;
        control.execute(()->{
            JSONObject result=null;
            try{
                JSONObject sealed=new JSONObject(h.lib.unprotect(grant));
                // The Home shortcut cancels the interactive sign-in client.
                // Keep this scoped to the feed client so returning Home cannot
                // abort the check. Switching profiles still cancels it.
                if(owner.equals(sealed.optString("owner"))&&job==generation){
                    try(Response response=web.newCall(GoogleAuth.refresh(h,sealed)).execute()){
                        if(response.isSuccessful())result=new JSONObject(new String(Artwork.read(response,65536),StandardCharsets.UTF_8));
                    }
                }
            }catch(Exception unavailable){ /* Retry only while this profile is active. */ }
            final JSONObject reply=result;
            h.handler.post(()->{
                if(job!=generation||h.isDestroyed())return;
                checkingProfile=false;
                if(!h.active||h.guard.inaccessible()||!owner.equals(h.accounts.active)||!mayReuse()||
                    !grant.equals(h.layouts.profileGrant())||h.google.step!=GoogleLogin.Step.OFF)return;
                if(reply==null||reply.optString("access_token").isEmpty()){
                    retryProfile=SystemClock.elapsedRealtime()+120_000L;return;
                }
                if(!YouTubeData.readOnly(reply.optString("scope"))){
                    h.pref.edit().putBoolean(key("checked"),true).apply();return;
                }
                attach(grant,reply.optString("access_token"),reply.optLong("expires_in",3600),false);
            });
        });
    }
    void connected(String grant,String token,long seconds){
        attach(grant,token,seconds,true);
    }
    private void attach(String grant,String token,long seconds,boolean manual){
        if(!visible()||!h.accounts.linked()||grant.isEmpty()||token.isEmpty())return;
        web.dispatcher().cancelAll();
        h.pref.edit().putString(key("grant"),grant).remove(key("expired")).remove(key("off")).apply();
        Session s=new Session(h.accounts.active,grant);s.access(token,seconds);session=s;
        busy=false;next=0;
        if(manual){h.panels.close();h.toast("Syncing YouTube subscriptions");}
        changed();sync(true);
    }
    void disconnect(){
        purge(h.accounts.active);
        h.pref.edit().remove(key("grant")).remove(key("expired")).remove(key("opened")).remove(key("remember"))
            .putBoolean(key("off"),true).apply();
        profile();h.resultsScreen.clear();h.discover.sync(true);h.loaded();
        h.toast("YouTube disconnected from this profile");
    }
    void toggleRecording(){h.pref.edit().putBoolean(key("remember"),!recording()).apply();h.refresh();}
    private void storeRecent(){
        final int serial=++writes;
        final String field=key("opened"),owner=h.accounts.active;
        // Invalidate the old value before a clear, even if the new encryption fails.
        if(recent.isEmpty()){h.pref.edit().remove(field).apply();return;}
        ArrayList<Title> data=new ArrayList<>(recent);
        Map<String,Long> times=new HashMap<>(openedAt);
        disk.execute(()->{
            try{
                String blob=h.lib.protect(new JSONObject().put("owner",owner).put("items",Title.pack(data))
                    .put("times",new JSONObject(times)).toString());
                h.handler.post(()->{
                    if(serial==writes&&!h.isDestroyed()&&owner.equals(h.accounts.active))h.pref.edit().putString(field,blob).apply();
                });
            }catch(Exception failure){h.handler.post(()->{if(serial==writes)h.toast("Couldn’t save recently opened videos");});}
        });
    }
    private void prune(){
        long now=System.currentTimeMillis();
        if(recent.removeIf(t->openedAt.getOrDefault(t.id,0L)<now-YouTubeData.RECENT_TTL||openedAt.get(t.id)>now+86400000L)){
            openedAt.keySet().removeIf(id->!hasRecent(id));storeRecent();h.loaded();
        }
    }
    boolean hasRecent(String id){for(Title p:recent)if(p.id.equals(id))return true;return false;}
    void opened(Title t){
        if(!recording()||t.origin!=Title.VIDEO||!YouTubeData.videoId(t.id))return;
        recent=YouTubeData.remember(recent,t);openedAt.put(t.id,System.currentTimeMillis());
        openedAt.keySet().removeIf(id->!hasRecent(id));storeRecent();h.loaded();
    }
    void forget(String id){
        if(id==null){recent=new ArrayList<>();openedAt.clear();}
        else{recent=new ArrayList<>(recent);recent.removeIf(t->t.id.equals(id));openedAt.remove(id);}
        storeRecent();h.loaded();h.toast(id==null?"Recently opened videos cleared":"Removed from recently opened");
    }
    private JSONObject request(Session s,Request req,boolean auth)throws Exception{
        check(s);
        try(Response res=web.newCall(req).execute()){
            if(res.isSuccessful())return new JSONObject(new String(Artwork.read(res,2100000),StandardCharsets.UTF_8));
            String cause="";
            if(res.body()!=null){
                try(InputStream in=res.body().byteStream();ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
                    byte[] bytes=new byte[2048];
                    for(int n;(n=in.read(bytes))!=-1&&buffer.size()<32768;)buffer.write(bytes,0,n);
                    cause=buffer.toString("UTF-8").toLowerCase(Locale.ROOT);
                }
            }
            if(res.code()==401||auth&&cause.contains("invalid_grant")||cause.contains("insufficientpermissions"))throw new Failed("expired");
            if(res.code()==429||cause.contains("quotaexceeded")||cause.contains("dailylimitexceeded"))throw new Failed("quota");
            if(cause.contains("youtubesignuprequired")||cause.contains("channelnotfound"))throw new Failed("channel");
            if(!auth&&req.url().encodedPath().endsWith("/playlistItems")&&YouTubeData.unavailablePlaylist(res.code(),cause))
                throw new Failed(MISSING_LIST);
            if(res.code()==403||res.code()==400)throw new Failed("api");
            throw new IOException();
        }
    }
    private String bearer(Session s)throws Exception{
        synchronized(s){
            check(s);
            if(!s.token.isEmpty()&&SystemClock.elapsedRealtime()<s.expires)return s.token;
            JSONObject access;
            try{access=new JSONObject(h.lib.unprotect(s.sealed));}catch(Exception bad){throw new Failed("expired");}
            if(!s.owner.equals(access.optString("owner")))throw new Failed("expired");
            JSONObject value=request(s,GoogleAuth.refresh(h,access),true);
            if(!YouTubeData.readOnly(value.optString("scope",GoogleLogin.YT_SCOPE)))throw new Failed("expired");
            s.access(value.getString("access_token"),value.optLong("expires_in",3600));
            h.google.upgradePhoto(s.owner,s.token,"subscriptions");
            return s.token;
        }
    }
    private JSONObject api(Session s,String resource,String... args)throws Exception{
        Uri.Builder url=Uri.parse("https://youtube.googleapis.com/youtube/v3/").buildUpon().appendPath(resource);
        for(int i=0;i<args.length;i+=2)if(!args[i+1].isEmpty())url.appendQueryParameter(args[i],args[i+1]);
        return request(s,new Request.Builder().url(url.build().toString()).header("Authorization","Bearer "+bearer(s)).build(),false);
    }
    private void resolve(Session s,Collection<Title> wanted)throws Exception{
        ArrayList<String> missing=new ArrayList<>();
        for(Title t:wanted)if(YouTubeData.channelId(t.id)&&!s.lists.containsKey(t.id))missing.add(t.id);
        for(int i=0;i<missing.size();i+=50){
            check(s);
            s.lists.putAll(YouTubeData.uploads(api(s,"channels","part","contentDetails",
                "id",String.join(",",missing.subList(i,Math.min(i+50,missing.size()))),
                "maxResults","50","fields","items(id,contentDetails/relatedPlaylists/uploads)")));
        }
    }
    private ArrayList<Title> videos(Session s,Title channel,int count)throws Exception{
        String list=s.lists.get(channel.id);
        if(list==null)return new ArrayList<>();
        return YouTubeData.videos(api(s,"playlistItems","part","snippet,contentDetails","playlistId",list,
            "maxResults",Integer.toString(count),"fields","items(snippet(title,description,resourceId/videoId,videoOwnerChannelId,publishedAt),contentDetails/videoPublishedAt)"),channel);
    }
    interface Listener {void done(ArrayList<Title> items,String error);}
    void browse(Title channel,Listener callback){
        Session s=session;
        if(s==null||!YouTubeData.channelId(channel.id)){callback.done(new ArrayList<>(),"Reconnect YouTube in Your services.");return;}
        control.execute(()->{
            try{
                resolve(s,Collections.singletonList(channel));
                ArrayList<Title> items=videos(s,channel,30);
                post(s,()->callback.done(items,items.isEmpty()?"No public videos from this channel.":""));
            }catch(Exception failure){
                String reason=reason(failure);
                post(s,()->{
                    if(reason.equals("expired"))failed(reason);
                    callback.done(new ArrayList<>(),reason.equals("expired")?"Reconnect YouTube in Your services.":"Couldn’t load this channel. Try again later.");
                });
            }
        });
    }
    private static String reason(Exception failure){
        Throwable cause=failure instanceof ExecutionException?failure.getCause():failure;
        return cause instanceof Failed?((Failed)cause).reason:"offline";
    }
    private void changed(){
        if(h.panels.mode==Panels.YOUTUBE||h.panels.mode==Panels.SOURCES||h.panels.mode==Panels.SUBS)h.panels.build();
        h.loaded();
    }
    private void failed(String reason){
        busy=false;state=reason;next=SystemClock.elapsedRealtime()+(reason.equals("quota")?3600000:300000);
        if(reason.equals("expired")){
            purge(h.accounts.active);cacheState="idle";session=null;web.dispatcher().cancelAll();
            h.pref.edit().remove(key("grant")).putBoolean(key("expired"),true).apply();
            subscriptions=new ArrayList<>();uploads=new ArrayList<>();
            h.toast("Reconnect YouTube in Your services");
        }else if(h.active)h.toast("YouTube · "+status());
        changed();
    }
    void sync(boolean force){sync(force,false);}
    void sync(boolean force,boolean full){
        if(!visible())return;
        prune();
        Session s=session;
        if(s==null){checkProfile();return;}
        if(busy)return;
        long now=SystemClock.elapsedRealtime();
        if(updated!=0&&now-updated>YouTubeData.SNAPSHOT_TTL){
            subscriptions=new ArrayList<>();uploads=new ArrayList<>();updated=0;changed();
        }
        if(!force&&now<next)return;
        busy=true;state="sync";scanTotal=full?subscriptions.size():0;scanned=0;
        ArrayList<Title> opened=new ArrayList<>(recent);
        for(Collection<Title> signal:Arrays.asList(h.catalog.likes.values(),h.catalog.saved.values()))
            for(Title item:signal)if(item.origin==Title.VIDEO)opened.add(item);
        control.execute(()->{
            try{
                LinkedHashMap<String,Title> channels=new LinkedHashMap<>();
                Set<String> seen=new HashSet<>();
                String pageToken="";
                for(int i=0;i<20;i++){
                    JSONObject page=api(s,"subscriptions","part","snippet,contentDetails","order","relevance","mine","true",
                        "maxResults","50","pageToken",pageToken,"fields",
                        "nextPageToken,items(snippet(title,thumbnails,resourceId/channelId),contentDetails/newItemCount)");
                    YouTubeData.channels(page,channels);
                    pageToken=page.optString("nextPageToken","");
                    if(pageToken.isEmpty()||!seen.add(pageToken)||channels.size()>=YouTubeData.MAX_CHANNELS)break;
                }
                check(s);
                boolean more=!pageToken.isEmpty();
                ArrayList<Title> all=new ArrayList<>(channels.values());
                s.lists.keySet().retainAll(channels.keySet());
                post(s,()->{
                    subscriptions=all;limited=more;prepareDirectory(s,subscriptions);
                    uploads=YouTubeData.latest(uploads,channels.keySet());
                    changed();
                });
                // Only a deliberate full check may visit every channel's uploads playlist.
                // Routine refreshes stay capped, including those on a low-memory Fire Stick.
                ArrayList<Title> wanted=full?all:YouTubeData.sample(all,opened,System.currentTimeMillis()/3600000);
                resolve(s,wanted);
                ArrayList<Title> items=new ArrayList<>();
                int failures=0,missing=0;
                java.util.concurrent.atomic.AtomicInteger retries=new java.util.concurrent.atomic.AtomicInteger(3);
                // Start a few at a time. A quota or account error stops further requests.
                for(int base=0;base<wanted.size();base+=3){
                    check(s);
                    if(full&&base%24==0){
                        int done=base;
                        post(s,()->{
                            scanTotal=wanted.size();scanned=done;
                            if(h.panels.mode==Panels.YOUTUBE){h.panels.build();h.refresh();}
                        });
                    }
                    List<Future<ArrayList<Title>>> batch=new ArrayList<>();
                    for(int at=base;at<Math.min(wanted.size(),base+3);at++){
                        Title channel=wanted.get(at);
                        batch.add(pages.submit(()->{
                            try{return videos(s,channel,full?4:5);}
                            catch(Failed known){throw known;}
                            catch(IOException network){
                                check(s);
                                if(retries.getAndDecrement()<=0)throw network;
                                return videos(s,channel,full?4:5);
                            }
                        }));
                    }
                    for(Future<ArrayList<Title>> f:batch)try{items.addAll(f.get());}catch(ExecutionException bad){
                        String reason=reason(bad);
                        if(reason.equals("quota")||reason.equals("expired")||reason.equals("api"))throw bad;
                        if(reason.equals(MISSING_LIST))missing++;
                        else failures++;
                    }
                    if(base==3&&!items.isEmpty()){
                        ArrayList<Title> first=YouTubeData.latest(items,channels.keySet());
                        post(s,()->{if(uploads.isEmpty()){uploads=first;changed();}});
                    }
                }
                if(failures>0&&failures+missing==wanted.size())throw new IOException();
                ArrayList<Title> feed=YouTubeData.latest(items,channels.keySet());
                boolean partial=failures>0;
                final int noList=missing;
                post(s,()->{
                    uploads=feed;unavailable=noList;busy=false;state=partial?"partial":"ready";
                    updated=SystemClock.elapsedRealtime();next=updated+YouTubeSnapshot.REFRESH;
                    if(!partial)saveSnapshot(s);
                    changed();
                    if(force&&h.active)h.toast("YouTube · "+status());
                });
            }catch(Exception fault){post(s,()->failed(reason(fault)));}
        });
    }
}

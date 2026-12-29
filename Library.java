package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import android.graphics.*;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

final class Library {
    static final String API="https://plex.tv/api/v2/";
    final Home home;
    final SharedPreferences prefs;
    volatile PlexProfile profile;
    Bitmap pairingQR;
    private boolean pairingSecure;
    final ExecutorService io=Executors.newFixedThreadPool(3);
    volatile int epoch;
    boolean busy;
    String status="";
    volatile String stage="",failure="";
    ArrayList<Title> resume=new ArrayList<>(),recent=new ArrayList<>();
    ArrayList<Title> movies=new ArrayList<>(),shows=new ArrayList<>();
    boolean browsing;
    ArrayList<Title> watching=new ArrayList<>();
    LinkedHashMap<String,String> sections=new LinkedHashMap<>();
    String filterKey(){return home.accounts.prefix()+"watchSections."+server;}
    Set<String> enabledSections(){
        Set<String> selected=new LinkedHashSet<>(prefs.getStringSet(filterKey(),WatchSources.defaults(sections)));
        selected.retainAll(sections.keySet());return selected;
    }
    String libraryCount(){return sections.isEmpty()?linked()?"Refreshing libraries…":"Connect Plex":enabledSections().size()+" of "+sections.size()+" libraries";}
    void applyFilter(){
        resume=WatchSources.select(watching,enabledSections());
        if(home.panels.mode==Panels.WATCH)home.panels.build();
        if(home.panels.mode==Panels.SETTINGS)home.panels.tv.build();
    }
    void chooseLibrary(String id){
        if(!sections.containsKey(id))return;
        Set<String> selection=enabledSections();
        if(!selection.remove(id))selection.add(id);
        prefs.edit().putStringSet(filterKey(),selection).apply();
        applyFilter();home.loaded();
    }

    volatile String server="";
    ArrayList<Title> rated=new ArrayList<>();
    ArrayList<Title> recommended=new ArrayList<>();
    String movieSection="";
    void restore(){
        if(!linked())return;
        final int startEpoch=epoch;
        final PlexProfile source=profile;
        io.execute(()->{
            try{
                File file=source.snapshot;if(!file.exists()||file.length()>3000000)return;
                JSONObject data=new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()),"UTF-8"));
                if(!source.client.equals(data.optString("client",source.client)))return;
                // Parse and index the snapshot on the library worker. The main thread
                // only swaps the lists if the matching server is still active.
                String cachedServer=data.optString("server");
                LinkedHashMap<String,String> sources=WatchSources.restore(data.optJSONArray("sections"));
                ArrayList<Title> added=Title.unpack(data.optJSONArray("recent")),next=Title.unpack(data.optJSONArray("resume"));
                ArrayList<Title> films=Title.unpack(data.optJSONArray("movies")),tv=Title.unpack(data.optJSONArray("shows"));
                ArrayList<Title> best=Title.unpack(data.optJSONArray("rated"));
                ArrayList<Title> picks=Title.unpack(data.optJSONArray("recommended"));
                for(List<Title> items:Arrays.asList(added,next,films,tv,best,picks))for(Title item:items){
                    item.key();item.family();item.genres();
                }
                home.runOnUiThread(()->{
                    if(home.isDestroyed()||profile!=source||!linked()||!recent.isEmpty()||!watching.isEmpty()||!movies.isEmpty()||epoch>startEpoch+1)return;
                    if(!server.isEmpty()&&!server.equals(cachedServer))return;
                    server=cachedServer;recent=added;sections=sources;watching=next;
                    movieSection=data.optString("movieSection","");recommended=picks;
                    movies=films;shows=tv;rated=best;applyFilter();home.loaded();
                });
            }catch(Exception ignored){}
        });
    }
    synchronized void storeSnapshot(PlexProfile source,int e,String id,List<Title> added,List<Title> watching,List<Title> films,List<Title> tv,List<Title> best,Map<String,String> sources,String section,List<Title> picks){
        try{
            if(profile!=source||epoch!=e||!linked())return;
            byte[] raw=new JSONObject().put("client",source.client).put("server",id).put("sections",WatchSources.snapshot(sources)).put("recent",Title.pack(added)).put("resume",Title.pack(watching))
                .put("movieSection",section).put("recommended",Title.pack(picks))
                .put("movies",Title.pack(films)).put("shows",Title.pack(tv)).put("rated",Title.pack(best)).toString().getBytes("UTF-8");
            android.util.AtomicFile file=new android.util.AtomicFile(source.snapshot);FileOutputStream out=file.startWrite();
            try{
                out.write(raw);
                if(profile==source&&epoch==e&&linked())file.finishWrite(out);
                else file.failWrite(out);
            }
            catch(Exception failure){file.failWrite(out);}
        }catch(Exception ignored){}
    }
    void browse(int e,String url,String key){
        browsing=true;
        final PlexProfile source=profile;
        String selected=server;
        io.execute(()->{
            ArrayList<Title> films=new ArrayList<>(),series=new ArrayList<>(),best=new ArrayList<>();
            ArrayList<Title> picks=new ArrayList<>();
            LinkedHashMap<String,String> found=new LinkedHashMap<>();
            String primary="";
            try{
                JSONArray sections=new JSONObject(json(source,url+"/library/sections",key,false))
                    .getJSONObject("MediaContainer").getJSONArray("Directory");
                found.putAll(WatchSources.parse(sections));
                primary=HomePicks.movieSection(sections);
                ui(e,()->{
                    if(!this.sections.equals(found)){
                        this.sections=found;applyFilter();home.loaded();
                    }
                });
                // Visit Movies before other sections can fill the bounded film cache.
                ArrayList<JSONObject> ordered=new ArrayList<>();
                for(int i=0;i<sections.length();i++){
                    JSONObject s=sections.optJSONObject(i);
                    if(s==null)continue;
                    if(primary.equals(s.optString("key")))ordered.add(0,s);else ordered.add(s);
                }
                int used=0;
                for(JSONObject section:ordered){
                    if(epoch!=e||used>=8)break;
                    String kind=section.optString("type"),id=section.optString("key");
                    if(!kind.matches("movie|show")||!id.matches("[0-9]+"))continue;
                    ArrayList<Title> dest=kind.equals("movie")?films:series;
                    if(dest.size()>=72)continue;
                    used++;
                    String path=url+"/library/sections/"+id+"/all?X-Plex-Container-Start=0&";
                    try{
                        for(Title t:getItems(source,path+"sort=addedAt%3Adesc&X-Plex-Container-Size=48",key)){
                            if(dest.size()<72){t.server=selected;t.section=id;dest.add(t);}
                        }
                    }catch(Exception ignored){}
                    try{
                        for(Title t:getItems(source,path+"sort=rating%3Adesc&X-Plex-Container-Size=24",key)){
                            t.server=selected;t.section=id;best.add(t);
                        }
                    }catch(Exception ignored){}
                }
                if(epoch==e&&!primary.isEmpty()){
                    String body=json(source,url+"/hubs/sections/"+primary+"?count=12&includeStations=0",key,false);
                    picks.addAll(HomePicks.recommended(new JSONObject(body),selected,primary));
                }
            }catch(Exception ignored){}
            final String chosen=primary;
            ui(e,()->{
                if(!films.isEmpty()||!series.isEmpty()){
                    movies=films;shows=series;rated=best;movieSection=chosen;recommended=picks;
                    ArrayList<Title> a=recent,b=watching;
                    io.execute(()->storeSnapshot(source,e,selected,a,b,films,series,best,found,chosen,picks));
                    home.loaded();
                }
                browsing=false;
            });
        });
    }
    void search(String query,int request) {
        final int e=epoch;
        final PlexProfile source=profile;
        final String url=base,token=access,id=server;
        if(url==null||token==null){home.results(query,request,new ArrayList<Title>());return;}
        io.execute(()->{
            ArrayList<Title> results=new ArrayList<>();
            try {
                for(Title t:getItems(source,url+"/search?query="+URLEncoder.encode(query,"UTF-8")+
                    "&X-Plex-Container-Size=40",token)){t.server=id;results.add(t);}
            } catch(Exception ignored){}
            ui(e,()->home.results(query,request,results));
        });
    }
    void details(Title title,int request) {
        final PlexProfile source=profile;
        final String url=base,token=access;
        final int e=epoch;
        if(url==null||token==null||!title.server.equals(server)||FilmInfo.numeric(title.id).isEmpty())return;
        io.execute(()->{
            FilmInfo info=new FilmInfo(title);
            String path=url+"/library/metadata/"+title.id;
            try{
                info.read(new JSONObject(json(source,path+"?includeExtras=1&includeRelated=1",token,false)).getJSONObject("MediaContainer"));
            }catch(Exception ignored){}
            if(epoch!=e||home.details.ticket!=request)return;
            try{
                String actor=info.actorPath();
                if(!actor.isEmpty())info.readTitles(new JSONObject(json(source,url+actor,token,false))
                    .getJSONObject("MediaContainer").optJSONArray("Metadata"),true);
            }catch(Exception ignored){}
            if(epoch!=e||home.details.ticket!=request)return;
            if(info.similar.isEmpty())try{
                info.readHubs(new JSONObject(json(source,path+"/related?count=12",token,false)).getJSONObject("MediaContainer"));
            }catch(Exception ignored){}
            ui(e,()->home.details.apply(info,request));
        });
    }
    Library(Home h) {
        home=h; prefs=h.pref;
        PlexProfile.migrate(h);
        profile=new PlexProfile(h);
    }
    boolean linked(){return profile.linked()&&profile.owner.equals(home.accounts.active);}
    void ui(int e,Runnable r){home.runOnUiThread(()->{if(e==epoch&&!home.isDestroyed()){r.run();home.refresh();}});}
    SecretKey secret() throws Exception {
        KeyStore k=KeyStore.getInstance("AndroidKeyStore"); k.load(null);
        if(k.containsAlias("tv"))return (SecretKey)k.getKey("tv",null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder("tv",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }
    String protect(String token) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,secret());
        return Base64.encodeToString(c.getIV(),2)+"."+Base64.encodeToString(c.doFinal(token.getBytes("UTF-8")),2);
    }
    String unprotect(String stored) throws Exception {
        String[] fields=stored.split("[.]");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,secret(),new GCMParameterSpec(128,Base64.decode(fields[0],2)));
        return new String(c.doFinal(Base64.decode(fields[1],2)),"UTF-8");
    }
    // Plex publishes both the LAN address and its certificate hostname over HTTPS.
    // Supply the matching LAN address to DNS only. TLS verifies the original host.
    final Map<String,InetAddress> lan=new ConcurrentHashMap<>();
    final okhttp3.OkHttpClient http=new okhttp3.OkHttpClient.Builder()
        .dns(host->{
            InetAddress address=lan.get(host);
            return address==null?okhttp3.Dns.SYSTEM.lookup(host):Collections.singletonList(address);
        }).callTimeout(10,TimeUnit.SECONDS).connectTimeout(2500,TimeUnit.MILLISECONDS)
        .readTimeout(7,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
    int rank(JSONObject conn){
        String uri=conn.optString("uri");
        if(uri.equals(base))return -1;
        if(conn.optBoolean("relay"))return 4;
        if(!conn.optBoolean("local"))return uri.contains(".plex.direct")?3:1;
        try{
            String host=new URL(uri).getHost();
            String address=conn.optString("address");
            if(host.endsWith(".plex.direct")&&address.matches("[0-9]{1,3}([.][0-9]{1,3}){3}")&&
               host.startsWith(address.replace('.','-')+".")){
                InetAddress ip=InetAddress.getByName(address);
                if(ip.isSiteLocalAddress()){
                    lan.put(host,ip);
                    for(NetworkInterface net:Collections.list(NetworkInterface.getNetworkInterfaces())){
                        for(InetAddress local:Collections.list(net.getInetAddresses())){
                            byte[] a=ip.getAddress(),b=local.getAddress();
                            if(b.length==4&&a[0]==b[0]&&a[1]==b[1]&&a[2]==b[2])return 0;
                        }
                    }
                }
            }
        }catch(Exception ignored){}
        return 2;
    }
    okhttp3.Response open(PlexProfile source,String address,String token,boolean post,boolean image) throws Exception {
        if(source!=profile)throw new InterruptedIOException();
        URL url=new URL(address);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new IOException();
        okhttp3.Request.Builder r=new okhttp3.Request.Builder().url(url)
            .header("Accept",image?"image/*":"application/json")
            .header("X-Plex-Client-Identifier",source.client).header("X-Plex-Product","Simply TV")
            .header("X-Plex-Device-Name","Fire TV").header("X-Plex-Platform","Android")
            .header("X-Plex-Version",home.updates.current);
        if(token!=null)r.header("X-Plex-Token",token);
        if(post)r.post(okhttp3.RequestBody.create(new byte[0],null));
        okhttp3.Response response=http.newCall(r.build()).execute();
        if(!response.isSuccessful()){int status=response.code();response.close();throw new IOException("HTTP "+status);}
        return response;
    }
    String json(PlexProfile source,String address,String token,boolean post) throws Exception {
        try(okhttp3.Response response=open(source,address,token,post,false);
            InputStream in=response.body().byteStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()>8000000)throw new IOException();out.write(buf,0,n);}
            return out.toString("UTF-8");
        }
    }

    private void finishPairing(){
        home.pin=null;pairingQR=null;
        if(pairingSecure)home.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        pairingSecure=false;
    }
    void cancel(){epoch++;busy=browsing=false;finishPairing();status="";}
    void profile(){
        cancel();http.dispatcher().cancelAll();lan.clear();home.plezy.clear();
        profile=new PlexProfile(home);
        // Detach lists instead of mutating data still owned by a snapshot writer.
        recent=new ArrayList<>();watching=new ArrayList<>();sections=new LinkedHashMap<>();resume=new ArrayList<>();
        movies=new ArrayList<>();shows=new ArrayList<>();rated=new ArrayList<>();recommended=new ArrayList<>();
        movieSection=server=stage=failure="";base=access=null;
    }
    void disconnect(){
        cancel();
        synchronized(this){profile.forget(prefs);}
        home.art.clearPrivate();
        profile();home.services.shared.clear();
    }
    void pair(){
        if(busy||linked())return;
        final PlexProfile source=profile;
        finishPairing();
        int flag=android.view.WindowManager.LayoutParams.FLAG_SECURE;
        pairingSecure=(home.getWindow().getAttributes().flags&flag)==0;
        if(pairingSecure)home.getWindow().addFlags(flag);
        int e=++epoch; busy=true; home.pin="…"; status="Connecting to Plex";
        home.refresh();
        io.execute(()->{
            try{
                JSONObject pin=new JSONObject(json(source,API+"pins?strong=false",null,true));
                String code=pin.getString("code");
                Bitmap qr=GoogleLogin.makeQR(PlexLink.auth(code));
                long expires=android.os.SystemClock.elapsedRealtime()+Math.min(900,pin.optInt("expiresIn",300))*1000L;
                ui(e,()->{home.pin=code;pairingQR=qr;});
                while(e==epoch&&android.os.SystemClock.elapsedRealtime()<expires){
                    Thread.sleep(Math.min(2200,Math.max(1,expires-android.os.SystemClock.elapsedRealtime())));
                    if(e!=epoch)return;
                    JSONObject p;
                    try{p=new JSONObject(json(source,API+"pins/"+pin.getLong("id"),null,false));}
                    catch(IOException offline){continue;}
                    if(p.isNull("authToken")||p.optString("authToken").isEmpty())continue;
                    String encrypted=protect(p.getString("authToken"));
                    ui(e,()->{
                        if(profile!=source||!source.owner.equals(home.accounts.active))return;
                        source.link(prefs,encrypted);profile=new PlexProfile(home);
                        home.services.shared.clear();
                        finishPairing();busy=false;sync();home.plezy.identify();
                    });
                    return;
                }
            }catch(Exception ignored){}
            ui(e,()->{finishPairing();busy=false;home.pin="";status="The code expired or Plex is offline.";});
        });
    }
    ArrayList<Title> getItems(PlexProfile source,String url,String key) throws Exception {
        JSONObject data=new JSONObject(json(source,url,key,false)).getJSONObject("MediaContainer");
        JSONArray items=data.optJSONArray("Metadata");
        ArrayList<Title> out=new ArrayList<>();
        for(int i=0;items!=null&&i<items.length()&&out.size()<72;i++){
            JSONObject m=items.getJSONObject(i);
            if(m.optString("type").matches("movie|episode|show|season")&&m.optString("ratingKey").matches("[0-9]+"))out.add(Title.plex(m));
        }
        return out;
    }
    volatile String base,access;
    void sync(){
        if(!linked()||busy)return;
        final PlexProfile source=profile;
        busy=true;failure=""; int e=++epoch;status="Refreshing Plex…";
        io.execute(()->{
            String error="Plex unavailable. Check your network or relink.";
            try{
                stage="resources";
                JSONArray resources=new JSONArray(json(source,API+"resources?includeHttps=1&includeRelay=1",unprotect(source.sealed),false));
                if(epoch!=e)return;
                error="No secure Plex server available. Select to retry.";
                ArrayList<JSONObject> servers=new ArrayList<>();
                for(int i=0;i<resources.length();i++){
                    JSONObject r=resources.getJSONObject(i);
                    if(!r.optString("provides").contains("server")||r.isNull("accessToken"))continue;
                    if(r.optBoolean("owned"))servers.add(0,r);else servers.add(r);
                }
                int serverNumber=0;
                for(JSONObject s:servers){
                    serverNumber++;
                    JSONArray connections=s.getJSONArray("connections");
                    int[] ranks=new int[connections.length()]; for(int k=0;k<ranks.length;k++)ranks[k]=rank(connections.getJSONObject(k)); for(int pass=-1;pass<=4;pass++)for(int i=0;i<connections.length();i++){
                        if(epoch!=e)return;
                        JSONObject c=connections.getJSONObject(i);
                        if(pass!=ranks[i])continue;
                        String url=c.optString("uri"), key=s.getString("accessToken");
                        if(!url.startsWith("https://"))continue;
                        try{
                            stage="recent "+serverNumber+"/"+servers.size()+" pass "+pass+" connection "+i;
                            String limit="?X-Plex-Container-Start=0&X-Plex-Container-Size=72";
                            ArrayList<Title> added=getItems(source,url+"/library/recentlyAdded"+limit,key);
                            stage="continue";
                            ArrayList<Title> watching;
                            try{watching=getItems(source,url+"/hubs/continueWatching/items?X-Plex-Container-Start=0&X-Plex-Container-Size=72",key);}
                            catch(Exception ex){
                                try{watching=getItems(source,url+"/library/onDeck"+limit,key);}
                                catch(Exception unavailable){watching=new ArrayList<>();}
                            }
                            if(added.size()+watching.size()==0){error="No films or shows found in Plex.";continue;}
                            ArrayList<Title> next=watching;
                            stage="loaded";
                            ui(e,()->{
                                String previous=server;
                                base=url;access=key;
                                recent=added;this.watching=next;server=s.optString("clientIdentifier");
                                for(Title t:recent)t.server=server;
                                for(Title t:next)t.server=server;
                                if(!previous.isEmpty()&&!previous.equals(server)){
                                    sections.clear();movies.clear();shows.clear();rated.clear();movieSection="";recommended.clear();home.art.clearPrivate();
                                }
                                failure="";busy=false;status="";applyFilter();home.loaded();
                                browse(e,url,key);
                            });
                            return;
                        }catch(Exception ex){failure=ex.getClass().getSimpleName();}
                    }
                }
            }catch(Exception ex){failure=ex.getClass().getSimpleName();}
            final String message=error;
            ui(e,()->{status=message;busy=false;home.loaded();});
        });
    }
    byte[] picture(PlexProfile source,String address,String key,String path,int w,int h,boolean logo) throws Exception {
        if(address==null||key==null||!path.startsWith("/library/")||path.contains("?")||path.contains(".."))return null;
        String q="/photo/:/transcode?width="+w+"&height="+h+(logo?"&format=png":"&minSize=1&upscale=1")+
            "&url="+URLEncoder.encode(path,"UTF-8");
        try(okhttp3.Response res=open(source,address+q,key,false,true)){return Artwork.read(res,logo?1200000:4500000);}
    }
}

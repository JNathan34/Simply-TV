package uk.plexpoint.tvhome;

import android.os.SystemClock;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** Public programme data and official YouTube Atom feeds. No personal credentials sent. */
final class Discover {
    static final String[] CHANNELS={"BBC Earth","Top Gear","National Geographic","Prime Video","Rotten Tomatoes Trailers"};
    static final String[] IDS={"UCwmZiChSryoWQCZMIQezgTg","UCjOl2AUblVmg2rA_cRgZkFg","UCpVm7bg6pXKo1Pr6k5kxG9A",
        "UCQJWtTnAHhEG5w4uN0udnUQ","UCi8e0iOVk1fEOogdfu4YgfA"};
    static final ZoneId UK=ZoneId.of("Europe/London");
    final Home home;
    final Map<String,ArrayList<Title>> channels=new LinkedHashMap<>();
    ArrayList<Title> guide=new ArrayList<>();
    final ExecutorService io=Executors.newFixedThreadPool(2);
    final OkHttpClient web=new OkHttpClient.Builder().followRedirects(false)
        .callTimeout(10,TimeUnit.SECONDS).connectTimeout(4,TimeUnit.SECONDS).build();
    long lastSync;
    boolean busy;
    volatile int batch;
    String date="";
    final LinkedHashMap<String,String> personal=new LinkedHashMap<>();
    String local(String name){return home.accounts.prefix()+"feeds."+name;}
    final GuideArt artwork;
    Discover(Home h){home=h;artwork=new GuideArt(this);profile();}
    void profile(){
        artwork.clear();batch++;busy=false;remaining=0;lastSync=0;channels.clear();personal.clear();guide.clear();
        try{
            JSONObject store=new JSONObject(home.pref.getString(local("mine"),"{}"));
            Iterator<String> ids=store.keys();
            while(ids.hasNext()){
                String id=ids.next(),name=store.optString(id);
                if(validId(id)&&!name.isEmpty())personal.put(id,name);
            }
        }catch(JSONException ignored){}
    }
    boolean validId(String channel){return channel!=null&&channel.matches("UC[A-Za-z0-9_-]{22}");}
    boolean added(String channel){
        int i=Arrays.asList(IDS).indexOf(channel);
        return i>=0?enabled(i):personal.containsKey(channel);
    }
    LinkedHashMap<String,String> selected(){
        if(!home.tube.visible())return new LinkedHashMap<>();
        LinkedHashMap<String,String> wanted=new LinkedHashMap<>(personal);
        for(int i=0;i<IDS.length;i++)if(enabled(i))wanted.put(IDS[i],CHANNELS[i]);
        return wanted;
    }
    void toggleChannel(String id,String name){
        if(!validId(id))return;
        boolean add=!added(id);
        int idx=Arrays.asList(IDS).indexOf(id);
        if(idx>=0)home.pref.edit().putBoolean(local("channel."+idx),add).apply();
        else{
            if(add){if(personal.size()>=20){home.toast("Remove a channel before adding another");return;}personal.put(id,name);}
            else personal.remove(id);
            home.pref.edit().putString(local("mine"),new JSONObject(personal).toString()).apply();
        }
        sync(true);home.loaded();home.toast(add?"Channel added to Library":"Channel removed from Library");
    }
    // Coordinate foreground searches, release schedules and on-demand artwork.
    // Never block a D-pad event or start a background polling service.
    private long nextRequest;
    private synchronized void pace()throws InterruptedException{
        long wait=nextRequest-SystemClock.elapsedRealtime();
        if(wait>0)Thread.sleep(wait);
        nextRequest=SystemClock.elapsedRealtime()+650;
    }
    String get(String url,int limit)throws Exception{
        boolean listings=url.startsWith("https://api.tvmaze.com/");
        if(listings)pace();
        try(Response res=web.newCall(new Request.Builder().url(url).header("User-Agent","SimplyTV/1.0 (https://github.com/JNathan34/Simply-TV)").build()).execute()){
            if(listings&&res.code()==429)synchronized(this){nextRequest=SystemClock.elapsedRealtime()+7000;}
            return new String(Artwork.read(res,limit),"UTF-8");
        }
    }
    boolean enabled(int n){return home.pref.getBoolean(local("channel."+n),home.pref.getBoolean("channel."+n,false));}
    boolean guideOn(){return home.pref.getBoolean(local("guide"),home.pref.getBoolean("guide",true));}
    long age(String file){return System.currentTimeMillis()-new File(home.getCacheDir(),file+".json").lastModified();}
    void save(String file,ArrayList<Title> entries){
        try{
            if(entries.isEmpty())return;
            File dest=new File(home.getCacheDir(),file+".json");
            Files.write(dest.toPath(),Title.pack(entries).toString().getBytes("UTF-8"));
        }catch(Exception ignored){}
    }
    ArrayList<Title> cached(String file){
        try{
            File src=new File(home.getCacheDir(),file+".json");
            if(src.isFile()&&src.length()<800000&&System.currentTimeMillis()-src.lastModified()<7L*86400000L)
                return Title.unpack(new JSONArray(new String(Files.readAllBytes(src.toPath()),"UTF-8")));
        }catch(Exception ignored){}
        return new ArrayList<>();
    }
    private void deliver(String id,int seq,ArrayList<Title> entries,boolean completed){
        home.handler.post(()->{
            if(home.isDestroyed()||batch!=seq)return;
            if(!entries.isEmpty()){
                if(id==null)guide=entries;else channels.put(id,entries);
                home.loaded();
            }
            if(completed&&--remaining==0){busy=false;home.refresh();}
        });
    }
    private int remaining;
    void sync(boolean force){
        long now=SystemClock.elapsedRealtime();
        String today=LocalDate.now(UK).toString();
        if(!force&&(busy||(now-lastSync<1800000&&lastSync!=0&&date.equals(today))))return;
        lastSync=now;date=today;
        int seq=++batch;remaining=0;
        LinkedHashMap<String,String> wanted=selected();
        channels.keySet().retainAll(wanted.keySet());
        if(guideOn())wanted.put(null,"UK");
        else guide.clear();
        for(Map.Entry<String,String> row:wanted.entrySet()){
            final String id=row.getKey(),name=row.getValue();
            boolean schedule=id==null;
            int builtin=Arrays.asList(IDS).indexOf(id);
            final String file=schedule?"uk-tv-"+today:builtin>=0?"channel-"+builtin:"ui-"+id;
            remaining++;
            io.execute(()->{
                if(seq!=batch)return;
                ArrayList<Title> old=cached(file);
                for(Title t:old)if(!schedule)t.channelId=id;
                if(!old.isEmpty()){
                    File stored=new File(home.getCacheDir(),file+".json");
                    boolean fresh=System.currentTimeMillis()-stored.lastModified()<5*60000L;
                    deliver(id,seq,old,fresh);
                    if(fresh)return;
                }
                ArrayList<Title> result=new ArrayList<>();
                try{
                    if(schedule)result=programmes(today);
                    else result=feed(id,name);
                }catch(Exception ignored){}
                if(batch!=seq)return;
                if(schedule&&!result.isEmpty()){
                    for(Title next:result)for(Title prev:old)
                        if(next.id.equals(prev.id)&&next.art.isEmpty()){next.art=prev.art;next.logo=prev.logo;}
                }
                save(file,result);deliver(id,seq,result,true);
            });
        }
        busy=remaining>0;
    }
    ArrayList<Title> feed(String id,String name)throws Exception{
        if(!validId(id))return new ArrayList<>();
        String raw=get("https://www.youtube.com/feeds/videos.xml?channel_id="+id,1100000);
        ArrayList<Title> out=new ArrayList<>();
        XmlPullParser xml=Xml.newPullParser();
        xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,true);
        xml.setInput(new StringReader(raw));
        Title current=null;boolean clip=false;
        for(int ev=xml.getEventType();ev!=XmlPullParser.END_DOCUMENT;ev=xml.next()){
            String tag=xml.getName();
            if(ev==XmlPullParser.START_TAG){
                if("entry".equals(tag)){
                    current=new Title(Title.VIDEO,"","");current.kind="video";current.provider="YouTube";
                    current.feed=name;current.channelId=id;current.sub=current.feed;clip=false;
                }else if(current!=null){
                    if("videoId".equals(tag))current.id=xml.nextText();
                    if("title".equals(tag)&&current.title.isEmpty())current.title=xml.nextText().trim();
                    if("link".equals(tag)){
                        String path=xml.getAttributeValue(null,"href");
                        if(path!=null&&path.contains("/shorts/"))clip=true;
                    }
                    if("description".equals(tag)){
                        current.summary=SearchText.videoOverview(xml.nextText());
                    }
                    if("published".equals(tag)){
                        try{current.air=OffsetDateTime.parse(xml.nextText()).toInstant().toEpochMilli();}catch(Exception ignored){}
                    }
                }
            }else if(ev==XmlPullParser.END_TAG&&"entry".equals(tag)&&current!=null){
                if(!clip&&current.id.matches("[A-Za-z0-9_-]{11}")&&!current.title.isEmpty()){
                    String prefix="https://i.ytimg.com/vi/"+current.id+"/";
                    current.art=prefix+"maxresdefault.jpg";current.thumb=prefix+"hqdefault.jpg";
                    current.title=current.title.replace(" | "+current.feed,"").replace(" - "+current.feed,"").trim();
                    out.add(current);
                }
                current=null;
            }
        }
        return out;
    }
    ArrayList<Title> programmes(String today)throws Exception{
        JSONArray result=new JSONArray(get("https://api.tvmaze.com/schedule?country=GB&date="+today,5000000));
        ArrayList<Title> out=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<result.length()&&out.size()<32;i++){
            JSONObject ep=result.optJSONObject(i),show=ep==null?null:ep.optJSONObject("show");
            if(show==null||show.optJSONObject("network")==null)continue;
            Title item=Title.tv(show,ep);
            if(!seen.add(item.key())||item.title.isEmpty()||item.air<=0)continue;
            out.add(item);
        }
        out.sort(Comparator.comparingLong(t->t.air));
        return out;
    }
    ArrayList<Title> programmesNow(){
        ArrayList<Title> ordered=new ArrayList<>(guide);
        long now=System.currentTimeMillis();
        ordered.sort(Comparator.comparingLong(a->a.air+(a.air+Math.max(30,a.runtime)*60000L<now?86400000L:0)));
        return ordered;
    }
    ArrayList<Title> videos(){
        ArrayList<Title> out=new ArrayList<>();
        Set<String> ids=selected().keySet();
        for(int i=0;i<15;i++)for(String id:ids){
            List<Title> src=channels.get(id);
            if(src!=null&&src.size()>i)out.add(src.get(i));
        }
        return out;
    }
    void close(){artwork.clear();batch++;io.shutdownNow();web.dispatcher().cancelAll();}
}

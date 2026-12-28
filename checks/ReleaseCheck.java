package uk.plexpoint.tvhome;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Offline regression cases for the release feed, library choices and D-pad behaviour. */
final class ReleaseCheck {
    static int passed;
    interface Attempt {void run() throws Exception;}
    static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        passed++;
    }
    static void reject(Attempt a,String what){
        try{a.run();}catch(IOException|JSONException expected){passed++;return;}
        catch(Exception bug){throw new AssertionError(what,bug);}
        throw new AssertionError("Accepted "+what);
    }
    static JSONObject sample()throws JSONException{
        return new JSONObject().put("package",UpdateMeta.PACKAGE).put("versionCode",9)
                .put("version","1.1.0").put("apk","Simply-TV.apk").put("bytes",3)
                .put("sha256","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
    static byte[] copy(UpdateMeta release,String s)throws Exception{
        ByteArrayOutputStream dest=new ByteArrayOutputStream();
        release.copy(new ByteArrayInputStream(s.getBytes(StandardCharsets.US_ASCII)),dest);
        return dest.toByteArray();
    }
    static void updates()throws Exception{
        UpdateMeta m=new UpdateMeta(sample().toString());
        check(m.newer(8)&&!m.newer(9)&&!m.newer(10)&&!m.newer(0),"only newer releases with an installed version");
        check(m.apk().equals("https://github.com/JNathan34/Simply-TV/releases/download/v1.1.0/Simply-TV.apk"),"fixed download");
        for(String link:new String[]{UpdateMeta.FEED,m.apk(),"https://release-assets.githubusercontent.com/download?signature=a",
                "https://objects.githubusercontent.com/assets"})check(UpdateMeta.allowed(URI.create(link)),"official host");
        for(String link:new String[]{"http://github.com/JNathan34/Simply-TV/releases/a", "https://github.com/username/repo",
                "https://github.com@elsewhere.example/", "https://elsewhere.example@release-assets.githubusercontent.com/a",
                "https://release-assets.githubusercontent.com.example.org/download", "https://github.com:4040/JNathan34/Simply-TV/releases/",
                m.apk()+"/../sneaky",m.apk()+"%2e%2e",m.apk()+"?url=unsafe",m.apk()+"#x","file:///tmp/file"})
            check(!UpdateMeta.allowed(URI.create(link)),"refuse unknown destination");
        for(Object[] change:new Object[][]{{"package","other.name"},{"apk","other.apk"},{"version","1.1.0/../../x"},
            {"version","v1.1.0"},{"versionCode",0},{"versionCode",9.1},{"versionCode","9"},{"versionCode",2147483647},
            {"bytes",-1},{"bytes",0},{"bytes",UpdateMeta.MAX+1},{"bytes",3.9},{"sha256","short"},{"sha256",JSONObject.NULL}})
            reject(()->new UpdateMeta(sample().put((String)change[0],change[1]).toString()),(String)change[0]);
        check(Arrays.equals(copy(m,"abc"),new byte[]{97,98,99}),"stream validation");
        reject(()->copy(m,"abd"),"modified body");reject(()->copy(m,"ab"),"short body");
        reject(()->copy(m,"abcd"),"oversized body");
    }
    static void sources()throws Exception{
        JSONArray rows=new JSONArray();
        int i=0;
        for(String name:new String[]{"Movies","SHOWS","Short Drama","YouTube","Anime Movies","Anime Shows","Audio"})
            rows.put(new JSONObject().put("title",name).put("key",++i).put("type",i==7?"artist":i%2==1?"movie":"show"));
        rows.put(new JSONObject().put("title","Bogus").put("type","movie").put("key","/file"));
        Map<String,String> sections=WatchSources.parse(rows);
        check(sections.size()==6,"only valid video libraries");
        check(sections.equals(WatchSources.restore(WatchSources.snapshot(sections))),"offline library cache");
        Set<String> defaults=WatchSources.defaults(sections);
        check(defaults.equals(new HashSet<>(Arrays.asList("1","2"))),"exact Movies and Shows only");
        Map<String,String> other=new LinkedHashMap<>(sections);other.remove("2");
        check(WatchSources.defaults(other).equals(other.keySet()),"keep unfamiliar libraries accessible");
        other.put("9"," TV Shows ");
        check(WatchSources.defaults(other).equals(new HashSet<>(Arrays.asList("1","9"))),"TV Shows alias");
        List<Title> watching=new ArrayList<>();
        for(int section:new int[]{3,1,1,2,1,1,2,2}){
            Title item=Title.plex(new JSONObject().put("ratingKey",watching.size()+1).put("title","Video").put("librarySectionID",section));
            watching.add(Title.load(item.json()));
        }
        List<Title> chosen=WatchSources.select(watching,defaults);
        check(chosen.size()==7&&chosen.get(0)==watching.get(1)&&chosen.get(6)==watching.get(7),"keep Plex order");
        check(WatchSources.select(watching,Collections.singleton("3")).equals(Collections.singletonList(watching.get(0))),"explicit inclusion");
        check(WatchSources.select(watching,Collections.emptySet()).isEmpty(),"allow none");
        Title video=watching.get(1);video.server="a";
        String key=video.imageKey(1,"/art");
        check(key==video.imageKey(1,"/art")&&!key.equals(video.imageKey(0,"/art")),"reuse per size");
        video.server="b";
        check(!key.equals(video.imageKey(1,"/art"))&&video.imageKey(1,"/new").equals("1|b|/new"),"isolate artwork");
    }
    static void buttons(){
        for(int n=10;n<=15;n++){
            int last=n-1;
            check(Navigation.quick(last,n,0,1,0)==last,"end of notifications");
            for(int c=0;c<2;c++){
                int pos=c;
                for(int r=1;r<4;r++){
                    pos=Navigation.quick(pos,n,0,1,c);
                    check(pos==r*2+c,"tile column");
                }
                int afterTiles=n==10?8+c:8;
                check(Navigation.quick(pos,n,0,1,c)==afterTiles&&Navigation.quick(afterTiles,n,0,-1,c)==pos,"return from notification");
                int footer=n-2+c;
                check(Navigation.quick(footer,n,c==0?1:-1,0,c)==n-2+(1-c),"footer moves between update and help");
                check(Navigation.quick(footer,n,0,-1,c)==(n==10?pos:n-3),"footer Up is reversible");
                check(Navigation.quick(footer,n,0,1,c)==footer,"no footer wrap");
                if(n>10)check(Navigation.quick(n-3,n,0,1,c)==footer,"return to correct footer column");
                check(Navigation.quick(pos,n,c==0?1:-1,0,c)==6+(1-c),"switch column");
            }
        }
        check(Navigation.order(Arrays.asList("c","a","a","removed"),Arrays.asList("a","b","c","d"),Collections.singleton("d"))
            .equals(Arrays.asList("c","a","b")),"respect hidden and uninstalled apps");
        for(int size=0;size<3;size++){
            float last=344+Navigation.revealLift(size)+260*.5625f+(size==2?50:60)+20+Navigation.tileWidth(size)*.5625f;
            check(last<705&&last>675,"app row fully on screen");
            int cols=Navigation.gridColumns(size);
            for(int n=1;n<=40;n++){
                boolean valid=true;
                for(int from=0;from<n;from++){
                    int left=Navigation.moveTo(from,n,cols,-1,0),right=Navigation.moveTo(from,n,cols,1,0);
                    int up=Navigation.moveTo(from,n,cols,0,-1),down=Navigation.moveTo(from,n,cols,0,1);
                    valid&=left>=0&&right<n&&up>=0&&down<n&&left/cols==from/cols&&right/cols==from/cols;
                    valid&=from>=cols?up==from-cols:up==from;
                    valid&=(from/cols+1)*cols<n?down==Math.min(from+cols,n-1):down==from;
                }
                check(valid,"move within actual applications");
            }
        }
    }
    static void services()throws Exception{
        for(int n=5;n<=7;n++)check(Math.abs(n*Navigation.serviceWidth(n)+13*(n-1)-1116)<.01f,"no clipping at seven services");
        check(ServiceData.CORE.equals(Arrays.asList("Continue watching","Top picks for you","Recently added","Your apps")),"four compact shelves");
        check(ServiceData.netflixId("https://www.netflix.com/gb/title/12345678?src=guide").equals("12345678"),"extract just the catalogue id");
        for(String url:new String[]{"http://netflix.com/title/1234567","https://netflix.com.evil/title/1234567","https://netflix.com/title/../photo","javascript:void(0)","https://netflix.com@other.example/title/1234567"})
            check(ServiceData.netflixId(url).isEmpty(),"reject unrelated deep links");
        JSONObject channel=new JSONObject().put("name","Prime Video");
        JSONObject show=new JSONObject().put("id",35).put("webChannel",channel);
        check(ServiceData.webService(show).equals("Prime Video"),"international streaming chart");
        channel.put("country",new JSONObject().put("code","DE"));
        check(ServiceData.webService(show).isEmpty(),"regional listing");
        channel.put("name","Netflix").put("country",new JSONObject().put("code","GB"));
        check(ServiceData.webService(show).equals("Netflix"),"local listing");
        channel.put("name","Fake Netflix");
        check(ServiceData.webService(show).isEmpty(),"ignore other providers");
        Title a=new Title(Title.VIDEO,"a","Older"),b=new Title(Title.VIDEO,"b","Latest"),c=new Title(Title.VIDEO,"c","Dismissed");
        a.air=66;b.air=115;c.air=205;
        check(ServiceData.newest(Arrays.asList(a,c,b,b),Collections.singleton(c.key())).equals(Arrays.asList(b,a)),"chronological subscriptions without dismissed titles");
    }
    public static void main(String[] args)throws Exception{
        updates();sources();buttons();services();
        System.out.println("Release, library and TV controls: "+passed+" checks passed");
    }
}

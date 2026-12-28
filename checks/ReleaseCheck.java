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
        for(int gap:new int[]{20,24})for(int cols=3;cols<=7;cols++){
            float width=Navigation.across(cols,gap);
            check(Math.abs(cols*width+(cols-1)*gap-1116)<.01f,"same width as the search field");
            for(int n=1;n<=80;n++){
                boolean safe=true;
                for(int pos=0;pos<n;pos++){
                    int first=Navigation.windowStart(pos,n,cols);
                    float x=82+(pos-first)*(width+gap);
                    safe&=first>=0&&first<=Math.max(n-cols,0)&&x>=82&&x+width<=1198.01f&&Navigation.fade(x,width)<.001f;
                    if(pos==0)safe&=first==0;
                    if(pos==n-1)safe&=first==Math.max(0,n-cols);
                }
                check(safe,"fully visible focus on each D-pad stop");
            }
            for(int dx=0;dx<=120;dx+=10)
                check(Math.abs(Navigation.fade(82-dx,width)-Navigation.fade(1198-width+dx,width))<.001f,"equal edge fade");
        }
        check(Navigation.smooth(-.5f)==0&&Navigation.smooth(.5f)==.5f&&Navigation.smooth(2)==1,"motion endpoints");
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
    static JSONObject fixture(String type,String url,int w,int h)throws Exception{
        JSONObject original=new JSONObject().put("width",w).put("height",h).put("url",url);
        return new JSONObject().put("type",type).put("resolutions",new JSONObject().put("original",original));
    }
    static void wideListings()throws Exception{
        String path="https://static.tvmaze.com/uploads/images/original_untouched/65/123";
        JSONArray files=new JSONArray().put(fixture("poster",path+"1.jpg",1920,1080))
            .put(fixture("background",path+"2.jpg",680,1000)).put(fixture("background",path+"3.jpg",1800,1800))
            .put(fixture("banner",path+"4.jpg",758,140)).put(fixture("background","https://example.com/x.jpg",1920,1080));
        check(ServiceData.art(files,false).isEmpty(),"no portrait, square, foreign or poster fallback");
        files.put(fixture("background",path+"5.jpg",640,360))
            .put(fixture("background",path+"6.jpg",1920,1080)).put(fixture("typography",path+"7.png",1280,720));
        check(ServiceData.art(files,false).equals(path+"6.jpg"),"HD landscape over thumbnail");
        files.put(fixture("typography",path+"8.jpg",1920,1080));
        check(ServiceData.art(files,true).equals(path+"7.png"),"transparent format beats an opaque logo");
        check(ServiceData.guideLogo(path+"8.jpeg").isEmpty(),"cached opaque overlays are ignored");
        check(ServiceData.guideLogo(path+"9.webp").equals(path+"9.webp"),"WebP wordmark");
        check(ServiceData.guideLogo(null).isEmpty()&&ServiceData.guideLogo("https://example.com/b.png").isEmpty(),"trusted artwork sources");
        check(ServiceData.art(new JSONArray("[{},null,4]"),false).isEmpty(),"malformed rows");
        check(ServiceData.landscape(1920,1080)&&ServiceData.landscape(480,360),"wide stills and 4:3 video");
        for(int[] size:new int[][]{{0,1},{500,0},{600,900},{150,150},{835,100}})
            check(!ServiceData.landscape(size[0],size[1]),"reject non-landscape posters");
        JSONObject ep=new JSONObject().put("image",new JSONObject().put("medium",path+"4.jpg"));
        check(ServiceData.still(ep).endsWith("/1234.jpg"),"episode still when the original is missing");
        check(ServiceData.still(null).isEmpty(),"no episode still");
        check(ServiceData.recentStill(new JSONArray().put(ep).put(new JSONObject()).put(JSONObject.NULL)).equals(path+"4.jpg"),"same series fallback");
        check(ServiceData.recentStill(new JSONArray().put(new JSONObject())).isEmpty(),"title card on missing episode art");
        JSONObject network=new JSONObject().put("country",new JSONObject().put("code","GB"));
        JSONObject show=new JSONObject().put("id",9988).put("network",network);
        for(String[] row:new String[][]{{"BBC One","BBC iPlayer"},{"ITV1","ITVX"},{"E4","Channel 4"},{"Sky",""}}){
            network.put("name",row[0]);
            check(ServiceData.listingProvider(show).equals(row[1]),"programme network mapping "+row[0]);
        }
        network.put("name","BBC America").put("country",new JSONObject().put("code","US"));
        check(ServiceData.listingProvider(show).isEmpty(),"do not imply iPlayer has US programming");
        check(ServiceData.relevant("superman","Selling Superman")&&ServiceData.relevant("Lois and Clark","Lois & Clark"),"title matching");
        check(!ServiceData.relevant("Superman","Superstore")&&!ServiceData.relevant("?","Anything"),"ignore unrelated shows");
        TvKeys password=new TvKeys(true);
        for(int c:"  x y  ".toCharArray())password.type(c);
        check(password.query.equals("  x y  "),"preserve repeated and leading spaces in Wi-Fi entry");
        password.reset();check(password.query.isEmpty()&&password.cursor==0,"forget entry on exit");
    }
    static void sessions(){
        check(!Navigation.controller(false,false,false,false),"power-only inputs are not remotes");
        check(!Navigation.controller(true,true,false,true),"ignore Android virtual input");
        check(Navigation.controller(false,true,false,false),"Fire TV remote D-pad");
        check(Navigation.controller(false,false,true,false),"gamepad without keyboard");
        check(Navigation.controller(false,false,false,true),"hardware keyboard");
        check(SessionPolicy.includeGuest(true,0),"prevent an empty profile picker");
        check(!SessionPolicy.includeGuest(true,1)&&SessionPolicy.includeGuest(false,2),"hide and restore Guest");
        check(!SessionPolicy.due(0,1,Long.MAX_VALUE),"disabled timer");
        check(!SessionPolicy.due(5,-1,400000),"ignore uninitialised activity");
        check(!SessionPolicy.due(5,90000,10),"clock reset");
        check(SessionPolicy.needPicker(true,false,true,0,0,50),"PIN on cold start");
        check(SessionPolicy.needPicker(false,true,false,0,0,50),"require choice on resume");
        check(!SessionPolicy.needPicker(false,false,true,5,0,299999),"brief return");
        check(SessionPolicy.needPicker(false,false,false,5,0,300000),"idle expiry");
        check(SessionPolicy.next(0,-1)==60&&SessionPolicy.next(60,1)==0,"timer wrap");
        for(int delay:SessionPolicy.MINUTES){
            check(SessionPolicy.next(SessionPolicy.next(delay,1),-1)==delay,"timer reversible");
            if(delay==0)continue;
            check(!SessionPolicy.due(delay,1000,999+delay*60000L)&&SessionPolicy.due(delay,1000,1000+delay*60000L),"idle boundary");
        }
        check(SessionPolicy.dimAlpha(0)==255&&SessionPolicy.dimAlpha(10)==0,"black to full brightness");
        for(int i=0;i<10;i++)check(SessionPolicy.dimAlpha(i)>SessionPolicy.dimAlpha(i+1),"brightness increments");
        check(SessionPolicy.retrySeconds(4)==0&&SessionPolicy.retrySeconds(5)==30&&SessionPolicy.retrySeconds(11)==300,"PIN cooldown");
        for(int i=0;i<12;i++)for(int delta:new int[]{-1,1}){
            int j=SessionPolicy.move(i,delta,0),k=SessionPolicy.move(i,0,delta);
            check(j>=0&&j<12&&j/3==i/3,"keypad horizontal bounds");
            check(k>=0&&k<12&&k%3==i%3,"keypad vertical bounds");
        }
        String yt="https://www.googleapis.com/auth/youtube.readonly";
        check(YouTubeData.readOnly("openid profile "+yt)&&YouTubeData.readOnly("openid https://www.googleapis.com/auth/userinfo.profile "+yt),"combined read-only sign-in");
        check(!YouTubeData.readOnly("openid profile")&&!YouTubeData.readOnly("openid profile "+yt+" https://www.googleapis.com/auth/youtube"),"partial or write consent");
    }
    static void store(){
        Set<String> names=new HashSet<>(),art=new HashSet<>();
        for(StoreData.Entry item:StoreData.APPS){
            check(names.add(item.service)&&art.add(item.mark),"distinct store entries");
            for(String pkg:new String[]{item.phone,item.tv,item.service}){
                check(pkg.matches("[A-Za-z0-9._]+")&&StoreData.canonical(pkg).equals(item.service),"resolve installed service");
            }
        }
        check(StoreData.canonical("com.google.android.youtube.tv").equals("com.amazon.firetv.youtube"),"alias Fire TV YouTube");
        check(StoreData.canonical("com.netflix.mediaclient").equals("com.netflix.ninja"),"alias Netflix mobile");
        check(StoreData.canonical("another.package").equals("another.package"),"preserve local apps");
        check(StoreData.shop("com.amazon.venezia"),"native Amazon store");
        check(StoreData.shop("com.android.vending"),"native Play Store");
        check(!StoreData.shop("com.amazon.venezia.extra")&&!StoreData.shop("not.a.store"),"exact store package names");
    }
    static void searchAndHome(){
        Navigation tabs=new Navigation();
        for(int flag=0;flag<8;flag++){
            tabs.flags=0;
            for(int b=0;b<3;b++)tabs.set(Navigation.OPTIONAL[b],(flag&(1<<b))!=0);
            for(int page=-1;page<=8;page++)
                check(tabs.landing(page)==(page>0&&page<Navigation.PROFILE&&tabs.visible(page)?page:Navigation.FOR_YOU),
                    "Home targets a visible tab and falls back safely");
        }
        check("BBC iPlayer".equals(ServiceData.rowName("BBC iPlayer  ·  Today on the BBC")),"keep previous BBC row preference");
        check("Prime Video".equals(ServiceData.rowName("Recent releases  ·  Prime Video")),"keep previous Prime row preference");
        check("Netflix".equals(ServiceData.rowName("Recent releases  ·  Netflix")),"keep previous Netflix row preference");
        check("Spotify".equals(ServiceData.rowName("Spotify")),"other rows unchanged");
        Title original=new Title(Title.PLEX,"movie","Superman"), sequel=new Title(Title.PLEX,"two","Superman II");
        Title clip=new Title(Title.VIDEO,"video","Superman"),channel=new Title(Title.CHANNEL,"caster","Superman");
        Title other=new Title(Title.PLEX,"other","Batman v Superman");
        Title bbc=new Title(Title.GUIDE,"ep","Superman"),prime=new Title(Title.GUIDE,"ep","Superman");
        Title song=new Title(Title.SHORTCUT,"music-result:track","Superman"),app=new Title(Title.APP,"installed","Superman");
        bbc.provider="BBC Two";prime.provider="Prime Video";
        List<Title> titles=Arrays.asList(clip,sequel,bbc,app,channel,song,prime,other,original,original);
        Set<String> enabled=new HashSet<>(SearchRows.ORDER);
        Map<String,List<Title>> rows=SearchRows.group("Superman",enabled,titles,Arrays.asList(clip,channel));
        check(new ArrayList<>(rows.keySet()).equals(Arrays.asList("Plex","YouTube","YouTube channels","Prime Video","BBC iPlayer","Spotify","Apps")),"only matching services, predictable order");
        check(rows.get("Plex").equals(Arrays.asList(original,sequel,other)),"exact before prefix before substring, no duplicate film");
        check(rows.get("YouTube").equals(Collections.singletonList(clip)),"same title remains on another service");
        check(rows.get("BBC iPlayer").get(0)==bbc&&rows.get("Prime Video").get(0)==prime,"each listing keeps its provider");
        check(SearchRows.group("  ",enabled,titles).isEmpty(),"no empty submitted query");
        check(SearchRows.group("Superman",Collections.singleton("Plex"),titles).size()==1,"respect hidden services");
        check(SearchRows.query(null).isEmpty()&&"red panda".equals(SearchRows.query("\t red   \npanda ")),"clean speech and keyboard input");
        String almost=String.join("",Collections.nCopies(95,"a"));
        check(almost.equals(SearchRows.query(almost+"\ud83d\udcfa")),"no dangling high surrogate");
        check(SearchRows.query(almost+"xy").length()==96,"bound voice query");
        String id="1234567890123456789012";
        check(SearchRows.spotifyLink("spotify:track:"+id)&&SearchRows.spotifyLink("https://open.spotify.com/album/"+id),"allow provider results");
        for(String link:new String[]{"https://open.spotify.com.evil/album/"+id,"spotify:track:123","javascript:bad","spotify:user:"+id,"https://open.spotify.com/album/"+id+"?track=extra"})
            check(!SearchRows.spotifyLink(link),"ignore unsupported music result");
    }
    public static void main(String[] args)throws Exception{
        updates();sources();buttons();services();sessions();store();searchAndHome();wideListings();
        System.out.println("Release, library and TV controls: "+passed+" checks passed");
    }
}

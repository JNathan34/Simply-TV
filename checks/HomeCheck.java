package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

/** Local-only fixtures. This test cannot make network requests or launch a real video. */
public final class HomeCheck {
    static int checks;
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static Title channel(int n){return new Title(Title.CHANNEL,String.format(Locale.ROOT,"UC%022d",n),"Channel "+n);}
    private static Title video(int n,Title source){
        Title t=new Title(Title.VIDEO,String.format(Locale.ROOT,"v%010d",n),"Video "+n);
        t.channelId=source.id;t.feed=source.title;t.air=1000000+n;return t;
    }
    private static JSONObject makePage(JSONObject... items){return new JSONObject().put("items",new JSONArray(Arrays.asList(items)));}
    private static void feed()throws Exception{
        String scope="https://www.googleapis.com/auth/youtube.readonly";
        check(YouTubeData.readOnly("openid "+scope),"valid grant");
        JSONObject error=new JSONObject().put("reason","playlistNotFound");
        JSONObject failure=new JSONObject().put("error",new JSONObject().put("errors",new JSONArray().put(error)));
        check(YouTubeData.unavailablePlaylist(404,failure.toString()),"removed uploads playlist");
        check(!YouTubeData.unavailablePlaylist(500,failure.toString()),"server failure");
        error.put("reason","playlistItemsNotAccessible");
        check(YouTubeData.unavailablePlaylist(403,failure.toString()),"private uploads");
        error.put("reason","quotaExceeded");
        check(!YouTubeData.unavailablePlaylist(403,failure.toString()),"keep quota signal");
        check(!YouTubeData.unavailablePlaylist(404,"not a response"),"keep generic errors");
        check(!YouTubeData.readOnly("openid profile"),"no YouTube access");
        check(!YouTubeData.readOnly(scope+" https://www.googleapis.com/auth/youtube.force-ssl"),"write-enabled grant");
        check(!YouTubeData.readOnly(scope+".fake"),"fake grant");
        check(!YouTubeData.channelId("UCx")&&!YouTubeData.videoId("../invalid?"),"invalid ids");
        Title a=channel(0),b=channel(1),c=channel(2);
        JSONObject fields=new JSONObject().put("title","  Channel   Zero ").put("resourceId",new JSONObject().put("channelId",a.id))
            .put("thumbnails",new JSONObject().put("medium",new JSONObject().put("url","https://yt3.ggpht.com/a")));
        JSONObject item=new JSONObject().put("snippet",fields).put("contentDetails",new JSONObject().put("newItemCount",2));
        LinkedHashMap<String,Title> channels=new LinkedHashMap<>();
        YouTubeData.channels(makePage(item,item,new JSONObject()),channels);
        check(channels.size()==1&&channels.get(a.id).title.equals("Channel Zero"),"sanitise and deduplicate channel pages");
        check(!channels.get(a.id).thumb.isEmpty()&&!channels.get(a.id).tagline.isEmpty(),"channel art and uploads hint");
        String playlist="UU0123456789012345678901";
        JSONObject list=new JSONObject().put("id",a.id).put("contentDetails",
            new JSONObject().put("relatedPlaylists",new JSONObject().put("uploads",playlist)));
        check(playlist.equals(YouTubeData.uploads(makePage(list)).get(a.id)),"channel playlist from API");
        JSONObject snippet=new JSONObject().put("title","Real  title").put("description","First line\nLink").put("videoOwnerChannelId",a.id)
            .put("resourceId",new JSONObject().put("videoId",video(9,a).id));
        JSONObject v=new JSONObject().put("snippet",snippet).put("contentDetails",new JSONObject().put("videoPublishedAt","2026-01-01T00:00:00Z"));
        ArrayList<Title> uploads=YouTubeData.videos(makePage(v,v),a);
        check(uploads.size()==1&&uploads.get(0).summary.equals("First line")&&uploads.get(0).air>0,"video details and duplicates");
        check(YouTubeData.videos(makePage(v),b).isEmpty(),"unrelated owner");
        snippet.put("title","Private video");
        check(YouTubeData.videos(makePage(v),a).isEmpty(),"private videos");
        snippet.put("title","Deleted video");
        check(YouTubeData.videos(makePage(v),a).isEmpty(),"deleted videos");
        Title v1=video(1,a),v2=video(2,b),v3=video(3,c),v4=video(4,b);
        List<Title> sub=Arrays.asList(a,b,c),clips=Arrays.asList(v4,v3,v2,v1);
        List<Title> picks=YouTubeData.picks(sub,clips,Arrays.asList(v4),Arrays.asList(v3),Collections.emptyList(),Collections.singleton(v1.key()));
        check(picks.equals(Arrays.asList(v3,v2)),"like priority, hidden and opened excluded");
        check(YouTubeData.picks(Arrays.asList(b,a),clips,Collections.emptyList(),Collections.emptyList(),
            Collections.emptyList(),Collections.emptySet()).equals(Arrays.asList(v4,v1,v2)),
            "use subscription relevance and diversity, exclude other channels");
        check(YouTubeData.picks(sub,clips,Arrays.asList(v4),Collections.emptyList(),Collections.emptyList(),
            Collections.emptySet()).get(0)==v2,"prioritise recently opened channels");
        check(YouTubeData.picks(sub,clips,Collections.emptyList(),Collections.emptyList(),Collections.emptyList(),
            Collections.singleton(v4.key())).get(1)==v3,"avoid dismissed channels");
        ArrayList<Title> many=new ArrayList<>();
        for(int i=0;i<1000;i++)many.add(channel(i));
        List<Title> first=YouTubeData.sample(many,Arrays.asList(video(7,many.get(999))),0);
        check(first.size()==32&&first.get(0)==many.get(0)&&first.contains(many.get(999)),"bounded sample and recent channel");
        check(!first.equals(YouTubeData.sample(many,Arrays.asList(video(7,many.get(999))),4)),"rotating channels");
        long now=System.currentTimeMillis();
        YouTubeSnapshot snapshot=new YouTubeSnapshot(many,clips,false,now);
        String sealedInput=snapshot.encode("accountA");
        YouTubeSnapshot restored=YouTubeSnapshot.decode(sealedInput,"accountA",now+9000);
        check(restored.channels.size()==1000&&restored.videos.size()==4,"snapshot survives cold start");
        check(restored.channels.get(2).id.equals(c.id),"snapshot order");
        try{YouTubeSnapshot.decode(sealedInput,"accountB",now);throw new AssertionError("owner");}catch(java.io.IOException expected){checks++;}
        try{YouTubeSnapshot.decode(sealedInput,"accountA",now+YouTubeData.SNAPSHOT_TTL);throw new AssertionError("age");}catch(java.io.IOException expected){checks++;}
        try{YouTubeSnapshot.decode(sealedInput,"accountA",now-10);throw new AssertionError("clock reset");}catch(java.io.IOException expected){checks++;}
        ArrayList<Title> recent=new ArrayList<>(),news=new ArrayList<>();
        for(int i=0;i<70;i++){recent=YouTubeData.remember(recent,video(i,a));news.addAll(recent);}
        check(recent.size()==36&&recent.get(0).id.equals(video(69,a).id),"history cap and newest first");
        recent=YouTubeData.remember(recent,video(38,a));check(recent.size()==36&&recent.get(0).id.equals(video(38,a).id),"move duplicate to top");
        check(YouTubeData.remember(recent,a).equals(recent),"channel click never a video open");
        check(Title.unpack(new JSONArray(Title.pack(recent).toString())).get(0).channelId.equals(a.id),"metadata round trip");
        v2=video(1001,b);v2.air=1000002;news.add(v2);news.add(video(1003,c));
        List<Title> feed=YouTubeData.latest(news,new HashSet<>(Arrays.asList(a.id,b.id)));
        check(feed.size()==5&&feed.get(0).id.equals(video(69,a).id)&&feed.get(4)==v2,"unsubscribed, cap and date");
    }
    private static void directory(){
        ChannelDirectory d=new ChannelDirectory();
        ArrayList<Title> channels=new ArrayList<>();
        for(int i=0;i<783;i++){
            Title entry=channel(i);
            entry.title=(i==0?"1 X":i<100?"  _A":i<236?"Éclair":i<500?"Jade":"Zed")+" "+i;
            channels.add(entry);
        }
        d.load(channels,true);
        check(d.current()==channels.get(0)&&d.letter==0,"sort numeric");
        d.vertical(-1);check(d.letters,"alphabet focus");
        d.horizontal(1);check(d.index==1&&d.letter==1,"ignore leading punctuation");
        d.horizontal(1);check(d.index==100&&d.letter==5,"skip missing letters and group accents");
        check(!d.open()&&d.open(),"letter to directory to open");
        d.jump(-1);check(d.index==1&&d.current()!=null,"jump back");
        d.jump(-1);d.jump(-1);check(d.index==500&&d.letter==26,"wrap Z");
        for(int i=0;i<100;i++)d.vertical(1);
        check(d.index>=780&&d.index<=782,"last partial row");
        for(int i=0;i<130;i++){
            d.vertical(-1);check(d.index>=d.top*6&&d.index<(d.top+3)*6,"selected tile is visible");
        }
        d.jump(1);
        Title selected=d.current();
        ArrayList<Title> revised=new ArrayList<>(channels);
        Collections.reverse(revised);d.load(revised,false);
        check(d.current()==selected,"keep position on reload");
        d.load(Collections.emptyList(),false);d.jump(1);d.vertical(1);check(!d.open()&&d.current()==null,"empty account");
        d.load(Collections.singletonList(selected),true);d.jump(-1);d.vertical(1);
        check(d.index==0&&d.current()==selected,"single subscription");
    }
    private static void keyboard(){
        TvKeys k=new TvKeys();
        for(int row=0;row<4;row++)for(int face=0;face<4;face++){
            k.symbols=(face&1)>0;k.shift=face>=2;
            int width=0;
            for(int i=0;i<TvKeys.count(row);i++){
                check(!k.label(row,i).isEmpty()&&TvKeys.start(row,i)==width,"key geometry "+row+"."+i);
                width+=TvKeys.span(row,i);
            }
            check(width==10,"row width");
        }
        for(int i=0;i<10;i++){
            k.reset();for(int j=0;j<i;j++)k.horizontal(1);
            k.press(true);check(k.query.equals(""+TvKeys.NUM[0].charAt(i)),"hold digit");
            for(int j=0;j<3;j++)k.vertical(1);
            check(k.col==(i<3?i:i<6?3:i<8?i-2:6),"down to bottom key");
            for(int j=0;j<3;j++)k.vertical(-1);
            check(k.col==i,"return to original column");
        }
        k.reset();k.horizontal(-1);check(k.col==9,"horizontal wrap");k.horizontal(1);
        k.vertical(1);k.vertical(1);k.press(false);k.vertical(-1);k.press(false);k.press(false);
        check(k.query.equals("Aa"),"shift for one letter");
        k.set("a😀b");k.row=3;k.col=1;k.press(false);k.type(-1);
        check(k.query.equals("ab")&&k.cursor==1,"cursor removes entire Unicode character");
        k.type(' ');k.type(' ');check(k.query.equals("a b"),"spaces and insertion");
        k.col=6;check(k.press(false),"dedicated search key");
        k.row=2;k.col=9;k.press(true);check(k.query.isEmpty()&&k.cursor==0,"clear by holding delete");
        k.reset();for(int i=0;i<100;i++)k.type('x');check(k.query.length()==96,"query limit");
    }
    public static void main(String[] args)throws Exception{
        keyboard();feed();directory();System.out.println("Passed "+checks+" keyboard, YouTube, channel directory and metadata checks.");
    }
}

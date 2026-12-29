package uk.plexpoint.tvhome;

import android.content.Intent;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.SystemClock;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;

/**
 * Optional Android TV home channels. Only consume browsable, published previews
 * visible to an ordinary application. Never inspect an app's account or cookies.
 * Unsupported Fire OS providers simply return an empty feed.
 */
final class SharedChannels {
    private final Home h;
    private int version;
    private long next;
    private boolean running,again;
    private Feed data=new Feed();
    static final class Feed {
        final ArrayList<Title> youtube=new ArrayList<>(),plex=new ArrayList<>();
        final Map<String,Uri> links=new HashMap<>(),art=new HashMap<>();
        boolean empty(){return youtube.isEmpty()&&plex.isEmpty();}
    }
    SharedChannels(Home home){h=home;}
    void clear(){version++;running=again=false;next=0;data=new Feed();}
    String counts(){return data.plex.size()+"/"+data.youtube.size();}
    List<Title> plex(){return data.plex;}
    List<Title> videos(){return data.youtube;}
    Uri cover(Title t){return data.art.get(t.id);}
    void open(Title t){
        Uri uri=data.links.get(t.id);
        if(uri==null||!h.openApp(t.feed,uri))h.launch(t.feed);
    }
    void refresh(boolean returned){
        if(!h.accounts.allowDeviceChannels()){
            if(running||!data.empty()){clear();h.loaded();}
            return;
        }
        if(!h.tvDisplay||!h.active||h.simple||h.floating()||h.guard.inaccessible()||h.welcome.visible||
            h.discover.io.isShutdown()||!h.updates.production())return;
        long now=SystemClock.elapsedRealtime();
        if(running){again|=returned;return;}
        if(!returned&&now<next)return;
        Map<String,String> apps=new HashMap<>();
        if(h.tube.visible()&&h.profileApps.visible(YOUTUBE))apps.put(h.installedId(YOUTUBE),YOUTUBE);
        if(!h.lib.linked())for(String pkg:new String[]{PLEX,PLEZY})if(h.profileApps.visible(pkg))apps.put(h.installedId(pkg),pkg);
        if(apps.isEmpty()){if(!data.empty()){clear();h.loaded();}return;}
        int job=version;
        running=true;next=now+90_000;
        h.discover.io.execute(()->{
            Feed fresh=new Feed();
            try{read(apps,fresh);}catch(RuntimeException unavailable){ /* Absent provider or restricted projection. */ }
            h.handler.post(()->{
                if(job!=version||h.isDestroyed())return;
                running=false;
                if(!h.active||h.guard.inaccessible()||!h.accounts.allowDeviceChannels()){next=0;return;}
                boolean update=!data.empty()||!fresh.empty();
                data=fresh;
                if(update)h.loaded();
                if(again){again=false;refresh(true);}
            });
        });
    }
    private void read(Map<String,String> apps,Feed out){
        Map<Long,String> channels=new HashMap<>();
        try(Cursor c=h.getContentResolver().query(TvContract.Channels.CONTENT_URI,
            new String[]{"_id","package_name","browsable","type"},null,null,null)){
            if(c==null)return;
            for(int i=0;i<512&&c.moveToNext();i++)if(c.getInt(2)==1&&apps.containsKey(c.getString(1))&&
                TvContract.Channels.TYPE_PREVIEW.equals(c.getString(3)))channels.put(c.getLong(0),c.getString(1));
        }
        if(channels.isEmpty())return;
        try(Cursor c=h.getContentResolver().query(TvContract.PreviewPrograms.CONTENT_URI,new String[]{
            "_id","package_name","channel_id","title","intent_uri","thumbnail_uri","poster_art_uri","browsable"},null,null,null)){
            if(c==null)return;
            for(int i=0;i<640&&c.moveToNext();i++){
                String owner=c.getString(1);
                if(owner==null||!owner.equals(channels.get(c.getLong(2)))||c.getInt(7)!=1)continue;
                String name=c.getString(3);
                if(name==null||name.trim().isEmpty()||name.length()>320)continue;
                Uri target=dataUri(c.getString(4));
                if(target==null)continue;
                String app=apps.get(owner);
                if(YOUTUBE.equals(app)){
                    String id=videoId(target);
                    if(id==null||out.youtube.size()>=30||out.youtube.stream().anyMatch(t->id.equals(t.id)))continue;
                    Title t=new Title(Title.VIDEO,id,name.trim());
                    t.provider="YouTube";t.kind="video";t.sub="YouTube";
                    t.thumb="https://i.ytimg.com/vi/"+id+"/hqdefault.jpg";
                    t.art="https://i.ytimg.com/vi/"+id+"/maxresdefault.jpg";
                    out.youtube.add(t);
                }else if(out.plex.size()<20&&playable(app,target)){
                    Title t=new Title(Title.PREVIEW,owner+"."+c.getLong(0),name.trim());
                    t.provider="Plex";t.feed=app;t.sub=PLEX.equals(app)?"Open in Plex":"Open in Plezy";
                    out.plex.add(t);out.links.put(t.id,target);
                    for(int col=5;col<=6;col++){
                        Uri art=localImage(owner,c.getString(col));
                        if(art!=null){out.art.put(t.id,art);break;}
                    }
                }
            }
        }
    }
    private Uri localImage(String owner,String text){
        if(text==null||text.length()>1024)return null;
        Uri uri=Uri.parse(text);
        if(!"content".equals(uri.getScheme())||uri.getAuthority()==null||uri.getUserInfo()!=null||uri.getQuery()!=null)return null;
        android.content.pm.ProviderInfo info=h.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
        return info!=null&&owner.equals(info.packageName)?uri:null;
    }
    // Rebuild an ACTION_VIEW scoped to the publishing app. Drop the original
    // intent's package, component, extras, flags, selector and clip data.
    static Uri dataUri(String raw){
        if(raw==null||raw.length()>4096)return null;
        try{
            Uri data=Intent.parseUri(raw,Intent.URI_INTENT_SCHEME).getData();
            return data==null||data.getUserInfo()!=null?null:data;
        }catch(Exception malformed){return null;}
    }
    static String videoId(Uri uri){
        String id=null,host=uri.getHost();
        if("vnd.youtube".equals(uri.getScheme()))id=uri.getSchemeSpecificPart();
        else if("https".equals(uri.getScheme())||"http".equals(uri.getScheme())||"youtube".equals(uri.getScheme())){
            if("youtu.be".equals(host))id=uri.getLastPathSegment();
            else if(("youtube.com".equals(host)||"www.youtube.com".equals(host)||"m.youtube.com".equals(host)||
                "youtube".equals(uri.getScheme()))&&uri.isHierarchical())id=uri.getQueryParameter("v");
        }
        return YouTubeData.videoId(id)?id:null;
    }
    static boolean playable(String app,Uri uri){
        if(!uri.isHierarchical()||uri.getFragment()!=null||uri.getUserInfo()!=null||uri.getPort()!=-1)return false;
        if(PLEZY.equals(app))return "plezy".equals(uri.getScheme())&&"play".equals(uri.getHost())&&
            uri.getQueryParameterNames().equals(new HashSet<>(Arrays.asList("server","id")))&&
            valid(uri,"server","[0-9a-zA-Z_-]{1,100}")&&valid(uri,"id","[0-9]{1,18}");
        return PLEX.equals(app)&&"plex".equals(uri.getScheme())&&"watch".equals(uri.getHost())&&
            "/video".equals(uri.getPath())&&uri.getQueryParameterNames().equals(Collections.singleton("uri"))&&
            valid(uri,"uri","server://[a-zA-Z0-9_-]{1,100}/com[.]plexapp[.]plugins[.]library/library/metadata/[0-9]{1,18}");
    }
    private static boolean valid(Uri uri,String field,String pattern){
        List<String> values=uri.getQueryParameters(field);
        return values.size()==1&&values.get(0).matches(pattern);
    }
}

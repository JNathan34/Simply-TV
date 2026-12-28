package uk.plexpoint.tvhome;

import android.app.SearchManager;
import android.app.SearchableInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import java.util.*;
import static uk.plexpoint.tvhome.Home.SPOTIFY;

/** Ask only the installed Spotify app's Android TV suggestion provider, when it shares results. */
final class SpotifySearch {
    static final String PREFIX="music-result:";
    final Home h;
    private CancellationSignal pending;
    String status="idle";
    SpotifySearch(Home home){h=home;}
    void cancel(){
        if(pending!=null){
            CancellationSignal old=pending;pending=null;
            if(!h.resultsScreen.io.isShutdown())h.resultsScreen.io.execute(old::cancel);
        }
        status="idle";
    }
    void search(String term,int ticket){
        cancel();
        String pkg=h.installedId(SPOTIFY);
        CancellationSignal token=new CancellationSignal();
        pending=token;status="searching";
        h.handler.postDelayed(()->{if(pending==token){cancel();status="timeout";}},4500);
        h.resultsScreen.io.execute(()->{
            ArrayList<Title> matches=new ArrayList<>();
            boolean available=false;
            try{available=suggest(pkg,term,token,matches);}catch(Exception unavailable){matches.clear();}
            final boolean enabled=available;
            h.handler.post(()->{
                if(pending!=token)return;
                pending=null;
                if(!h.finder.valid(term,ticket)||!h.services.shown(SPOTIFY))return;
                status=enabled?"ok":"unavailable";
                h.finder.music.clear();h.finder.music.addAll(matches);h.finder.rebuild();h.refresh();
            });
        });
    }
    private boolean suggest(String pkg,String term,CancellationSignal token,List<Title> matches){
        PackageManager pm=h.getPackageManager();
        SearchManager manager=h.getSystemService(SearchManager.class);
        for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_SEARCH).setPackage(pkg),0)){
            ActivityInfo activity=ri.activityInfo;
            if(activity==null||!activity.exported||!pkg.equals(activity.packageName))continue;
            SearchableInfo info=manager.getSearchableInfo(new ComponentName(pkg,activity.name));
            if(info==null||!info.shouldIncludeInGlobalSearch()||info.getSuggestAuthority()==null)continue;
            String authority=info.getSuggestAuthority();
            ProviderInfo provider=pm.resolveContentProvider(authority,0);
            if(provider==null||!provider.exported||!provider.enabled||!pkg.equals(provider.packageName))continue;
            if(provider.readPermission!=null&&h.checkSelfPermission(provider.readPermission)!=PackageManager.PERMISSION_GRANTED)continue;
            Uri.Builder builder=new Uri.Builder().scheme("content").authority(authority);
            if(info.getSuggestPath()!=null)builder.appendEncodedPath(info.getSuggestPath());
            builder.appendPath(SearchManager.SUGGEST_URI_PATH_QUERY);
            String selection=info.getSuggestSelection();
            String[] args=null;
            if(selection==null)builder.appendPath(term);
            else args=new String[]{term};
            Uri uri=builder.appendQueryParameter("limit","12").build();
            Set<String> seen=new HashSet<>();
            try(Cursor c=h.getContentResolver().query(uri,null,selection,args,null,token)){
                if(c==null)return false;
                while(matches.size()<12&&c.moveToNext()&&!token.isCanceled()){
                    String label=SearchRows.query(column(c,SearchManager.SUGGEST_COLUMN_TEXT_1));
                    String data=column(c,SearchManager.SUGGEST_COLUMN_INTENT_DATA);
                    if(label.isEmpty()||!SearchRows.spotifyLink(data)||!seen.add(data))continue;
                    Title title=new Title(Title.SHORTCUT,PREFIX+data,label);
                    title.provider="Spotify";title.sub=SearchRows.query(column(c,SearchManager.SUGGEST_COLUMN_TEXT_2));
                    matches.add(title);
                }
            }
            return true;
        }
        return false;
    }
    private static String column(Cursor c,String name){
        int index=c.getColumnIndex(name);
        return index<0||c.isNull(index)?"":c.getString(index);
    }
    void play(Title item){
        String data=item.id.substring(PREFIX.length());
        if(!h.services.shown(SPOTIFY)||!SearchRows.spotifyLink(data)||!h.openApp(SPOTIFY,Uri.parse(data)))
            h.toast("Couldn’t open this item in Spotify");
    }
}

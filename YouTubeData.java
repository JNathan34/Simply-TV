package uk.plexpoint.tvhome;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** Parsing and selection for the read-only YouTube integration. No HTTP or account storage. */
final class YouTubeData {
    static final int MAX_CHANNELS=1000, MAX_RECENT=36, MAX_FEED=90;
    static final long RECENT_TTL=29L*86400000, SNAPSHOT_TTL=24L*3600000;
    static final Pattern CHANNEL=Pattern.compile("UC[A-Za-z0-9_-]{22}");
    static final Pattern VIDEO=Pattern.compile("[A-Za-z0-9_-]{11}");
    static final Pattern LIST=Pattern.compile("[A-Za-z0-9_-]{12,96}");
    static boolean readOnly(String scopes){
        boolean allowed=false;
        for(String s:scopes.trim().split("\\s+")){
            if(s.equals("https://www.googleapis.com/auth/youtube.readonly"))allowed=true;
            else if(s.startsWith("https://www.googleapis.com/auth/youtube")||s.contains("/auth/youtubepartner"))return false;
        }
        return allowed;
    }
    static boolean channelId(String id){return id!=null&&CHANNEL.matcher(id).matches();}
    static boolean videoId(String id){return id!=null&&VIDEO.matcher(id).matches();}
    static String clean(String s,int limit){
        s=s.replaceAll("\\s+"," ").trim();return s.substring(0,Math.min(s.length(),limit));
    }
    static void channels(JSONObject page,LinkedHashMap<String,Title> out)throws JSONException{
        JSONArray items=page.getJSONArray("items");
        for(int i=0;i<items.length()&&out.size()<MAX_CHANNELS;i++){
            JSONObject item=items.optJSONObject(i),sn=item==null?null:item.optJSONObject("snippet");
            if(sn==null||sn.optJSONObject("resourceId")==null)continue;
            String id=sn.getJSONObject("resourceId").optString("channelId","");
            String name=clean(sn.optString("title",""),180);
            if(!channelId(id)||name.isEmpty()||out.containsKey(id))continue;
            Title t=new Title(Title.CHANNEL,id,name);
            t.channelId=id;t.feed=name;t.kind="channel";t.provider="YouTube";t.sub="YouTube subscription";
            JSONObject thumbs=sn.optJSONObject("thumbnails");
            if(thumbs!=null)for(String size:new String[]{"medium","default","high"}){
                JSONObject entry=thumbs.optJSONObject(size);
                if(entry!=null&&!entry.optString("url","").isEmpty()){
                    String src=entry.optString("url");
                    if(src.length()<=520&&src.startsWith("https://"))t.thumb=src;
                    break;
                }
            }
            JSONObject detail=item.optJSONObject("contentDetails");
            if(detail!=null&&detail.optInt("newItemCount",0)>0)t.tagline="New uploads";
            out.put(id,t);
        }
    }
    static Map<String,String> uploads(JSONObject page)throws JSONException{
        Map<String,String> result=new LinkedHashMap<>();
        JSONArray items=page.getJSONArray("items");
        for(int i=0;i<items.length();i++){
            JSONObject row=items.optJSONObject(i),detail=row==null?null:row.optJSONObject("contentDetails");
            if(detail==null||detail.optJSONObject("relatedPlaylists")==null)continue;
            String id=row.optString("id",""),list=detail.getJSONObject("relatedPlaylists").optString("uploads","");
            if(channelId(id)&&LIST.matcher(list).matches())result.put(id,list);
        }
        return result;
    }
    // Some subscriptions have no readable uploads playlist. Only a documented
    // playlist-specific reason is local to that channel. Retain quota and account errors.
    static boolean unavailablePlaylist(int status,String body){
        if((status!=404&&status!=403)||body==null)return false;
        try{
            JSONArray errors=new JSONObject(body).getJSONObject("error").getJSONArray("errors");
            if(errors.length()!=1)return false;
            String reason=errors.getJSONObject(0).optString("reason","");
            return status==404?"playlistNotFound".equalsIgnoreCase(reason):
                "playlistItemsNotAccessible".equalsIgnoreCase(reason);
        }catch(JSONException malformed){return false;}
    }
    static ArrayList<Title> videos(JSONObject page,Title channel)throws JSONException{
        JSONArray items=page.getJSONArray("items");ArrayList<Title> out=new ArrayList<>();
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i),sn=item==null?null:item.optJSONObject("snippet");
            if(sn==null||sn.optJSONObject("resourceId")==null)continue;
            String id=sn.getJSONObject("resourceId").optString("videoId","");
            String title=clean(sn.optString("title",""),240);
            if(!videoId(id)||title.isEmpty()||title.equalsIgnoreCase("Private video")||title.equalsIgnoreCase("Deleted video")||!ids.add(id))continue;
            String owner=sn.optString("videoOwnerChannelId","");
            if(!owner.isEmpty()&&!channel.id.equals(owner))continue;
            Title t=new Title(Title.VIDEO,id,title);
            t.channelId=channel.id;t.provider="YouTube";t.feed=channel.title;t.kind="video";t.sub=t.feed;
            t.summary=SearchText.videoOverview(sn.optString("description",""));
            JSONObject detail=item.optJSONObject("contentDetails");
            String time=detail==null?"":detail.optString("videoPublishedAt","");
            if(time.isEmpty())time=sn.optString("publishedAt","");
            try{t.air=OffsetDateTime.parse(time).toInstant().toEpochMilli();}catch(Exception ignored){}
            t.thumb="https://i.ytimg.com/vi/"+id+"/hqdefault.jpg";
            t.art="https://i.ytimg.com/vi/"+id+"/maxresdefault.jpg";
            out.add(t);
        }
        return out;
    }
    // Every channel remains browsable. The initial home fetch favours YouTube's relevance
    // order and channels with new uploads, then rotates through the rest each hour.
    static ArrayList<Title> sample(List<Title> all,List<Title> recent,long hour){
        final int cap=32;
        if(all.size()<=cap)return new ArrayList<>(all);
        LinkedHashMap<String,Title> selected=new LinkedHashMap<>();
        for(int i=0;i<14;i++)selected.put(all.get(i).id,all.get(i));
        for(Title seen:recent){
            if(selected.size()>=18)break;
            for(Title channel:all)if(channel.id.equals(seen.channelId)){selected.put(channel.id,channel);break;}
        }
        int offset=(int)Math.floorMod(hour*11,(long)all.size());
        for(int i=0;i<all.size()&&selected.size()<23;i++){
            Title t=all.get((i+offset)%all.size());
            if(!t.tagline.isEmpty())selected.put(t.id,t);
        }
        for(int i=0;i<all.size()&&selected.size()<cap;i++){
            Title t=all.get((i+offset)%all.size());selected.put(t.id,t);
        }
        return new ArrayList<>(selected.values());
    }
    static ArrayList<Title> latest(Collection<Title> items,Set<String> subscribed){
        List<Title> sorted=new ArrayList<>(items);
        sorted.sort((a,b)->Long.compare(b.air,a.air));
        ArrayList<Title> list=new ArrayList<>();
        Set<String> seen=new HashSet<>();Map<String,Integer> counts=new HashMap<>();
        for(Title t:sorted){
            if(t.origin!=Title.VIDEO||!subscribed.contains(t.channelId)||!videoId(t.id)||!seen.add(t.id))continue;
            int n=counts.getOrDefault(t.channelId,0);
            if(n>=4)continue;
            counts.put(t.channelId,n+1);list.add(t);
            if(list.size()>=MAX_FEED)break;
        }
        return list;
    }
    // Use only the user's own subscriptions or explicitly chosen feeds. Newest
    // among 800 subscriptions is not necessarily the most relevant video.
    static ArrayList<Title> picks(List<Title> subscriptions,List<Title> latest,List<Title> opened,
                                  Collection<Title> liked,Collection<Title> saved,Set<String> hidden){
        Set<String> already=new HashSet<>(),seen=new HashSet<>();
        Map<String,Integer> weight=new HashMap<>();
        for(Title t:opened)if(t.origin==Title.VIDEO)already.add(t.id);
        for(Collection<Title> source:Arrays.asList(liked,saved,opened)){
            int priority=source==liked?100:source==saved?60:36;
            for(Title t:source)if(t.origin==Title.VIDEO&&channelId(t.channelId)){
                weight.put(t.channelId,weight.getOrDefault(t.channelId,0)+priority);
                if(source==opened)priority=Math.max(10,priority-3);
            }
        }
        Set<String> allowed=new HashSet<>();
        for(Title channel:subscriptions)allowed.add(channel.id);
        List<Title> candidates=new ArrayList<>(latest);
        candidates.sort((a,b)->Long.compare(b.air,a.air));
        Map<String,ArrayList<Title>> byChannel=new LinkedHashMap<>();
        for(Title t:candidates){
            if(t.origin!=Title.VIDEO||!channelId(t.channelId)||!videoId(t.id)||
                !allowed.isEmpty()&&!allowed.contains(t.channelId)||!seen.add(t.id))continue;
            if(hidden.contains(t.key())){
                weight.put(t.channelId,weight.getOrDefault(t.channelId,0)-50);continue;
            }
            if(!already.contains(t.id))byChannel.computeIfAbsent(t.channelId,k->new ArrayList<>()).add(t);
        }
        // Stable sort keeps the API's relevance order between channels with equal local signals.
        ArrayList<String> order=new ArrayList<>();
        if(subscriptions.isEmpty())order.addAll(byChannel.keySet());
        else for(Title t:subscriptions)if(byChannel.containsKey(t.id))order.add(t.id);
        order.sort((a,b)->Integer.compare(weight.getOrDefault(b,0),weight.getOrDefault(a,0)));
        ArrayList<Title> out=new ArrayList<>();
        for(int turn=0;turn<4&&out.size()<24;turn++){
            for(String id:order){
                List<Title> videos=byChannel.get(id);
                if(turn<videos.size())out.add(videos.get(turn));
                if(out.size()==24)break;
            }
        }
        return out;
    }
    static ArrayList<Title> remember(List<Title> old,Title t){
        ArrayList<Title> out=new ArrayList<>();
        if(t!=null&&t.origin==Title.VIDEO&&videoId(t.id))out.add(t);
        for(Title p:old){
            if(out.size()>=MAX_RECENT)break;
            if(p.origin==Title.VIDEO&&videoId(p.id)&&(t==null||!t.id.equals(p.id)))out.add(p);
        }
        return out;
    }
    private YouTubeData(){}
}

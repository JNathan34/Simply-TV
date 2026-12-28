package uk.plexpoint.tvhome;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Bounded, versioned metadata. The persisted representation is sealed separately by Android Keystore. */
final class YouTubeSnapshot {
    static final long REFRESH=3600000L;
    final ArrayList<Title> channels=new ArrayList<>(),videos=new ArrayList<>();
    final boolean more;
    final long when;
    YouTubeSnapshot(Collection<Title> subscriptions,Collection<Title> clips,boolean limited,long time){
        channels.addAll(subscriptions);videos.addAll(clips);more=limited;when=time;
    }
    String encode(String owner)throws Exception{
        JSONArray subscriptionRows=new JSONArray();
        for(Title c:channels)subscriptionRows.put(new JSONArray().put(c.id).put(c.title).put(c.thumb).put(c.tagline));
        JSONObject payload=new JSONObject().put("v",1).put("owner",owner).put("time",when).put("limited",more)
            .put("channels",subscriptionRows).put("videos",Title.pack(videos));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(GZIPOutputStream gzip=new GZIPOutputStream(out)){gzip.write(payload.toString().getBytes(StandardCharsets.UTF_8));}
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }
    static YouTubeSnapshot decode(String packed,String owner,long now)throws Exception{
        if(packed.length()>1200000)throw new IOException();
        ByteArrayOutputStream decoded=new ByteArrayOutputStream();
        try(GZIPInputStream gzip=new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(packed)))){
            byte[] buf=new byte[8192];int read;
            while((read=gzip.read(buf))!=-1){
                if(decoded.size()+read>2500000)throw new IOException();
                decoded.write(buf,0,read);
            }
        }
        JSONObject data=new JSONObject(decoded.toString("UTF-8"));
        long when=data.getLong("time");
        if(!owner.equals(data.optString("owner"))||data.getInt("v")!=1||when<=0||now<when||now-when>=YouTubeData.SNAPSHOT_TTL)throw new IOException();
        JSONArray raw=data.getJSONArray("channels");
        if(raw.length()>YouTubeData.MAX_CHANNELS||data.getJSONArray("videos").length()>YouTubeData.MAX_FEED)throw new IOException();
        LinkedHashMap<String,Title> channels=new LinkedHashMap<>();
        for(int i=0;i<raw.length();i++){
            JSONArray entry=raw.getJSONArray(i);
            String id=entry.getString(0);
            if(!YouTubeData.channelId(id))throw new IOException();
            Title t=new Title(Title.CHANNEL,id,entry.getString(1));
            t.feed=t.title;t.provider="YouTube";t.channelId=id;t.sub="YouTube subscription";t.kind="channel";
            t.thumb=entry.optString(2,"");t.tagline=entry.optString(3,"");channels.put(id,t);
        }
        return new YouTubeSnapshot(channels.values(),YouTubeData.latest(Title.unpack(data.getJSONArray("videos")),channels.keySet()),
            data.optBoolean("limited",false),when);
    }
}

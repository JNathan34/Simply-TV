package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Lazily resolve public schedule artwork. Portrait series posters never enter the card pipeline. */
final class GuideArt {
    private final Discover guide;
    private final Home h;
    private final LinkedHashMap<String,ArrayList<Title>> queue=new LinkedHashMap<>();
    private final LinkedHashMap<String,Result> memory=new LinkedHashMap<>();
    private boolean busy;
    private int serial;
    private static final class Result {
        final String image,logo;
        final long until;
        Result(String image,String logo,long until){this.image=image;this.logo=logo;this.until=until;}
        void apply(Title t){
            if(t.art.isEmpty())t.art=image;
            if(t.logo.isEmpty())t.logo=logo;
        }
    }
    GuideArt(Discover discover){guide=discover;h=guide.home;}
    void clear(){serial++;queue.clear();memory.clear();busy=false;}
    void request(Title t){
        if(t.origin!=Title.GUIDE||!t.art.isEmpty()||!h.active||!h.updates.production()||h.guard.handles())return;
        if(!t.replacedStill){
            String image=ServiceData.programmeImage(t.id);
            if(!image.isEmpty()){t.art=image;return;}
        }
        Result result=memory.get(t.id);
        if(result!=null&&result.until>System.currentTimeMillis()){result.apply(t);return;}
        if(!t.id.matches("[1-9][0-9]{0,8}"))return;
        ArrayList<Title> waiting=queue.get(t.id);
        if(waiting==null){
            if(queue.size()>=32)return;
            queue.put(t.id,waiting=new ArrayList<>());
        }
        if(waiting.size()<8&&!waiting.contains(t))waiting.add(t);
        next();
    }
    private void next(){
        if(busy||queue.isEmpty()||guide.io.isShutdown())return;
        if(!h.active||h.guard.handles()){queue.clear();return;}
        final int generation=serial;
        final String id=queue.keySet().iterator().next();
        busy=true;
        guide.io.execute(()->{
            Result found;
            try{found=fetch(id);}
            catch(Exception unavailable){found=new Result("","",System.currentTimeMillis()+300000);}
            final Result value=found;
            h.handler.post(()->{
                if(serial!=generation||h.isDestroyed())return;
                busy=false;
                memory.put(id,value);
                if(memory.size()>180)memory.remove(memory.keySet().iterator().next());
                ArrayList<Title> titles=queue.remove(id);
                if(titles!=null)for(Title t:titles)value.apply(t);
                if(!value.image.isEmpty()||!value.logo.isEmpty())h.refresh();
                next();
            });
        });
    }
    // The cache contains only public show IDs and artwork references. Negative
    // results expire sooner so a new episode can supply a missing still.
    private Result fetch(String id)throws Exception{
        SharedPreferences cache=h.getSharedPreferences("guideArt",0);
        long now=System.currentTimeMillis();
        String record=cache.getString(id,"");
        if(!record.isEmpty())try{
            JSONObject data=new JSONObject(record);
            long until=data.optLong("until");
            if(until>now&&(data.optInt("v")==3||!data.optString("wide").isEmpty()))return new Result(ServiceData.image(data.optString("wide")),
                ServiceData.guideLogo(data.optString("logo")),until);
        }catch(JSONException invalid){}
        String url="https://api.tvmaze.com/shows/"+id;
        JSONArray all=new JSONArray(guide.get(url+"/images",1700000));
        String image=ServiceData.art(all,false),logo=ServiceData.art(all,true);
        if(image.isEmpty()){
            // Some release lists have no picture for the current episode and
            // no show backdrop. Use a real wide still from the same series.
            try{
                JSONArray episodes=new JSONArray(guide.get(url+"/episodes",1800000));
                image=ServiceData.recentStill(episodes);
            }catch(java.io.IOException unavailable){
                // Long-running shows may exceed the bounded episode response.
                // A title card remains usable without a large download.
            }
        }
        long until=now+(image.isEmpty()?12L:168L)*3600000;
        SharedPreferences.Editor edit=cache.edit();
        Map<String,?> existing=cache.getAll();
        if(existing.size()>=240)for(String key:existing.keySet()){
            try{if(new JSONObject(String.valueOf(existing.get(key))).optLong("until")<=now)edit.remove(key);}
            catch(JSONException invalid){edit.remove(key);}
        }
        if(existing.size()>=320)edit.remove(existing.keySet().iterator().next());
        edit.putString(id,new JSONObject().put("v",3).put("wide",image).put("logo",logo).put("until",until).toString()).apply();
        return new Result(image,logo,until);
    }
}

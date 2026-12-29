package uk.plexpoint.tvhome;

import android.os.SystemClock;
import okhttp3.*;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import static uk.plexpoint.tvhome.Screen.*;

/** Opt-in, device-only header weather. The TV never requests GPS or stores coordinates. */
final class Weather {
    private static final String OPTION="weatherEnabled";
    private static final long HOUR=3600000L;
    private final Home home;
    private final OkHttpClient client=new OkHttpClient.Builder().callTimeout(9,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build();
    private volatile int generation;
    private boolean loading;
    private long next,measured;
    private Reading reading;
    static final class Reading {
        final int code;
        final String temperature;
        final boolean day;
        Reading(JSONObject json)throws Exception{
            JSONObject data=json.getJSONObject("current");
            double degrees=data.getDouble("temperature_2m");
            code=data.getInt("weather_code");day=data.getInt("is_day")==1;
            if(!Double.isFinite(degrees)||degrees< -100||degrees>65||code<0||code>99)throw new IOException();
            temperature=Math.round(degrees)+"°C";
        }
    }
    Weather(Home h){home=h;}
    boolean enabled(){return home.pref.getBoolean(home.personal(OPTION),false);}
    void set(boolean on){
        if(on==enabled())return;
        home.pref.edit().putBoolean(home.personal(OPTION),on).apply();
        clear();refresh();home.refresh();
    }
    void clear(){
        generation++;loading=false;reading=null;measured=next=0;client.dispatcher().cancelAll();
    }
    static String forecast(JSONObject area)throws Exception{
        double lat=area.getDouble("lat"),lon=area.getDouble("lon");
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)throw new IOException();
        return "https://api.open-meteo.com/v1/forecast?latitude="+Math.round(lat*10)/10d+
            "&longitude="+Math.round(lon*10)/10d+"&current=temperature_2m,weather_code,is_day&forecast_days=1";
    }
    private JSONObject get(String url)throws Exception{
        Request req=new Request.Builder().url(url).header("Cache-Control","no-cache")
            .header("User-Agent","SimplyTV/1.3").build();
        try(Response r=client.newCall(req).execute()){
            if(!r.isSuccessful())throw new IOException();
            return new JSONObject(new String(Artwork.read(r,16384),StandardCharsets.UTF_8));
        }
    }
    void refresh(){
        long now=SystemClock.elapsedRealtime();
        if(!enabled()||!home.active||loading||now<next||GoogleAuth.RELAY.isEmpty())return;
        final int request=++generation;
        loading=true;
        home.lib.io.execute(()->{
            Reading report=null;
            try{
                String url=forecast(get(GoogleAuth.RELAY+"/area"));
                if(request==generation)report=new Reading(get(url));
            }catch(Exception offline){ /* Retain a recent reading through brief outages. */ }
            Reading result=report;
            home.handler.post(()->{
                if(request!=generation||home.isDestroyed()||!enabled())return;
                loading=false;
                long current=SystemClock.elapsedRealtime();
                if(result!=null){measured=current;reading=result;}
                next=current+(result==null?600000:HOUR);
                home.refresh();
            });
        });
    }
    boolean ready(){return reading!=null&&SystemClock.elapsedRealtime()-measured<3*HOUR;}
    String status(){return !enabled()?"off":ready()?"ready":loading?"loading":"unavailable";}
    String note(){
        if(enabled()&&!ready())return loading?"Finding local weather…":"Weather unavailable. Trying again later.";
        return "Uses your approximate network location. Weather by Open-Meteo.";
    }
    void draw(Screen s,float right,float cy){
        if(!enabled()||!ready())return;
        float room=s.measure(reading.temperature,21,s.medium);
        s.shadow(true);
        s.right(reading.temperature,right,cy+7.4f,21,WHITE,s.medium);
        s.shadow(false);
        float cx=right-room-23;
        int code=reading.code;
        s.c.save();s.c.translate(cx,cy);
        if(code<=1&&reading.day){
            for(int i=0;i<8;i++){s.stroke(0,-9,0,-12,2,WHITE);s.c.rotate(45);}
            s.disc(0,0,6.6f,WHITE);
        }else if(code<=1){
            s.path.rewind();s.path.moveTo(2,-11);s.path.cubicTo(-5,-3,2,6,10,5);
            s.path.cubicTo(4,16,-12,10,-11,-1);s.path.cubicTo(-10,-8,-4,-12,2,-11);
            s.paint(WHITE);s.c.drawPath(s.path,s.p);
        }else{
            boolean wet=code>=51;
            float y=code<=3?3:1;
            s.disc(-8,y-1,5.5f,WHITE);s.disc(-2,y-5,7,WHITE);s.disc(7,y-2,6.5f,WHITE);
            s.box(-8,y-2,16,6.5f,1,WHITE);
            if(wet)for(int i=-6;i<=6;i+=6){
                if(code>=71&&code<=77||code==85||code==86)s.disc(i,10,1.6f,WHITE);
                else s.stroke(i+1,8,i-1,12,2,WHITE);
            }
            else if(code>=45)s.stroke(-8,10,8,10,2,WHITE);
        }
        s.c.restore();
    }
}

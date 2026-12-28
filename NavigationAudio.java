package uk.plexpoint.tvhome;

import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

/** Local UI sounds. Respect the device volume and release every stream when the launcher leaves. */
final class NavigationAudio {
    private static final String[] FILES={"move","select","back"};
    private final Home h;
    private SoundPool pool;
    private final int[] ids=new int[FILES.length];
    private final boolean[] ready=new boolean[FILES.length];
    private long moved;
    private boolean preview;
    NavigationAudio(Home home){h=home;}
    void enable(){
        if(!h.navSound||!h.active||pool!=null)return;
        try{
            AudioAttributes attr=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            pool=new SoundPool.Builder().setAudioAttributes(attr).setMaxStreams(2).build();
            pool.setOnLoadCompleteListener((bank,id,status)->{
                if(pool!=bank||status!=0)return;
                for(int i=0;i<ids.length;i++)if(ids[i]==id)ready[i]=true;
                if(preview&&ready[1]){preview=false;play(Home.OK);}
            });
            for(int i=0;i<FILES.length;i++){
                try(AssetFileDescriptor file=h.getAssets().openFd("sounds/"+FILES[i]+".wav")){
                    ids[i]=pool.load(file,1);
                }
            }
        }catch(Exception unavailable){release();}
    }
    void release(){
        if(pool==null)return;
        SoundPool old=pool;pool=null;preview=false;
        old.setOnLoadCompleteListener(null);old.release();java.util.Arrays.fill(ready,false);
    }
    int loaded(){
        if(!h.navSound)return -1;
        int total=0;
        for(boolean value:ready)if(value)total++;
        return total;
    }
    void toggle(){
        h.navSound=!h.navSound;
        if(h.navSound){preview=true;enable();}else release();
        h.save();
    }
    void play(int key){
        if(!h.navSound||!h.active||pool==null)return;
        int i=key==Home.OK||key==Home.MENU?1:key==Home.BACK?2:key>=Home.UP&&key<=Home.RIGHT?0:-1;
        if(i<0||!ready[i])return;
        if(i==0){
            long now=SystemClock.uptimeMillis();
            if(now-moved<83)return;
            moved=now;
        }
        pool.play(ids[i],1f,1f,i==0?1:2,0,1);
    }
}

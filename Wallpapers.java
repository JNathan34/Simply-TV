package uk.plexpoint.tvhome;

import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static uk.plexpoint.tvhome.Home.*;

/** Local CC0 gallery. The full-size photos never go through the movie thumbnail cache. */
final class Wallpapers {
    static final String[] TITLES={"The Night is Coming","Lone Pine Sunset","Tufa at Night","Golden Gate Afternoon","Ripples","Sierra Heavens","Bonzai Rock Sunset","Horseshoe Bend Sunset"};
    static final String[] FILES={"the-night-is-coming","lone-pine-sunset","tufa-at-night","golden-gate-afternoon","ripples","sierra-heavens","bonzai-rock-sunset","horseshoe-bend-sunset"};
    static final int[] INTERVALS={0,1,5,10,30};
    static final int PREVIEW=0, DELAY=1, ROTATE=2, LIGHT=3, ON_HOME=4, OPTIONS=5;
    final Home h;
    final Bitmap[] thumbnails=new Bitmap[FILES.length];
    final boolean[] queued=new boolean[FILES.length];
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile int generation;
    private boolean closed;
    int index,interval,shown=-1;
    boolean onHome;
    int delay,brightness;
    private int target=-1,quality;
    // Browsing never replaces the selected wallpaper. Debounce the larger
    // decode so a held D-pad does not decode every photo along the way.
    private int preview=-1;
    private final Runnable previewPhoto=this::displayFocus;
    long next;
    int previousId=-1;
    final SessionPolicy.PhotoFade dissolve=new SessionPolicy.PhotoFade();
    private int rotation=-1,rotationTime;
    private final Runnable nextPhoto=this::resumeRotation;
    private void resumeRotation(){if(!closed&&h.active&&h.panels.mode==Panels.AMBIENT)request();}
    boolean surfaceVisible(){return surface!=null&&surface.last!=null;}
    Bitmap image,prior,frost;
    private boolean inAmbient,highRes,failedSurface;
    private AmbientSurface surface;
    Wallpapers(Home home){
        h=home;
        reload();
        if(!h.floating())small(index);
    }
    void profile(){
        cancelPreview();
        h.handler.removeCallbacks(nextPhoto);
        rotation=previousId=-1;
        generation++;
        target=shown=-1;
        prior=image=frost=null;
        reload();request();
    }
    void reload(){
        index=clamp(h.pref.getInt(h.personal("paper"),0),FILES.length);
        interval=clamp(h.pref.getInt(h.personal("paperTime"),2),INTERVALS.length);
        onHome=h.pref.getBoolean(h.personal("paperHome"),false);
        delay=SessionPolicy.minutes(h.pref.getInt(h.personal("paperDelay"),h.pref.getBoolean(h.personal("paperIdle"),true)?3:0));
        brightness=SessionPolicy.brightness(h.pref.getInt(h.personal("paperBrightness"),7));
        schedule();
    }
    void schedule(){next=SystemClock.elapsedRealtime()+INTERVALS[interval]*60000L;}
    void save(){
        h.pref.edit().putInt(h.personal("paper"),index).putInt(h.personal("paperTime"),interval)
                .putBoolean(h.personal("paperHome"),onHome).putBoolean(h.personal("paperIdle"),delay>0)
                .putInt(h.personal("paperDelay"),delay).putInt(h.personal("paperBrightness"),brightness).apply();
        schedule();h.refresh();
    }
    void reset(){index=0;interval=2;delay=3;brightness=7;onHome=false;save();}
    void advance(int step){advance(step,false);}
    private void advance(int step,boolean timed){
        index=Math.floorMod(index+step,FILES.length);
        rotation=index;
        rotationTime=timed?SessionPolicy.PhotoFade.AUTO:SessionPolicy.PhotoFade.MANUAL;
        schedule();request();h.refresh();
    }
    float mix(long now){return h.reduceMotion||prior==null?1:dissolve.amount(now);}
    String period(){return interval==0?"Off":INTERVALS[interval]+" min";}
    int candidate(){
        Panels p=h.panels;
        return p.mode==Panels.WALLPAPERS&&p.index>=OPTIONS?clamp(p.index-OPTIONS,FILES.length):index;
    }
    private void displayFocus(){
        if(closed||!h.active||h.panels.mode!=Panels.WALLPAPERS)return;
        preview=candidate();request();h.refresh();
    }
    private void cancelPreview(){h.handler.removeCallbacks(previewPhoto);preview=-1;}
    void editAmbient(){
        Panels p=h.panels;
        if(h.guard.locked||h.guard.entering()||p.mode!=Panels.AMBIENT)return;
        if(!p.back.isEmpty()&&p.back.peek()[0]==Panels.WALLPAPERS)p.previous();
        else p.push(Panels.WALLPAPERS);
    }
    void choose(int item,int dir){
        if(item==PREVIEW){h.panels.push(Panels.AMBIENT);return;}
        else if(item==DELAY)delay=SessionPolicy.next(delay,dir);
        else if(item==ROTATE)interval=Math.floorMod(interval+dir,INTERVALS.length);
        else if(item==LIGHT)brightness=SessionPolicy.brightness(brightness+dir);
        else if(item==ON_HOME)onHome=!onHome;
        else{cancelPreview();index=item-OPTIONS;interval=0;request();}
        save();
    }
    void key(int key){
        Panels m=h.panels;
        int i=m.index;
        if(key==BACK||key==MENU){m.previous();return;}
        if(key==OK){choose(i==LIGHT?PREVIEW:i,1);return;}
        if(i<OPTIONS){
            if(key==UP)m.index=Math.max(0,i-1);
            if(key==DOWN)m.index=i==OPTIONS-1?OPTIONS+index:i+1;
            if(key==LEFT||key==RIGHT){
                if(i==DELAY||i==ROTATE||i==LIGHT)choose(i,key==LEFT?-1:1);
                if(i==ON_HOME&&onHome!=(key==RIGHT))choose(i,1);
            }
        }else{
            int pos=i-OPTIONS;
            if(key==UP)m.index=OPTIONS-1;
            if(key==LEFT&&pos>0)m.index--;
            if(key==RIGHT&&pos+1<FILES.length)m.index++;
        }
        if(m.index!=i&&(m.index>=OPTIONS||i>=OPTIONS)){
            cancelPreview();
            if(m.index>=OPTIONS)h.handler.postDelayed(previewPhoto,h.reduceMotion?0:145);
            else request();
        }
    }
    private boolean uhd(){
        Display d=h.screen.getDisplay();
        if(d==null)return false;
        Display.Mode mode=d.getMode();
        return mode.getPhysicalWidth()>=3840&&mode.getPhysicalHeight()>=2160;
    }
    // Invoked on the main thread on transitions and once a second while visible.
    void sync(){
        boolean restore=(preview>=0||target>=0&&target!=index)&&h.panels.mode!=Panels.WALLPAPERS;
        if(h.panels.mode!=Panels.WALLPAPERS)cancelPreview();
        boolean ambient=h.active&&h.panels.mode==Panels.AMBIENT;
        if(ambient!=inAmbient){
            inAmbient=ambient;
            if(ambient){schedule();failedSurface=false;}
            else {
                h.handler.removeCallbacks(nextPhoto);
                removeSurface();
            }
        }
        float fade=h.screen.saverFade.opacity(SystemClock.uptimeMillis());
        // Retain the last sharp frame while the page fades back in. The next
        // idle tick can release it even if no further draws are scheduled.
        if(!ambient&&(!h.active||fade==0)&&!onHome&&image!=null&&image.getWidth()>1920&&
            h.panels.mode!=Panels.WALLPAPERS){
            generation++;target=shown=-1;image=prior=null;
        }
        if(!h.active)return;
        boolean native4k=h.screen.getWidth()>1920||h.screen.getHeight()>1080;
        boolean separate=ambient&&!native4k&&!failedSurface&&uhd();
        highRes=native4k||separate;
        if(ambient||onHome||h.panels.mode==Panels.WALLPAPERS||restore)request();
        // Older Android SurfaceViews are opaque. Show native 4K only after
        // the blended canvas has fully covered the old page.
        if(separate&&fade>=1&&image!=null&&image.getWidth()>=3840){
            if(surface==null){
                surface=new AmbientSurface();
                h.frame.addView(surface,new android.widget.FrameLayout.LayoutParams(-1,-1));
            }
            surface.repaint();
        }else if(surface!=null)removeSurface();
        // Release the large image after the transition even if no more frames arrive.
        if(mix(SystemClock.uptimeMillis())>=1){prior=null;previousId=-1;}
    }
    void tick(long now){
        sync();
        if(interval!=0&&(inAmbient||onHome&&h.panels.mode==0&&h.page==FOR_YOU)&&now>=next)advance(1,true);
    }
    private void removeSurface(){
        if(surface==null)return;
        AmbientSurface old=surface;surface=null;
        old.removeCallbacks(old.frame);
        h.frame.removeView(old);
    }
    private Bitmap decode(int id,int sample){
        try(InputStream stream=h.getAssets().open("wallpapers/"+FILES[id]+".jpg")){
            BitmapRegionDecoder decoder=BitmapRegionDecoder.newInstance(stream,false);
            try{
                int x=(decoder.getWidth()-3840)/2,y=(decoder.getHeight()-2160)/2;
                if(x<0||y<0)return null;
                BitmapFactory.Options o=new BitmapFactory.Options();
                o.inSampleSize=sample;o.inPreferredConfig=Bitmap.Config.ARGB_8888;
                Bitmap b=decoder.decodeRegion(new Rect(x,y,x+3840,y+2160),o);
                if(b!=null){b.setDensity(Bitmap.DENSITY_NONE);b.setHasAlpha(false);b.prepareToDraw();}
                return b;
            }finally{decoder.recycle();}
        }catch(Exception|OutOfMemoryError unavailable){return null;}
    }
    Bitmap small(int id){
        if(!queued[id]&&!closed){
            queued[id]=true;
            worker.execute(()->{
                Bitmap thumb=decode(id,16);
                h.handler.post(()->{if(!closed){thumbnails[id]=thumb;h.refresh();}});
            });
        }
        return thumbnails[id];
    }
    // A local, non-personal photo is available even when a provider is
    // offline. Reuse the small gallery images and keep decoding off the UI.
    Bitmap cover(String id){
        Bitmap preferred=small(Math.floorMod(id.hashCode(),FILES.length));
        if(preferred!=null)return preferred;
        if(image!=null)return image;
        for(Bitmap photo:thumbnails)if(photo!=null)return photo;
        return null;
    }
    // Keep glass aligned with the landscape behind it. The worker filters only a
    // small copy, never the full resolution display bitmap or the UI thread.
    static Bitmap frost(Bitmap source){
        try{
            Bitmap tiny=Bitmap.createScaledBitmap(source,96,54,true);
            int w=tiny.getWidth(),ht=tiny.getHeight();
            int[] a=new int[w*ht],b=new int[w*ht];
            tiny.getPixels(a,0,w,0,0,w,ht);
            for(int pass=0;pass<4;pass++){
                int dx=1-pass%2,dy=pass%2;
                for(int y=0;y<ht;y++)for(int x=0;x<w;x++){
                    int red=0,green=0,blue=0;
                    for(int j=-3;j<=3;j++){
                        int px=a[Home.clamp(y+j*dy,ht)*w+Home.clamp(x+j*dx,w)];
                        red+=px>>16&255;green+=px>>8&255;blue+=px&255;
                    }
                    b[y*w+x]=0xff000000|(red/7<<16)|(green/7<<8)|blue/7;
                }
                int[] swap=a;a=b;b=swap;
            }
            Bitmap result=Bitmap.createBitmap(a,w,ht,Bitmap.Config.ARGB_8888);
            result.setDensity(Bitmap.DENSITY_NONE);result.setHasAlpha(false);result.prepareToDraw();return result;
        }catch(OutOfMemoryError unavailable){return null;}
    }
    void request(){
        int sample=highRes&&h.panels.mode!=Panels.WALLPAPERS?1:2;
        int selected=preview>=0&&h.panels.mode==Panels.WALLPAPERS?preview:index;
        if(closed||target==selected&&quality==sample)return;
        long now=SystemClock.uptimeMillis();
        if(inAmbient&&target!=selected&&mix(now)<1){
            h.handler.removeCallbacks(nextPhoto);
            h.handler.postDelayed(nextPhoto,dissolve.hurry(now)+1);
            return;
        }
        target=selected;quality=sample;
        final int id=selected,job=++generation;
        int duration=h.panels.mode==Panels.WALLPAPERS?SessionPolicy.PhotoFade.PREVIEW:
            rotation==selected?rotationTime:520;
        rotation=-1;
        final Bitmap outgoing=h.reduceMotion||shown==selected?null:image;
        worker.execute(()->{
            if(job!=generation)return;
            // Keep the incoming photo at native resolution. Limit the temporary
            // outgoing layer to 1080p on low-memory UHD devices.
            Bitmap old=outgoing;
            if(old!=null&&old.getWidth()>1920){
                try{old=Bitmap.createScaledBitmap(old,1920,1080,true);}
                catch(OutOfMemoryError low){old=null;}
            }
            if(job!=generation)return;
            final Bitmap previous=old;
            Bitmap result=decode(id,sample);
            if(result==null)result=decode(id,sample*2);
            final Bitmap ready=result;
            final Bitmap blurred=ready==null?null:frost(ready);
            h.handler.post(()->{
                if(closed||job!=generation||ready==null)return;
                prior=h.reduceMotion||!h.active?null:previous;
                previousId=prior==null?-1:shown;
                image=ready;frost=blurred;shown=id;
                dissolve.begin(SystemClock.uptimeMillis(),prior==null?0:duration);
                sync();h.refresh();
            });
        });
    }
    void trim(){
        prior=null;
        if(!h.active||!inAmbient&&!onHome&&h.panels.mode!=Panels.WALLPAPERS){
            generation++;target=shown=-1;image=null;
        }
    }
    void close(){closed=true;cancelPreview();h.handler.removeCallbacks(nextPhoto);generation++;removeSurface();worker.shutdownNow();prior=image=frost=null;}
    String diagnostic(){
        return (shown+1)+"/"+(image==null?"idle":image.getWidth()+"x"+image.getHeight())+
            "/"+(surface==null?"ui":surface.size)+"/"+interval+"/"+onHome+"/"+(delay>0)+"/"+delay+"/"+brightness;
    }

    // A 4K display may expose only a 1080p UI. Present a native-sized, opaque
    // surface for the photo and clock without changing HDMI mode or the user's DPI.
    private final class AmbientSurface extends SurfaceView implements SurfaceHolder.Callback {
        Bitmap last;
        long minute=-1;
        boolean animating;
        final Runnable frame=this::repaint;
        String size="starting";
        AmbientSurface(){
            super(h);
            setFocusable(false);setClickable(false);
            getHolder().setFixedSize(3840,2160);
            getHolder().addCallback(this);
        }
        @Override public void surfaceCreated(SurfaceHolder holder){repaint();}
        @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int ht){last=null;repaint();}
        @Override public void surfaceDestroyed(SurfaceHolder holder){removeCallbacks(frame);last=null;}
        void repaint(){
            long m=System.currentTimeMillis()/60000;
            if(surface!=this||last==image&&minute==m&&!animating||!getHolder().getSurface().isValid())return;
            removeCallbacks(frame);
            try{
                Canvas c=getHolder().getSurface().lockHardwareCanvas();
                try{
                    if(c.getWidth()<3840||c.getHeight()<2160)throw new IllegalStateException("Surface too small");
                    animating=h.screen.drawAmbientSurface(c);
                    size=c.getWidth()+"x"+c.getHeight();last=image;minute=m;
                }finally{getHolder().getSurface().unlockCanvasAndPost(c);}
                if(animating)postOnAnimation(frame);
            }catch(RuntimeException|OutOfMemoryError error){
                failedSurface=true;
                h.handler.post(()->{if(surface==this){removeSurface();h.refresh();}});
            }
        }
    }
}

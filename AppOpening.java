package uk.plexpoint.tvhome;

import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.SystemClock;

/** Animate the selected TV tile without capturing another app's window. */
final class AppOpening {
    static final int DURATION=180;
    private final Home h;
    private final RectF focus=new RectF(),from=new RectF();
    private String focused="",pkg="",owner="";
    private Runnable next;
    private long start;
    private boolean dispatching,started;
    AppOpening(Home home){h=home;}
    void focus(String id,float x,float y,float w,float height){
        focused=id;focus.set(x,y,x+w,y+height);
    }
    void clearFocus(){focused="";}
    boolean running(){return next!=null||started;}
    void cancel(){
        h.handler.removeCallbacks(launch);
        h.handler.removeCallbacks(release);
        next=null;started=false;start=0;owner=pkg="";
    }
    private final Runnable release=this::finish;
    private void finish(){cancel();h.refresh();}
    private final Runnable launch=this::dispatch;
    void run(String id,Runnable action){
        // A media deep link can fall back to the normal app launch. Do not
        // animate or delay it twice, or change whether the intent succeeds.
        if(dispatching){action.run();return;}
        if(running())return;
        if(h.reduceMotion||!android.animation.ValueAnimator.areAnimatorsEnabled()||
            !h.active||!h.all.containsKey(id)||h.screen==null){action.run();return;}
        if(id.equals(focused))from.set(focus);
        else from.set(528,297,752,423);
        owner=h.accounts.active;pkg=id;next=action;start=SystemClock.uptimeMillis();
        h.screen.hideScrollBar();
        h.refresh();
        h.handler.postDelayed(launch,DURATION);
    }
    private void dispatch(){
        Runnable action=next;next=null;
        if(action==null||!h.active||!h.hasWindowFocus()||h.isFinishing()||h.isDestroyed()||
                h.guard.inaccessible()||!owner.equals(h.accounts.active)){finish();return;}
        dispatching=true;
        try{action.run();}
        finally{
            dispatching=false;
            // Keep the last frame until Android has switched windows. A
            // failed launch or a handled deep link must never trap the remote.
            if(started)h.handler.postDelayed(release,750);else finish();
        }
    }
    void open(Intent intent){
        if(dispatching){
            h.startActivity(intent,ActivityOptions.makeCustomAnimation(h,android.R.anim.fade_in,android.R.anim.fade_out).toBundle());
            started=true;
        }else h.startActivity(intent);
    }
    void draw(Screen s){
        if(!running()||h.guard.handles()||!owner.equals(h.accounts.active))return;
        float t=Math.max(0,Math.min(1,(s.now-start)/(float)DURATION));
        if(t<1)s.more=true;
        frame(s,t);
    }
    void frame(Screen s,float time){
        float u=Navigation.smooth(time);
        float x=from.left*(1-u),y=from.top*(1-u);
        float w=from.width()+(1280-from.width())*u,height=from.height()+(720-from.height())*u;
        float r=15*(1-u);
        s.box(0,0,1280,720,0,(Math.round(u*214)<<24)|0x08090c);
        Home.App app=h.all.get(pkg);
        if(app==null)return;
        Bitmap mark=Home.PLEX.equals(pkg)?s.plexMark():app.wordmark;
        // Grow the surface to the display edges, not a low-resolution icon.
        // The tile and the transparent service mark share the same centre.
        float mx=x+w/2,my=y+height/2;
        float tile=Math.min(w,from.width()*(1+.22f*u));
        float blend=mark==null?0:Navigation.smooth(Math.min(1,time*2.8f));
        s.c.save();s.clip(x,y,w,height,r);
        s.box(x,y,w,height,0,0xff101114);
        if(blend<1){
            s.miniApp(pkg,mx-tile/2,my-tile*.28125f,tile,tile*.5625f);
            s.box(x,y,w,height,0,(Math.round(Math.max(blend,.25f*u)*255)<<24)|0x101114);
        }
        if(mark!=null&&blend>0){
            int alpha=s.global;
            s.global=Math.round(alpha*blend);
            s.contain(mark,mx,my,Math.min(300,tile*.76f)+26*u,Math.min(104,tile*.34f)+12*u);
            s.global=alpha;
        }
        s.c.restore();
    }
}

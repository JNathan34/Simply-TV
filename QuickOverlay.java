package uk.plexpoint.tvhome;

import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.lang.ref.WeakReference;
import static uk.plexpoint.tvhome.Panels.*;

/**
 * A short-lived, translucent task, launched by the signed Home button service.
 * Android composites the app behind it. No screenshot, display capture or
 * draw-over-other-apps permission is needed. Back destroys only this task.
 */
public final class QuickOverlay extends Home {
    private static WeakReference<QuickOverlay> currentOverlay=new WeakReference<>(null);
    private static int destination;
    private static long requested;
    private boolean closing;
    private final Runnable idle=this::pulse;
    @Override boolean floating(){return true;}
    static boolean visible(){
        QuickOverlay o=currentOverlay.get();return o!=null&&o.active&&!o.isFinishing();
    }
    void showPanel(){
        currentOverlay=new WeakReference<>(this);
        Home base=launcher();
        boolean locked=base==null?guard.pinned(accounts.active):base.guard.inaccessible();
        if(locked||pref.getBoolean("welcome.pending",false)||base!=null&&base.welcome.visible){
            handoff(0);return;
        }
        if(base!=null)panels.cleared.addAll(base.panels.cleared);
        panels.open(ACCOUNT);
        apps.refresh();
        handler.postDelayed(idle,1000);
    }
    private void pulse(){
        if(!active||closing||isFinishing())return;
        long now=SystemClock.elapsedRealtime();
        if(SessionPolicy.due(guard.delay(),lastInput,now)||now-lastInput>180000){
            dismiss();return;
        }
        int m=panels.mode;
        if((m==ACCOUNT||m==BLUETOOTH||m==REMOTES)&&now-panels.lastStatus>=5000){
            panels.build();refresh();
        }
        handler.postDelayed(idle,1000);
    }
    // Device dialogs and the shortcut editor work in place. Account, dashboard-wide
    // preferences, downloads and the screensaver belong to the launcher session.
    boolean route(int next){
        if(next!=SETTINGS&&next!=PROFILES&&next!=AMBIENT&&next!=PINS&&next!=TIME&&next!=UPDATE&&
            next!=Panels.YOUTUBE&&next!=LINK_PLEX&&next!=PLAYER_PROFILE&&next!=APP_UPDATES&&next!=VIEWER_STORE)return false;
        handoff(next==SETTINGS&&panels.mode==ACCOUNT&&panels.index>=2?ACCESS:next);
        return true;
    }
    private void handoff(int next){
        destination=next;requested=SystemClock.uptimeMillis();
        try{
            startActivity(new Intent(this,Home.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException unavailable){destination=0;}
        finish();
    }
    static void receive(Home h){
        int next=destination;destination=0;
        if(next==0||SystemClock.uptimeMillis()-requested>5000||h.guard.handles()||h.guard.locked||
            h.welcome.visible||h.pin!=null||h.google.step!=GoogleLogin.Step.OFF)return;
        if(next==LINK_PLEX){
            if(h.lib.profile.needsLink(h.pref))h.shortcut("library");
            return;
        }
        if(next==ACCESS){
            h.panels.open(SETTINGS);
            h.panels.tv.section=6;h.panels.tv.inside=true;h.panels.tv.build();
        }else h.panels.open(next);
        if(next==UPDATE)h.updates.manual();
    }
    void dismiss(){
        if(closing||isFinishing())return;
        closing=true;
        if(!reduceMotion&&screen.quick.lastProgress>0)handler.postDelayed(this::finish,190);
        else finish();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(closing)return true;
        return super.dispatchKeyEvent(event);
    }
    @Override protected void onPause(){
        handler.removeCallbacks(idle);
        Home base=launcher();
        if(base!=null)base.panels.cleared.addAll(panels.cleared);
        super.onPause();
        if(!isFinishing())finish();
    }
    @Override public void finish(){super.finish();overridePendingTransition(0,0);}
}

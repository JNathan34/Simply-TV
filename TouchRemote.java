package uk.plexpoint.tvhome;

import android.view.*;
import static uk.plexpoint.tvhome.Home.*;

/** A one-finger trackpad. Resolve a hold on release so a queued move can never open Menu. */
final class TouchRemote {
    private final Home h;
    private final int slop;
    private boolean tracking,moved;
    private float x,y;
    private long started;
    TouchRemote(Home host){h=host;slop=ViewConfiguration.get(h).getScaledTouchSlop();}
    private void press(int key){
        if(!h.active||!h.hasWindowFocus())return;
        h.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
        h.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
    }
    void handle(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            h.guard.touch();started=event.getEventTime();x=event.getX();y=event.getY();moved=false;tracking=true;return;
        }
        if(!tracking)return;
        if(event.getPointerCount()!=1||action==MotionEvent.ACTION_CANCEL){tracking=false;return;}
        if(action!=MotionEvent.ACTION_MOVE&&action!=MotionEvent.ACTION_UP)return;
        // A slow device may deliver no MOVE at all before UP. Always process
        // the final position, and never turn an already moved gesture into OK.
        float dx=event.getX()-x,dy=event.getY()-y;
        float travel=Math.max(Math.abs(dx),Math.abs(dy));
        if(travel>=Math.max(slop*2,h.screen.getHeight()*(moved?.145f:.055f))){
            x=event.getX();y=event.getY();moved=true;
            press(Math.abs(dx)>Math.abs(dy)?dx>0?RIGHT:LEFT:dy>0?DOWN:UP);
        }
        if(action==MotionEvent.ACTION_UP){
            tracking=false;
            if(!moved&&travel<=slop*2)
                press(event.getEventTime()-started>=ViewConfiguration.getLongPressTimeout()?MENU:OK);
        }
    }
}

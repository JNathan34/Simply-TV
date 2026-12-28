package tv.simply.remotetest;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import java.io.FileDescriptor;
import java.io.PrintWriter;

/** Disposable no-permission second app. Displays only its own menu and focus state. */
public final class RemoteFixture extends Activity {
    private TextView state;
    private int focus=1;
    private boolean menu;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout root=new LinearLayout(this);
        root.setBackgroundColor(Color.rgb(36,45,57));
        root.setPadding(100,80,50,60);root.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(this);title.setTextSize(32);title.setText("Remote check");title.setTextColor(Color.WHITE);
        state=new TextView(this);state.setTextSize(23);state.setTextColor(Color.WHITE);
        root.addView(title);root.addView(state);setContentView(root);refresh();
    }
    private void refresh(){state.setText("\n"+(menu?"Menu open":"Menu closed")+"\n\nSelection  "+focus+" / 3");}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT){
            if(e.getAction()==KeyEvent.ACTION_DOWN){
                focus=Math.min(3,Math.max(1,focus+(k==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1)));refresh();
            }
            return true;
        }
        if(k==KeyEvent.KEYCODE_MENU){
            if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled()&&e.getEventTime()-e.getDownTime()<490){
                menu=!menu;refresh();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void dump(String prefix,FileDescriptor fd,PrintWriter out,String[] args){
        out.println(prefix+"Remote check: menu="+menu+" selection="+focus);
    }
}

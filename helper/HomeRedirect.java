package uk.plexpoint.homekey;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.WindowManager.LayoutParams;

public final class HomeRedirect extends AccessibilityService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable timeout=this::dismiss;
    private final Runnable fallback=this::launch;
    private View splash;
    private final BroadcastReceiver ready=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){dismiss();}
    };
    @Override public void onCreate(){
        super.onCreate();
        IntentFilter filter=new IntentFilter("uk.plexpoint.homekey.READY");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(ready,filter,"uk.plexpoint.homekey.READY",handler,Context.RECEIVER_EXPORTED);
        else registerReceiver(ready,filter,"uk.plexpoint.homekey.READY",handler);
    }
    private void dismiss(){
        handler.removeCallbacks(timeout);
        handler.removeCallbacks(fallback);
        if(splash==null)return;
        try{getSystemService(WindowManager.class).removeViewImmediate(splash);}
        catch(IllegalArgumentException ignored){}
        splash=null;
    }
    private void show(){
        LayoutParams params=new LayoutParams(-1,-1,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCHABLE |
            LayoutParams.FLAG_LAYOUT_IN_SCREEN | LayoutParams.FLAG_FULLSCREEN,PixelFormat.OPAQUE);
        params.setTitle("Simply TV transition");
        params.windowAnimations=0;
        View view=new View(this){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            final long start=SystemClock.uptimeMillis();
            final Typeface face=Typeface.create("sans-serif-medium",0);
            @Override protected void onDraw(Canvas c){
                c.scale(getWidth()/1280f,getHeight()/720f);
                c.drawColor(0xff0a0e16);
                if(SystemClock.uptimeMillis()-start<700){postInvalidateDelayed(700);return;}
                paint.setShader(new RadialGradient(640,345,565,0xff213447,0xff0a0e16,Shader.TileMode.CLAMP));
                c.drawRect(0,0,1280,720,paint);
                paint.setShader(null);
                paint.setColor(0xffebf3ff);paint.setTypeface(face);paint.setTextSize(51);
                paint.setTextAlign(Paint.Align.CENTER);c.drawText("Simply TV",640,361,paint);
                double t=(SystemClock.uptimeMillis()-start)/285.0;
                for(int i=0;i<4;i++){
                    paint.setColor(new int[]{0xffa4cfff,0xffaef5df,0xffffd6a3,0xffe4b9ff}[i]);
                    c.drawCircle(607+22*i,410,4.7f+1.8f*(float)Math.sin(t-i*0.85),paint);
                }
                postInvalidateDelayed(45);
            }
        };
        getSystemService(WindowManager.class).addView(view,params);
        splash=view;
        handler.postDelayed(timeout,6500);
    }
    private void launch(){
        try{
            startActivity(new Intent(Intent.ACTION_MAIN)
                .setClassName("uk.plexpoint.tvhome","uk.plexpoint.tvhome.Home")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException unavailable){dismiss();}
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
           !"com.amazon.tv.launcher".equals(String.valueOf(e.getPackageName())))return;
        String name=String.valueOf(e.getClassName());
        if(name.endsWith("SettingsActivity")){dismiss();return;}
        if(!name.startsWith("com.amazon.tv.launcher.ui.HomeActivity")||splash!=null)return;
        // A leftover helper must never cover Home after the launcher was removed.
        if(getPackageManager().checkSignatures(getPackageName(),"uk.plexpoint.tvhome")
                !=android.content.pm.PackageManager.SIGNATURE_MATCH)return;
        // Don't queue a delayed start as well as a fast return. It would
        // take focus back from the user's next app a few seconds later.
        sendBroadcast(new Intent("uk.plexpoint.tvhome.FRONT")
            .setClassName("uk.plexpoint.tvhome","uk.plexpoint.tvhome.Home$ReturnHome")
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        try{show();}catch(RuntimeException unavailable){dismiss();}
        handler.postDelayed(fallback,2000);
    }
    @Override public void onInterrupt(){dismiss();}
    @Override public void onDestroy(){dismiss();unregisterReceiver(ready);super.onDestroy();}
}

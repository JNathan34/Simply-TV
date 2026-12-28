package uk.plexpoint.homekey;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.WindowManager.LayoutParams;
import uk.plexpoint.tvhome.SimplyIntro;

/** Amazon Home and a Menu hold. No screen content, keystroke history, polling or network. */
public final class HomeRedirect extends AccessibilityService {
    private static final String APP="uk.plexpoint.tvhome",READY="uk.plexpoint.homekey.READY",
        START="uk.plexpoint.homekey.started",LAUNCH="uk.plexpoint.homekey.LAUNCH";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private static final String SHOW="uk.plexpoint.homekey.SHOW_QUICK";
    private final Runnable timeout=this::dismiss;
    private final Runnable fallback=this::launch;
    private final Runnable resume=this::resumePending;
    private View splash;
    private Typeface brand;
    private long started;
    private boolean launched,pending,reduced;
    private final BroadcastReceiver ready=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(SHOW.equals(intent.getAction())){
                long ticket=intent.getLongExtra(START,0);
                if(ticket!=0&&ticket==quickRequest&&SystemClock.uptimeMillis()-ticket<3000){
                    quickRequest=0;showQuick();
                }
            }else if(READY.equals(intent.getAction())){
                reduced=intent.getBooleanExtra("reducedMotion",false);
                pending=false;dismiss();
            }else if(LAUNCH.equals(intent.getAction())&&started!=0&&intent.getLongExtra(START,0)==started)launch();
        }
    };
    private final BroadcastReceiver events=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent i){
            String action=i.getAction();
            if(Intent.ACTION_SCREEN_OFF.equals(action)){
                resetMenu();quickRequest=0;
                if(started!=0)pending=true;
                dismiss();
            }else if(Intent.ACTION_PACKAGE_REPLACED.equals(action)){
                if(i.getData()==null||!APP.equals(i.getData().getSchemeSpecificPart()))return;
                brand=null;
                if(!interactive())pending=true;
            }else if(pending){
                handler.removeCallbacks(resume);
                handler.postDelayed(resume,180);
            }
        }
    };
    private void listen(BroadcastReceiver receiver,IntentFilter filter,boolean signed){
        String permission=signed?READY:null;
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,permission,handler,
            signed?Context.RECEIVER_EXPORTED:Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver,filter,permission,handler);
    }
    @Override public void onCreate(){
        super.onCreate();
        IntentFilter filter=new IntentFilter(READY);filter.addAction(LAUNCH);filter.addAction(SHOW);listen(ready,filter,true);
        filter=new IntentFilter(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);listen(events,filter,false);
        filter=new IntentFilter(Intent.ACTION_PACKAGE_REPLACED);filter.addDataScheme("package");
        filter.addDataSchemeSpecificPart(APP,PatternMatcher.PATTERN_LITERAL);listen(events,filter,false);
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        // On some Fire TV builds the very first Home window appears before
        // accessibility binds. Recover once per boot, not at every wake.
        int boot=-1;
        try{boot=Settings.Global.getInt(getContentResolver(),Settings.Global.BOOT_COUNT,-1);}
        catch(SecurityException ignored){ /* Some vendors restrict the boot counter. */ }
        SharedPreferences pref=getSharedPreferences("startup",MODE_PRIVATE);
        if(boot>=0&&boot!=pref.getInt("boot",-1)){
            pref.edit().putInt("boot",boot).apply();
            if(SystemClock.elapsedRealtime()<180000L){pending=true;handler.postDelayed(resume,400);}
        }
    }
    private boolean interactive(){
        return getSystemService(PowerManager.class).isInteractive()&&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private boolean installed(){
        return getPackageManager().checkSignatures(getPackageName(),APP)==PackageManager.SIGNATURE_MATCH;
    }
    private void resumePending(){
        if(pending&&interactive())redirect();
    }
    private void dismiss(){
        started=0;launched=false;
        handler.removeCallbacks(timeout);handler.removeCallbacks(fallback);handler.removeCallbacks(resume);
        if(splash==null)return;
        try{getSystemService(WindowManager.class).removeViewImmediate(splash);}
        catch(IllegalArgumentException ignored){}
        splash=null;
    }
    private Typeface face(){
        if(brand==null)try{
            // Only public assets of our signature-matched companion. No code loading.
            Context context=createPackageContext(APP,0);
            brand=new Typeface.Builder(context.getAssets(),"GoogleSans.ttf")
                .setFontVariationSettings("'wght' 525, 'opsz' 19").build();
        }catch(Exception ignored){}
        if(brand==null)brand=Typeface.create("sans-serif-medium",0);
        return brand;
    }
    private void show(){
        LayoutParams params=new LayoutParams(-1,-1,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCHABLE | LayoutParams.FLAG_NOT_FOCUSABLE |
            LayoutParams.FLAG_HARDWARE_ACCELERATED | LayoutParams.FLAG_LAYOUT_IN_SCREEN |
            LayoutParams.FLAG_FULLSCREEN,PixelFormat.OPAQUE);
        params.setTitle("Simply TV transition");params.windowAnimations=0;
        View view=new View(this){
            SimplyIntro intro;
            final boolean still=reduced||!android.animation.ValueAnimator.areAnimatorsEnabled();
            @Override protected void onDraw(Canvas c){
                if(started==0)return;
                long age=SystemClock.uptimeMillis()-started;
                // A warm handoff usually completes here without needing fonts or animation.
                if(age<120){c.drawColor(0xff060811);postInvalidateDelayed(120-age);return;}
                if(intro==null)intro=new SimplyIntro(face());
                c.save();c.scale(getWidth()/1280f,getHeight()/720f);intro.draw(c,age,still);c.restore();
                if(!still){
                    if(age<SimplyIntro.END)postInvalidateOnAnimation();else postInvalidateDelayed(36);
                }
            }
        };
        getSystemService(WindowManager.class).addView(view,params);splash=view;
    }
    private long quickRequest;
    private boolean menuDown,held;
    private final Runnable hold=this::requestQuick;
    private void resetMenu(){
        handler.removeCallbacks(hold);
        menuDown=false;held=false;
    }
    @Override protected boolean onKeyEvent(KeyEvent event){
        if(event.getKeyCode()!=KeyEvent.KEYCODE_MENU)return false;
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            if(event.getRepeatCount()==0){
                resetMenu();menuDown=true;handler.postDelayed(hold,500);
            }else if(event.isLongPress()||event.getEventTime()-event.getDownTime()>=500)requestQuick();
        }else if(event.getAction()==KeyEvent.ACTION_UP){
            if(!event.isCanceled()&&event.getEventTime()-event.getDownTime()>=500)requestQuick();
            resetMenu();
        }
        // Always forward complete down/up pairs. A short Menu tap belongs to the app.
        return false;
    }
    private void requestQuick(){
        if(!menuDown||held)return;
        held=true;
        if(started!=0||!interactive()||!installed())return;
        quickRequest=SystemClock.uptimeMillis();
        // The launcher handles its own long presses and knows when a PIN or setup screen is open.
        sendBroadcast(new Intent(APP+".QUICK").setClassName(APP,APP+".Home$ReturnHome")
            .putExtra(START,quickRequest).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),READY);
    }
    private void showQuick(){
        if(started!=0||!interactive()||!installed())return;
        try{
            startActivity(new Intent().setClassName(APP,APP+".QuickOverlay")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION|
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }catch(RuntimeException unavailable){ /* The optional panel needs a matching launcher. */ }
    }
    private void launch(){
        if(started==0||launched)return;
        if(!interactive()){pending=true;dismiss();return;}
        if(!installed()){dismiss();return;}
        launched=true;
        try{
            startActivity(new Intent(Intent.ACTION_MAIN).setClassName(APP,APP+".Home").putExtra(START,started)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException unavailable){dismiss();}
    }
    private void redirect(){
        if(started!=0)return;
        if(!interactive()){pending=true;return;}
        pending=false;
        if(!installed())return;
        started=SystemClock.uptimeMillis();
        sendBroadcast(new Intent(APP+".FRONT").setClassName(APP,APP+".Home$ReturnHome")
            .putExtra(START,started).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        try{show();}catch(RuntimeException unavailable){ /* A transition is optional. */ }
        handler.postDelayed(fallback,2000);
        handler.postDelayed(timeout,6500);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
           !"com.amazon.tv.launcher".equals(String.valueOf(e.getPackageName())))return;
        String name=String.valueOf(e.getClassName());
        if(name.endsWith("SettingsActivity")){pending=false;dismiss();return;}
        // Fire OS 7 also uses the HomeActivity_vNext component alias.
        if(name.startsWith("com.amazon.tv.launcher.ui.HomeActivity"))redirect();
    }
    @Override public void onInterrupt(){pending=false;resetMenu();quickRequest=0;dismiss();}
    @Override public void onDestroy(){resetMenu();handler.removeCallbacks(resume);dismiss();unregisterReceiver(ready);unregisterReceiver(events);super.onDestroy();}
}

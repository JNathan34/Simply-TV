package uk.plexpoint.tvhome;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.view.KeyEvent;
import java.util.ArrayList;

/** One explicit search. Never summon an input method to emulate a speech service. */
final class VoiceInput {
    static final int REQUEST=604,PERMISSION=605;
    static final int OFF=0,ASKING=1,STARTING=2,READY=3,PROCESSING=4,FAILED=5,EXTERNAL=6;
    final Home h;
    private SpeechRecognizer recognizer;
    private String profile="";
    private int attempt;
    private boolean inline,external;
    boolean tryPhone;
    private ComponentName google;
    // Honour a selected OS provider. Some TV ROMs ship a Google recognizer
    // but don't set a default until the system search app has been opened.
    private ComponentName googleOnTv(PackageManager pm){
        try{
            String current=android.provider.Settings.Secure.getString(h.getContentResolver(),"voice_recognition_service");
            if(current!=null&&!current.isEmpty())return null;
            for(ResolveInfo found:pm.queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE),0)){
                ServiceInfo info=found.serviceInfo;
                if(info==null||!info.exported||!info.enabled||info.applicationInfo==null||
                   (info.applicationInfo.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0)continue;
                if(info.packageName.equals("com.google.android.googlequicksearchbox")||
                   info.packageName.equals("com.google.android.katniss")||info.packageName.equals("com.google.android.tts"))
                    return new ComponentName(info.packageName,info.name);
            }
        }catch(RuntimeException restricted){/* Use the regular Android service. */}
        return null;
    }
    int phase;
    long entered;
    float level;
    String partial="",problem="";
    VoiceInput(Home home){h=home;}
    boolean available(){return inline||external;}
    private void detect(){
        inline=external=false;google=null;
        if(h.updates.production())try{
            PackageManager pm=h.getPackageManager();
            inline=SpeechRecognizer.isRecognitionAvailable(h);
            if(inline)google=googleOnTv(pm);
            external=!inline&&request().resolveActivity(pm)!=null;
        }catch(RuntimeException ignored){}
        if(!available()&&!h.updates.production()&&h.finder.area==Finder.VOICE)h.finder.area=Finder.FIELD;
    }
    boolean showing(){return phase!=OFF;}
    private boolean interactive(){return phase==STARTING||phase==READY||phase==PROCESSING;}
    String state(){
        switch(phase){
            case ASKING:return "permission";
            case STARTING:return "starting";
            case READY:return "listening";
            case PROCESSING:return "processing";
            case FAILED:return "unavailable";
            case EXTERNAL:return "recognizer";
            default:return "idle";
        }
    }
    private final Runnable timeout=()->{
        if(interactive())failed("Voice search timed out");
    };
    private void watch(int ms){h.handler.removeCallbacks(timeout);h.handler.postDelayed(timeout,ms);}
    private boolean valid(){
        return !h.isDestroyed()&&h.page==Home.SEARCH&&h.nav==Home.SEARCH&&
            !h.guard.handles()&&h.panels.mode==0&&profile.equals(h.accounts.active);
    }
    private Intent request(){
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT,"Search this TV")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
    }
    void start(){
        if(h.guard.handles()||!h.active||showing()||h.page!=Home.SEARCH||h.panels.mode!=0)return;
        if(!available()){h.finder.area=Finder.FIELD;h.refresh();return;}
        profile=h.accounts.active;
        h.finder.focusWhenReady=false;h.finder.area=Finder.VOICE;
        h.guard.touch();h.interacted();entered=SystemClock.uptimeMillis();
        problem=partial="";level=0;
        try{
            if(inline){
                if(h.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
                    listen();return;
                }
                phase=ASKING;h.refresh();
                h.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},PERMISSION);
                return;
            }
            phase=EXTERNAL;h.refresh();h.startActivityForResult(request(),REQUEST);
        }catch(RuntimeException unavailable){failed("Voice search unavailable");}
    }
    void permission(){
        if(phase!=ASKING)return;
        if(!valid()){stop();return;}
        if(h.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            failed("Microphone permission is off");return;
        }
        if(h.active)listen();
    }
    void resume(){
        if(!showing())detect();
        if(phase==ASKING&&h.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
            permission();
    }
    void pause(){
        if(phase!=ASKING&&phase!=EXTERNAL)stop();
    }
    void result(int code,Intent data){
        if(phase!=EXTERNAL)return;
        if(!valid()||code!=Activity.RESULT_OK){stop();return;}
        String term="";
        try{if(data!=null)term=first(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS));}
        catch(RuntimeException ignored){}
        finish(term);
    }
    private static String first(ArrayList<String> choices){
        return choices==null||choices.isEmpty()?"":SearchRows.query(choices.get(0));
    }
    private void listen(){
        if(!valid()||!h.active){stop();return;}
        final int ticket=++attempt;
        phase=STARTING;entered=SystemClock.uptimeMillis();h.refresh();watch(8000);
        try{
            recognizer=google==null?SpeechRecognizer.createSpeechRecognizer(h):SpeechRecognizer.createSpeechRecognizer(h,google);
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean current(){return ticket==attempt&&interactive()&&h.active&&valid();}
                public void onReadyForSpeech(Bundle b){
                    if(current()){phase=READY;watch(15000);h.refresh();}
                }
                public void onBeginningOfSpeech(){
                    if(current()){phase=READY;level=.42f;watch(16000);h.refresh();}
                }
                public void onRmsChanged(float rms){
                    if(current()&&phase==READY)level=Math.max(0,Math.min(1,(rms+1)/12f));
                }
                public void onPartialResults(Bundle b){
                    if(!current()||b==null)return;
                    String text=first(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                    if(!text.isEmpty()){partial=text;h.refresh();}
                }
                public void onEndOfSpeech(){
                    if(current()){phase=PROCESSING;level=0;watch(7000);h.refresh();}
                }
                public void onResults(Bundle b){
                    if(current())finish(b==null?"":first(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)));
                }
                public void onError(int reason){
                    if(!current())return;
                    switch(reason){
                        case SpeechRecognizer.ERROR_NO_MATCH:case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                            failed("I didn’t catch that");break;
                        case SpeechRecognizer.ERROR_NETWORK:case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                            failed("Check your connection");break;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                            failed("Microphone permission is off");break;
                        case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:failed("Microphone is busy");break;
                        default:failed("Voice input is unavailable");
                    }
                }
                public void onBufferReceived(byte[] ignored){}
                public void onEvent(int code,Bundle params){}
            });
            recognizer.startListening(request());
        }catch(RuntimeException unavailable){failed("Voice input is unavailable");}
    }
    private void release(){
        attempt++;h.handler.removeCallbacks(timeout);
        if(recognizer!=null){
            try{recognizer.cancel();}catch(RuntimeException ignored){}
            try{recognizer.destroy();}catch(RuntimeException ignored){}
            recognizer=null;
        }
        partial="";level=0;
    }
    private void finish(String term){
        if(!valid()){stop();return;}
        if(term.isEmpty()){failed("I didn’t catch that");return;}
        stop();submit(term);
    }
    void submit(String term){
        if(!h.active||h.guard.handles()||h.page!=Home.SEARCH||h.panels.mode!=0)return;
        h.interacted();h.guard.touch();
        String command=SearchRows.command(term);
        if(!command.isEmpty()){h.jump(command);return;}
        if(term.toLowerCase(java.util.Locale.UK).matches(".*\\blights?\\b.*\\b(on|off)\\b.*|.*\\b(on|off)\\b.*\\blights?\\b.*")){
            h.toast("Light controls aren’t connected");return;
        }
        h.finder.accept(term);
    }
    void released(boolean cancelled){
        if(cancelled){stop();return;}
        if(phase==READY&&recognizer!=null){
            try{recognizer.stopListening();phase=PROCESSING;watch(7000);h.refresh();}
            catch(RuntimeException noInput){failed("I didn’t catch that");}
        }
    }
    private void failed(String why){
        release();
        if(!valid()){stop();return;}
        tryPhone=false;problem=why;phase=FAILED;h.refresh();
    }
    private void typeInstead(){
        boolean ready=valid();
        stop();if(ready){h.finder.area=Finder.FIELD;h.finder.openKeyboard();h.refresh();}
    }
    boolean key(int key,boolean down,int repeat){
        if(!showing())return false;
        if(down&&repeat==0){
            if(key==Home.BACK||key==Home.MENU){stop();return true;}
            if(phase==FAILED&&(key==Home.LEFT||key==Home.RIGHT)){
                tryPhone=key==Home.RIGHT;h.refresh();return true;
            }
            boolean select=key==Home.OK||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER||
                key==KeyEvent.KEYCODE_MEDIA_PLAY||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            if(select){
                if(phase==FAILED&&tryPhone){stop();h.phone.start();}
                else if(phase==FAILED)typeInstead();
                else released(false);
                return true;
            }
            if(key==KeyEvent.KEYCODE_SEARCH&&phase==FAILED){stop();start();return true;}
        }
        return true;
    }
    void stop(){
        if(!showing()&&recognizer==null)return;
        release();phase=OFF;problem="";profile="";
        if(h.finder!=null&&h.finder.area==Finder.VOICE)h.finder.area=Finder.FIELD;
        h.refresh();
    }
}

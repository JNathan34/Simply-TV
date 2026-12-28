package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.WindowManager;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Panels.*;
import static uk.plexpoint.tvhome.Screen.*;

/** A local session gate for Simply TV. Other applications keep their own sign-ins. */
final class ProfileGuard {
    private static final String ASK="session.ask",AFTER="session.after",HIDE="session.hideGuest";
    private static final String KEY="SimplyTV.profiles.v1";
    private final Home h;
    private final SharedPreferences pref;
    private enum Task { NONE, UNLOCK, ENTER, CONFIRM, CHANGE, REMOVE, RESET, DELETE }
    private Task task=Task.NONE;
    private String owner="",error="";
    private final byte[] digits=new byte[4];
    private byte[] first;
    private int used,cursor,job;
    private boolean checking,ownedSecure,started;
    private final Map<String,Long> retries=new HashMap<>();
    private long interaction=-1,entryStart;
    boolean locked;
    ProfileGuard(Home home){h=home;pref=h.pref;}
    private static String key(String id){return "local."+id+".pin";}
    boolean pinned(String id){return !Accounts.GUEST.equals(id)&&pref.contains(key(id));}
    boolean entering(){return task!=Task.NONE;}
    boolean showGuest(){return SessionPolicy.includeGuest(pref.getBoolean(HIDE,false),h.accounts.ids().size());}
    boolean always(){return pref.getBoolean(ASK,false);}
    int delay(){return SessionPolicy.minutes(pref.getInt(AFTER,0));}
    String state(){return entering()?"pin":locked?"picker":"open";}
    void touch(){interaction=SystemClock.elapsedRealtime();}
    private void changeAlways(){
        boolean ask=!always();
        SharedPreferences.Editor e=pref.edit().putBoolean(ASK,ask);
        if(ask&&!pref.contains(AFTER))e.putInt(AFTER,5);
        e.apply();
    }
    void settings(Panels p){
        p.heading="Profiles & PIN";
        p.sub="Protect your Simply TV profile. Plex and other apps keep their own shared sign-ins.";
        p.toggle("Choose on every open",always(),this::changeAlways);
        p.value("Choose after inactivity",SessionPolicy.label(delay()),()->p.push(LOCK_TIME));
        if(!h.accounts.ids().isEmpty())p.toggle("Hide Guest",!showGuest(),()->{
            boolean hide=showGuest();
            pref.edit().putBoolean(HIDE,hide).apply();
            if(hide&&!h.accounts.linked())lock();
        });
        if(h.accounts.linked()){
            String id=h.accounts.active;
            p.option(pinned(id)?"Change profile PIN":"Set profile PIN",()->start(id,pinned(id)?Task.CHANGE:Task.ENTER));
            if(pinned(id))p.option("Remove profile PIN",()->start(id,Task.REMOVE));
        }else p.option("Add Google account",h.google::start);
        p.option("Lock now",()->{touch();lock();});
    }
    void delayOptions(Panels p){
        p.heading="Choose after inactivity";
        p.sub="Show the profile picker after this much time away. Your accounts stay signed in.";
        for(int time:SessionPolicy.MINUTES){
            p.value(SessionPolicy.label(time),time==delay()?"Selected":"",()->{
                pref.edit().putInt(AFTER,time).apply();p.previous();
            });
        }
    }
    void confirmErase(){
        if(pinned(h.accounts.active)){start(h.accounts.active,Task.RESET);return;}
        for(String id:h.accounts.ids())if(pinned(id)){
            h.toast("Switch to a PIN-protected profile to reset Simply TV");return;
        }
        h.panels.push(ERASE_CONFIRM);
    }
    void confirmRemove(){
        if(pinned(h.accounts.active))start(h.accounts.active,Task.DELETE);
        else removeProfile();
    }
    private void removeProfile(){
        if(!h.accounts.linked())return;
        h.tube.purge(h.accounts.active);h.accounts.remove();h.accountChanged();
        if(!showGuest())lock();
        else h.toast("Profile removed");
    }
    void resume(){
        boolean permission=h.panels.devices.accessPanel.returning();
        boolean need=SessionPolicy.needPicker(!started,!permission&&always(),pinned(h.accounts.active),delay(),interaction,SystemClock.elapsedRealtime());
        started=true;
        if(need||!showGuest()&&!h.accounts.linked())lock();
        else if(locked&&h.panels.mode!=AMBIENT&&h.panels.mode!=PROFILES)lock();
        touch();
    }
    void home(){
        boolean need=locked||always()||SessionPolicy.due(delay(),interaction,SystemClock.elapsedRealtime());
        cancel();
        if(need)lock();else h.resetHome();
        touch();
    }
    void tick(long now){
        if(entering()&&(remaining()>0||!error.isEmpty()))h.refresh();
        if(!h.hasWindowFocus())return;
        if(locked&&!entering()&&h.panels.mode!=PROFILES&&h.panels.mode!=AMBIENT)lock();
        if(!locked&&SessionPolicy.due(delay(),interaction,now))lock();
        if(entering()&&SessionPolicy.due(1,interaction,now))cancel();
        if(!SessionPolicy.due(h.wallpapers.delay,interaction,now)||entering()||
            h.google.step!=GoogleLogin.Step.OFF||h.pin!=null||h.panels.mode==AMBIENT)return;
        switch(h.panels.mode){
            case PASSWORD:case MOVE:case MODE_TEST:case SCANNER:case NETWORKS:case JOIN:case PAIR:
            case ERASE:case ERASE_CONFIRM:case PROMPT:case UPDATE:return;
        }
        if(h.panels.mode==LAYOUT||h.panels.mode==LIBRARY_LAYOUT)return;
        h.voice.stop();h.panels.push(AMBIENT);
    }
    private void lock(){
        boolean keepSaver=h.panels.mode==AMBIENT;
        locked=true;cancel();
        h.screen.quick.endSwitch();h.screen.quick.cancel();
        h.resetHome();h.screen.quick.cancel();h.screen.clearScene();h.noticeUntil=0;
        h.panels.open(PROFILES);
        if(keepSaver)h.panels.push(AMBIENT);
        h.refresh();
    }
    void choose(String id){
        if(!Accounts.GUEST.equals(id)&&!h.accounts.ids().contains(id))return;
        if(Accounts.GUEST.equals(id)&&!showGuest())return;
        if(pinned(id)){start(id,Task.UNLOCK);return;}
        activate(id);
    }
    void imported(String id,String message){
        if(locked||entering()){lock();return;}
        if(pinned(id)){h.panels.open(PROFILES);start(id,Task.UNLOCK);return;}
        activate(id);h.toast(message);
    }
    private void activate(String id){
        cancel();locked=false;touch();h.noticeUntil=0;
        h.accounts.activate(id,true);h.accountChanged();
    }
    void pause(){if(entering())cancel();}
    void cancel(){
        job++;checking=false;error="";used=0;Arrays.fill(digits,(byte)0);
        if(first!=null){Arrays.fill(first,(byte)0);first=null;}
        task=Task.NONE;owner="";
        if(ownedSecure)h.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ownedSecure=false;h.refresh();
    }
    private void start(String id,Task action){
        cancel();
        owner=id;task=action;cursor=4;entryStart=SystemClock.uptimeMillis();
        ownedSecure=(h.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0;
        h.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        h.refresh();
    }
    // Verify inside the Keystore. The saved value contains neither the PIN nor an exportable key.
    private static synchronized byte[] sign(String id,byte[] input,boolean create)throws Exception{
        KeyStore vault=KeyStore.getInstance("AndroidKeyStore");vault.load(null);
        SecretKey secret=(SecretKey)vault.getKey(KEY,null);
        if(secret==null&&create){
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256).build());
            secret=gen.generateKey();
        }
        if(secret==null)throw new java.security.KeyStoreException();
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(secret);mac.update(id.getBytes(StandardCharsets.UTF_8));mac.update((byte)0);
        return mac.doFinal(input);
    }
    private long remaining(){
        if(!entering())return 0;
        long wall=pref.getLong(key(owner)+".until",0)-System.currentTimeMillis();
        long elapsed=retries.getOrDefault(owner,0L)-SystemClock.elapsedRealtime();
        return Math.max(0,Math.max(elapsed,Math.min(wall,300000)));
    }
    private void submit(){
        if(used!=digits.length||checking||remaining()>0)return;
        checking=true;
        byte[] input=digits.clone();Arrays.fill(digits,(byte)0);used=0;
        final int expected=++job;
        final String id=owner;
        final boolean create=task==Task.ENTER;
        new Thread(()->{
            byte[] result=null;
            try{result=sign(id,input,create);}catch(Exception ignored){}
            finally{Arrays.fill(input,(byte)0);}
            final byte[] answer=result;
            h.handler.post(()->{
                if(h.isDestroyed()||job!=expected){if(answer!=null)Arrays.fill(answer,(byte)0);return;}
                checking=false;
                try{finish(answer);}
                catch(RuntimeException invalid){error="Couldn’t verify this PIN on this device.";}
                finally{if(answer!=null)Arrays.fill(answer,(byte)0);h.refresh();}
            });
        },"Simply-TV-profile").start();
    }
    private void finish(byte[] value){
        if(value==null){error="Secure storage is unavailable. Try again.";return;}
        String field=key(owner);
        if(task==Task.ENTER){
            first=value.clone();task=Task.CONFIRM;cursor=4;return;
        }
        if(task==Task.CONFIRM){
            boolean equal=first!=null&&MessageDigest.isEqual(first,value);
            if(first!=null)Arrays.fill(first,(byte)0);
            first=null;
            if(!equal){task=Task.ENTER;error="PINs didn’t match. Start again.";return;}
            SharedPreferences.Editor e=pref.edit().putString(field,Base64.encodeToString(value,Base64.NO_WRAP));
            if(!pref.contains(AFTER))e.putInt(AFTER,5);
            boolean saved=e.commit();
            cancel();h.panels.build();h.toast(saved?"Profile PIN saved":"Couldn’t save your PIN");return;
        }
        byte[] expected=Base64.decode(pref.getString(field,""),Base64.NO_WRAP);
        if(!MessageDigest.isEqual(expected,value)){
            int count=Math.min(10,1+pref.getInt(field+".wrong",0));
            long pause=SessionPolicy.retrySeconds(count)*1000L;
            retries.put(owner,SystemClock.elapsedRealtime()+pause);
            pref.edit().putInt(field+".wrong",count).putLong(field+".until",System.currentTimeMillis()+pause).commit();
            error="Incorrect PIN";cursor=4;return;
        }
        retries.remove(owner);
        pref.edit().remove(field+".wrong").remove(field+".until").apply();
        String id=owner;
        switch(task){
            case UNLOCK:activate(id);break;
            case CHANGE:start(id,Task.ENTER);break;
            case REMOVE:
                boolean erased=pref.edit().remove(field).commit();
                cancel();h.panels.build();h.toast(erased?"PIN removed":"Couldn’t remove the PIN");break;
            case RESET:cancel();h.panels.push(ERASE_CONFIRM);break;
            case DELETE:cancel();removeProfile();break;
            default:cancel();
        }
    }
    boolean handles(){return entering()||locked&&h.panels.mode!=AMBIENT;}
    void key(int k){
        touch();
        if(!entering()){
            if(locked&&h.panels.mode!=PROFILES){lock();return;}
            h.sounds.play(k);
            if(k==LEFT||k==RIGHT||k==OK)h.panels.key(k);
            h.refresh();return;
        }
        if(k==BACK){cancel();return;}
        if(checking||remaining()>0)return;
        int number=-1;
        if(k>=KeyEvent.KEYCODE_0&&k<=KeyEvent.KEYCODE_9)number=k-KeyEvent.KEYCODE_0;
        if(k>=KeyEvent.KEYCODE_NUMPAD_0&&k<=KeyEvent.KEYCODE_NUMPAD_9)number=k-KeyEvent.KEYCODE_NUMPAD_0;
        if(k==OK){
            if(cursor==11){submit();h.refresh();return;}
            if(cursor==9)k=KeyEvent.KEYCODE_DEL;
            else number=cursor==10?0:cursor+1;
        }
        if(k==LEFT||k==RIGHT||k==UP||k==DOWN)
            cursor=SessionPolicy.move(cursor,k==LEFT?-1:k==RIGHT?1:0,k==UP?-1:k==DOWN?1:0);
        if(k==KeyEvent.KEYCODE_DEL&&used>0){digits[--used]=0;error="";}
        if(number>=0&&used<digits.length){
            error="";digits[used++]=(byte)number;
            if(used==digits.length)submit();
        }
        h.refresh();
    }
    void draw(Screen s){
        s.softBackground();
        s.box(0,0,1280,720,0,0x66000000);
        float y=34+16*(1-s.phase(entryStart,210));
        s.sheet(387,y,506,648,36);
        String heading=task==Task.ENTER?"Choose a new PIN":task==Task.CONFIRM?"Confirm your PIN":
            task==Task.UNLOCK?"Enter your PIN":"Confirm your current PIN";
        s.center(heading,640,y+64,30,WHITE,s.medium);
        s.center(s.fit(h.accounts.displayName(owner),400,19,s.regular),640,y+100,19,0xffe5e5e5,s.regular);
        for(int i=0;i<4;i++)s.disc(577+42*i,y+146,8,i<used?WHITE:0x3effffff);
        long wait=(remaining()+999)/1000;
        String message=checking?"Checking…":wait>0?"Try again in "+wait+" sec":!error.isEmpty()?error:"Use four numbers";
        s.center(message,640,y+195,18,WHITE,s.regular);
        for(int i=0;i<12;i++){
            float x=505+(i%3)*135,cy=y+259+(i/3)*89;
            boolean selected=cursor==i&&!checking&&wait==0;
            int color=selected?INK:WHITE;
            s.box(x-60,cy-37,120,74,29,selected?s.accent:0x1fffffff);
            if(i==9||i==11)s.symbols.draw(i==9?"backspace":"check",x,cy,30,color);
            else s.center(i==10?"0":Integer.toString(i+1),x,cy+10,29,color,s.medium);
        }
        s.center("Back to cancel",640,y+608,18,0xffdedede,s.regular);
    }
}

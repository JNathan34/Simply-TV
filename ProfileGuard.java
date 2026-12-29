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
    private static final String AFTER="session.after",HIDE="session.hideGuest";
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
    boolean showGuest(){return SessionPolicy.includeGuest(pref.getBoolean(HIDE,true),h.accounts.ids().size());}
    int delay(){return SessionPolicy.minutes(pref.getInt(h.personal(AFTER),0));}
    String state(){return entering()?"pin":locked?"picker":"open";}
    boolean inaccessible(){
        return locked||entering()||SessionPolicy.due(delay(),interaction,SystemClock.elapsedRealtime());
    }
    void touch(){interaction=SystemClock.elapsedRealtime();}
    void pinOptions(Panels p){
        String id=h.accounts.active;
        p.option(pinned(id)?"Change profile PIN":"Set profile PIN",()->start(id,pinned(id)?Task.CHANGE:Task.ENTER));
        p.icon("privacy");
        if(pinned(id)){p.option("Remove profile PIN",()->start(id,Task.REMOVE));p.icon("undo");}
    }
    void settings(Panels p){
        p.heading="Profiles & PIN";
        p.sub=h.accounts.linked()?"PIN for "+h.accounts.name:"Choose who can use this TV.";
        if(h.accounts.linked())pinOptions(p);
        p.value("Choose after inactivity",SessionPolicy.label(delay()),()->p.push(LOCK_TIME));
        p.icon("clock");
        if(!h.accounts.ids().isEmpty())p.toggle("Show Guest",showGuest(),()->{
            boolean hide=showGuest();
            pref.edit().putBoolean(HIDE,hide).apply();
            if(hide&&!h.accounts.linked())lock();
        });
        if(!h.accounts.ids().isEmpty())p.icon("person");
        if(!h.accounts.linked()){p.option("Add Google account",h.google::start);p.icon("add");}
        p.option("Lock now",()->{touch();lock();});p.icon("shield");
    }
    void delayOptions(Panels p){
        p.heading="Choose after inactivity";
        p.sub="Show the profile picker after this much time away. Your accounts stay signed in.";
        for(int time:SessionPolicy.MINUTES){
            p.value(SessionPolicy.label(time),time==delay()?"Selected":"",()->{
                pref.edit().putInt(h.personal(AFTER),time).apply();p.previous();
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
        h.lib.disconnect();h.tube.purge(h.accounts.active);h.accounts.remove();h.accountChanged();
        if(!showGuest())lock();
        else h.toast("Profile removed");
    }
    void resume(){
        h.panels.devices.accessPanel.returning();
        boolean need=SessionPolicy.needPicker(!started,pinned(h.accounts.active),delay(),interaction,SystemClock.elapsedRealtime());
        started=true;
        if(need||!showGuest()&&!h.accounts.linked())lock();
        else if(locked&&h.panels.mode!=AMBIENT&&h.panels.mode!=PROFILES)lock();
        touch();
    }
    void home(){
        h.screen.settingsView.cancelArrival();
        boolean need=locked||SessionPolicy.due(delay(),interaction,SystemClock.elapsedRealtime());
        cancel();
        if(need)lock();else h.resetHome();
        touch();
    }
    void tick(long now){
        if(h.welcome.visible&&!locked&&!entering()){
            if(h.hasWindowFocus()&&h.google.step==GoogleLogin.Step.OFF&&h.pin==null&&
                h.panels.mode!=AMBIENT&&h.welcome.step!=Welcome.CHECKING&&
                SessionPolicy.due(h.wallpapers.delay,interaction,now))h.panels.push(AMBIENT);
            if(!h.accounts.linked())return;
        }
        if(entering()&&(remaining()>0||!error.isEmpty()))h.refresh();
        if(!h.hasWindowFocus())return;
        if(locked&&!entering()&&h.panels.mode!=PROFILES&&h.panels.mode!=AMBIENT)lock();
        if(!locked&&SessionPolicy.due(delay(),interaction,now))lock();
        if(h.welcome.visible&&!entering()&&!locked)return;
        if(entering()&&SessionPolicy.due(1,interaction,now))cancel();
        if(!SessionPolicy.due(h.wallpapers.delay,interaction,now)||entering()||
            h.google.step!=GoogleLogin.Step.OFF||h.pin!=null||h.panels.mode==AMBIENT)return;
        switch(h.panels.mode){
            case PASSWORD:case MOVE:case MODE_TEST:case SCANNER:case NETWORKS:case JOIN:case PAIR:
            case ERASE:case ERASE_CONFIRM:case PROMPT:case UPDATE:return;
        }
        if(h.panels.editing())return;
        h.voice.stop();h.panels.push(AMBIENT);
    }
    void protectViewer(){
        if(!locked&&pinned(h.accounts.active))lock();
    }
    private String pendingShop;
    boolean pendingStore(){return pendingShop!=null&&locked&&entering();}
    void viewerArrival(String id){viewerArrival(id,null);}
    void viewerArrival(String id,String shop){
        // Close any old content before checking the incoming selection.
        // Missing, removed and protected profiles must never fall through
        // to the last unlocked viewer on this side of the switch.
        h.screen.skipIntro();h.screen.stopSaverFade();
        h.screen.settingsView.cancelArrival();h.panels.close();lock();
        if(id==null||!h.accounts.ids().contains(id))return;
        h.panels.index=Math.max(0,h.panels.members.indexOf(id));
        choose(id);
        if(!locked&&!entering()&&!h.welcome.visible){
            h.screen.settingsView.landProfile();
            if(shop!=null)h.viewerStore.authorised(id,shop);
        }else if(locked&&entering()&&id.equals(owner))pendingShop=shop;
    }
    private void lock(){
        h.layouts.lists.profile();
        h.welcome.cancelForLock();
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
        activate(id,false);h.toast(message);
    }
    private void activate(String id){activate(id,true);}
    private void activate(String id,boolean picked){
        boolean fromPin=entering(),wasLocked=locked;
        String shop=fromPin&&wasLocked&&picked&&id.equals(owner)?pendingShop:null;
        boolean manage=picked&&!locked&&h.panels.mode==MANAGE_ACCOUNTS;
        cancel();locked=false;touch();h.noticeUntil=0;
        if(picked&&h.panels.mode==PROFILES&&h.panels.members.indexOf(id)==h.panels.index){
            h.screen.quick.endSwitch();h.screen.settingsView.selectProfile(wasLocked,fromPin);
        }
        if(picked&&id.equals(h.accounts.active)){h.resetHome();h.welcome.activated();}
        else{h.accounts.activate(id,true);h.accountChanged();}
        if(shop!=null)h.viewerStore.authorised(id,shop);
        if(manage&&!h.welcome.visible&&id.equals(h.accounts.active)&&h.accounts.linked()){
            h.panels.open(SETTINGS);
            TvSettings tv=h.panels.tv;
            tv.section=2;tv.action=1;tv.inside=true;tv.build();
            h.panels.push(MANAGE_ACCOUNTS);h.panels.push(PROFILE_DETAILS);
        }
    }
    void pause(){if(entering())cancel();}
    void cancel(){
        pendingShop=null;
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
            if(!pref.contains("local."+owner+"."+AFTER))e.putInt("local."+owner+"."+AFTER,5);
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
        s.settingsPane(422,y,436,650,36);
        String name=h.accounts.displayName(owner);
        s.disc(640,y+81,51,0x55ffffff);
        s.disc(640,y+81,49,0xff363636);
        s.settingsView.avatar(h.panels.picture(owner),name,false,640,y+81,49);
        s.center(s.fit(name,376,20,s.medium),640,y+164,20,0xffeaeaea,s.medium);
        String heading=task==Task.ENTER?"Choose a new PIN":task==Task.CONFIRM?"Confirm your PIN":
            task==Task.UNLOCK?"Enter your PIN":"Confirm your current PIN";
        s.center(heading,640,y+210,27,WHITE,s.medium);
        for(int i=0;i<4;i++)s.disc(589+34*i,y+247,7,i<used?WHITE:0x48ffffff);
        long wait=(remaining()+999)/1000;
        String message=checking?"Checking…":wait>0?"Try again in "+wait+" sec":error;
        if(!message.isEmpty())s.center(s.fit(message,408,17,s.medium),640,y+285,17,WHITE,s.medium);
        for(int i=0;i<12;i++){
            float x=535+(i%3)*105,cy=y+331+(i/3)*72;
            boolean selected=cursor==i&&!checking&&wait==0;
            int color=selected?INK:WHITE;
            s.box(x-46,cy-30,92,60,26,selected?s.accent:0x1fffffff);
            if(i==9||i==11)s.symbols.draw(i==9?"backspace":"check",x,cy,26,color);
            else s.center(i==10?"0":Integer.toString(i+1),x,cy+9,26,color,s.medium);
        }
        s.center("Back to cancel",640,y+618,17,0xffdedede,s.regular);
    }
}

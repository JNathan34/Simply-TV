package uk.plexpoint.tvhome;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Screen.*;

/** The first-run flow is a TV surface. Back never destroys an existing profile or layout. */
final class Welcome {
    static final int ACCOUNT=0, CHECKING=1, RESTORE=2, START=3, READY=4, OFFLINE=5, INSTALL=6, PLEX_LINK=7;
    private final Home h;
    final SetupApps apps=new SetupApps();
    private final SetupStore store;
    private String installing="";
    private boolean tried;
    private boolean localOffer,localPending,localError;
    private final Runnable addTimeout=this::checkLocal;
    private Bitmap light,dark;
    private Drawable logo;
    boolean visible;
    boolean includeYouTube=true;
    private boolean offerYouTube(){return adding&&(h.tvDisplay||h.all.containsKey(YOUTUBE));}
    private boolean offerReturn(){return !adding&&ViewerLink.secondary();}
    private int accountActions(){return offerYouTube()||offerReturn()?3:2;}
    void connectionChanged(){
        if(step==ACCOUNT)choice=clamp(choice,accountActions());
        if(step==START&&ViewerLink.secondary())refreshChoices();
        if(step==INSTALL&&!localPending&&ViewerLink.offered(installing))localOffer=true;
        if(step==INSTALL&&localPending&&ViewerLink.secondary()){
            h.handler.removeCallbacks(addTimeout);
            h.handler.postDelayed(addTimeout,h.all.containsKey(installing)?0:1600);
        }
    }
    int step,choice;
    private boolean adding,restored,connected,appsOnly,newViewer;
    private long entered;
    float pickerScroll,pickerSpot,buttonFocus;
    private long pickedAt;
    private int tapped=-1;
    private String incoming="";
    private boolean awaitingLayout;
    Welcome(Home home){
        h=home;store=new SetupStore(h);
        if(h.floating())return;
        if(h.guard.pinned(h.accounts.active))return;
        String pending=h.pref.getString(draft(),"");
        if(needsReview())resumeReview(pending);
        else if(!pending.isEmpty()){
            open(false);connected=h.accounts.linked();
            resumePicks(pending);
            advance();
            if(step==INSTALL)tried=true;
        }else if(h.pref.getBoolean("welcome.pending",false)&&h.accounts.ids().isEmpty())open(false);
    }
    private Bitmap asset(String name){
        try(InputStream in=h.getAssets().open(name)){return BitmapFactory.decodeStream(in);}
        catch(Exception absent){return null;}
    }
    void open(boolean add){
        if(h.guard.locked||h.guard.entering())return;
        adding=add;includeYouTube=true;appsOnly=newViewer=false;visible=true;restored=false;connected=false;incoming="";awaitingLayout=false;
        if(!add)apps.load(store.open(),h.catalog.gridOrder());
        if(light==null){
            light=asset("google-sign-in-light.png");dark=asset("google-sign-in-dark.png");
            try{
                int id=h.getResources().getIdentifier("setup_mark","drawable",h.getPackageName());
                if(id!=0)logo=h.getDrawable(id);
            }catch(RuntimeException ignored){}
        }
        h.screen.quick.endSwitch();h.screen.quick.cancel();
        show(ACCOUNT);
    }
    void catalogue(){
        if(h.viewerStore.independent()){h.panels.open(Panels.VIEWER_STORE);return;}
        open(false);
        if(!visible)return;
        appsOnly=true;
        apps.picked.clear();
        show(START);
    }
    private void show(int scene){
        h.handler.removeCallbacks(addTimeout);
        localPending=localError=false;
        localOffer=scene==INSTALL&&ViewerLink.offered(installing);
        step=scene;choice=0;
        if(scene==START){
            pickerScroll=apps.start();pickerSpot=apps.current();
            buttonFocus=apps.ready()?1:0;tapped=-1;
        }
        store.listen(scene==INSTALL);
        store.detail(scene==INSTALL?installing:"");
        entered=SystemClock.uptimeMillis();h.interacted();h.refresh();
    }
    void signed(String id,boolean granted){
        incoming=id;awaitingLayout=granted;
        // A PIN challenge must take precedence over this setup view.
        if(h.guard.pinned(id))visible=false;
    }
    private boolean needsReview(){
        return h.accounts.linked()&&h.pref.getBoolean(h.personal("welcome.review"),false);
    }
    private void resumePicks(String ids){
        List<String> saved=Arrays.asList(ids.split(","));
        apps.load(store.open(saved),saved);
    }
    // A new profile can also arrive via the companion or survive a restart
    // while the viewer is in the store. Never reopen setup for a completed one.
    private void resumeReview(String pending){
        if(h.guard.inaccessible())return;
        open(true);connected=newViewer=true;
        if(pending.isEmpty())next();
        else{
            resumePicks(pending);
            advance();
            if(step==INSTALL)tried=true;
        }
    }
    void activated(){
        if(incoming.isEmpty()){
            if(needsReview())resumeReview(h.pref.getString(draft(),""));
            return;
        }
        boolean same=incoming.equals(h.accounts.active);incoming="";
        if(!same||h.guard.locked||h.guard.entering())return;
        visible=true;connected=true;newViewer=needsReview();
        if(awaitingLayout){
            show(CHECKING);
            h.layouts.find(true);
        }else next();
    }
    void result(boolean found,boolean failed){
        if(!visible||step!=CHECKING)return;
        if(failed)show(OFFLINE);
        else if(found)show(RESTORE);
        else next();
    }
    private void next(){
        if(newViewer||(!restored&&!adding)){
            List<String> selected=h.catalog.gridOrder();
            if(newViewer&&!restored&&h.pref.contains(picks())){
                selected=Arrays.asList(h.pref.getString(picks(),"").split(","));
            }
            apps.load(adding||newViewer||ViewerLink.secondary()?store.open(selected):new ArrayList<>(apps.items),selected);
            show(START);
        }else offerPlex();
    }
    private void offerPlex(){
        if(!h.lib.linked()&&h.profileApps.showPlex())show(PLEX_LINK);
        else if(newViewer)show(READY);
        else finish();
    }
    private String draft(){return h.accounts.prefix()+"welcome.install";}
    private String picks(){return h.personal("welcome.picks");}
    private void advance(){
        apps.picked.removeIf(id->!h.all.containsKey(id)&&StoreData.brand(id)==null);
        installing=apps.missing(h.all.keySet());
        tried=false;
        if(!installing.isEmpty()||h.pref.contains(draft()))
            h.pref.edit().putString(draft(),String.join(",",apps.picked)).apply();
        if(!installing.isEmpty())show(INSTALL);
        else if(adding||newViewer){applyApps();offerPlex();}
        else show(READY);
    }
    private void refreshChoices(){
        apps.refresh(store.open(apps.picked));
        tapped=-1;
    }
    void resume(){
        if(visible&&step==START)refreshChoices();
        if(visible&&step==INSTALL){
            if(h.scan())h.loaded();
            installed();
        }
    }
    void installed(){
        // The package broadcast can beat the controller's next offer list.
        // Keep a multi-app queue on the local path until that list arrives.
        if(visible&&step==INSTALL&&h.all.containsKey(installing)&&
            (!localPending||ViewerLink.secondary()))advance();
    }
    boolean localChoice(String id){
        return visible&&step==INSTALL&&localOffer&&!localPending&&installing.equals(id)&&choice==0;
    }
    private void checkLocal(){
        if(!localPending||!visible||step!=INSTALL||h.isDestroyed())return;
        String completed=installing;
        localPending=false;
        if(h.all.containsKey(completed))installed();else resume();
        if(step==INSTALL&&completed.equals(installing)){
            localError=true;choice=1;
            h.refresh();
        }
    }
    void destroy(){h.handler.removeCallbacks(addTimeout);store.close();}
    private void leave(){
        h.handler.removeCallbacks(addTimeout);localPending=false;
        store.close();
        visible=false;incoming="";light=dark=null;logo=null;h.interacted();h.refresh();
    }
    void cancelForLock(){
        leave();
        h.layouts.cancelLookup();
    }
    private void applyApps(){
        if(appsOnly&&apps.picked.isEmpty())return;
        for(String id:apps.picked)if(!h.profileApps.visible(id)||appsOnly){
            h.unpinned.remove(id);
            if(!h.fav.contains(id))h.fav.add(id);
        }
        h.profileApps.savePins();
        Set<String> choices=new LinkedHashSet<>(apps.picked);
        // Keep pins for other devices when reviewing a restored layout here.
        if(restored||newViewer)for(String id:h.pref.getStringSet(h.personal("appsSelected"),Collections.emptySet()))
            if(!h.all.containsKey(id))choices.add(id);
        h.profileApps.pick(choices,appsOnly);
        if(newViewer)h.pref.edit().remove(picks()).apply();
    }
    private void finish(){
        if(!adding&&!newViewer&&!restored&&step==READY)applyApps();
        h.pref.edit().putBoolean("welcome.pending",false).remove(draft()).remove(picks()).remove(h.personal("welcome.review")).apply();
        leave();h.resetHome();
        if(h.accounts.linked())h.layouts.resume();
    }
    void key(int k){
        if(localPending&&k!=BACK)return;
        if(k==BACK){
            if(step==PLEX_LINK){if(newViewer)show(READY);else finish();return;}
            if(step==CHECKING){h.layouts.cancelLookup();next();return;}
            if(step==RESTORE||step==OFFLINE){next();return;}
            if((step==READY&&!restored&&!newViewer)||step==INSTALL){h.pref.edit().remove(draft()).apply();show(START);return;}
            if(step==READY){finish();return;}
            if(step==START&&appsOnly){leave();return;}
            if(step==START&&connected){finish();return;}
            if(step==START){show(ACCOUNT);return;}
            if(adding){leave();return;}
            choice=1;h.refresh();return;
        }
        if(step==CHECKING)return;
        if(step==START){
            if(k==OK&&!apps.ready()){
                apps.toggle();
                tapped=apps.focus;pickedAt=SystemClock.uptimeMillis();
                if(newViewer)h.pref.edit().putString(picks(),String.join(",",apps.picked)).apply();
            }
            else if(k==OK||k==android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)advance();
            else apps.move(k==LEFT?-1:k==RIGHT?1:0,k==UP?-1:k==DOWN?1:0);
            h.refresh();return;
        }
        if(step==INSTALL){
            if(k==OK){
                if(choice==1){apps.picked.remove(installing);advance();}
                else{
                    String target=installing;
                    resume();
                    if(step==INSTALL&&installing.equals(target)){
                        if(localOffer&&choice==0){
                            localPending=ViewerLink.addApp(h,target);
                            localError=!localPending;
                            if(localPending)h.handler.postDelayed(addTimeout,18000);
                            else choice=1;
                        }else if(h.viewerStore.independent()){
                            h.viewerStore.browse(StoreData.brand(target).mark);
                        }else{
                            boolean opened=store.launch(target,!localOffer&&choice==2);
                            tried=true;choice=0;
                            if(!opened)h.toast("Couldn’t open "+store.name()+". Try search or skip this app.");
                        }
                    }
                }
            }else if(k==UP||k==DOWN||k==LEFT||k==RIGHT){
                boolean third=!h.viewerStore.independent()&&(localOffer?store.available():tried);
                choice=clamp(choice+(k==UP||k==LEFT?-1:1),third?3:2);
            }
            h.refresh();return;
        }
        int count=step==READY?1:step==ACCOUNT?accountActions():2;
        if(k==UP||k==LEFT||k==DOWN||k==RIGHT){
            choice=clamp(choice+(k==UP||k==LEFT?-1:1),count);
            h.refresh();return;
        }
        if(k!=OK)return;
        switch(step){
            case ACCOUNT:
                if(choice==0)h.google.profile(true);
                else if(choice==2&&!adding)ViewerLink.request(h);
                else if(choice==1&&offerYouTube())includeYouTube=!includeYouTube;
                else if(adding)leave();else next();
                break;
            case PLEX_LINK:
                boolean link=choice==0;
                if(newViewer)show(READY);else finish();
                if(link)h.shortcut("library");
                break;
            case RESTORE:
                if(choice==1){next();return;}
                if(h.layouts.restore()){
                    restored=true;
                    if(adding||newViewer)next();else show(READY);
                }else show(OFFLINE);
                break;
            case OFFLINE:
                if(choice==0){show(CHECKING);h.layouts.find(true);}else next();
                break;
            case READY:finish();break;
        }
        h.refresh();
    }
    private void button(Screen s,String label,String icon,float y,float w,int i){
        boolean on=step==START?apps.ready():choice==i;
        s.actionPill(label,icon,86,y+1,w,on);
    }
    private void tip(Screen s,String icon,String title,String caption,float y){
        s.disc(817,y,24,0x20ffffff);s.symbols.draw(icon,817,y,26,WHITE);
        s.text(title,862,y-2,21,WHITE,s.medium);s.text(caption,862,y+23,16,MUTED,s.regular);
    }
    private void picker(Screen s){
        s.text("Choose your apps",84,222,48,WHITE,s.medium);
        s.text(store.intro(),87,265,21,0xffe5e6e8,s.regular);
        final int size=apps.items.size(),cols=SetupApps.VISIBLE;
        final float gap=24,w=(1108-gap*(cols-1))/cols,ht=w*.5625f,pitch=w+gap,y=317;
        // Smoothly retarget the strip and the focus lift even during a held
        // D-pad press. Down keeps the same window while the button lights up.
        pickerScroll=s.ease(pickerScroll,apps.start(),62,.002f);
        pickerSpot=s.ease(pickerSpot,apps.current(),47,.002f);
        buttonFocus=s.ease(buttonFocus,apps.ready()?1:0,42,.003f);
        int first=Math.max(0,(int)pickerScroll);
        s.c.save();s.c.clipRect(68,y-18,1212,y+ht+18);
        for(int i=first;i<Math.min(size,first+cols+1);i++){
            String pkg=apps.items.get(i);
            boolean focused=apps.focus==i,pinned=apps.picked.contains(pkg);
            float x=86+(i-pickerScroll)*pitch;
            if(x+w<=68||x>=1212)continue;
            float lift=(1-buttonFocus)*Math.max(0,1-Math.abs(pickerSpot-i));
            boolean edge=s.startEdge(x,y,w,ht);
            s.c.save();
            float scale=1+.048f*lift;
            s.c.scale(scale,scale,x+w/2,y+ht/2);
            store.draw(s,pkg,x,y,w,ht,14);
            if(!pinned&&!focused)s.box(x,y,w,ht,14,0x1d000000);
            if(focused)s.outline(x-4,y-4,w+8,ht+8,18,3.5f,WHITE);
            float cx=x+w-21,cy=y+ht-21;
            if(i==tapped&&!h.reduceMotion){
                float t=s.phase(pickedAt,270),pulse=1+1.02f*t*(1-t);
                s.c.scale(pulse,pulse,cx,cy);
            }
            s.disc(cx,cy,14,0x99000000);
            s.disc(cx,cy,12,pinned?WHITE:0xbe121212);
            if(pinned){
                s.stroke(cx-5,cy,cx-1.6f,cy+3.6f,2.3f,INK);
                s.stroke(cx-1.6f,cy+3.6f,cx+5.4f,cy-4,2.3f,INK);
            }else s.symbols.draw(h.all.containsKey(pkg)||ViewerLink.offered(pkg)?"add":"download",cx,cy,18,WHITE);
            s.c.restore();
            if(edge)s.finishEdge(x,y,w,ht);
        }
        s.c.restore();
        if(size==0)s.text("You can pin apps after you install them.",87,372,21,MUTED,s.regular);
        if(pickerScroll>.01f)s.symbols.draw("left",48,y+ht/2,27,WHITE);
        if(pickerScroll<size-cols-.01f)s.symbols.draw("right",1232,y+ht/2,27,WHITE);
        s.c.save();
        float zoom=1+.035f*buttonFocus;
        s.c.scale(zoom,zoom,188,519);
        button(s,apps.picked.isEmpty()?"Skip":"Continue","",490,204,0);
        s.c.restore();
    }
    void draw(Screen s){
        s.softBackground();
        s.gradient(0,0,1280,720,0xd50b0b0c,0x00000000,true);
        if(logo!=null){logo.setBounds(80,56,128,104);logo.draw(s.c);}
        s.text("Simply TV",logo==null?86:141,89,26,WHITE,s.medium);
        int stage=step==START||step==INSTALL||step==PLEX_LINK?1:step==READY?2:0;
        if(!appsOnly)for(int i=0;i<3;i++)s.box(1092+36*i,76,28,5,3,i==stage?WHITE:0x56ffffff);
        float a=h.reduceMotion?1:Navigation.smooth(Math.max(0,Math.min(1,(s.now-entered)/270f)));
        if(a<1)s.more=true;
        s.c.save();s.c.translate(0,16*(1-a));s.global=Math.round(255*a);
        if(step==START){picker(s);s.c.restore();s.global=255;return;}
        String title,body;
        switch(step){
            case ACCOUNT:
                title=adding?"Add your account":"Welcome to Simply TV";
                body=adding?"Your watchlist and Plex library stay with your profile. "+(offerYouTube()&&includeYouTube?
                    "Include YouTube to see your subscriptions.":"You can change your services later in Settings."):"";
                break;
            case PLEX_LINK:
                title="Connect your Plex";
                body="Link your Plex library to this profile for Continue watching and recommendations. The Plex app keeps its own sign-in.";
                break;
            case CHECKING:title="Finding your layout";body="Checking Google Drive for a saved Home screen…";break;
            case RESTORE:title="Welcome back";body="A layout from "+h.layouts.date()+" is ready. Restore your pinned apps, rows and appearance on this TV.";break;
            case OFFLINE:title="Layout unavailable";body=h.layouts.message;break;
            case INSTALL:
                StoreData.Entry entry=StoreData.brand(installing);
                title="Get "+("channel5".equals(entry.mark)?"Channel 5":entry.label);
                body=localPending?"Adding this app to your viewer…":
                    localError?"Couldn’t add the app. Check the PC connection or skip this app for now.":
                    localOffer?"This app is already on the TV. Add it here to use your own sign-in and settings.":
                    h.viewerStore.independent()?"Switch to the main profile for the Amazon download. Come back to add it here.":
                    tried?"This step will finish when the app is installed. You can reopen the listing or skip it.":
                    "Confirm the download "+store.inStore()+". Then press Back to return here.";
                break;
            default:title=restored?"Your layout is ready":"You’re all set";
                body=restored?"Your Home screen, wallpaper and favourites are ready on this TV.":
                    apps.picked.isEmpty()?"Choose apps any time in Settings under Apps.":"Your apps are ready. You can change them in Settings under Apps on this profile.";
        }
        float size=53;
        boolean welcome=step==ACCOUNT&&!adding;
        s.text(title,84,welcome?255:208,size,WHITE,s.medium);
        if(!body.isEmpty())s.paragraph(body,87,261,548,23,0xffe5e6e8,s.regular,3,31);
        if(step==ACCOUNT){
            float first=welcome?305:359;
            Bitmap mark=choice==0?light:dark;
            if(mark!=null)s.contain(mark,221,first+29,270,60);
            else button(s,"Sign in with Google","",first,270,0);
            if(offerYouTube()){
                boolean on=choice==1;
                s.box(86,435,270,58,29,on?WHITE:0x32ffffff);
                s.text("Include YouTube",108,471,19,on?INK:WHITE,s.medium);
                s.toggle(292,464,includeYouTube,on);
            }
            button(s,adding?"Cancel":h.accounts.linked()?"Keep current profile":"Continue as guest","",first+(offerYouTube()?152:76),270,offerYouTube()?2:1);
            if(offerReturn())button(s,"Main viewer","undo",first+152,270,2);
            s.text("With Drive access, your layout, watchlist and likes sync across TVs.",87,643,17,MUTED,s.regular);
        }else if(step==PLEX_LINK){
            button(s,"Connect Plex","library",359,270,0);
            button(s,"Maybe later","",435,270,1);
            s.text("You can link Plex later in Your services.",87,643,17,MUTED,s.regular);
        }else if(step==INSTALL){
            store.draw(s,installing,727,191,467,263,31);
            if(localPending){
                s.paint(WHITE);s.p.setStyle(Paint.Style.STROKE);s.p.setStrokeWidth(4);
                s.c.drawArc(91,369,139,417,h.reduceMotion?0:(s.now%1600)*.225f,100,false,s.p);
                if(!h.reduceMotion)s.more=true;
            }else{
                button(s,localOffer?"Add to this viewer":h.viewerStore.independent()?"Find on Amazon":"Open "+store.name(),localOffer?"person":"download",369,336,0);
                button(s,"Skip this app","",445,336,1);
                if(!h.viewerStore.independent()){
                    if(localOffer&&store.available())button(s,"Open "+store.name(),"download",521,336,2);
                    else if(!localOffer&&tried)button(s,"Search "+store.name(),"search-apps",521,336,2);
                }
            }
        }else if(step==CHECKING){
            s.paint(WHITE);s.p.setStyle(Paint.Style.STROKE);s.p.setStrokeWidth(4);
            s.c.drawArc(91,369,139,417,h.reduceMotion?0:(s.now%1600)*.225f,100,false,s.p);
            if(!h.reduceMotion)s.more=true;
            s.text("Back to skip",88,643,18,MUTED,s.regular);
        }else if(step==RESTORE||step==OFFLINE){
            button(s,step==RESTORE?"Restore layout":"Try again",step==RESTORE?"history":"refresh",357,300,0);
            button(s,adding?"Keep current layout":"Continue without it","",432,300,1);
            s.text("Restoring a layout leaves sign-ins in other apps unchanged.",87,639,17,MUTED,s.regular);
        }else{
            button(s,"Start watching","play",366,257,0);
            s.settingsPane(765,183,430,329,34);
            s.shadow(true);
            tip(s,"remote","Select","Open an app or a title",247);
            tip(s,"reorder","Menu","Reorder rows and pin apps",345);
            tip(s,"settings","Quick settings","Select the profile picture",443);
            s.shadow(false);
        }
        s.c.restore();s.global=255;
    }
}

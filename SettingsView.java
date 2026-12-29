package uk.plexpoint.tvhome;

import android.graphics.Bitmap;
import android.graphics.Typeface;
import static uk.plexpoint.tvhome.Screen.*;

/** Full-screen remote views. Measurements are in the same 1280 x 720 stage as Home. */
final class SettingsView {
    private final Screen s;
    private final Panels menu;
    private final TvSettings tv;
    private final Typeface body;
    private float categoryY=247,actionY=247,focus=0,profileScroll=0;
    private int lastSection=-1,lastCount=-1;
    private float scrollY;
    int lastMode=-1;
    SettingsView(Screen screen){
        s=screen;menu=s.h.panels;tv=menu.tv;
        body=screen.regular;
    }
    void icon(String type,float x,float y,int color){s.symbols.draw(type,x,y,29,color);}
    void settings(){
        final boolean inside=tv.inside;
        if(lastMode!=Panels.SETTINGS){categoryY=165+tv.section*65;lastSection=-1;}
        lastMode=Panels.SETTINGS;
        categoryY=s.ease(categoryY,165+tv.section*65,39);
        int pane=tv.section;
        s.settingsBackground();
        s.text("Settings",81,90,39,WHITE,s.medium);
        if(!s.settingsSurface){
            s.right(s.clockTime(),1114,78,21,WHITE,s.medium);
            s.portrait(1170,70,28,false);
        }
        // The category rail has no enclosing card. Focus never moves the label or the icon.
        s.box(68,categoryY-29,415,58,29,inside?0x29ffffff:s.accent);
        for(int i=0;i<TvSettings.TITLES.length;i++){
            float cy=165+i*65;
            boolean focus=!inside&&Math.abs(cy-categoryY)<32.5f;
            icon(TvSettings.GLYPHS[i],106,cy,focus?INK:0xffdedede);
            s.text(TvSettings.TITLES[i],143,cy+7.6f,22,focus?INK:WHITE,s.medium);
            if(i==pane)s.symbols.draw("right",447,cy,27,focus?INK:WHITE);
        }
        if(s.settingsSurface)return;
        // Ten percent white over the wallpaper. Keep the selected row opaque.
        s.settingsPane(511,121,692,552,33);
        s.shadow(true);
        s.text(TvSettings.TITLES[pane],550,182,30,WHITE,s.medium);
        s.shadow(false);
        int count=tv.actions.size();
        float first=243,dy=count>6?63:73;
        int offset=Navigation.settingsOffset(count,tv.action);
        boolean reset=lastSection!=tv.section||lastCount!=count;
        float destination=first+(tv.action-offset)*dy;
        actionY=reset?destination:s.ease(actionY,destination,44);
        scrollY=reset?offset*dy:s.ease(scrollY,offset*dy,44);
        lastSection=tv.section;lastCount=count;
        // Keep the title fixed. The focus and rows interpolate together in a clipped viewport.
        float top=first-dy*.5f,bottom=Math.min(653,top+dy*Navigation.SETTINGS_ROWS);
        s.c.save();
        s.c.clipRect(528,top,1185,bottom);
        if(inside)s.box(530,actionY-(dy-7)*.5f,654,dy-7,24,s.accent);
        for(int i=0;i<count;i++){
            TvSettings.Item item=tv.actions.get(i);
            float y=first+i*dy-scrollY;
            if(y+dy*.5f<=top||y-dy*.5f>=bottom)continue;
            boolean on=inside&&Math.abs(actionY-y)<dy*.5f;
            int fg=on?INK:WHITE,sub=on?0xff454545:0xffe6e6e6;
            boolean showNote=!item.toggle&&(item.icon.equals("wifi")||item.icon.equals("speaker")||item.icon.equals("display")||
                item.icon.equals("storage")||item.icon.equals("library")||item.icon.equals("download")||item.icon.equals("info")||item.icon.equals("clock"));
            s.shadow(!on);
            s.text(s.fit(item.name,532,21,s.medium),554,showNote?y-1:y+7.4f,21,fg,s.medium);
            if(showNote)s.text(s.fit(item.note,532,16.5f,body),554,y+20,16.5f,sub,body);
            s.shadow(false);
            if(item.toggle)s.toggle(1113,y,item.checked,on);
            else s.chevron(1143,y,sub);
        }
        s.c.restore();
        if(count>Navigation.SETTINGS_ROWS){
            float track=bottom-top-12;
            s.scrollTrack(1191,top+6,track);
            s.scrollBar(1191,top+6+track*scrollY/(dy*count),track*Navigation.SETTINGS_ROWS/count);
        }
    }
    void person(float cx,float cy,float factor,int color,boolean add){
        s.c.save();s.c.translate(cx,cy);s.c.scale(factor,factor);
        s.outline(-13,-16,12,12,6,3.6f,color);
        s.rect.set(-22,2,8,19);s.paint(color);s.p.setStyle(android.graphics.Paint.Style.STROKE);s.p.setStrokeWidth(3.6f);
        s.c.drawArc(s.rect,180,180,false,s.p);
        s.stroke(-22,10,-22,14,3.6f,color);s.stroke(8,10,8,14,3.6f,color);s.stroke(-22,14,8,14,3.6f,color);
        if(add){s.stroke(8,-5,22,-5,3.6f,color);s.stroke(15,-12,15,2,3.6f,color);}
        else s.gear(14,5,9,color);
        s.c.restore();
    }
    private String[] oldNames;
    private Bitmap[] oldPictures;
    private boolean[] oldLocks;
    private int oldPeer=-1,oldCurrent=-1;
    private int oldIndex;
    private boolean oldStore;
    void keepProfiles(){
        if(s.h.reduceMotion)return;
        int count=menu.rows.size();
        oldIndex=menu.index;oldNames=new String[count];oldPictures=new Bitmap[count];oldLocks=new boolean[count];
        oldPeer=menu.members.indexOf(ViewerLink.PEER);
        oldCurrent=menu.currentProfile();
        oldStore=menu.storePicker();
        for(int i=0;i<count;i++){
            oldNames[i]=menu.rows.get(i).name;
            if(i>=menu.members.size())continue;
            String id=menu.members.get(i);
            oldPictures[i]=menu.picture(id);oldLocks[i]=menu.memberPinned(id);
        }
    }
    void discardProfiles(){oldNames=null;oldPictures=null;oldLocks=null;}
    private long chosenAt;
    private float chosenX;
    private boolean wasLocked,fromPin,landing;
    void resetFocus(){if(lastMode==Panels.PROFILES)lastMode=-1;}
    void selectProfile(boolean locked,boolean unlocked){
        if(s.h.reduceMotion||s.h.hidePersonal)return;
        keepProfiles();
        wasLocked=locked;fromPin=unlocked;landing=false;
        float scroll=lastMode==Panels.PROFILES?profileScroll:Math.max(0,Math.min(oldIndex-2,oldNames.length-5));
        chosenX=unlocked?640:640-(Math.min(5,oldNames.length)-1)*115+(oldIndex-scroll)*230;
        chosenAt=android.os.SystemClock.uptimeMillis();
    }
    void cancelArrival(){
        if(chosenAt!=0)discardProfiles();
        chosenAt=0;landing=false;
    }
    void departProfile(){
        cancelArrival();
        selectProfile(s.h.guard.locked,false);
    }
    // Match the final frame of the outgoing viewer. The destination still
    // owns the account decision and any PIN challenge.
    void landProfile(){
        cancelArrival();
        if(s.h.reduceMotion||s.h.hidePersonal)return;
        chosenX=640;fromPin=false;landing=true;
        chosenAt=android.os.SystemClock.uptimeMillis();
    }
    void changingProfile(){
        if(chosenAt!=0&&oldNames!=null&&oldIndex>=0&&oldIndex<oldNames.length&&!s.h.hidePersonal){
            animateProfile(true,oldPictures[oldIndex],oldNames[oldIndex],false);
        }else{
            s.softBackground();
            if(s.h.reduceMotion)s.center("Opening profile…",640,362,27,WHITE,body);
            else ring(640,350,30);
        }
    }
    private void ring(float x,float y,float r){
        s.paint(0xcaffffff);s.p.setStyle(android.graphics.Paint.Style.STROKE);
        s.p.setStrokeWidth(3.2f);s.p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        float angle=(s.now%1450L)*(360f/1450f);
        s.c.drawArc(x-r,y-r,x+r,y+r,angle,84+24*(float)Math.sin(angle*.017453f),false,s.p);
        s.more=true;
    }
    void arrival(){
        if(chosenAt==0||s.h.switchingViewer!=null)return;
        float age=s.now-chosenAt;
        if(age>=(landing?420:625)||!landing&&oldNames==null||s.h.reduceMotion||s.h.hidePersonal||s.h.overlay()||!s.h.active){
            cancelArrival();return;
        }
        animateProfile(false,s.h.accounts.photo,s.h.accounts.name,!s.h.accounts.linked());
    }
    private void animateProfile(boolean leaving,Bitmap photo,String label,boolean guest){
        // The profile and PIN decision are already committed. No delayed actions or input lock.
        s.more=true;
        float age=s.now-chosenAt;
        float travel=landing?1:Navigation.smooth(age/372f);
        float out=leaving?0:landing?Navigation.smooth((age-110)/310f):Navigation.smooth((age-415)/210f);
        float scale=1+.36f*travel+.052f*(float)Math.sin(travel*Math.PI)+out*.13f;
        float x=chosenX+(640-chosenX)*travel,y=347-23*travel;
        if(fromPin){y=115+(324-115)*travel;scale*=.69f+.31f*travel;}
        if(out>0)s.c.saveLayerAlpha(0,0,1280,720,Math.round((1-out)*255));
        s.softBackground();
        if(!landing&&!fromPin&&age<180){
            float fade=Navigation.smooth(age/180f);
            s.c.saveLayerAlpha(0,0,1280,720,Math.round(255*(1-fade)));
            s.c.translate(0,-10*fade);drawProfiles(true);s.c.restore();
        }
        s.c.save();s.c.translate(x,y);s.c.scale(scale,scale);
        s.disc(0,0,80,0x09ffffff);s.disc(0,0,74,0xfff6f8ff);s.disc(0,0,71,0xff363636);
        avatar(photo,label,guest,0,0,71);s.c.restore();
        if(leaving&&age>390)ring(x,y,80*scale);
        float type=19+4*travel;
        s.center(s.fit(label,216+156*travel,type,body),x,y+103+31*travel,type,WHITE,body);
        if(out>0)s.c.restore();
    }
    void avatar(Bitmap image,String label,boolean guest,float x,float y,float r){
        if(image!=null)s.banner(image,x-r,y-r,r*2,r*2,r);
        else if(!guest&&!label.isEmpty())
            s.center(label.substring(0,label.offsetByCodePoints(0,1)).toUpperCase(java.util.Locale.ROOT),x,y+r*.255f,r*.76f,WHITE,s.medium);
        else{s.c.save();s.c.translate(x,y);s.c.scale(2.5f,2.5f);icon("person",0,0,0xffe1e1e1);s.c.restore();}
    }
    void profiles(){drawProfiles(false);}
    void departingProfiles(){if(oldNames!=null)drawProfiles(true);else s.softBackground();}
    private void drawProfiles(boolean departing){
        int n=departing?oldNames.length:menu.rows.size();
        int selected=departing?oldIndex:menu.index;
        int current=departing?oldCurrent:menu.currentProfile();
        boolean arriving=departing&&chosenAt!=0;
        boolean locked=departing?arriving&&wasLocked:s.h.guard.locked;
        if(n==0){s.box(0,0,1280,720,0,0xff0e0e0e);return;}
        float step=230;
        float target=Math.max(0,Math.min(selected-2,n-5));
        if(lastMode!=Panels.PROFILES){focus=selected;profileScroll=target;}
        lastMode=Panels.PROFILES;
        focus=s.ease(focus,selected,45,.01f);
        profileScroll=s.ease(profileScroll,target,54,.003f);
        float start=640-(Math.min(n,5)-1)*step*.5f;
        if(!arriving)s.softBackground();
        float opening=departing?1:s.phase(s.drawerStart,260);
        s.c.save();s.c.translate(0,22*(1-opening));
        boolean shopping=departing?oldStore:menu.storePicker();
        if(shopping){
            s.center("Open Amazon Appstore",640,149,40,WHITE,s.regular);
            s.center("Choose a profile to switch to. Confirm any download in Amazon.",640,195,21,MUTED,body);
            s.center("Then return to your profile and choose Add in Appstore.",640,576,19,MUTED,body);
        }else s.center("Who’s watching?",640,170,42,WHITE,s.regular);
        for(int i=0;i<n;i++){
            float x=start+(i-profileScroll)*step;
            if(arriving&&i==selected||x<-100||x>1380)continue;
            boolean add=!locked&&!shopping&&i==n-1;
            boolean peer=departing?i==oldPeer:!add&&ViewerLink.PEER.equals(menu.members.get(i));
            float amount=Math.max(0,1-Math.abs(i-focus)),r=61+amount*10;
            int foreground=amount>.5f?WHITE:0xffc1c5cb;
            if(amount>0){
                s.disc(x,347,r+15,0x05ffffff);s.disc(x,347,r+9,0x09ffffff);
                s.disc(x,347,r+3,0xfff6f8ff);
            }
            s.disc(x,347,r,add?0xffe8e8e8:0xff363636);
            if(peer){
                s.symbols.draw("person",x,347,62,0xffe1e1e1);
            }else if(add)person(x,347,1.02f,INK,true);
            else{
                String id=departing?null:menu.members.get(i);
                Bitmap image=departing?oldPictures[i]:menu.picture(id);
                avatar(image,departing?oldNames[i]:menu.rows.get(i).name,
                    departing?"Guest".equals(oldNames[i]):Accounts.GUEST.equals(id),x,347,r);
                if(departing?oldLocks[i]:menu.memberPinned(id)){
                    s.disc(x+44,394,20,0xff222222);
                    s.symbols.draw("privacy",x+44,394,23,WHITE);
                }
            }
            String name=departing?oldNames[i]:menu.rows.get(i).name;
            s.center(s.fit(name,216,19,body),x,450,19,foreground,body);
            if(!add&&i==current){
                s.center("Current",x,476,15.5f,0xe2ffffff,s.medium);
            }
        }
        s.c.restore();
    }
}

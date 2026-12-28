package uk.plexpoint.tvhome;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Date;
import static uk.plexpoint.tvhome.Screen.*;

/** A TV dashboard. The avatar is anchored to the same centre as the tab bar. */
final class QuickView {
    final Screen s;
    final Home h;
    long minute=-1;
    String date="";
    float noticeScroll,lastProgress;
    private long exitTime;
    private int oldIndex,oldCount;
    private final ArrayList<Panels.Option> leaving=new ArrayList<>();
    private final ArrayList<Panels.Option> settingsTiles=new ArrayList<>();
    private long switchAt;
    private boolean opening,toProfiles;
    private int gearIndex,notifications;
    private float from,level,initialSlide;
    void enter(Panels m,boolean profiles){
        if(h.reduceMotion||m.rows.size()<10||!h.active)return;
        toProfiles=profiles;
        settingsTiles.clear();settingsTiles.addAll(m.rows);
        gearIndex=m.index;notifications=m.alertCount;
        initialSlide=switchAt==0?lastProgress:1f;
        from=switchAt==0?0:level;opening=true;switchAt=SystemClock.uptimeMillis();
    }
    void leave(boolean profiles){
        toProfiles=profiles;
        if(h.reduceMotion||!h.active)return;
        from=switchAt==0?1:level;opening=false;switchAt=SystemClock.uptimeMillis();
        initialSlide=1;
    }
    void endSwitch(){
        switchAt=0;settingsTiles.clear();s.settingsView.discardProfiles();
    }
    boolean transition(){
        if(switchAt==0)return false;
        Panels m=h.panels;
        float progress=(s.now-switchAt)/255f;
        if(h.reduceMotion||progress>=1||m.mode!=(opening?(toProfiles?Panels.PROFILES:Panels.SETTINGS):Panels.ACCOUNT)){
            endSwitch();return false;
        }
        s.more=true;
        float u=Navigation.smooth(progress);
        level=from+((opening?1:0)-from)*u;
        float panel=(1-level)*initialSlide;
        if(h.resultsScreen.showing)s.searchResults();else s.page();
        boolean backdrop=s.scenic;
        s.box(0,0,1280,720,0,((int)(92*panel))<<24);
        // The page and its navigation stay still. Only the drawer moves.
        // Fade the drawing primitives directly. Avoid allocating a full display-sized
        // offscreen layer on every frame of the transition on memory-limited TVs.
        int opacity=s.global;
        s.global=Math.round(opacity*level);
        if(toProfiles){
            // On the way back, the panel stack has already restored the quick tile list.
            if(opening)s.settingsView.profiles();
            else s.settingsView.departingProfiles();
        }else s.settingsView.settings();
        s.global=opacity;s.scenic=backdrop;
        lastProgress=panel;
        if(opening)drawContent(settingsTiles,gearIndex,notifications,panel);
        else drawContent(m.rows,m.index,m.alertCount,panel);
        return true;
    }
    void dismiss(Panels m){
        if(h.reduceMotion||!h.active||m.rows.size()<10||lastProgress<.01f){cancel();return;}
        exitTime=SystemClock.uptimeMillis();oldIndex=m.index;oldCount=m.alertCount;
        leaving.clear();leaving.addAll(m.rows);
    }
    void cancel(){exitTime=0;leaving.clear();}
    void finish(){
        if(exitTime==0)return;
        float t=Math.max(0,(s.now-exitTime)/186f);
        if(h.reduceMotion||t>=1||h.panels.mode!=0){cancel();return;}
        float fraction=lastProgress*(1-t*t);
        s.more=true;
        s.box(0,0,1280,720,0,((int)(92*fraction))<<24);
        drawContent(leaving,oldIndex,oldCount,fraction);
    }
    QuickView(Screen owner){s=owner;h=s.h;}
    void landscape(float x,float y,float w,float ht,boolean on){
        s.c.save();s.clip(x,y,w,ht,24);s.c.translate(x,y);
        s.disc(23,20,10,on?0x62404040:0xaaffffff);
        for(int i=0;i<3;i++){
            float start=ht-24+i*6;
            s.path.rewind();s.path.moveTo(-2,start);
            s.path.cubicTo(w*.16f,start+8,w*.19f,start-11+i*4,w*.31f,start-3);
            s.path.cubicTo(w*.6f,start+21-i*4,w*.66f,start-7,w*.8f,start-2-i*2);
            s.path.quadTo(w*.9f,start-4,w+2,start+7);
            s.path.lineTo(w+2,ht+1);s.path.lineTo(-2,ht+1);s.path.close();
            s.paint(on?i==0?0x34404040:i==1?0x64434343:0xffbcbcbc:i==0?0x38ffffff:i==1?0x71ffffff:0x48ffffff);
            s.c.drawPath(s.path,s.p);
        }
        s.c.restore();
    }
    void draw(Panels m,float speed){
        cancel();lastProgress=speed;
        drawContent(m.rows,m.index,m.alertCount,speed);
    }
    private void drawContent(ArrayList<Panels.Option> rows,int selected,int count,float speed){
        if(rows.size()<10)return;
        final int light=WHITE,muted=0xffe6e6e6,focus=s.accent;
        s.c.save();s.c.translate(488*(1-speed),0);
        // Use the very same sheet, blur, edge highlight and tint as Remote shortcuts.
        if(h.highContrast)s.box(799,18,442,684,34,0xff171717);
        else s.sheet(799,18,442,684,34);
        long t=System.currentTimeMillis()/60000;
        if(t!=minute){date=android.text.format.DateFormat.format("EEE, MMM d",new Date()).toString();minute=t;}
        s.text(date,827,59,19,muted,s.medium);
        s.text(s.clockTime(),826,102,34,light,s.medium);
        if(selected==0){s.disc(1097,72,29,0x23000000);s.disc(1097,70,28,focus);}
        s.symbols.draw("settings",1097,70,32,selected==0?INK:light);
        s.portrait(h.tabs.middle(Home.PROFILE),70,28,selected==1);
        for(int i=2;i<8;i++){
            Panels.Option o=rows.get(i);
            float x=819+(i%2)*206,y=126+(i-2)/2*98;
            boolean on=selected==i;
            int ink=on?INK:light,secondary=on?0xff373737:muted;
            if(on){s.box(x-3,y-1,202,94,27,0x33000000);s.box(x,y+4,196,88,24,0x1b000000);}
            s.box(x,y,196,88,24,on?focus:o.enabled?0x39ffffff:0x19ffffff);
            if(i==2){
                landscape(x,y,196,88,on);
                s.center(o.name,x+98,y+49,18.5f,ink,s.medium);
            }else{
                s.symbols.draw(o.icon,x+33,y+44,26,ink);
                boolean note=!o.value.isEmpty();
                s.text(s.fit(o.name,134,18,s.medium),x+55,y+(note?41:50),18,ink,s.medium);
                if(note)s.text(s.fit(o.value,128,15,s.regular),x+55,y+62,15,secondary,s.regular);
            }
        }
        s.box(799,429,442,273,34,0x10000000);

        int chosen=selected-8;
        if(count==0){
            s.symbols.draw("notifications",1020,512,40,muted);
            s.center("No notifications",1020,560,20,light,s.medium);
            noticeScroll=0;
        }else{
            s.c.save();s.c.clipRect(809,443,1231,641);
            int first=Math.max(0,Math.min(count-2,chosen-1));
            noticeScroll=s.ease(noticeScroll,first*77,47);
            for(int i=0;i<count;i++){
                Panels.Option o=rows.get(i+8);
                float y=448+77*i-noticeScroll;
                boolean on=i==chosen;
                if(y<375||y>608)continue;
                s.box(819,y,402,69,22,on?focus:0x1dffffff);
                s.disc(857,y+34.5f,23,on?0x19000000:0x1fffffff);
                s.symbols.draw(o.icon,857,y+34.5f,24,on?INK:light);
                if(!o.icon.equals("code"))s.disc(874,y+17,5.5f,on?0xff565a60:0xffeeeeee);
                s.text(s.fit(o.name,300,18,s.medium),895,y+31,18,on?INK:light,s.medium);
                s.text(s.fit(o.value,298,15.5f,s.regular),895,y+53,15.5f,on?0xff494949:muted,s.regular);
            }
            s.c.restore();
            float cy=448+77*Math.min(count,2)+20;
            if(chosen==count)s.box(820,cy-20,399,40,20,focus);
            s.symbols.draw("trash",856,cy,22,chosen==count?INK:muted);
            s.text("Clear all",888,cy+6,17,chosen==count?INK:light,s.medium);
        }
        boolean update=selected==rows.size()-2,help=selected==rows.size()-1;
        if(update)s.box(819,650,120,43,22,focus);
        s.text("Simply TV",839,678,17.5f,update?INK:light,s.medium);
        if(count>2&&chosen<count-1&&!help&&!update)s.symbols.draw("down",1020,673,23,muted);
        if(help){s.box(1024,650,197,43,22,focus);s.text("Remote shortcuts",1041,678,16,INK,s.medium);}
        s.symbols.draw("help",1193,672,23,help?INK:light);
        s.c.restore();
    }
}

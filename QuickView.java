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
    void edit(Panels p,float speed){
        QuickSettings editor=p.dashboard;
        s.c.save();s.c.translate(115*(1-speed),0);
        s.sheet(799,18,442,684,34);
        s.text(p.heading,826,70,27,WHITE,s.medium);
        boolean grid=p.index<6;
        String hint=editor.moving?"Use arrows to move. Select saves. Back cancels.":
            grid?"Select a tile to move, replace or resize it.":"Choose where notifications appear.";
        if(!grid&&p.index!=6)hint=p.index==7?"Restore the original six buttons.":"Changes are saved on this TV.";
        s.text(s.fit(hint,390,16,s.regular),826,100,16,0xffdedede,s.regular);
        grid(p.rows,0,p.index,128,editor.moving);
        s.center(grid?s.fit(p.rows.get(p.index).name,360,18,s.medium):"",1020,447,18,WHITE,s.medium);
        boolean on=p.index==6;
        s.box(819,472,402,74,22,on?s.accent:0x1bffffff);
        s.symbols.draw("notifications",851,509,25,on?INK:WHITE);
        s.text("Notifications first",879,516,19,on?INK:WHITE,s.medium);
        s.toggle(1153,509,editor.layout.above,on);
        for(int i=0;i<2;i++){
            float l=819+206*i;
            boolean active=p.index==7+i;
            s.box(l,582,196,68,34,active?s.accent:0x21ffffff);
            s.center(p.rows.get(7+i).name,l+98,623,20,active?INK:WHITE,s.medium);
        }
        s.c.restore();
    }
    private final java.util.Map<String,float[]> motion=new java.util.HashMap<>();
    void move(Panels m){
        s.softBackground();s.box(0,0,1280,720,0,0x55090909);
        s.text("Move shortcut",82,88,35,WHITE,s.medium);
        s.right(s.fit(m.rows.get(m.index).name,520,22,s.medium),1196,86,22,MUTED,s.medium);
        s.c.save();s.c.translate(640,348);s.c.scale(1.54f,1.54f);s.c.translate(-1020,-142);
        grid(m.rows,0,m.index,0,true);s.c.restore();
        AppMove.help(s);
    }
    private void grid(ArrayList<Panels.Option> rows,int offset,int selected,float top,boolean moving){
        if(!moving)motion.clear();
        // Draw the lifted shortcut last. Track by identity so rapid D-pad input
        // redirects the current animation and paired widths ease into place.
        for(int step=0;step<(moving?7:6);step++){
            if(moving&&step==selected)continue;
            int i=step==6?selected:step;
            Panels.Option o=rows.get(offset+i);
            boolean pair=rows.get(offset+(i^1)).square;
            float w=o.square?88:pair?304:196;
            float x=(i%2==0?819:1221-w),y=top+i/2*98;
            if(o.square&&pair)x=927+(i%2)*98;
            boolean on=selected==i;
            int previous=s.global;
            if(moving){
                String id=h.panels.dashboard.layout.get(i);
                float[] last=motion.get(id);
                if(last==null)motion.put(id,new float[]{x,y,w});
                else{
                    float time=on?53:62;
                    x=last[0]=s.ease(last[0],x,time);y=last[1]=s.ease(last[1],y,time);w=last[2]=s.ease(last[2],w,time);
                }
                if(!on)s.global=169;
            }
            int ink=on?INK:WHITE,secondary=on?0xff373737:0xffe6e6e6;
            if(on){
                s.box(x-3,y-1,w+6,94,27,0x33000000);s.box(x,y+4,w,88,24,0x1b000000);
                if(moving)s.outline(x-4,y-4,w+8,96,28,2.5f,WHITE);
            }
            s.box(x,y,w,88,24,on?s.accent:o.enabled?0x39ffffff:0x19ffffff);
            if(!o.pkg.isEmpty()){
                float width=o.square?74:Math.min(w-20,127);
                s.miniApp(o.pkg,x+(w-width)/2,y+44-width*9/32,width,width*9/16);
            }else if(o.icon.equals("ambient")){
                landscape(x,y,w,88,on);
                if(o.square)s.symbols.draw(o.icon,x+w/2,y+40,31,ink);
                else s.center(o.name,x+w/2,y+49,18.5f,ink,s.medium);
            }else if(o.square){
                s.symbols.draw(o.icon,x+44,y+44,33,ink);
            }else{
                s.symbols.draw(o.icon,x+33,y+44,26,ink);
                boolean note=!o.value.isEmpty();
                s.text(s.fit(o.name,w-62,18,s.medium),x+55,y+(note?41:50),18,ink,s.medium);
                if(note)s.text(s.fit(o.value,w-68,15,s.regular),x+55,y+62,15,secondary,s.regular);
            }
            s.global=previous;
            if(moving&&on){
                s.c.save();s.c.translate(x+w-8,y+5);s.c.scale(.70f,.70f);
                AppMove.lifted(s,0,0);s.c.restore();
            }
        }
    }
    private android.graphics.drawable.Drawable brand;
    private final java.util.Map<String,android.graphics.Bitmap> logos=new java.util.HashMap<>();
    private void notificationIcon(Panels.Option option,float x,float y,boolean on){
        String pkg=option.badge;
        if(pkg.equals(h.getPackageName())){
            if(brand==null){
                int id=h.getResources().getIdentifier("setup_mark","drawable",pkg);
                if(id!=0)brand=h.getDrawable(id);
            }
            if(brand!=null){
                s.box(x-21,y-21,42,42,11,0xff151d30);
                brand.setBounds((int)x-16,(int)y-16,(int)x+16,(int)y+16);
                brand.setAlpha(s.global);brand.draw(s.c);return;
            }
        }
        StoreData.Entry entry=StoreData.brand(pkg);
        if(entry!=null){
            if(!logos.containsKey(pkg)){
                logos.put(pkg,null);
                h.art.loadIcon(()->{
                    try(java.io.InputStream in=h.getAssets().open("setup/"+entry.mark+".webp")){
                        android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();
                        opts.inSampleSize=4;
                        android.graphics.Bitmap image=android.graphics.BitmapFactory.decodeStream(in,null,opts);
                        h.handler.post(()->{if(!h.isDestroyed()){logos.put(pkg,image);h.refresh();}});
                    }catch(java.io.IOException ignored){}
                });
            }
            android.graphics.Bitmap logo=logos.get(pkg);
            if(logo!=null){s.banner(logo,x-21,y-21,42,42,11);return;}
        }
        Home.App a=h.all.get(pkg);
        if(a!=null){
            a.prepare();
            if(a.icon!=null&&a.icon.getIntrinsicWidth()<=a.icon.getIntrinsicHeight()*1.12f){
                s.c.save();s.clip(x-21,y-21,42,42,11);
                a.icon.setBounds((int)x-21,(int)y-21,(int)x+21,(int)y+21);
                a.icon.setAlpha(s.global);a.icon.draw(s.c);s.c.restore();return;
            }
            if(a.banner!=null||a.icon!=null||StoreData.shop(pkg)||pkg.equals(Home.LIVE)){
                s.miniApp(pkg,x-29,y-16.3f,58,32.6f);return;
            }
        }
        s.symbols.draw(option.icon,x,y,26,on?INK:WHITE);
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
        boolean first=h.panels.dashboard.layout.above;
        grid(rows,2,selected-2,first?351:126,false);
        s.c.save();
        if(first)s.c.translate(0,-317);
        s.box(799,429,442,first?224:273,34,0x10000000);

        boolean clear=count>0&&selected==8;
        s.text("Notifications",824,465,19.5f,light,s.medium);
        int clearInk=clear?INK:count>0?light:0x7fffffff;
        s.box(1109,438,111,38,19,clear?focus:count>0?0x25ffffff:0x0fffffff);
        s.symbols.draw("trash",1131,457,18,clearInk);
        s.text("Clear all",1147,463,16,clearInk,s.medium);
        int chosen=selected-9;
        if(count==0){
            s.symbols.draw("notifications",1020,538,35,0xdde6e6e6);
            s.center("No notifications",1020,582,18,muted,s.medium);
            noticeScroll=0;
        }else{
            int firstNotice=Math.max(0,Math.min(count-2,chosen-1));
            if(first&&chosen<0&&selected!=8)firstNotice=0;
            noticeScroll=s.ease(noticeScroll,firstNotice*77,47);
            s.c.save();s.c.clipRect(809,482,1231,633);
            for(int i=0;i<count;i++){
                Panels.Option o=rows.get(i+9);
                float y=485+77*i-noticeScroll;
                boolean on=i==chosen;
                if(y<415||y>633)continue;
                s.box(819,y,402,69,22,on?focus:0x1dffffff);
                if(!o.badge.isEmpty())notificationIcon(o,857,y+34.5f,on);
                else{
                    s.disc(857,y+34.5f,22,on?0x19000000:0x1fffffff);
                    s.symbols.draw(o.icon,857,y+34.5f,24,on?INK:light);
                }
                s.text(s.fit(o.name,302,18,s.medium),895,y+31,18,on?INK:light,s.medium);
                s.text(s.fit(o.value,300,15.5f,s.regular),895,y+53,15.5f,on?0xff494949:muted,s.regular);
            }
            s.c.restore();
            if(count>2){
                s.box(1228,485,3,146,2,0x2fffffff);
                s.box(1228,485+noticeScroll*146/(77*count),3,292f/count,2,0xafffffff);
            }
        }
        s.c.restore();
        boolean update=selected==rows.size()-2,remote=selected==rows.size()-1;
        if(update)s.box(819,650,120,43,22,focus);
        s.text("Simply TV",839,678,17.5f,update?INK:light,s.medium);
        if(selected>=2&&selected<8&&rows.get(selected).square){
            String label=rows.get(selected).name;
            s.center(s.fit(label,158,16,s.medium),1025,677,16,light,s.medium);
        }
        String battery=h.remoteBattery.label();
        // Reserve room for three digits so a live reading never moves the icon.
        float left=battery.isEmpty()?1171:1119;
        if(remote)s.box(left,650,1221-left,43,22,focus);
        s.symbols.draw("remote",left+25,671.5f,24,remote?INK:light);
        if(!battery.isEmpty())s.center(battery,1182,678,17.5f,remote?INK:light,s.medium);
        s.c.restore();
    }
}

package uk.plexpoint.tvhome;

import android.graphics.Paint;
import java.util.ArrayList;
import static uk.plexpoint.tvhome.Screen.*;
import static uk.plexpoint.tvhome.Panels.*;

/** A focused, two-axis safe area for local controls, independent of the settings pane behind it. */
final class DialogView {
    private final Screen s;
    private final Panels p;
    private int last=-1;
    private long entered;
    private float scroll,cursor;
    private String copy="";
    private final ArrayList<String> lines=new ArrayList<>();
    DialogView(Screen stage){s=stage;p=s.h.panels;}
    static boolean used(int m){
        return m>=DISPLAY&&m<=DEVICE_INFO&&m!=PASSWORD||m>=WIFI_ALLOW&&m<=SEARCH_SERVICES||
            m==ABOUT||m==RESET||m==RESET_LIBRARY||m==MANAGE_ACCOUNTS||m==PROFILE_DETAILS||m==REMOVE||m==UPDATE||m==WATCH;
    }
    private void wrap(){
        if(copy.equals(p.sub))return;
        copy=p.sub;lines.clear();
        s.letters.setTypeface(s.regular);s.letters.setTextSize(18);
        for(String line:copy.split("\n")){
            String rest=line.trim();
            if(rest.isEmpty()){if(!lines.isEmpty())lines.add("");continue;}
            while(!rest.isEmpty()){
                int k=Math.max(1,s.letters.breakText(rest,true,570,null));
                if(k<rest.length()&&rest.lastIndexOf(' ',k)>0)k=rest.lastIndexOf(' ',k);
                lines.add(rest.substring(0,k));
                rest=rest.substring(k).trim();
            }
        }
    }
    void waiting(float cx,float cy,float size){
        s.paint(0x36ffffff);s.p.setStyle(Paint.Style.STROKE);s.p.setStrokeWidth(size*.17f);
        s.c.drawCircle(cx,cy,size,s.p);
        s.p.setStrokeCap(Paint.Cap.ROUND);s.p.setColor(WHITE);
        s.c.drawArc(cx-size,cy-size,cx+size,cy+size,s.h.reduceMotion?-90:(s.now%1050)*360/1050f,102,false,s.p);
        s.p.setStrokeCap(Paint.Cap.BUTT);s.p.setStyle(Paint.Style.FILL);
        if(!s.h.reduceMotion)s.more=true;
    }
    private void downloading(Updates update){
        int bytes=update.release.bytes,done=Math.min(bytes,update.received);
        boolean checking=done==bytes;
        float share=(float)done/bytes;
        s.disc(640,268,29,0x27ffffff);
        if(checking)waiting(640,268,15);
        else s.symbols.draw("download",640,268,31,WHITE);
        s.center(checking?"Verifying update…":"Downloading update",640,345,30,WHITE,s.medium);
        s.text("Simply TV "+update.version(),390,391,18,0xffececef,s.medium);
        s.right((int)(100L*done/bytes)+"%",890,391,18,WHITE,s.medium);
        s.box(390,410,500,8,4,0x37ffffff);
        if(done>0)s.box(390,410,Math.max(8,500*share),8,4,WHITE);
        s.center("Back to return",640,467,17,0xffceced1,s.regular);
        // Sample the worker byte counter without sending a UI callback for every block.
        if(!checking&&s.h.active)s.postInvalidateDelayed(s.h.reduceMotion?200:66);
    }
    void draw(float progress){
        String busy=p.devices.nearby.busyText();
        if(p.mode==UPDATE&&s.h.updates.busy())busy=s.h.updates.summary();
        if(p.mode==WATCH&&s.h.lib.sections.isEmpty()&&(s.h.lib.busy||s.h.lib.browsing))busy="Finding your libraries…";
        boolean loading=!busy.isEmpty();
        if(!loading)wrap();
        float textHeight=0;
        for(String line:lines)textHeight+=line.isEmpty()?12:25;
        float before=Math.min(408,textHeight)+93;
        int count=Math.min(p.rows.size(),Math.max(1,(int)((594-before)/61)));
        boolean transfer=p.mode==UPDATE&&"downloading".equals(s.h.updates.state)&&s.h.updates.release!=null;
        float height=transfer?308:loading?264:before+count*61+22;
        float top=(720-height)*.5f;
        if(last!=p.mode||entered!=s.drawerStart){
            cursor=p.index*61;scroll=Math.max(0,Math.min(p.index-2,p.rows.size()-count))*61;
            last=p.mode;entered=s.drawerStart;
        }
        s.c.save();
        float scale=.965f+.035f*progress;
        s.c.scale(scale,scale,640,360);s.c.translate(0,12*(1-progress));
        if(progress<1)s.c.saveLayerAlpha(288,top-12,992,top+height+12,(int)(255*progress));
        s.modal(308,top,664,height,34);
        if(transfer)downloading(s.h.updates);
        else if(loading){
            waiting(640,307,24);
            s.center(busy,640,388,26,WHITE,s.medium);
            s.center("Back to return",640,439,18,0xffd6d6d6,s.regular);
        }else{
            s.c.save();s.clip(309,top+1,662,height-2,33);
            int inset=p.mode==PROFILE_DETAILS?56:0;
            if(inset>0){
                s.disc(370,top+46,22,0xff363636);
                s.settingsView.avatar(s.h.accounts.photo,s.h.accounts.name,false,370,top+46,22);
            }
            s.text(s.fit(p.heading,580-inset,30,s.medium),350+inset,top+56,30,WHITE,s.medium);
            float base=top+90;
            for(String line:lines){
                if(base>top+before-10)break;
                if(!line.isEmpty())s.text(line,350,base,18,0xffe3e3e3,s.regular);
                base+=line.isEmpty()?12:25;
            }
            if(p.mode==SCANNER&&p.devices.nearby.discovering)waiting(913,top+45,13);
            float y=top+before,viewport=count*61;
            int offset=Math.max(0,Math.min(p.index-2,p.rows.size()-count));
            scroll=s.ease(scroll,offset*61,49);cursor=s.ease(cursor,p.index*61,41);
            s.c.save();s.c.clipRect(323,y,956,y+viewport);
            if(!p.rows.isEmpty())s.box(329,y+cursor-scroll,622,56,22,s.accent);
            for(int i=0;i<p.rows.size();i++){
                float cy=y+i*61-scroll+28;
                if(cy+29<y||cy-29>y+viewport)continue;
                Panels.Option o=p.rows.get(i);
                boolean focused=Math.abs(cursor-i*61)<30.5f;
                int fg=focused?INK:WHITE;
                float x=352;
                if(!o.account.isEmpty()){
                    s.disc(x+12,cy,20,0xff363636);
                    s.settingsView.avatar(p.picture(o.account),o.name,false,x+12,cy,20);
                    x+=49;
                    if(s.h.guard.pinned(o.account)){s.symbols.draw("privacy",x+8,cy,19,fg);x+=26;}
                }
                if(!o.icon.isEmpty()){s.symbols.draw(o.icon,x+12,cy,25,fg);x+=42;}
                String v=s.fit(o.value,225,17,s.medium);
                float right=926-(o.toggle?64:v.isEmpty()?0:20+s.measure(v,17,s.medium));
                s.text(s.fit(o.name,right-x,20,s.medium),x,cy+7,20,fg,s.medium);
                if(o.toggle)s.toggle(878,cy,o.enabled,focused);
                else if(!v.isEmpty())s.right(v,926,cy+6,17,focused?0xff404040:0xffd6d6d6,s.medium);
            }
            s.c.restore();
            if(p.rows.size()>count){
                float span=viewport-6,thumb=span*count/p.rows.size();
                s.scrollBar(958,y+(span-thumb)*scroll/(61*(p.rows.size()-count)),3,thumb,2,0x85ffffff);
            }
            s.c.restore();
        }
        if(progress<1)s.c.restore();
        s.c.restore();
    }
}

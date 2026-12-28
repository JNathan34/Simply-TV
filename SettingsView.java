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
    private int lastSection=-1;
    int lastMode=-1;
    SettingsView(Screen screen){
        s=screen;menu=s.h.panels;tv=menu.tv;
        body=screen.regular;
    }
    void icon(String type,float x,float y,int color){
        s.c.save();s.c.translate(x,y);
        switch(type){
            case "display":
                s.outline(-13,-10,26,18,3,2.1f,color);s.stroke(-6,12,6,12,2.2f,color);break;
            case "wifi":
                for(int radius=9;radius<=22;radius+=6){
                    s.rect.set(-radius,10-radius,radius,10+radius);s.paint(color);
                    s.p.setStyle(android.graphics.Paint.Style.STROKE);s.p.setStrokeWidth(2.3f);
                    s.c.drawArc(s.rect,228,84,false,s.p);
                }
                s.disc(0,8,2.5f,color);break;
            case "bluetooth":
                s.stroke(-8,-8,8,7,2.1f,color);s.stroke(8,7,0,14,2.1f,color);
                s.stroke(0,14,0,-14,2.1f,color);s.stroke(0,-14,8,-7,2.1f,color);
                s.stroke(8,-7,-8,8,2.1f,color);break;
            case "access":
                s.disc(0,-10,3.5f,color);s.stroke(-11,-4,0,-2,2.5f,color);s.stroke(0,-2,11,-4,2.5f,color);
                s.stroke(0,-1,0,4,3.5f,color);s.stroke(0,4,-6,13,2.5f,color);s.stroke(0,4,6,13,2.5f,color);break;
            case "shield":
                s.path.rewind();s.path.moveTo(0,-13);s.path.lineTo(11,-8);s.path.lineTo(10,2);
                s.path.quadTo(8,10,0,14);s.path.quadTo(-8,10,-10,2);s.path.lineTo(-11,-8);s.path.close();
                s.paint(color);s.c.drawPath(s.path,s.p);
                s.c.save();s.c.clipPath(s.path);s.box(0,-14,12,14,0,0x58000000);s.box(-12,0,12,14,0,0x58000000);s.c.restore();break;
            case "dots":
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)s.disc(i*8,j*8,2.4f,color);break;
            case "monitor":
                s.gear(0,0,13,color);break;
            case "person":
                s.outline(-11,-11,22,22,11,2.3f,color);s.disc(0,-3,3.5f,color);
                s.rect.set(-7,2,7,13);s.paint(color);s.c.drawArc(s.rect,180,180,true,s.p);break;
        }
        s.c.restore();
    }
    void settings(){
        boolean inside=tv.inside;
        if(lastMode!=Panels.SETTINGS){categoryY=176+tv.section*62;lastSection=-1;}
        lastMode=Panels.SETTINGS;
        categoryY=s.ease(categoryY,176+tv.section*62,38);
        int pane=tv.section;
        s.softBackground();
        s.text("Settings",79,91,42,WHITE,s.regular);
        s.right(s.clockTime(),1114,79,21,WHITE,s.medium);
        s.portrait(1170,71,28,false);
        s.glass(76,128,424,532,32,true);
        s.glass(520,128,683,532,32,true);
        s.box(92,categoryY-28,392,56,18,inside?0x30deefff:s.accent);
        for(int i=0;i<TvSettings.TITLES.length;i++){
            float cy=176+i*62;
            boolean focus=!inside&&Math.abs(cy-categoryY)<31;
            // Content never changes position or size with focus. Only the highlight moves.
            icon(TvSettings.GLYPHS[i],127,cy,focus?INK:0xffd3e3f4);
            s.text(TvSettings.TITLES[i],159,cy+7,20,focus?INK:WHITE,s.medium);
            if(i==pane)s.chevron(452,cy,focus?INK:WHITE);
        }
        String heading=TvSettings.TITLES[pane];
        s.text(heading,560,191,30,WHITE,s.medium);
        float first=251,dy=70;
        if(!tv.status.isEmpty()){
            s.text(s.fit(tv.status,580,18,body),561,226,18,0xffcfdef0,body);
            first+=44;
        }
        actionY=lastSection!=tv.section?first+tv.action*dy:s.ease(actionY,first+tv.action*dy,38);
        lastSection=tv.section;
        if(inside)s.box(538,actionY-32,647,64,18,s.accent);
        for(int i=0;i<tv.actions.size();i++){
            TvSettings.Item item=tv.actions.get(i);
            float y=first+i*dy;
            boolean selected=inside&&Math.abs(actionY-y)<35;
            int fg=selected?INK:WHITE,sub=selected?0xff37465b:0xffc2cddd;
            if(!selected&&i>0&&(!inside||tv.action!=i-1))s.box(561,y-35,595,1,0,0x17e6f1ff);
            s.text(s.fit(item.name,534,20,s.medium),561,y-3,20,fg,s.medium);
            s.text(s.fit(item.note,534,16.25f,body),561,y+19,16.25f,sub,body);
            if(item.toggle)s.toggle(1111,y,item.checked,selected);
            else s.chevron(1149,y,sub);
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
    void profiles(){
        int n=menu.rows.size();
        if(n==0){s.box(0,0,1280,720,0,0xff0e0e0e);return;}
        float step=230;
        float target=Math.max(0,Math.min(menu.index-2,n-5));
        if(lastMode!=Panels.PROFILES){focus=menu.index;profileScroll=target;}
        lastMode=Panels.PROFILES;
        focus=s.ease(focus,menu.index,45,.01f);
        profileScroll=s.ease(profileScroll,target,54,.003f);
        float start=640-(Math.min(n,5)-1)*step*.5f;
        s.softBackground();s.center("Who’s watching?",640,170,42,WHITE,s.regular);
        for(int i=0;i<n;i++){
            float x=start+(i-profileScroll)*step;
            if(x<-100||x>1380)continue;
            boolean add=i==n-1;
            float amount=menu.managing?0:Math.max(0,1-Math.abs(i-focus)),r=61+amount*10;
            int foreground=amount>.5f?WHITE:0xffc1c5cb;
            if(amount>0){
                s.disc(x,347,r+15,0x05ffffff);s.disc(x,347,r+9,0x09ffffff);
                s.disc(x,347,r+3,0xfff6f8ff);
            }
            s.disc(x,347,r,add?0xffd4e3fc:0xff233853);
            if(add)person(x,347,1.02f,0xff4285f4,true);
            else{
                String id=menu.members.get(i);
                Bitmap image=menu.picture(id);
                if(image!=null)s.banner(image,x-r,347-r,r*2,r*2,r);
                else{s.c.save();s.c.translate(x,347);s.c.scale(2.5f,2.5f);icon("person",0,0,0xffc9dbf6);s.c.restore();}
            }
            String name=menu.rows.get(i).name;
            s.center(s.fit(name,216,19,body),x,450,19,foreground,body);
        }
        int col=menu.managing?INK:0xffc2c3c4;
        s.box(507,605,266,48,25,menu.managing?0xffe8eaed:0xff262626);
        person(549,629,.60f,col,false);
        s.text("Manage accounts",575,636,20.5f,col,s.medium);
    }
}

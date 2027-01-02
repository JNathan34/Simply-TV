package uk.plexpoint.tvhome;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** Rounded symbols, equal stroke weight and optical size on every TV surface. */
final class Symbols {
    final Paint mark=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    final Paint.FontMetrics metrics=new Paint.FontMetrics();
    final Screen s;
    private final Drawable ethernet;
    Symbols(Screen screen){
        s=screen;mark.setTypeface(Typeface.createFromAsset(s.getContext().getAssets(),"Symbols.ttf"));
        mark.setTextAlign(Paint.Align.CENTER);
        int id=s.getResources().getIdentifier("ethernet","drawable",s.getContext().getPackageName());
        ethernet=s.getContext().getDrawable(id).mutate();
    }
    String icon(String name){
        switch(name){
            case "display":return "\ue63b";
            case "wifi":return "\ue63e";
            case "bluetooth":return "\ue1a7";
            case "person":return "\uf20b";
            case "dots":return "\ue5c3";
            case "home":return "\ue9b2";
            case "shield":return "\ue9e0";
            case "access":return "\ue92c";
            case "monitor":return "\ue8b8";
            case "external":return "\ue89e";
            case "settings":return "\ue8b8";
            case "reorder":return "\ue89f";
            case "move":return "\ue8d5";
            case "undo":return "\ue5c4";
            case "pin":return "\uf10d";
            case "unpin":return "\ue6f9";
            case "play":return "\ue037";
            case "visible":return "\ue8f4";
            case "hide":return "\ue8f5";
            case "add":return "\ue145";
            case "edit":return "\uf09a";
            case "like":return "\ue87e";
            case "audio":return "\ue405";
            case "music":return "\ue405";
            case "entertainment":return "\ue404";
            case "manage":return "\ue8b8";
            case "guide":return "\ue63a";
            case "search-apps":return "\uef7a";
            case "services":return "\ue064";
            case "appearance":return "\ue429";
            case "privacy":return "\ue899";
            case "info":return "\ue88e";
            case "code":return "\uf2e2";
            case "trash":return "\ue92e";
            case "help":return "\ue8fd";
            case "ambient":return "\ue564";
            case "clock":return "\uefd6";
            case "library":return "\ue04a";
            case "download":return "\uf090";
            case "refresh":return "\ue5d5";
            case "speaker":return "\ue050";
            case "remote":return "\ue8c7";
            case "history":return "\ue8b3";
            case "contrast":return "\ueb37";
            case "motion":return "\ue71c";
            case "storage":return "\ue1db";
            case "image":return "\ue413";
            case "check":return "\ue668";
            case "notifications":return "\ue7f5";
            case "done":return "\ue7f5";
            case "backspace":return "\ue14a";
            case "shift":return "\ue5f2";
            case "space":return "\ue256";
            case "left":return "\ue314";
            case "right":return "\ue315";
            case "down":return "\ue313";
            case "up":return "\ue316";
            case "stop":return "\ue034";
            case "connect":return "\ue307";
            case "sliders":return "\ue429";
            case "wifi_off":return "\ue648";
            case "cloud":return "\ue2bf";
            case "calendar":return "\ue935";
            default:return "";
        }
    }
    boolean draw(String name,float x,float y,float size,int color){
        if("ethernet".equals(name)){
            int side=Math.round(size);
            int left=Math.round(x-size/2),top=Math.round(y-size/2);
            ethernet.setBounds(left,top,left+side,top+side);
            ethernet.setTint(color|0xff000000);
            ethernet.setAlpha(s.alpha(color)>>>24);
            ethernet.draw(s.c);
            return true;
        }
        if("phone".equals(name)){
            s.paint(color);s.p.setStyle(Paint.Style.STROKE);s.p.setStrokeWidth(size*.079f);
            float a=size*.26f,b=size*.413f,r=size*.09f;
            s.c.drawRoundRect(x-a,y-b,x+a,y+b,r,r,s.p);
            s.stroke(x-size*.068f,y+size*.277f,x+size*.068f,y+size*.277f,size*.071f,color);
            return true;
        }
        String glyph=icon(name);if(glyph.isEmpty())return false;
        mark.setTextSize(size);mark.setColor(s.alpha(color));mark.getFontMetrics(metrics);
        s.c.drawText(glyph,x,y-(metrics.ascent+metrics.descent)*.5f,mark);
        return true;
    }
}

package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Screen.*;

/** Work on a draft so Back never leaves a partially reordered app list. */
final class AppMove {
    final Home h;
    boolean grid;
    int index;
    String app;
    float offset;
    ArrayList<String> order;
    // Keep the last painted position by package so another key can retarget a move in flight.
    private final HashMap<String,Slot> slots=new HashMap<>();
    private static final class Slot{
        final Title tile;
        float col,row;
        Slot(String pkg,int i,int columns){
            tile=new Title(Title.APP,pkg,"");col=i%columns;row=i/columns;
        }
    }
    AppMove(Home owner){h=owner;}
    void start(String id){
        grid=h.page==APPS||!h.fav.contains(id);
        app=id;order=grid?h.catalog.gridOrder():h.homeApps();
        index=order.indexOf(id);
        if(index<0){h.panels.close();return;}
        int cols=Navigation.gridColumns(h.size);
        slots.clear();
        for(int i=0;i<order.size();i++)slots.put(order.get(i),new Slot(order.get(i),i,cols));
        float ht=Navigation.across(cols)*.5625f;
        offset=Math.max(0,index/cols-(ht>134?2:3)+1)*(ht+30);
        h.panels.open(Panels.MOVE);
    }
    void key(int key){
        if(key==BACK||key==MENU){h.panels.close();return;}
        if(key==OK){
            if(!h.all.containsKey(app)){h.panels.close();return;}
            ArrayList<String> visible=h.catalog.gridOrder();
            List<String> shown=h.profileApps.visible(h.fav);
            ArrayList<String> favourites=new ArrayList<>();
            if(grid){
                visible=Navigation.order(order,visible,Collections.emptySet());
                for(String pkg:visible)if(h.fav.contains(pkg))favourites.add(pkg);
            }else{
                favourites=Navigation.order(order,shown,Collections.emptySet());
                Iterator<String> next=favourites.iterator();
                for(int i=0;i<visible.size();i++)if(h.fav.contains(visible.get(i))&&next.hasNext())visible.set(i,next.next());
            }
            visible=h.profileApps.merge(h.profileApps.grid(),visible);
            favourites=h.profileApps.merge(h.fav,favourites);
            android.content.SharedPreferences.Editor saved=h.pref.edit().putString(h.profileApps.key("appOrder"),String.join(",",visible));
            if((!grid||h.simple)&&h.recentApps())saved.remove(h.accounts.prefix()+"recentApps").remove(h.accounts.prefix()+"appLaunches");
            saved.apply();
            h.fav.clear();h.fav.addAll(favourites);
            h.panels.close();h.save();
            for(int i=0;i<h.catalog.rails.size();i++){
                Catalog.Rail rail=h.catalog.rails.get(i);
                if(!rail.apps())continue;
                for(int j=0;j<rail.list.size();j++)if(rail.list.get(j).id.equals(app)){
                    h.row=i+1;rail.pos=j;h.screen.reconcile();return;
                }
            }
            return;
        }
        int target=Navigation.moveTo(index,order.size(),Navigation.gridColumns(h.size),
            key==LEFT?-1:key==RIGHT?1:0,key==UP?-1:key==DOWN?1:0);
        if(target!=index){order.add(target,order.remove(index));index=target;}
    }
    void draw(Screen s){
        s.softBackground();
        s.box(0,0,1280,720,0,0x55090909);
        int cols=Navigation.gridColumns(h.size);
        float w=Navigation.across(cols),ht=w*.5625f;
        int visible=ht>134?2:3;
        float y=140,pitch=ht+30;
        offset=s.ease(offset,Math.max(0,index/cols-visible+1)*pitch,55);
        s.text("Move app",82,88,35,WHITE,s.medium);
        if((!grid||h.simple)&&h.recentApps())s.right("Saving switches to manual order",1196,86,19,MUTED,s.medium);
        s.c.save();s.c.clipRect(0,112,1280,610);
        // Draw the lifted tile last. Its focus ring travels with it, even across rows.
        for(int pass=0;pass<=order.size();pass++){
            if(pass==index)continue;
            boolean on=pass==order.size();
            int n=on?index:pass;
            Slot tile=slots.get(order.get(n));
            tile.col=s.ease(tile.col,n%cols,on?53:62,.001f);
            tile.row=s.ease(tile.row,n/cols,on?53:62,.001f);
            float x=82+tile.col*(w+20),top=y+tile.row*pitch-offset;
            if(top+ht<110||top>610)continue;
            int prev=s.global;s.global=on?255:167;
            s.card(tile.tile,x,top,w,ht,on,on?1:0,Catalog.Rail.GRID);
            s.global=prev;
            if(on){
                lifted(s,x+w-19,top+17);
            }
        }
        s.c.restore();
        help(s);
    }
    static void lifted(Screen s,float x,float y){
        s.disc(x,y,20,s.accent);
        s.c.save();s.c.translate(x,y);s.c.scale(.8f,.8f);
        s.glyph("reorder",0,0,INK);s.c.restore();
    }
    static void help(Screen s){
        s.box(353,630,574,61,31,0xd4202020);
        s.glyph("reorder",397,661,WHITE);s.text("Move",422,668,20,WHITE,s.medium);
        s.disc(555,661,15,s.accent);s.check(555,661,8,INK);
        s.text("OK to save",581,668,20,WHITE,s.medium);
        s.glyph("undo",750,661,WHITE);s.text("Back to cancel",774,668,19,WHITE,s.medium);
    }
}

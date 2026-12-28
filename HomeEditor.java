package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Screen.*;
import static uk.plexpoint.tvhome.Catalog.*;

/** Home rows, optional feeds, tabs and visual preferences each have a short view. */
final class HomeEditor {
    static final String[] GROUPS={"Home rows","Add rows","Top tabs","Appearance"};
    static final String[] LIBRARY_GROUPS={"Library rows","Add rows"};
    String[] groups=GROUPS;
    boolean library;
    static final String[] STYLE={"Wallpapers","Accent colour","App size","Spotlight","Slideshow",
        "Show clock","Reduce motion","Reset layout"};
    static final String[] SIZES={"Small","Medium","Large"};
    static final String[] SPOT={"For you","Continue watching","Recently added","YouTube"};
    final Panels panels;
    final Home h;
    final ArrayList<String> labels=new ArrayList<>();
    int group,index;
    boolean onBar=true;
    String moving;
    float slide;
    HomeEditor(Panels p){panels=p;h=p.h;}
    void open(boolean library){
        this.library=library;groups=library?LIBRARY_GROUPS:GROUPS;
        int page=library?LIBRARY:FOR_YOU;
        if(h.page!=page||h.nav!=page)h.selectPage(page);
        labels.clear();
        h.row=0;h.screen.reconcile();
        group=0;onBar=true;reset();
    }
    String diagnostic(){return group+"/"+index+"/"+onBar+"/"+(moving!=null);}
    void reset(){moving=null;index=0;slide=0;reload();}
    void reload(){
        if(moving!=null)return;
        String current=label();labels.clear();
        if(group<2){
            for(String name:h.catalog.choices(library).keySet())if(h.catalog.hiddenRows(library).contains(name)==(group==1))labels.add(name);
            if(group==1){labels.add("More services");if(library)labels.add("Reset Library rows");}
        }else if(group==2)for(int id:Navigation.OPTIONAL)labels.add(Navigation.NAMES[id]);
        else Collections.addAll(labels,STYLE);
        if(labels.contains(current))index=labels.indexOf(current);
        index=clamp(index,labels.size());
        if(labels.isEmpty())onBar=true;
    }
    String label(){return labels.isEmpty()?"":labels.get(clamp(index,labels.size()));}
    boolean moreServices(){return group==1&&label().equals("More services");}
    boolean resetLibrary(){return library&&group==1&&label().equals("Reset Library rows");}
    void key(int k){
        reload();
        if(moving!=null){
            if(k==UP||k==DOWN){
                int next=clamp(index+(k==DOWN?1:-1),labels.size());
                Collections.swap(labels,index,next);index=next;
            }else if(k==OK||k==BACK||k==MENU){
                String name=moving;moving=null;
                if(k==OK)h.catalog.commitOrder(library,labels);
                reload();index=Math.max(0,labels.indexOf(name));
            }
            return;
        }
        if(k==BACK){if(!onBar)onBar=true;else panels.previous();return;}
        if(onBar){
            if(k==MENU){panels.close();return;}
            if(k==LEFT||k==RIGHT){
                int next=clamp(group+(k==RIGHT?1:-1),groups.length);
                if(next!=group){group=next;labels.clear();reset();}
            }else if((k==OK||k==DOWN)&&!labels.isEmpty())onBar=false;
            return;
        }
        if(k==UP||k==DOWN){
            if(k==UP&&index==0)onBar=true;
            else index=clamp(index+(k==UP?-1:1),labels.size());
            return;
        }
        if(group==0){
            if(k==LEFT){onBar=true;return;}
            if(k==OK){if(labels.size()>1)moving=label();else h.toast("Add another row to rearrange");}
            if(k==RIGHT||k==MENU){
                if(label().equals(APPS_ROW)){panels.push(Panels.PINS);return;}
                h.catalog.setRow(library,label(),false);reload();
            }
        }else if(group==1){
            if(k==LEFT){onBar=true;return;}
            if(k==RIGHT||k==OK){
                if(moreServices()){panels.push(Panels.SOURCES);return;}
                if(resetLibrary()){panels.push(Panels.RESET_LIBRARY);return;}
                String name=label();h.catalog.setRow(library,name,true);reload();h.toast(library?"Added to Library":"Added to For you");
            }
        }else if(group==2&&(k==OK||k==LEFT||k==RIGHT)){
            int id=Navigation.OPTIONAL[index];
            h.tabs.set(id,k==OK?!h.tabs.visible(id):k==RIGHT);h.save();
        }else if(group==3&&(k==OK||k==LEFT||k==RIGHT)){
            int direction=k==LEFT?-1:1;
            if(index==0||index==7){
                if(k==LEFT)onBar=true;else panels.push(index==0?Panels.WALLPAPERS:Panels.RESET);
                return;
            }
            switch(index){
                case 1:h.theme=(h.theme+direction+4)%4;break;
                case 2:h.size=(h.size+direction+3)%3;break;
                case 3:h.spotlight=(h.spotlight+direction+4)%4;h.hero=0;break;
                case 4:h.rotate=k==OK?!h.rotate:k==RIGHT;break;
                case 5:h.showClock=k==OK?!h.showClock:k==RIGHT;break;
                case 6:h.reduceMotion=k==OK?!h.reduceMotion:k==RIGHT;break;
            }
            h.save();
        }else if(k==MENU)panels.close();
    }
    String value(int i){
        if(group==3){
            if(i==1)return themes[h.theme];
            if(i==2)return SIZES[h.size];
            if(i==3)return SPOT[h.spotlight];
        }
        return "";
    }
    void draw(Screen s){
        reload();s.softBackground();
        s.text(library?"Customise Library":"Customise home",80,90,41,WHITE,s.regular);
        s.portrait(1170,72,28,false);
        float x=78;
        for(int i=0;i<groups.length;i++){
            float w=s.measure(groups[i],21,s.medium)+46;
            s.tab(groups[i],x+w/2,154,w,i==group,i==group&&onBar,false);
            x+=w+10;
        }
        s.glass(78,214,538,434,30,true);
        float target=Math.max(0,Math.min(index-2,labels.size()-6));
        slide=s.ease(slide,target,54,.002f);
        s.c.save();s.c.clipRect(87,226,606,636);
        for(int i=0;i<labels.size();i++){
            float cy=261+(i-slide)*68;
            if(cy<198||cy>674)continue;
            boolean here=index==i,focus=here&&!onBar;
            int fg=focus?INK:WHITE;
            if(here)s.box(93,cy-30,507,60,18,focus?s.accent:0x1ef0f7ff);
            float from=117,right=575;
            if(group==0){
                if(moving!=null&&here)s.glyph("move",125,cy,fg);
                else for(int j=-1;j<=1;j++)for(int col=0;col<2;col++)s.disc(120+7*col,cy+7*j,1.9f,focus?0xb5152027:0x9bdae4ef);
                from=151;
            }
            String val=value(i);
            boolean toggle=group==2||group==3&&i>=4&&i<=6;
            float room=right-from-(toggle?69:val.isEmpty()?47:s.measure(val,17,s.medium)+27);
            s.text(s.fit(shortName(labels.get(i)),room,20,s.medium),from,cy+7,20,fg,s.medium);
            if(toggle){
                boolean enabled=group==2?h.tabs.visible(Navigation.OPTIONAL[i]):i==4?h.rotate:i==5?h.showClock:h.reduceMotion;
                s.toggle(right-44,cy,enabled,focus);
            }else if(!val.isEmpty())s.right(val,right,cy+6,17,focus?0xff394c60:MUTED,s.medium);
            else if(group==1&&h.catalog.choices(library).containsKey(labels.get(i)))s.glyph("add",right-9,cy,fg);
            else if(group!=0)s.chevron(right-8,cy,fg);
            else if(here&&moving==null)s.glyph(labels.get(i).equals(APPS_ROW)?"appearance":"hide",right-8,cy,fg);
        }
        s.c.restore();
        if(labels.size()>6)s.box(607,238+slide*382/labels.size(),3,382*6/labels.size(),2,0x77ffffff);
        preview(s);
    }
    static String shortName(String label){
        if(label.equals(GUIDE_ROW))return "On TV today";
        if(label.startsWith("Recently opened on this TV"))return "Recently opened on YouTube";
        return label;
    }
    void preview(Screen s){
        float x=666,w=531;
        String name=shortName(label()),description="",hint="";
        Rail r=group<2?h.catalog.choices(library).get(label()):null;
        if(r!=null&&!r.list.isEmpty()){
            int visible=r.apps()?3:r.style==Rail.COMMANDS?1:2;
            int n=Math.min(visible,r.list.size());
            float card=(w-(visible-1)*14)/visible;
            float ht=card*.5625f;
            for(int i=0;i<n;i++)s.card(r.list.get(i),x+i*(card+14),328-ht/2,card,ht,false,0,r.style);
            if(group==0){
                description=moving!=null?"Move up or down. Press Select to save the new order.":"Select to move this row up or down.";
                hint=moving!=null?"Back cancels the move":r.apps()?"Right to edit favourite apps":"Right to hide this row";
            }else{description=library?"Show this row in Library.":"Show this row on For you.";hint="Select to add";}
        }else if(group==2){
            s.glass(x,248,w,146,28,false);
            ArrayList<String> tabs=new ArrayList<>();
            for(int i=SEARCH;i<PROFILE;i++)if(h.tabs.visible(i))tabs.add(Navigation.NAMES[i]);
            float start=x+22,pitch=(w-44)/tabs.size();
            for(String tab:tabs){
                boolean show=tab.equals(label());
                if(show)s.box(start+1,299,pitch-2,44,22,s.accent);
                s.center(tab,start+pitch/2,327,16,show?INK:WHITE,s.medium);start+=pitch;
            }
            description=index==0?"Browse films, genres and recent releases.":index==1?
                "Browse series and the programme guide.":"Find your watchlist, likes and unfinished titles in one place.";
            hint="Select to show or hide this tab";
        }else if(group==3){
            s.photo(x,226,w,201,24,true);
            s.gradient(x,226,w,201,0x28050911,0xba050911,false,24);
            if(index==2){
                float tile=Navigation.tileWidth(h.size);
                List<Title> apps=h.catalog.appList(h.fav);
                for(int i=0;i<Math.min(2,apps.size());i++)
                    s.card(apps.get(i),x+w/2+(i-1)*tile+(i==0?-9:9),329-tile*.28125f,tile,tile*.5625f,false,0,Rail.APPS);
            }else if(index==5&&h.showClock)s.right(s.clockTime(),x+w-31,286,26,WHITE,s.medium);
            else s.tab("For you",x+101,292,120,true,true,false);
            String[] descriptions={"Choose a photo for ambient mode or your home screen.",
                "Choose the colour used by focused buttons and cards.","Set the tile size for Home and Apps.",
                "Choose which titles appear at the top of For you.","Change the background every 12 seconds while the tabs are selected.",
                "Show the time beside your profile.","Skip transitions and focus animations.",
                "Restore the original layout and favourite apps."};
            description=descriptions[index];
            hint=index==0||index==7?"Select to open":index<4?"Left or Right to change":"Select to switch";
        }else{
            s.photo(x,226,w,201,24,true);
            description=resetLibrary()?"Restore all available rows in the original order.":moreServices()?"Connect a service or choose a YouTube channel to add more rows.":"Use Add rows to choose what appears here.";
            hint=resetLibrary()?"Select to review":moreServices()?"Select to browse services":"";
        }
        s.shadow(true);
        s.text(s.fit(name,w,30,s.medium),x,490,30,WHITE,s.medium);
        s.paragraph(description,x,534,w,20,0xffe9edf5,s.regular,2,27);
        s.shadow(false);
        if(onBar)hint="Down to edit";
        if(!hint.isEmpty())s.text(hint,x,621,18,s.accent,s.medium);
    }
}

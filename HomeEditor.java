package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Screen.*;
import static uk.plexpoint.tvhome.Catalog.*;

/** One choice at a time. Home and Library share the same row controls. */
final class HomeEditor {
    private static final String ADD="Add a row",SOURCES="More services",RESET="Reset Library rows";
    boolean library;
    static final String[] STYLE={"Wallpapers","Accent colour","App size","Spotlight","Slideshow",
        "Show clock","Show weather","Reduce motion","Reset layout"};
    static final String[] SIZES={"Small","Medium","Large"};
    static final String[] SPOT={"Plex picks","Continue watching","Recently added","Highly rated"};
    final Panels panels;
    final Home h;
    final ArrayList<String> labels=new ArrayList<>();
    int group,index;
    int action=-1;
    String moving;
    float slide;
    HomeEditor(Panels p){panels=p;h=p.h;}
    void open(int mode){
        library=mode==Panels.LIBRARY_LAYOUT;
        int page=library?LIBRARY:FOR_YOU;
        if((mode==Panels.LAYOUT||library)&&(h.page!=page||h.nav!=page))h.selectPage(page);
        h.row=0;h.screen.reconcile();
        start(mode==Panels.TOP_TABS?2:mode==Panels.APPEARANCE?3:0);
    }
    String diagnostic(){return group+"/"+index+"/"+action+"/"+(moving!=null);}
    void start(int next){
        group=next;moving=null;action=-1;index=0;slide=0;labels.clear();reload();
        if(group==0&&labels.size()>1)index=1;
    }
    void reload(){
        if(moving!=null)return;
        String current=label();labels.clear();
        if(group<2){
            if(group==0)labels.add(ADD);
            for(String name:h.catalog.choices(library).keySet())
                if(h.catalog.hiddenRows(library).contains(name)==(group==1))labels.add(name);
            if(group==1){labels.add(SOURCES);if(library)labels.add(RESET);}
        }else if(group==2)for(int id:Navigation.OPTIONAL)labels.add(Navigation.NAMES[id]);
        else Collections.addAll(labels,STYLE);
        if(labels.contains(current))index=labels.indexOf(current);
        else action=-1;
        index=clamp(index,labels.size());
    }
    String label(){return labels.isEmpty()?"":labels.get(clamp(index,labels.size()));}
    private boolean moreServices(){return group==1&&label().equals(SOURCES);}
    private boolean resetLibrary(){return library&&group==1&&label().equals(RESET);}
    void key(int k){
        reload();
        if(moving!=null){
            if(k==UP||k==DOWN){
                int next=Math.max(1,clamp(index+(k==DOWN?1:-1),labels.size()));
                Collections.swap(labels,index,next);index=next;
            }else if(k==OK||k==BACK||k==MENU){
                String name=moving;moving=null;
                if(k==OK)h.catalog.commitOrder(library,new ArrayList<>(labels.subList(1,labels.size())));
                reload();index=Math.max(0,labels.indexOf(name));
            }
            return;
        }
        if(action>=0){
            if(k==BACK||k==MENU||k==LEFT&&action==0)action=-1;
            else if(k==LEFT||k==RIGHT)action=k==LEFT?0:1;
            else if(k==OK){
                int chosen=action;action=-1;
                if(chosen==0){
                    if(labels.size()>2)moving=label();else h.toast("Add another row to move this one");
                }else if(label().equals(APPS_ROW))panels.push(Panels.PINS);
                else{
                    String hidden=label();h.catalog.setRow(library,hidden,false);reload();
                    h.toast("Hidden. Use Add a row to bring it back.");
                }
            }else if(k==UP||k==DOWN){action=-1;index=clamp(index+(k==UP?-1:1),labels.size());}
            return;
        }
        if(k==BACK||k==MENU){
            if(group==1){start(0);index=0;}else panels.previous();
            return;
        }
        if(k==UP||k==DOWN){index=clamp(index+(k==UP?-1:1),labels.size());return;}
        if(group==0){
            if(k==LEFT){panels.previous();return;}
            if(k==OK||k==RIGHT){
                if(index==0)start(1);else action=label().equals(APPS_ROW)&&labels.size()==2?1:0;
            }
        }else if(group==1){
            if(k==LEFT){start(0);index=0;return;}
            if(k==RIGHT||k==OK){
                if(moreServices()){panels.push(Panels.SOURCES);return;}
                if(resetLibrary()){panels.push(Panels.RESET_LIBRARY);return;}
                String added=label();h.catalog.setRow(library,added,true);start(0);
                index=Math.max(0,labels.indexOf(added));h.toast(library?"Added to Library":"Added to For you");
            }
        }else if(group==2&&(k==OK||k==LEFT||k==RIGHT)){
            int id=Navigation.OPTIONAL[index];
            if(!h.tabs.set(id,k==OK?!h.tabs.visible(id):k==RIGHT)){
                h.toast("Keep For you or Apps on");return;
            }
            if(!h.tabs.visible(h.page))h.selectPage(h.tabs.landing(h.landing));
            h.save();
        }else if(group==3&&(k==OK||k==LEFT||k==RIGHT)){
            int direction=k==LEFT?-1:1;
            if(index==0||index==8){
                if(k==LEFT)panels.previous();else panels.push(index==0?Panels.WALLPAPERS:Panels.RESET);
                return;
            }
            switch(index){
                case 1:h.theme=(h.theme+direction+4)%4;break;
                case 2:h.size=(h.size+direction+3)%3;break;
                case 3:h.spotlight=(h.spotlight+direction+4)%4;h.hero=0;break;
                case 4:h.rotate=k==OK?!h.rotate:k==RIGHT;break;
                case 5:h.showClock=k==OK?!h.showClock:k==RIGHT;break;
                case 6:h.weather.set(k==OK?!h.weather.enabled():k==RIGHT);break;
                case 7:h.reduceMotion=k==OK?!h.reduceMotion:k==RIGHT;break;
            }
            h.save();
        }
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
        reload();s.settingsBackground();
        String title=group==2?"Top tabs":group==3?"Appearance":group==1?ADD:library?"Customise Library":"Customise home";
        s.text(title,80,94,41,WHITE,s.regular);
        s.portrait(1170,79,28,false);
        s.settingsPane(78,146,528,512,30);
        float target=Math.max(0,Math.min(index-3,labels.size()-7));
        slide=s.ease(slide,target,62,.002f);
        s.c.save();s.c.clipRect(86,158,598,646);
        for(int i=0;i<labels.size();i++){
            float cy=192+(i-slide)*70;
            if(cy<122||cy>683)continue;
            boolean here=index==i,focus=here&&action<0;
            int fg=focus?INK:WHITE;
            if(here)s.box(93,cy-31,498,62,18,focus?s.accent:0x34ffffff);
            float from=117,right=566;
            if(group==0){
                if(i==0)s.glyph("add",125,cy,fg);
                else if(moving!=null&&here)s.glyph("move",125,cy,fg);
                else for(int j=-1;j<=1;j++)for(int col=0;col<2;col++)s.disc(120+7*col,cy+7*j,1.9f,focus?0xad17191a:0x99ffffff);
                from=154;
            }
            String val=value(i);
            boolean toggle=group==2||group==3&&i>=4&&i<=7;
            float room=right-from-(toggle?69:val.isEmpty()?47:s.measure(val,17,s.medium)+27);
            s.text(s.fit(shortName(labels.get(i)),room,21,s.medium),from,cy+7,21,fg,s.medium);
            if(toggle){
                boolean enabled=group==2?h.tabs.visible(Navigation.OPTIONAL[i]):i==4?h.rotate:i==5?h.showClock:i==6?h.weather.enabled():h.reduceMotion;
                s.toggle(right-44,cy,enabled,focus);
            }else if(!val.isEmpty())s.right(val,right,cy+6,17,focus?0xff394c60:MUTED,s.medium);
            else if(group==1&&h.catalog.choices(library).containsKey(labels.get(i)))s.glyph("add",right-9,cy,fg);
            else if(moving==null)s.chevron(right-8,cy,fg);
        }
        s.c.restore();
        if(labels.size()>7)s.scrollBar(597,162+slide*480/labels.size(),3,480*7/labels.size(),2,0x77ffffff);
        preview(s);
    }
    static String shortName(String label){
        if(label.equals(GUIDE_ROW))return "On TV today";
        if(label.startsWith("Recently opened on this TV"))return "Recently opened on YouTube";
        return label;
    }
    private void button(Screen s,float x,float w,String icon,String name,int slot){
        boolean selected=slot==action;
        int ink=selected?INK:WHITE;
        s.box(x,478,w,62,31,selected?s.accent:0x36ffffff);
        float begin=x+(w-s.measure(name,20,s.medium)-36)/2;
        s.glyph(icon,begin+12,509,ink);
        s.text(name,begin+36,516,20,ink,s.medium);
    }
    void preview(Screen s){
        float x=659,w=537;
        String name=shortName(label()),description="",hint="";
        Rail r=group<2?h.catalog.choices(library).get(label()):null;
        if(r!=null&&!r.list.isEmpty()){
            int visible=r.apps()?3:r.style==Rail.COMMANDS?1:2;
            int n=Math.min(visible,r.list.size());
            float card=(w-(visible-1)*14)/visible;
            float ht=card*.5625f;
            s.text(s.fit(name,w,30,s.medium),x,236,30,WHITE,s.medium);
            for(int i=0;i<n;i++)s.card(r.list.get(i),x+i*(card+14),346-ht/2,card,ht,false,0,r.style);
            if(group==0){
                if(moving!=null){
                    s.glyph("move",x+16,503,s.accent);s.text("Move up or down",x+50,511,24,WHITE,s.medium);
                    hint="Select to save    ·    Back to cancel";
                }else{
                    button(s,x,175,"move","Move",0);
                    button(s,x+189,212,r.apps()?"edit":"hide",r.apps()?"Choose apps":"Hide row",1);
                    hint=action<0?"Select to choose an action":"Left or right to choose   ·   Select to confirm";
                }
            }else hint=library?"Select to add to Library":"Select to add to For you";
            s.text(hint,x,600,18,MUTED,s.medium);
            return;
        }else if(group==0){
            s.glyph("add",x+15,301,s.accent);
            s.text("Add a row",x+47,311,30,WHITE,s.medium);
            s.text("Choose from available and hidden rows.",x,363,20,WHITE,s.regular);return;
        }else if(group==2){
            int page=Navigation.OPTIONAL[index];
            s.headerPreview(x,203,w,h.tabs.visible(page)?page:h.tabs.landing(h.landing));
            String[] text={"Search for titles with the keyboard or microphone.","Your apps, Plex and recommendations.",
                "Browse films, genres and recent releases.","Browse series and the programme guide.",
                "Browse your installed apps.","Find your watchlist, likes and unfinished titles."};
            description=text[index];
            hint=(page==APPS&&!h.tabs.visible(FOR_YOU)||page==FOR_YOU&&!h.tabs.visible(APPS))?
                "Keep For you or Apps on":"Select to show or hide this tab";
        }else if(group==3){
            s.photo(x,226,w,201,24,true);
            s.gradient(x,226,w,201,0x28050911,0xba050911,false,24);
            if(index==2){
                float tile=Navigation.tileWidth(h.size);
                List<Title> apps=h.catalog.appList(h.fav);
                for(int i=0;i<Math.min(2,apps.size());i++)
                    s.card(apps.get(i),x+w/2+(i-1)*tile+(i==0?-9:9),329-tile*.28125f,tile,tile*.5625f,false,0,Rail.APPS);
            }else if(index==5&&h.showClock)s.right(s.clockTime(),x+w-31,286,26,WHITE,s.medium);
            else if(index==6&&h.weather.ready())h.weather.draw(s,x+w-31,281);
            else s.tab("For you",x+101,292,120,true,true,false);
            String[] descriptions={"Choose a photo for ambient mode or your home screen.",
                "Choose the colour used by focused buttons and cards.","Set the tile size for Home and Apps.",
                "Choose which titles appear at the top of For you.","Change the background every 12 seconds while the tabs are selected.",
                "Show the time beside your profile.",h.weather.note(),"Skip transitions and focus animations.",
                "Restore the original layout and favourite apps."};
            description=descriptions[index];
            hint=index==0||index==8?"Select to open":index<4?"Left or Right to change":"Select to switch";
        }else{
            s.photo(x,226,w,201,24,true);
            description=resetLibrary()?"Restore all available rows in the original order.":moreServices()?"Connect a service or choose a YouTube channel to add more rows.":"Choose another row.";
            hint=resetLibrary()?"Select to review":moreServices()?"Select to browse services":"";
        }
        s.shadow(true);
        s.text(s.fit(name,w,30,s.medium),x,490,30,WHITE,s.medium);
        s.paragraph(description,x,534,w,20,0xffe9edf5,s.regular,2,27);
        s.shadow(false);
        if(!hint.isEmpty())s.text(hint,x,621,18,s.accent,s.medium);
    }
}

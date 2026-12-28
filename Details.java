package uk.plexpoint.tvhome;

import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Catalog.Rail;

/** Nested title pages keep the last selected row and item when returning with Back. */
final class Details {
    static final class Place {
        final FilmInfo info;
        final int button;
        final String row,selected;
        Place(Details d){
            info=d.info;button=d.button;
            Rail r=d.current();
            row=r==null?"":r.name;selected=r==null||r.item()==null?"":r.item().key();
        }
    }
    final Home h;
    final ArrayList<Rail> rows=new ArrayList<>();
    final ArrayDeque<Place> stack=new ArrayDeque<>();
    volatile int ticket;
    int button,row;
    // A server refresh can supersede an in-flight details response. Allow a new
    // request in the new session even if the older task never calls apply().
    int requestedEpoch=-1;
    FilmInfo info;
    Details(Home home){h=home;}
    Rail current(){return row<=0||row>rows.size()?null:rows.get(row-1);}
    Title target(){return current()==null?h.detail:current().item();}
    String diagnostic(){
        return row+"/"+button+"/"+rows.size()+"/"+(info==null?0:info.extras.size())+"/"+
            (info==null?0:info.actorTitles.size())+"/"+(info!=null&&info.fetched)+"/"+(current()==null?0:current().pos);
    }
    void clear(){
        ticket++;requestedEpoch=-1;info=null;h.detail=null;row=button=0;rows.clear();stack.clear();
    }
    void show(Title t){
        if(t==null)return;
        if(t.origin>=Title.APP||"clip".equals(t.kind)){h.play(t);return;}
        if(info!=null&&h.detail!=null){
            if(t.key().equals(h.detail.key()))return;
            stack.push(new Place(this));if(stack.size()>12)stack.removeLast();
        }
        display(new FilmInfo(t),null);
    }
    void display(FilmInfo source,Place place){
        h.detail=source.title;info=source;button=place==null?0:place.button;row=0;requestedEpoch=-1;ticket++;
        arrange(place);
        h.screen.enterDetail();
        request();h.refresh();
    }
    void request(){
        if(info==null||info.fetched||requestedEpoch==h.lib.epoch||!info.title.plex()||h.lib.base==null||h.lib.access==null||
                !info.title.server.equals(h.lib.server)||FilmInfo.numeric(info.title.id).isEmpty())return;
        requestedEpoch=h.lib.epoch;h.lib.details(info.title,ticket);
    }
    void back(){
        if(stack.isEmpty()){clear();h.screen.enterDetail();h.refresh();}
        else{Place p=stack.pop();display(p.info,p);}
    }
    void apply(FilmInfo source,int id){
        if(ticket!=id||h.detail!=source.title||!source.title.server.equals(h.lib.server))return;
        Place before=new Place(this);info=source;arrange(before);h.screen.reconcile();h.refresh();
    }
    void add(String name,List<Title> items){
        if(!items.isEmpty())rows.add(new Rail(name,items,Rail.WIDE));
    }
    void arrange(Place place){
        rows.clear();row=0;
        Title t=info.title;
        ArrayList<Title> cast=new ArrayList<>(),similar=new ArrayList<>();
        Set<String> used=new HashSet<>();used.add(t.family());
        List<Title> fallback=h.catalog.related(t);
        if(t.plex()&&!info.actor.isEmpty()){
            for(Title other:info.actorTitles)accept(other,cast,used);
            for(Title other:h.catalog.all.values())if(other.plex()&&other.server.equals(t.server)
                &&other.kind.equals(t.episode?"show":t.kind)&&FilmInfo.starring(other,info.actor))accept(other,cast,used);
        }
        for(Title other:info.similar)accept(other,similar,used);
        for(Title other:fallback)accept(other,similar,used);
        if(info.extras.size()>1)add("Trailers & extras",info.extras);
        String related=t.origin==Title.VIDEO?"More from "+t.feed:t.plex()?
            t.kind.equals("movie")?"Related movies":"Related shows":"You might also like";
        if(related.trim().equals("More from"))related="More videos";
        add(related,similar);
        if(info.extras.size()==1)add("Trailers & extras",info.extras);
        if(!cast.isEmpty())add("More with "+info.actor,cast);
        if(place!=null&&!place.row.isEmpty()){
            for(int i=0;i<rows.size();i++){
                Rail r=rows.get(i);
                if(!place.row.equals(r.name))continue;
                row=i+1;
                for(int j=0;j<r.list.size();j++)if(r.list.get(j).key().equals(place.selected)){r.pos=j;break;}
                break;
            }
        }
    }
    void accept(Title t,List<Title> into,Set<String> used){
        if(into.size()>=14||t.title.isEmpty()||h.catalog.hidden.contains(t.key())||!used.add(t.family()))return;
        into.add(t);
    }
    void key(int key){
        Rail r=current();
        if(key==BACK){
            if(row>0)row=0;else back();
        }else if(key==MENU)h.panels.title(target());
        else if(key==UP||key==DOWN)row=clamp(row+(key==DOWN?1:-1),rows.size()+1);
        else if(r!=null){
            if(key==LEFT||key==RIGHT)r.pos=clamp(r.pos+(key==LEFT?-1:1),r.list.size());
            else if(key==OK)show(r.item());
        }else if(key==LEFT||key==RIGHT)button=clamp(button+(key==LEFT?-1:1),5);
        else if(key==OK){
            Title t=h.detail;
            switch(button){
                case 0:h.play(t);break;
                case 1:h.catalog.toggle(t,true);break;
                case 2:h.catalog.toggle(t,false);break;
                case 3:
                    Title trailer=info.trailer();
                    if(trailer!=null)h.play(trailer);
                    else h.youtube(t.origin==Title.VIDEO?t.feed:t.title+" "+t.year+" official trailer");
                    break;
                case 4:h.panels.title(t);break;
            }
        }
        if(r!=null&&(key==UP||key==DOWN||key==BACK)&&r!=current())r.rewind();
        h.screen.reconcile();
    }
}

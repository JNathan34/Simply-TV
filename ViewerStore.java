package uk.plexpoint.tvhome;

import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Screen.*;

/** Appstore for a paired, independent Fire OS viewer. Only Amazon can sell or download apps. */
final class ViewerStore {
    private final Home h;
    private final SetupStore art;
    final ArrayList<String> local=new ArrayList<>(),popular=new ArrayList<>();
    private int row,column;
    private float lane,cursor,focus;
    private long entered,started,noticeUntil;
    private String owner="",adding="",notice="",returnOwner="";
    private Runnable launch;
    private long until;
    boolean waiting(){return launch!=null&&SystemClock.elapsedRealtime()<until;}
    String destination="store";
    ViewerStore(Home home){h=home;art=new SetupStore(home);}
    boolean independent(){
        return ViewerLink.connected()?ViewerLink.secondary():h.pref.getBoolean("viewer.independent",false);
    }
    String status(){
        ViewerShelf shelf=ViewerLink.shelf();
        return (shelf==null?"-":Integer.toString(shelf.items.size()))+
            (h.panels.mode==Panels.VIEWER_STORE?"/"+local.size()+"/"+popular.size()+"/"+row+"/"+column:"");
    }
    void open(){
        entered=SystemClock.uptimeMillis();row=column=0;cursor=lane=focus=0;
        noticeUntil=0;art.open();refresh();
    }
    private void message(String text){
        notice=text;noticeUntil=SystemClock.uptimeMillis()+3800;h.refresh();
        h.handler.removeCallbacks(expire);h.handler.postDelayed(expire,3830);
    }
    private final Runnable expire=this::redraw;
    private void redraw(){h.refresh();}
    private String name(String id){
        if(StoreData.FIVE.equals(id))return "Channel 5";
        Home.App app=h.all.get(id);
        if(app!=null)return app.name;
        ViewerShelf shelf=ViewerLink.shelf();
        if(shelf!=null&&shelf.items.containsKey(id))return shelf.items.get(id).name;
        StoreData.Entry e=StoreData.brand(id);
        return e==null?"TV app":"channel5".equals(e.mark)?"Channel 5":e.label;
    }
    private ArrayList<String> list(){return row==1?local:popular;}
    private String selected(){
        return row==0||column>=list().size()?"":list().get(column);
    }
    void refresh(){
        String keep=selected();
        local.clear();popular.clear();
        for(String id:h.profileApps.optionalApps())if(!h.profileApps.visible(id))local.add(id);
        ViewerShelf shelf=ViewerLink.shelf();
        if(shelf!=null){
            for(String id:shelf.items.keySet())if(!h.all.containsKey(id))local.add(id);
        }else{
            for(StoreData.Entry e:StoreData.APPS)
                if(!h.all.containsKey(e.service)&&ViewerLink.offered(e.service))local.add(e.service);
        }
        local.sort(Comparator.comparing((String id)->StoreData.brand(id)==null)
            .thenComparing(this::name,String.CASE_INSENSITIVE_ORDER));
        for(String mark:StoreData.POPULAR){
            String id=StoreData.featured(mark).service;
            if(!h.all.containsKey(id)&&!local.contains(id))popular.add(id);
        }
        if(row!=0){
            if(!keep.isEmpty()&&local.contains(keep))row=1;
            else if(!keep.isEmpty()&&popular.contains(keep))row=2;
            else if(list().isEmpty())row=local.isEmpty()?popular.isEmpty()?0:2:1;
            column=list().contains(keep)?list().indexOf(keep):Math.max(0,Math.min(column,list().size()-1));
        }
        h.refresh();
    }
    boolean confirmed(String id){
        return h.panels.mode==Panels.VIEWER_STORE&&row==1&&!id.isEmpty()&&adding.isEmpty()&&id.equals(selected());
    }
    void key(int k){
        if(k==BACK||k==MENU){h.panels.previous();return;}
        if(!adding.isEmpty())return;
        if(k==UP||k==DOWN){
            int next=row;
            if(k==UP)next=row==2&&!local.isEmpty()?1:0;
            else if(row==0&&!local.isEmpty())next=1;
            else if(!popular.isEmpty())next=2;
            if(next!=row){row=next;column=0;lane=cursor=0;}
        }else if(k==LEFT||k==RIGHT){
            if(row!=0)column=Math.max(0,Math.min(column+(k==RIGHT?1:-1),list().size()-1));
        }else if(k==OK){
            String id=selected();
            if(row==0)browse("store");
            else if(row==2&&!id.isEmpty())browse(StoreData.brand(id).mark);
            else if(confirmed(id)){
                if(h.all.containsKey(id))select(id);
                else if(ViewerLink.addLocal(h,id)){
                    owner=h.accounts.active;adding=id;started=SystemClock.elapsedRealtime();
                    h.handler.postDelayed(check,800);
                }else message("Start Simply TV Viewers on the paired PC and try again.");
            }
        }
        h.refresh();
    }
    private final Runnable check=this::checkInstall;
    private void checkInstall(){
        if(adding.isEmpty()||h.isDestroyed())return;
        if(!h.active||h.guard.inaccessible()||!owner.equals(h.accounts.active)){adding="";return;}
        long elapsed=SystemClock.elapsedRealtime()-started;
        if(h.scan())h.loaded();
        if(h.all.containsKey(adding)){
            String id=adding;adding="";select(id);
        }else if(elapsed>=18000){
            adding="";
            message("Couldn’t add this app. Check the PC connection and try again.");refresh();
        }else h.handler.postDelayed(check,elapsed<4000?980:2250);
    }
    private void select(String id){
        if(!h.all.containsKey(id)||StoreData.shop(id))return;
        h.unpinned.remove(id);if(!h.fav.contains(id))h.fav.add(id);
        h.profileApps.savePins();h.profileApps.pick(Collections.singleton(id),true);
        if(h.panels.mode==Panels.VIEWER_STORE){
            message(name(id)+" added to your profile");refresh();
        }else h.toast(name(id)+" added to your profile");
    }
    void browse(String target){
        if(h.guard.inaccessible()||!ViewerCards.destination(target)||target==null)return;
        if(h.floating()){((QuickOverlay)h).route(Panels.VIEWER_STORE);return;}
        if(h.panels.mode!=Panels.VIEWER_STORE)h.panels.push(Panels.VIEWER_STORE);
        if(!ViewerLink.secondary()||ViewerLink.cards()==null){
            message("Start Simply TV Viewers on the paired PC and try again.");return;
        }
        if(ViewerLink.cards().people.isEmpty()){
            message("Set up a profile on the main viewer to open Amazon.");return;
        }
        destination=target;
        h.panels.push(Panels.PROFILES);
    }
    // Reached only by a one-use TV ticket and the destination profile's own PIN check.
    void authorised(String id,String shop){
        if(android.os.Process.myUid()>=100000||h.welcome.visible||shop==null||!ViewerCards.destination(shop))return;
        cancel();
        until=SystemClock.elapsedRealtime()+16000;
        launch=()->{
            if(!waiting()||h.guard.inaccessible()||!id.equals(h.accounts.active)||h.switchingViewer!=null||
                h.overlay()||independent()){cancel();h.refresh();return;}
            // Fire OS briefly pauses Home while changing users. Wait until
            // both the TV window and the PC Home shortcut have come back.
            if(!h.active||!h.hasWindowFocus()||!ViewerLink.connected()){
                resume();return;
            }
            launch=null;
            returnOwner=id;
            if("store".equals(shop)){h.launch(StoreData.AMAZON);return;}
            String pkg;
            if(shop.startsWith("update.")){
                Home.App app=h.all.get(StoreData.canonical(shop.substring(7)));
                if(app==null||!app.real.equals(shop.substring(7))||!StoreData.AMAZON.equals(app.shop())){
                    h.launch(StoreData.AMAZON);return;
                }
                pkg=app.real;
            }else pkg=StoreData.storePackage(StoreData.featured(shop),true,true);
            Intent page=new Intent(Intent.ACTION_VIEW,Uri.parse("amzn://apps/android").buildUpon()
                .appendQueryParameter("p",pkg).build()).setPackage(StoreData.AMAZON);
            if(h.open(page))h.returningFromStore=true;
            else h.launch(StoreData.AMAZON);
        };
        resume();
    }
    void resume(){
        if(launch==null||!h.active)return;
        h.handler.removeCallbacks(launch);
        h.handler.postDelayed(launch,320);
    }
    void returned(){
        String id=returnOwner;returnOwner="";
        if(!id.isEmpty()&&id.equals(h.accounts.active)&&!h.guard.inaccessible()&&
            !h.welcome.visible&&h.panels.mode==0&&ViewerLink.connected())h.panels.open(Panels.PROFILES);
    }
    void pause(){
        if(launch!=null)h.handler.removeCallbacks(launch);
        if(!h.returningFromStore)returnOwner="";
    }
    void cancel(){pause();launch=null;}
    void destroy(){cancel();art.close();h.handler.removeCallbacks(check);h.handler.removeCallbacks(expire);}
    void draw(Screen s){
        s.softBackground();
        s.gradient(0,0,1280,720,0x62111214,0x95202125,false);
        float show=s.phase(entered,260);
        s.c.save();s.c.translate(0,16*(1-show));
        s.text("Appstore",74,92,44,WHITE,s.medium);
        String line=!adding.isEmpty()?"Adding "+name(adding)+"…":s.now<noticeUntil?notice:
            !ViewerLink.connected()?"Start Simply TV Viewers on the PC for more apps.":
            "Add apps to your profile or find a new one on Amazon.";
        s.text(s.fit(line,830,20,s.regular),76,133,20,MUTED,s.regular);
        focus=s.ease(focus,row,55,.01f);
        float zoom=Math.max(0,1-Math.abs(focus))*4;
        s.box(960-zoom,58-zoom,240+2*zoom,58+2*zoom,29+zoom,row==0?WHITE:0x38ffffff);
        int ink=row==0?INK:WHITE;
        s.symbols.draw("search-apps",994,87,25,ink);
        s.text("Find more apps",1019,94,19.5f,ink,s.medium);
        if(!local.isEmpty())drawRow(s,local,1,200,"On this TV");
        if(!popular.isEmpty())drawRow(s,popular,2,local.isEmpty()?200:444,"More from Amazon");
        if(popular.isEmpty()&&local.isEmpty()){
            s.center("You’ve added all available apps",640,346,30,WHITE,s.medium);
            s.center("Choose Find more apps to browse Amazon.",640,389,21,MUTED,s.regular);
        }
        s.c.restore();
    }
    private void drawRow(Screen s,ArrayList<String> items,int which,float y,String label){
        boolean active=row==which;
        s.text(label,76,y,23,WHITE,s.medium);
        float width=205,step=230;
        int offset=active?Math.max(0,Math.min(column-3,items.size()-5)):0;
        if(active){
            lane=s.ease(lane,offset,58,.003f);
            cursor=s.ease(cursor,column,45,.006f);
        }
        float shift=active?lane:0;
        int first=Math.max(0,(int)shift);
        s.c.save();s.c.clipRect(62,y+6,1214,y+216);
        for(int i=first;i<Math.min(items.size(),first+6);i++){
            String id=items.get(i);
            float x=76+(i-shift)*step,top=y+25;
            float f=active?Math.max(0,1-Math.abs(cursor-i))*Math.max(0,1-Math.abs(focus-which)):0;
            boolean on=active&&column==i;
            s.box(x-6-f*3,top-6-f*3,width+12+6*f,165+6*f,17,on?WHITE:0x22ffffff);
            ViewerShelf shelf=ViewerLink.shelf();
            ViewerShelf.Item entry=shelf==null?null:shelf.items.get(id);
            if(entry!=null&&entry.banner!=null&&!h.all.containsKey(id)){
                s.c.save();s.clip(x,top,width,115,12);s.cover(entry.banner,x,top,width,115,255,.5f,.5f);s.c.restore();
            }else if(h.all.containsKey(id)||StoreData.brand(id)!=null)art.draw(s,id,x,top,width,115,12);
            else{
                s.box(x,top,width,115,12,0xff23252c);
                s.center(s.fit(name(id),182,19,s.medium),x+width/2,top+64,19,WHITE,s.medium);
            }
            String labelText=adding.equals(id)?"Adding…":which==1?"Add":"View";
            int fg=on?INK:WHITE;
            s.text(s.fit(name(id),137,16.5f,s.medium),x+7,top+142,16.5f,fg,s.medium);
            s.box(x+145,top+123,56,26,13,on?0x18000000:0x23ffffff);
            s.center(labelText,x+173,top+141,adding.equals(id)?12:14,fg,s.medium);
        }
        s.c.restore();
        if(shift>.5f)s.symbols.draw("left",43,y+102,26,0xaaffffff);
        if(items.size()-shift>5.5f)s.symbols.draw("right",1233,y+102,26,0xaaffffff);
    }
}

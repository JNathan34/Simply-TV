package uk.plexpoint.tvhome;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import java.io.InputStream;
import java.util.*;
import static uk.plexpoint.tvhome.Screen.*;

/** First-run catalogue. Only an explicit selection can open the device's native store. */
final class SetupStore {
    final Home h;
    private final Map<String,BitmapShader> marks=new HashMap<>();
    private final Map<String,Integer> widths=new HashMap<>();
    private final Matrix transform=new Matrix();
    private boolean listening,amazon,tv,available;
    private volatile int generation;
    private String largeId="";
    private BitmapShader large;
    private int largeSize;
    SetupStore(Home home){h=home;}
    private boolean enabled(String id){
        try{return h.getPackageManager().getApplicationInfo(id,0).enabled;}
        catch(Exception absent){return false;}
    }
    String name(){return amazon?"Amazon Appstore":"Google Play";}
    String inStore(){return amazon?"in the Amazon Appstore":"in Google Play";}
    boolean available(){return available;}
    String intro(){
        if(ViewerLink.secondary())return "Choose apps for this viewer. Each app starts with its own sign-in.";
        return available?"Choose apps for this profile. Confirm any downloads "+inStore()+".":
            "Choose the installed apps you want on this profile.";
    }
    List<String> open(){return open(Collections.emptySet());}
    List<String> open(Collection<String> pending){
        PackageManager pm=h.getPackageManager();
        boolean play=enabled(StoreData.PLAY);
        amazon=enabled(StoreData.AMAZON)&&(h.panels.devices.accessPanel.fire||!play);
        tv=amazon||pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)||
            (h.getResources().getConfiguration().uiMode&15)==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
        available=amazon||play;
        ArrayList<String> items=new ArrayList<>();
        int batch=++generation;
        for(String mark:StoreData.POPULAR){
            StoreData.Entry e=StoreData.featured(mark);
            if(!available&&!h.all.containsKey(e.service)&&!ViewerLink.offered(e.service))continue;
            items.add(e.service);
            // Decode only while setup is open. No catalogue calls or artwork downloads.
            if(!marks.containsKey(e.service))load(e,batch,false);
        }
        for(StoreData.Entry e:StoreData.APPS)if(!items.contains(e.service)&&
                (ViewerLink.offered(e.service)||pending.contains(e.service)&&!h.all.containsKey(e.service))){
            items.add(e.service);
            if(!marks.containsKey(e.service))load(e,batch,false);
        }
        for(String pkg:h.profileApps.grid())if(!StoreData.shop(pkg)&&!items.contains(pkg))items.add(pkg);
        if(h.all.containsKey(Home.PLEZY)&&!marks.containsKey(Home.PLEZY))load(StoreData.featured("plezy"),batch,false);
        return items;
    }
    private void load(StoreData.Entry e,int batch,boolean largeTile){
        h.art.loadIcon(()->{
            if(generation!=batch)return;
            boolean plezy="plezy".equals(e.mark);
            try(InputStream in=h.getAssets().open((plezy?"catalogue/":"setup/")+e.mark+".webp")){
                BitmapFactory.Options opt=new BitmapFactory.Options();
                opt.inSampleSize=largeTile||plezy?1:2;
                Bitmap b=BitmapFactory.decodeStream(in,null,opt);
                if(b==null||b.getWidth()!=b.getHeight())return;
                h.handler.post(()->{
                    if(generation!=batch||h.isDestroyed())return;
                    BitmapShader paint=new BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    if(largeTile){
                        if(!largeId.equals(e.service))return;
                        large=paint;largeSize=b.getWidth();
                    }else{
                        widths.put(e.service,b.getWidth());marks.put(e.service,paint);
                    }
                    h.refresh();
                });
            }catch(Exception ignored){}
        });
    }
    void detail(String pkg){
        if(largeId.equals(pkg))return;
        largeId=pkg;large=null;
        StoreData.Entry e=StoreData.brand(pkg);
        if(e!=null)load(e,generation,true);
    }
    void draw(Screen s,String pkg,float x,float y,float w,float ht,float r){
        Home.App app=h.all.get(pkg);
        StoreData.Entry e=StoreData.brand(pkg);
        if(app!=null&&(e==null||app.channelTile!=null||
                app.banner!=null&&app.banner.getIntrinsicWidth()>app.banner.getIntrinsicHeight()*1.33f&&
                !StoreData.channel(pkg)&&!"itvx".equals(e.mark))){
            s.appImage(pkg,x,y,w,ht,r);return;
        }
        boolean big=large!=null&&largeId.equals(pkg);
        BitmapShader mark=big?large:marks.get(pkg);
        if(mark==null){
            if(app!=null)s.appImage(pkg,x,y,w,ht,r);
            else if(e!=null){
                s.box(x,y,w,ht,r,e.tint);
                s.center(e.label,x+w*.5f,y+ht*.56f,w*.108f,WHITE,s.medium);
            }
            return;
        }
        // Extend the square mark's edge colour through the TV banner. Keep its aspect ratio.
        float zoom;
        switch(e.mark){
            case "plezy":zoom=.83f;s.gradient(x,y,w,ht,0xff222222,0xff000000,false,r);break;
            case "netflix":case "itvx":case "tubi":zoom=1.48f;break;
            case "disney":case "now":case "appletv":zoom=1.23f;break;
            case "youtube":zoom=1.04f;s.box(x,y,w,ht,r,WHITE);break;
            default:zoom=1;
        }
        float side=ht*zoom,k=side/(big?largeSize:widths.get(pkg));
        transform.setScale(k,k);
        transform.postTranslate(x+(w-side)*.5f,y+(ht-side)*.5f);
        mark.setLocalMatrix(transform);
        s.paint(WHITE);s.p.setShader(mark);
        s.c.drawRoundRect(x,y,x+w,y+ht,r,r,s.p);
        s.p.setShader(null);
    }
    Intent listing(String pkg,boolean search){
        StoreData.Entry entry=StoreData.brand(pkg);
        if(entry==null||!available)return null;
        String id=StoreData.storePackage(entry,amazon,tv);
        String name="channel5".equals(entry.mark)?"Channel 5":entry.label;
        Uri link=amazon?Uri.parse("amzn://apps/android").buildUpon()
            .appendQueryParameter(search?"s":"p",search?name:id).build():
            Uri.parse(search?"https://play.google.com/store/search":"https://play.google.com/store/apps/details")
                .buildUpon().appendQueryParameter(search?"q":"id",search?name:id).build();
        return new Intent(Intent.ACTION_VIEW,link).setPackage(amazon?StoreData.AMAZON:StoreData.PLAY);
    }
    boolean launch(String pkg,boolean search){
        Intent target=listing(pkg,search);
        if(target==null)return false;
        h.returningFromStore=true;
        if(h.open(target)||!search&&h.open(listing(pkg,true)))return true;
        h.returningFromStore=false;
        return false;
    }
    // For an installed app use its real package and the store that installed
    // it. The store alone decides whether to offer Open or Update.
    static Intent details(Home.App app){
        if(app==null||app.shop().isEmpty())return null;
        boolean amazon=StoreData.AMAZON.equals(app.shop());
        Uri base=Uri.parse(amazon?"amzn://apps/android":"market://details");
        return new Intent(Intent.ACTION_VIEW,base.buildUpon()
            .appendQueryParameter(amazon?"p":"id",app.real).build()).setPackage(app.shop());
    }
    static void update(Home h,String pkg){
        Intent target=details(h.all.get(pkg));
        if(target!=null&&StoreData.AMAZON.equals(target.getPackage())&&h.viewerStore.independent()){
            h.viewerStore.browse("update."+h.installedId(pkg));return;
        }
        if(target!=null&&h.open(target)){h.returningFromStore=true;return;}
        h.toast("This app’s store page isn’t available.");
    }
    static Intent autoUpdates(){
        return new Intent("com.amazon.device.settings.action.app_settings").setPackage(StoreData.AMAZON);
    }
    static boolean canOpen(Home h,Intent i){
        ResolveInfo info=h.getPackageManager().resolveActivity(i,PackageManager.MATCH_DEFAULT_ONLY);
        if(info==null||info.activityInfo==null)return false;
        ActivityInfo a=info.activityInfo;
        return i.getPackage().equals(a.packageName)&&a.exported&&a.enabled&&
            (a.permission==null||h.checkSelfPermission(a.permission)==PackageManager.PERMISSION_GRANTED);
    }
    static void updates(Panels panel,Home h){
        panel.heading="App updates";
        panel.sub="Select an app to see if its store offers an update.";
        panel.option("Simply TV",()->{panel.push(Panels.UPDATE);h.updates.manual();});panel.icon("download");
        if(h.all.containsKey(StoreData.AMAZON)&&!h.viewerStore.independent()){
            Intent target=autoUpdates();
            if(canOpen(h,target)){
                panel.option("Appstore settings",()->{
                    if(!h.open(target))h.toast("Open Fire TV settings → Applications → Appstore.");
                });
                panel.icon("settings");
            }else panel.sub+=" Turn on Automatic Updates in Fire TV settings → Applications → Appstore.";
        }
        ArrayList<String> apps=h.profileApps.grid();
        apps.sort((a,b)->h.all.get(a).name.compareToIgnoreCase(h.all.get(b).name));
        for(String pkg:apps){
            Home.App app=h.all.get(pkg);
            if(app.shop().isEmpty())continue;
            panel.option(app.name,()->update(h,pkg));panel.appIcon(pkg);
        }
    }
    private final Runnable scan=this::scanApps;
    private void scanApps(){
        if(!listening||!h.active||h.isDestroyed())return;
        if(h.scan())h.loaded();
        h.welcome.installed();
    }
    private final BroadcastReceiver updates=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent i){
            if(i.getData()==null)return;
            String name=i.getData().getSchemeSpecificPart();
            if(name==null||StoreData.brand(name)==null)return;
            h.handler.removeCallbacks(scan);h.handler.postDelayed(scan,480);
        }
    };
    void listen(boolean on){
        if(listening==on)return;
        if(!on){
            h.handler.removeCallbacks(scan);
            try{h.unregisterReceiver(updates);}catch(RuntimeException ignored){}
            listening=false;return;
        }
        IntentFilter filter=new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);filter.addDataScheme("package");
        try{
            if(Build.VERSION.SDK_INT>=33)h.registerReceiver(updates,filter,Context.RECEIVER_NOT_EXPORTED);
            else h.registerReceiver(updates,filter);
            listening=true;
        }catch(RuntimeException ignored){}
    }
    void close(){listen(false);generation++;marks.clear();widths.clear();largeId="";large=null;}
}

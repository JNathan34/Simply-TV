package uk.plexpoint.tvhome;

import android.graphics.*;
import android.os.SystemClock;
import android.util.LruCache;
import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import okhttp3.*;

/** Small, bounded image pipeline. Hero and on-screen requests jump ahead of prefetch. */
final class Artwork {
    static final int CARD=0,HERO=1,LOGO=2;
    final Home home;
    private final Library lib;
    final File root;
    private final OkHttpClient web=new OkHttpClient.Builder().connectTimeout(4,TimeUnit.SECONDS)
        .readTimeout(6,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS).followRedirects(false).build();
    final LruCache<String,Bitmap> memory;
    private final Map<String,Long> retry=new HashMap<>();
    private final HashSet<String> pending=new HashSet<>();
    private final AtomicLong sequence=new AtomicLong();
    private volatile int epoch;
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(3,3,30,TimeUnit.SECONDS,
        new PriorityBlockingQueue<>(),r->{Thread t=new Thread(r,"TV artwork");t.setDaemon(true);return t;});
    volatile int generation;
    int heroLoads,cardLoads,logoLoads;
    Artwork(Home host){
        home=host;lib=host.lib;
        android.app.ActivityManager am=host.getSystemService(android.app.ActivityManager.class);
        boolean small=am!=null&&(am.isLowRamDevice()||am.getMemoryClass()<=128);
        int budget=small?24:36;
        if(small){pool.setCorePoolSize(2);pool.setMaximumPoolSize(2);}
        memory=new LruCache<String,Bitmap>(budget*1024*1024){
            protected int sizeOf(String id,Bitmap b){return b.getAllocationByteCount();}
        };
        root=new File(home.getCacheDir(),"frames");
        pool.allowCoreThreadTimeOut(true);
        pool.execute(new Task(5,()->prune(null)));
    }
    final class Task implements Runnable,Comparable<Task>{
        final long id=sequence.incrementAndGet();final int priority;final Runnable action;
        Task(int p,Runnable a){priority=p;action=a;}
        public void run(){android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);action.run();}
        public int compareTo(Task t){int d=Integer.compare(priority,t.priority);return d==0?Long.compare(id,t.id):d;}
    }
    void loadIcon(Runnable read){
        if(!pool.isShutdown())pool.execute(new Task(0,read));
    }
    static byte[] read(Response res,int limit)throws IOException{
        if(!res.isSuccessful()||res.body()==null||res.body().contentLength()>limit)throw new IOException();
        try(InputStream in=res.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException();out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    static String hash(String s)throws Exception{
        byte[] data=MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
        return android.util.Base64.encodeToString(data,android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING|android.util.Base64.URL_SAFE);
    }
    private void prune(String purge){
        try{
            if(!root.isDirectory())root.mkdirs();
            File[] files=root.listFiles();
            if(files==null)return;
            long total=0;
            for(File f:files){
                if((purge!=null&&f.getName().startsWith(purge))||(f.getName().length()==44&&f.getName().startsWith("p"))||f.getName().endsWith(".tmp")||
                   System.currentTimeMillis()-f.lastModified()>1000L*3600*24*21)f.delete();
                else total+=f.length();
            }
            if(total>44*1024*1024){
                Arrays.sort(files,Comparator.comparingLong(File::lastModified));
                for(File f:files){
                    if(total<=36*1024*1024)break;
                    long n=f.length();
                    if(f.delete())total-=n;
                }
            }
        }catch(Exception ignored){}
    }
    private Bitmap decode(byte[] data,int width,int height){
        if(data==null||data.length==0)return null;
        BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,opt);
        if(opt.outWidth<=0||opt.outHeight<=0||opt.outWidth>10000||opt.outHeight>10000)return null;
        opt.inJustDecodeBounds=false;opt.inSampleSize=1;
        while((opt.outWidth/opt.inSampleSize>width*1.6f||opt.outHeight/opt.inSampleSize>height*1.6f)
            &&opt.inSampleSize<64)opt.inSampleSize*=2;
        Bitmap image=BitmapFactory.decodeByteArray(data,0,data.length,opt);
        return image;
    }
    // Precompose the full-screen scrims once off the UI thread. During a
    // transition the GPU blends two cached layers and only draws visible rows.
    private Bitmap stage(Bitmap input,Title item){
        final int w=1280,h=550;
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);
        Paint brush=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        float ratio=(float)input.getWidth()/Math.max(1,input.getHeight());
        canvas.drawColor(0xff111724);
        {
            float scale=Math.max((float)w/input.getWidth(),(float)h/input.getHeight());
            float dw=input.getWidth()*scale,dh=input.getHeight()*scale;
            float x=(w-dw)*.5f,y=(h-dh)*(item.origin==Title.VIDEO?.04f:.22f);
            if(item.origin==Title.VIDEO&&ratio<1.55f)y=(h-dh)*.38f;
            canvas.drawBitmap(input,null,new RectF(x,y,x+dw,y+dh),brush);
        }
        brush.setShader(new LinearGradient(0,0,0,208,0x64040811,0x00040811,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,w,208,brush);
        brush.setShader(new LinearGradient(0,0,920,0,new int[]{0x85070910,0x5a060910,0x00060910},
            new float[]{0,.36f,1},Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,920,h,brush);
        brush.setShader(new LinearGradient(0,253,0,h,new int[]{0x00050609,0x3b050609,0xff050609},
            new float[]{0,.43f,1},Shader.TileMode.CLAMP));
        canvas.drawRect(0,253,w,h,brush);
        out.setHasAlpha(false);
        return out;
    }
    String source(Title t,int mode){
        if(t!=null&&t.origin==Title.CHANNEL)return mode==CARD?t.thumb:"";
        if(t==null||t.origin>Title.GUIDE)return "";
        if(mode==LOGO)return t.logo;
        if(t.origin==Title.GUIDE)return t.art;
        if(mode==CARD&&t.episode&&!t.thumb.isEmpty())return t.thumb;
        return t.art.isEmpty()?t.thumb:t.art;
    }
    private byte[] fromWeb(String raw)throws Exception{
        URL url=new URL(raw);
        if(!url.getProtocol().equals("https")||url.getPort()!=-1||url.getUserInfo()!=null||
            !(ServiceData.publisherImage(raw)||url.getHost().equals("static.tvmaze.com")||url.getHost().equals("i.ytimg.com")||url.getHost().equals("yt3.ggpht.com")||url.getHost().equals("yt3.googleusercontent.com")))return null;
        try(Response response=web.newCall(new Request.Builder().url(url).build()).execute()){
            return read(response,4500000);
        }
    }
    Bitmap channelImage(Title t,boolean fetch){
        if(t.thumb.isEmpty())return null;
        if(!fetch)return memory.get(t.imageKey(CARD,t.thumb));
        return get(t,CARD,2);
    }
    Bitmap get(Title t,int mode){return get(t,mode,mode==HERO?0:mode==LOGO?2:1);}
    private Bitmap decodeFor(Title t,int mode,byte[] data,int w,int h){
        Bitmap image=decode(data,w,h);
        if(image!=null&&mode!=LOGO&&t.origin!=Title.CHANNEL&&
            !ServiceData.landscape(image.getWidth(),image.getHeight()))return null;
        return image;
    }
    // Even a PNG can have a solid background. Sample the four corners once,
    // on the artwork worker, so card rendering never has to inspect pixels.
    private boolean transparentMark(Bitmap image){
        if(!image.hasAlpha())return false;
        int x=image.getWidth()-1,y=image.getHeight()-1;
        int clear=(Color.alpha(image.getPixel(0,0))<64?1:0)+(Color.alpha(image.getPixel(x,0))<64?1:0)
            +(Color.alpha(image.getPixel(0,y))<64?1:0)+(Color.alpha(image.getPixel(x,y))<64?1:0);
        return clear>=3;
    }
    private byte[] download(PlexProfile source,Title t,String src,int mode,String address,String access,int w,int h){
        if(src.isEmpty())return null;
        try{return t.plex()?lib.picture(source,address,access,src,w,h,mode==LOGO):fromWeb(src);}
        catch(Exception unavailable){return null;}
    }
    private byte[] localImage(android.net.Uri uri)throws IOException{
        try(InputStream in=home.getContentResolver().openInputStream(uri);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            if(in==null)return null;
            byte[] block=new byte[16384];
            for(int n;(n=in.read(block))!=-1;){
                if(bytes.size()+n>4500000)return null;
                bytes.write(block,0,n);
            }
            return bytes.toByteArray();
        }
    }
    Bitmap get(Title t,int mode,int priority){
        if(t!=null&&t.origin==Title.GUIDE&&mode!=LOGO&&t.art.isEmpty()&&priority!=5)
            home.discover.artwork.request(t);
        android.net.Uri local=t!=null&&t.origin==Title.PREVIEW&&mode!=LOGO?home.services.shared.cover(t):null;
        String src=local==null?source(t,mode):local.toString();
        if(src.isEmpty()||(t.plex()&&(!lib.linked()||!t.server.equals(lib.server))))return null;
        String key=t.imageKey(mode,src);
        Bitmap hit=memory.get(key);if(hit!=null)return hit;
        if(pending.contains(key))return null;
        boolean diskOnly=priority==5;
        Long until=retry.get(key);
        if((until!=null&&until>SystemClock.elapsedRealtime())||pending.size()>60||pool.isShutdown())return null;
        pending.add(key);
        final int e=epoch,gen=generation;
        final PlexProfile source=lib.profile;
        final String address=lib.base,access=lib.access;
        int w=t.origin==Title.CHANNEL?132:mode==HERO?1440:mode==LOGO?330:440;
        int h=t.origin==Title.CHANNEL?132:mode==HERO?810:mode==LOGO?132:248;
        pool.execute(new Task(priority,()->{
            Bitmap image=null;
            boolean stale=false;
            try{
                String name=(t.plex()?source.artPrefix:t.origin==Title.CHANNEL?"c":"d")+hash(key);
                File f=new File(root,name);
                if(local==null&&f.isFile()&&f.length()<4500000){
                    image=decodeFor(t,mode,Files.readAllBytes(f.toPath()),w,h);
                    if(image==null)f.delete();
                    if(image!=null&&t.plex()&&System.currentTimeMillis()-f.lastModified()>86400000)f.setLastModified(System.currentTimeMillis());
                }
                if(image==null&&!diskOnly&&epoch==e&&generation==gen){
                    if(t.plex()&&address==null)stale=true;
                    byte[] data=stale?null:local!=null?localImage(local):download(source,t,src,mode,address,access,w,h);
                    image=decodeFor(t,mode,data,w,h);
                    if(image==null&&!stale&&mode!=LOGO&&(t.origin==Title.VIDEO||t.origin==Title.GUIDE||t.plex())){
                        String fallback=src.equals(t.thumb)?t.art:t.thumb;
                        if(t.origin==Title.GUIDE&&fallback.isEmpty())fallback=ServiceData.programmeImage(t.id);
                        if(!fallback.isEmpty()&&!src.equals(fallback)){
                            data=download(source,t,fallback,mode,address,access,w,h);
                            image=decodeFor(t,mode,data,w,h);
                        }
                    }
                    if(local==null&&image!=null&&epoch==e){
                        if(!root.isDirectory())root.mkdirs();
                        File tmp=new File(root,name+".tmp");Files.write(tmp.toPath(),data);
                        if(epoch!=e||!tmp.renameTo(f))tmp.delete();
                        if(sequence.get()%36==0)prune(null);
                    }
                }else if(image==null)stale=true;
            }catch(Exception ignored){}
            final boolean opaqueMark=image!=null&&mode==LOGO&&t.origin==Title.GUIDE&&!transparentMark(image);
            if(opaqueMark)image=null;
            if(image!=null&&mode==HERO&&e==epoch)image=stage(image,t);
            if(image!=null)image.prepareToDraw();
            final Bitmap loaded=image;
            final boolean missed=stale;
            home.handler.post(()->{
                if(e!=epoch||home.isDestroyed())return;
                pending.remove(key);
                if(loaded!=null){
                    retry.remove(key);memory.put(key,loaded);
                    if(mode==HERO)heroLoads++;else if(mode==LOGO)logoLoads++;else cardLoads++;
                }else if(opaqueMark){
                    // This file cannot be used as an overlay. Keep the normal
                    // text label and avoid retrying a permanent miss each minute.
                    if(src.equals(t.logo))t.logo="";
                }else if(!diskOnly){
                    // An episode still can be gone or portrait, including in an
                    // older on-disk cache. Ask once for this show's wide artwork.
                    if(!missed&&t.origin==Title.GUIDE&&mode!=LOGO&&t.art.equals(src)&&!t.replacedStill){
                        t.art="";t.replacedStill=true;
                        home.discover.artwork.request(t);
                    }
                    int delay=missed?550:60000;
                    retry.put(key,SystemClock.elapsedRealtime()+delay);
                    home.handler.postDelayed(()->{
                        if(epoch==e&&retry.containsKey(key))home.refresh();
                    },delay+50);
                }
                if(diskOnly&&home.page==Home.FOR_YOU&&home.row==0&&!home.overlay())return;
                if(home.panels.mode==Panels.SUBS&&home.screen!=null)home.screen.onAvatarReady();
                else home.refresh();
            });
        }));
        return null;
    }
    // On a quiet home screen, decode a few cached files for the first D-pad moves.
    // No additional requests or persistent jobs. A tap always gets top priority.
    void prepareRows(){
        if(!pending.isEmpty()||home.overlay()||!home.active||home.row!=0||home.page!=Home.FOR_YOU)return;
        int row=0;
        for(Catalog.Rail rail:home.catalog.rails){
            if(!rail.title()||rail.list.isEmpty())continue;
            if(++row>2)break;
            if(row==1&&home.showSpotlight&&!home.wallpapers.onHome){
                int count=memory.maxSize()<30*1024*1024?1:3;
                for(int i=0;i<Math.min(count,rail.list.size());i++)get(rail.list.get(i),HERO,5);
            }
            if(row==2||home.catalog.rails.get(0).apps())for(int i=0;i<Math.min(5,rail.list.size());i++){
                get(rail.list.get(i),CARD,5);
                get(rail.list.get(i),LOGO,5);
            }
        }
    }
    void profile(){
        epoch++;pending.clear();retry.clear();memory.evictAll();
        if(home.screen!=null)home.screen.clearScene();
    }
    void clearChannelArt(){
        profile();
        pool.execute(new Task(-1,()->{
            File[] files=root.listFiles();if(files==null)return;
            for(File file:files)if(file.getName().startsWith("c"))file.delete();
        }));
    }
    void clearPrivate(){
        profile();
        final String prefix=lib.profile.artPrefix;
        pool.execute(new Task(-1,()->prune(prefix)));
    }
    void lowMemory(){memory.trimToSize(10*1024*1024);}
    void close(){epoch++;pool.shutdownNow();web.dispatcher().cancelAll();memory.evictAll();}
}

package uk.plexpoint.tvhome;

import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.*;
import java.util.*;
import static uk.plexpoint.tvhome.Home.*;
import static uk.plexpoint.tvhome.Catalog.Rail;

/** 1280 x 720 logical stage. Rendered at the device's native resolution.
 * Motion uses frame timestamps, not timers or key-repeat-dependent steps. */
final class Screen extends View {
    static final int WHITE=0xfff8fbff,MUTED=0xffc1c8d1,INK=0xff171a1f,BG=0xff050609;
    static final String[] TABS=Navigation.NAMES;
    static final float[] WIDTH=Navigation.WIDTH;
    final Home h;
    final Artwork images;
    final SettingsView settingsView;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG);
    final Paint letters=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    final RectF rect=new RectF();
    final Path path=new Path();
    final Typeface regular,medium,bold,light;
    final int[] colors={0xff123758,0xff283152,0xff312b42,0xff113b3c,0xff2b3440,0xff433632};
    final Map<String,Shader> gradients=new HashMap<>();
    final android.util.LruCache<Bitmap,BitmapShader> tiles=new android.util.LruCache<Bitmap,BitmapShader>(6*1024*1024){
        protected int sizeOf(Bitmap b,BitmapShader s){return b.getAllocationByteCount();}
    };
    final Map<String,String> trim=new LinkedHashMap<String,String>(384,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,String> eldest){return size()>480;}
    };
    Canvas c;
    int accent,global=255;
    float scroll,targetScroll,compact,tabX=268,tabW=WIDTH[FOR_YOU],zoom,prevZoom;
    float detailScroll,drawerPos,drawerScroll,drawerCursor,searchCursor;
    long now,lastFrame,featureStart,pageStart,detailStart,artStart,drawerStart,focusAt,searchAt;
    float dt;
    boolean more;
    Bitmap backdrop,prior,mist;
    Title focusTitle,painted;
    String focusKey="",previousKey="";
    String time="";long minute=-1;
    int navTarget=2;
    String selectedKey="";
    Screen(Home owner){
        super(owner);h=owner;images=h.art;checkArtwork=h::refresh;
        setFocusable(true);setFocusableInTouchMode(true);
        regular=font(400,20);medium=font(525,19);bold=font(690,22);light=font(380,46);
        settingsView=new SettingsView(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }
    @Override public boolean isOpaque(){return true;}
    Typeface font(int weight,int opsz){
        try{
            Typeface f=new Typeface.Builder(getContext().getAssets(),"GoogleSans.ttf")
                .setFontVariationSettings("'wght' "+weight+", 'opsz' "+opsz).build();
            if(f!=null)return f;
        }catch(Exception ignored){}
        return Typeface.create(weight>490?"sans-serif-medium":"sans-serif",weight>600?Typeface.BOLD:Typeface.NORMAL);
    }
    void reset(){
        targetScroll=scroll=compact=drawerPos=detailScroll=0;tabX=h.tabs.middle(FOR_YOU);tabW=WIDTH[FOR_YOU];
        enterPage();
    }
    void clearScene(){
        backdrop=prior=mist=directoryTint=tintSource=null;painted=focusTitle=null;artStart=0;trim.clear();tiles.evictAll();
        removeCallbacks(checkArtwork);removeCallbacks(showAvatars);removeCallbacks(refreshDirectory);
        lastDirectoryTop=-1;avatarsPending=false;channelNames=Collections.emptyMap();
    }
    private final Runnable checkArtwork;
    void enterPage(){
        targetScroll=scroll=0;pageStart=SystemClock.uptimeMillis();featureStart=pageStart;focusTitle=null;
        reconcile();
    }
    void enterDetail(){detailStart=SystemClock.uptimeMillis();detailScroll=0;focusTitle=null;reconcile();}
    void changeFeature(){featureStart=SystemClock.uptimeMillis();focusTitle=null;}
    void drawerChanged(){h.wallpapers.sync();drawerStart=SystemClock.uptimeMillis();drawerScroll=drawerCursor=0;h.refresh();}
    boolean simplePage(){return h.page==APPS||h.page==LIBRARY;}
    float top(){return h.page==APPS?170:h.page==LIBRARY?251:380;}
    float appW(){return Navigation.tileWidth(h.size);}
    float width(Rail r){
        if(r.style==Rail.GRID&&h.page==APPS)return Navigation.across(Navigation.gridColumns(h.size));
        if(r.apps())return appW();
        if(r.style==Rail.CHANNELS)return 205;
        if(r.style==Rail.SMALL)return 224;
        if(r.style==Rail.COMMANDS)return 264;
        return 260;
    }
    float height(Rail r){return r.style==Rail.COMMANDS?66:width(r)*.5625f;}
    float step(Rail r){return width(r)+(r.apps()||r.style==Rail.COMMANDS?20:24);}
    float extent(Rail r){
        if(r.style==Rail.GRID){
            int idx=h.catalog.rails.indexOf(r);
            boolean end=idx<0||idx+1>=h.catalog.rails.size()||!h.catalog.rails.get(idx+1).apps();
            return height(r)+(end?85:32);
        }
        if(r.style==Rail.APPS)return height(r)+(h.rail()==r?96:60);
        return height(r)+(r.style==Rail.WIDE&&h.page==FOR_YOU&&h.size==2?50:60);
    }
    float line(int idx){
        float y=top();
        for(int i=0;i<idx&&i<h.catalog.rails.size();i++)y+=extent(h.catalog.rails.get(i));
        return y;
    }
    void reconcile(){
        Rail r=h.rail();
        targetScroll=0;
        if(r!=null){
            float y=line(h.row-1),bottom=y+height(r)+(r.apps()?57:26);
            if(simplePage()){
                int first=0;
                while(bottom-targetScroll>674&&first<h.row-1)targetScroll+=extent(h.catalog.rails.get(first++));
            }
            else if(h.row>1)targetScroll=Math.max(0,y-(r.apps()?358:328));
            else targetScroll=0;
        }
        String key=h.detail!=null?"d"+h.details.row+"/"+h.details.button+"/"+(h.details.current()==null?0:h.details.current().pos):
            h.page+"|"+h.row+"|"+(r==null?0:r.pos);
        if(!key.equals(focusKey)){
            previousKey=focusKey;focusKey=key;focusAt=SystemClock.uptimeMillis();
        }
    }
    int alpha(int color){return global==255?color:((color>>>24)*global/255<<24)|(color&0xffffff);}
    void paint(int col){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(alpha(col));}
    void box(float x,float y,float w,float height,float radius,int color){
        paint(color);c.drawRoundRect(x,y,x+w,y+height,radius,radius,p);
    }
    void outline(float x,float y,float w,float height,float radius,float stroke,int color){
        paint(color);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(x,y,x+w,y+height,radius,radius,p);p.setStyle(Paint.Style.FILL);
    }
    void disc(float x,float y,float r,int color){paint(color);c.drawCircle(x,y,r,p);}
    void stroke(float x,float y,float x2,float y2,float width,int color){
        paint(color);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,x2,y2,p);
    }
    void clip(float x,float y,float w,float height,float radius){
        rect.set(x,y,x+w,y+height);path.rewind();path.addRoundRect(rect,radius,radius,Path.Direction.CW);c.clipPath(path);
    }
    void gradient(float x,float y,float w,float height,int start,int end,boolean across){
        gradient(x,y,w,height,start,end,across,0);
    }
    void gradient(float x,float y,float w,float height,int start,int end,boolean across,float radius){
        String key=start+"/"+end+"/"+(across?Math.round(w):Math.round(height))+"/"+across;
        Shader shader=gradients.get(key);
        if(shader==null){
            shader=new LinearGradient(0,0,across?w:0,across?0:height,start,end,Shader.TileMode.CLAMP);
            if(gradients.size()>110)gradients.clear();gradients.put(key,shader);
        }
        c.save();c.translate(x,y);p.setStyle(Paint.Style.FILL);p.setShader(shader);p.setAlpha(global);
        if(radius>0)c.drawRoundRect(0,0,w,height,radius,radius,p);else c.drawRect(0,0,w,height,p);
        p.setShader(null);c.restore();
    }
    void shadow(boolean on){if(on)letters.setShadowLayer(4,0,1.5f,0x90000000);else letters.clearShadowLayer();}
    float measure(String value,float size,Typeface face){
        letters.setTextSize(size);letters.setTypeface(face);return letters.measureText(value);
    }
    void text(String value,float x,float base,float size,int color,Typeface face){
        if(value==null||value.isEmpty())return;
        letters.setTextSize(size);letters.setTypeface(face);letters.setColor(alpha(color));
        c.drawText(value,x,base,letters);
    }
    void center(String s,float x,float y,float size,int color,Typeface face){text(s,x-measure(s,size,face)/2,y,size,color,face);}
    void right(String s,float x,float y,float size,int color,Typeface face){text(s,x-measure(s,size,face),y,size,color,face);}
    String fit(String value,float width,float size,Typeface face){
        if(value==null)return "";
        if(measure(value,size,face)<=width)return value;
        String key=size+"|"+width+"|"+face.hashCode()+"|"+value;
        String existing=trim.get(key);if(existing!=null)return existing;
        int end=letters.breakText(value,true,Math.max(0,width-letters.measureText("…")),null);
        String part=value.substring(0,end);
        int cut=part.lastIndexOf(' ');
        if(cut>part.length()*.68f&&part.length()-cut<12)part=part.substring(0,cut);
        String result=part.trim()+"…";trim.put(key,result);return result;
    }
    float paragraph(String value,float x,float y,float width,float size,int color,Typeface face,int limit,float line){
        if(value==null||value.isEmpty())return y;
        letters.setTypeface(face);letters.setTextSize(size);
        String s=value.trim();
        for(int i=0;i<limit&&!s.isEmpty();i++){
            int n=letters.breakText(s,true,width,null),nl=s.indexOf('\n');
            boolean newline=nl>=0&&nl<n;
            if(newline)n=nl;else if(n<s.length()&&s.lastIndexOf(' ',n)>0)n=s.lastIndexOf(' ',n);
            if(i==limit-1){text(fit(s.replace('\n',' '),width,size,face),x,y,size,color,face);return y+line;}
            text(s.substring(0,n),x,y,size,color,face);
            y+=line;s=s.substring(Math.min(s.length(),n+(newline?1:0)));
            if(!newline)s=s.trim();
        }
        return y;
    }
    void cover(Bitmap b,float x,float y,float w,float height,int opacity,float horizontal,float vertical){
        if(b==null||opacity==0)return;
        float scale=Math.max(w/b.getWidth(),height/b.getHeight());
        float bw=b.getWidth()*scale,bh=b.getHeight()*scale;
        float sx=x-(bw-w)*horizontal,sy=y-(bh-height)*vertical;
        rect.set(sx,sy,sx+bw,sy+bh);
        p.setStyle(Paint.Style.FILL);p.setShader(null);p.setAlpha(opacity*global/255);
        c.drawBitmap(b,null,rect,p);p.setAlpha(255);
    }
    void contain(Bitmap b,float cx,float cy,float w,float height){
        float scale=Math.min(w/b.getWidth(),height/b.getHeight());
        float rx=b.getWidth()*scale*.5f,ry=b.getHeight()*scale*.5f;
        rect.set(cx-rx,cy-ry,cx+rx,cy+ry);p.setShader(null);p.setAlpha(global);
        c.drawBitmap(b,null,rect,p);
    }
    // Draw landscape artwork and banners in a single pass. Keep the shader
    // immutable while scrolling so HWUI can reuse it at each frame.
    void banner(Bitmap b,float x,float y,float w,float ht,float radius){
        BitmapShader shader=tiles.get(b);
        if(shader==null){
            shader=new BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            tiles.put(b,shader);
        }
        float scale=Math.max(w/b.getWidth(),ht/b.getHeight());
        float left=(b.getWidth()-w/scale)*.5f,top=(b.getHeight()-ht/scale)*.47f;
        c.save();c.translate(x-left*scale,y-top*scale);c.scale(scale,scale);
        paint(0xffffffff);p.setShader(shader);
        c.drawRoundRect(left,top,left+w/scale,top+ht/scale,radius/scale,radius/scale,p);
        p.setShader(null);c.restore();
    }
    boolean scenic;
    void toggle(float x,float y,boolean value,boolean focused){
        box(x,y-12,44,24,12,value?(focused?0xff2d5177:accent):(focused?0x4a07131f:0x48d2e1f6));
        disc(x+(value?32:12),y,8.5f,value?(focused?WHITE:INK):(focused?INK:WHITE));
    }
    void chevron(float x,float y,int col){
        stroke(x-3,y-6,x+3,y,2.2f,col);stroke(x+3,y,x-3,y+6,2.2f,col);
    }
    void glass(float x,float y,float w,float ht,float r,boolean strong){
        c.save();clip(x,y,w,ht,r);
        Bitmap blur=scenic?h.wallpapers.frost:mist;
        if(blur!=null)cover(blur,0,0,1280,720,scenic?210:157,.5f,.5f);
        box(x,y,w,ht,r,strong?0xbf0b1420:0x720c1624);
        gradient(x,y,w,ht,strong?0x19f2f9ff:0x31fbfdff,0x08dfeeff,false);c.restore();
        outline(x+.65f,y+.65f,w-1.3f,ht-1.3f,r,1.2f,strong?0x32ffffff:0x47ffffff);
    }
    float ease(float current,float target,float speed){return ease(current,target,speed,.3f);}
    float ease(float current,float target,float speed,float threshold){
        if(h.reduceMotion||Math.abs(current-target)<threshold)return target;
        more=true;
        return current+(target-current)*(float)(1-Math.exp(-Math.max(.1f,dt)/speed));
    }
    float phase(long start,float duration){
        if(h.reduceMotion||start==0)return 1;
        float t=Math.min(1f,Math.max(0f,(now-start)/duration));
        if(t<1)more=true;
        return 1-(1-t)*(1-t)*(1-t);
    }
    void shaded(){
        gradient(0,0,1280,207,0x9e05070e,0x0005070e,false);
        gradient(0,0,890,720,0xe9060910,0x00060910,true);
        gradient(0,190,1280,350,0x00050609,BG,false);
        box(0,540,1280,180,0,BG);
    }
    // Full-size scene on hub pages. Panels sample a matching blur prepared on the wallpaper worker.
    void softBackground(){
        scenic=true;
        Wallpapers g=h.wallpapers;g.request();
        Bitmap b=g.shown==g.index?g.image:g.small(g.index);
        if(b!=null)cover(b,0,0,1280,720,255,.5f,.5f);
        else gradient(0,0,1280,720,0xff1c3653,0xff071121,false);
        gradient(0,0,1280,720,0xb0060d1d,0x300a1427,true);
        gradient(0,0,1280,720,0x49070d19,0xc9060a12,false);
    }
    void scene(Title t,boolean detailed){
        if((simplePage()||h.page==SEARCH)&&!detailed&&h.web==null){
            softBackground();return;
        }
        if(!detailed&&h.page==FOR_YOU&&h.wallpapers.onHome){
            scenic=true;photo(0,0,1280,720,0,true);shaded();return;
        }
        if(focusTitle!=t){
            focusTitle=t;featureStart=now;removeCallbacks(checkArtwork);
            if(backdrop!=null&&painted!=t)postDelayed(checkArtwork,570);
        }
        Bitmap candidate=t==null?null:images.get(t,Artwork.HERO);
        if(candidate==null&&backdrop!=null&&(t==null||painted!=t&&now-featureStart>530)){
            backdrop=prior=mist=null;painted=null;
        }
        if(candidate!=null&&candidate!=backdrop){
            removeCallbacks(checkArtwork);
            prior=backdrop;backdrop=candidate;painted=t;artStart=now;
            mist=Bitmap.createScaledBitmap(candidate,32,18,true);
        }
        if(backdrop==null){
            if(t==null&&!detailed&&h.page==FOR_YOU){
                h.wallpapers.request();photo(0,0,1280,720,0,true);shaded();return;
            }
            softBackground();
        }else{
            float a=prior==null?1:phase(artStart,280);
            float top=detailed?0:-Math.min(scroll*.045f,24);
            box(0,top+549,1280,172-top,0,BG);
            if(a<1)cover(prior,0,top,1280,550,255,.5f,.45f);
            else prior=null;
            cover(backdrop,0,top,1280,550,(int)(a*255),.5f,.45f);
        }
        if(detailed){
            gradient(0,0,940,550,0xd5060911,0x00060910,true);
        }else if(backdrop==null)shaded();
    }
    void brand(int origin,String provider,float x,float y,float scale){
        c.save();c.translate(x,y);c.scale(scale,scale);
        if(origin==Title.VIDEO){
            box(0,-18,35,24,6,WHITE);
            path.rewind();path.moveTo(14,-12);path.lineTo(24,-6);path.lineTo(14,0);path.close();paint(INK);c.drawPath(path,p);
            text("YouTube",41,3,24,WHITE,bold);
        }else if(origin==Title.PLEX){
            // A single font run keeps the x at the same weight as the other letters.
            text("Plex",0,0,26,WHITE,medium);
        }else text(provider,0,0,22,WHITE,bold);
        c.restore();
    }
    void portrait(float x,float y,float r,boolean focused){
        if(focused){disc(x,y,r+5,accent);disc(x,y,r+2,0xff131922);}
        disc(x,y,r,0xff172338);
        if(h.accounts.photo!=null){
            c.save();clip(x-r,y-r,2*r,2*r,r);cover(h.accounts.photo,x-r,y-r,2*r,2*r,255,.5f,.5f);c.restore();
        }else if(h.accounts.linked()){
            String name=h.accounts.name.trim();
            center(name.substring(0,name.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT),x,y+r*.34f,r*.94f,WHITE,medium);
        }else{
            disc(x,y-r*.26f,r*.29f,WHITE);
            box(x-r*.53f,y+r*.12f,r*1.06f,r*.45f,r*.22f,WHITE);
        }
        outline(x-r,y-r,r*2,r*2,r,1,0x35ffffff);
    }
    void tab(String title,float x,float cy,float w,boolean current,boolean focus,boolean search){
        if(focus)box(x-w/2,cy-28,w,56,28,accent);
        else if(current)box(x-16,cy+21,32,3.6f,2,accent);
        tabText(title,x,cy,focus,current,search);
    }
    void tabText(String title,float x,float cy,boolean focused,boolean current,boolean search){
        int color=focused?INK:current?WHITE:0xffe0e7f0;
        shadow(!focused);
        if(search){
            float gx=x-40;
            outline(gx-10,cy-11,17,17,9,2.3f,color);
            stroke(gx+4.6f,cy+3.4f,gx+11,cy+10,2.4f,color);
        }
        center(title,x+(search?16:0),cy+7.4f,21.5f,color,medium);
        shadow(false);
    }
    void tabHeader(){
        boolean active=h.row==0&&(h.page!=SEARCH||h.finder.area==Finder.NAV);
        float cy=70;
        int target=h.nav==PROFILE?h.page:h.nav;
        tabX=ease(tabX,h.tabs.middle(target),43);tabW=ease(tabW,WIDTH[target],43);
        if(active&&h.nav!=PROFILE){
            box(tabX-tabW/2,cy-28,tabW,56,28,accent);
        }else{
            box(h.tabs.middle(h.page)-16,cy+21,32,3.6f,2,accent);
        }
        for(int i=SEARCH;i<PROFILE;i++){
            if(!h.tabs.visible(i))continue;
            float x=h.tabs.middle(i);
            boolean focus=active&&h.nav!=PROFILE&&Math.abs(x-tabX)<tabW*.49f;
            tabText(TABS[i],x,cy,focus,i==h.page,i==SEARCH);
        }
        if(h.showClock){shadow(true);right(clockTime(),1115,cy+7.4f,21,WHITE,medium);shadow(false);}
        portrait(h.tabs.middle(PROFILE),cy,28,active&&h.nav==PROFILE);
    }
    String blurb(Title t){
        String s=t.tagline;
        if(s.length()<12||s.length()>90)s=t.summary;
        if(s.isEmpty())s=t.sub;
        int end=s.indexOf(". ");
        if(end>26)s=s.substring(0,end+1);
        return s;
    }
    void lead(Title t,boolean focused){
        float v=phase(featureStart,265);
        float d=compact;
        float dy=-d*61;
        c.save();c.translate(0,dy+(1-v)*10);
        int old=global;
        global=(int)(old*(.62f+.38f*v));
        shadow(true);
        String title=t==null?"For you":t.title;
        if(t!=null)brand(t.origin,t.provider,83,212,.92f);
        int font=49;
        while(font>35&&measure(title,font,light)>831)font-=2;
        text(fit(title,855,font,light),80,276,font,WHITE,light);
        String description=t==null?(h.lib.busy||h.discover.busy?"Finding something to watch…":
            h.lib.linked()?"Browse your apps or refresh your services":"Choose an app or connect your library"):blurb(t);
        if(focused){
            shadow(false);
            box(82,295,176,52,26,accent);
            center("More details",170,328,19.5f,INK,medium);
            shadow(true);
            if(t!=null)text(fit(t.sub,639,19,regular),278,328,19,WHITE,regular);
        }else text(fit(description,936,21,regular),82,320,21,0xffedf1f8,regular);
        global=old;shadow(false);
        int n=h.catalog.features.size();
        if(n>1&&h.row<=0){
            for(int i=0;i<n;i++){
                float x=1180-21*(n-1-i);
                disc(x,313,i==h.hero?5.3f:4.8f,i==h.hero?WHITE:0x72ffffff);
            }
        }
        c.restore();
    }
    void triangle(float x,float y,float size,int color){
        path.rewind();path.moveTo(x,y-size);path.lineTo(x+size*1.6f,y);path.lineTo(x,y+size);path.close();paint(color);c.drawPath(path,p);
    }
    Bitmap iPlayerTile;
    void iplayer(float x,float y,float w,float ht,float r){
        if(iPlayerTile==null){
            iPlayerTile=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);
            Canvas real=c;int before=global;
            c=new Canvas(iPlayerTile);global=255;
            drawBBC(0,0,320,180,0);
            c=real;global=before;iPlayerTile.setHasAlpha(false);
        }
        banner(iPlayerTile,x,y,w,ht,r);
    }
    void drawBBC(float x,float y,float w,float ht,float r){
        c.save();clip(x,y,w,ht,r);
        gradient(x,y,w,ht,0xff21212c,0xff08080a,false);
        c.translate(x,y);c.scale(w/160,ht/90);
        for(int i=0;i<3;i++){
            box(52+i*19,17,17,17,.25f,0xfffafafa);
            center(i==2?"C":"B",60.5f+i*19,30.7f,14.6f,0xff101016,bold);
        }
        int pink=0xffff517d;
        path.rewind();path.moveTo(28,40);path.lineTo(48,52);path.lineTo(28,64);
        path.lineTo(28,57);path.lineTo(37,52);path.lineTo(28,47);path.close();paint(pink);c.drawPath(path,p);
        text("iPlayer",52,61,26,pink,bold);c.restore();
    }
    void appImage(Title item,float x,float y,float w,float ht,float radius){
        Home.App a=h.all.get(item.id);if(a==null)return;
        if(item.id.equals(BBC)){iplayer(x,y,w,ht,radius);return;}
        Drawable img=a.banner!=null?a.banner:a.icon;
        if(img instanceof BitmapDrawable&&img.getIntrinsicWidth()>img.getIntrinsicHeight()*1.33f){
            Bitmap b=((BitmapDrawable)img).getBitmap();
            if(b!=null){
                if(b.hasAlpha())box(x,y,w,ht,radius,0xff182231);
                banner(b,x,y,w,ht,radius);return;
            }
        }
        c.save();clip(x,y,w,ht,radius);
        box(x,y,w,ht,0,0xff182231);
        if(img!=null&&img.getIntrinsicWidth()>img.getIntrinsicHeight()*1.33f){
            img.setBounds(Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+ht));
            img.setAlpha(global);img.draw(c);
        }else{
            gradient(x,y,w,ht,0xff334459,0xff1d2735,false);
            if(img!=null){
                float d=ht*.59f;
                img.setBounds(Math.round(x+(w-d)/2),Math.round(y+ht*.075f),Math.round(x+(w+d)/2),Math.round(y+ht*.075f+d));
                img.setAlpha(global);img.draw(c);
            }
            center(fit(a.name,w-12,14,medium),x+w/2,y+ht-ht*.095f,14,WHITE,medium);
        }
        c.restore();
    }
    void label(Title t,float x,float y,float w,float ht,float radius){
        String name=t.title;
        Bitmap logo=images.get(t,Artwork.LOGO);
        if(logo!=null&&logo.getWidth()>logo.getHeight()*.92f&&!t.episode){
            gradient(x,y+ht*.32f,w,ht*.68f,0x00000000,0x95000000,false,radius);
            contain(logo,x+w*.5f,y+ht*.724f,w*.78f,ht*.42f);
            return;
        }
        gradient(x,y+ht*.32f,w,ht*.68f,0x00000000,0xe0080b13,false,radius);
        shadow(true);
        if(t.kind.equals("clip")){
            disc(x+27,y+27,16,0xb809101a);triangle(x+23,y+27,7,WHITE);
            text(fit(t.title,w-30,18,medium),x+15,y+ht-37,18,WHITE,medium);
            text(fit(t.sub,w-30,15,medium),x+15,y+ht-15,15,0xffcedeeb,regular);
        }else if(t.origin==Title.VIDEO){
            float icon=x+w-(h.catalog.saved.containsKey(t.key())?72:39);
            box(icon,y+10,28,19,5,0xfff51621);triangle(icon+11,y+19.5f,5,0xffffffff);
            paragraph(name,x+13,y+ht-35,w-26,16.5f,WHITE,medium,2,20);
        }else if(t.origin==Title.GUIDE){
            String info=Title.words(t.season,t.provider);
            text(fit(info,w-22,13,medium),x+12,y+ht-34,13,0xffd3e0f4,medium);
            text(fit(name,w-24,17,medium),x+12,y+ht-12,17,WHITE,medium);
        }else if(t.episode){
            text(fit(name,w-24,19,medium),x+12,y+ht-35,19,WHITE,medium);
            text(fit(t.season,w-24,14,medium),x+12,y+ht-15,14,MUTED,medium);
        }else{
            float type=Math.min(27,w*.103f);
            while(type>17&&measure(name,type,bold)>w-26)type-=1;
            if(measure(name,type,bold)<=w-22)center(name,x+w/2,y+ht-21,type,WHITE,bold);
            else{
                int mid=name.lastIndexOf(' ',name.length()/2+3);
                if(mid<2)mid=name.indexOf(' ',name.length()/2);
                if(mid>1){
                    center(fit(name.substring(0,mid),w-20,18,medium),x+w/2,y+ht-37,18,WHITE,medium);
                    center(fit(name.substring(mid+1),w-20,18,medium),x+w/2,y+ht-15,18,WHITE,medium);
                }else center(fit(name,w-25,18,medium),x+w/2,y+ht-19,18,WHITE,medium);
            }
        }
        shadow(false);
    }
    void channel(Title t,float x,float y,float w,float ht,float radius){
        int base=colors[(t.id.hashCode()&Integer.MAX_VALUE)%colors.length];
        gradient(x,y,w,ht,t.origin==Title.CHANNEL?base:0xff4d2030,0xff131a24,true,radius);
        float cx=x+w*.5f,cy=y+ht*.39f,d=ht*.55f;
        if(t.origin==Title.CHANNEL){
            Bitmap avatar=images.channelImage(t,true);
            if(avatar==null){
                disc(cx,cy,d*.5f,0x34ffffff);
                if(!t.title.isEmpty())center(t.title.substring(0,t.title.offsetByCodePoints(0,1)),cx,cy+9,28,WHITE,medium);
            }else{
                banner(avatar,cx-d/2,cy-d/2,d,d,d/2);
            }
        }else if(t.id.equals("youtube-channels")){
            for(int i=0;i<2;i++)for(int j=0;j<2;j++)box(cx-20+i*22,cy-20+j*22,18,18,5,WHITE);
        }else{
            box(cx-31,cy-21,62,42,11,0xfff51621);triangle(cx-7,cy,10,WHITE);
        }
        center(fit(t.title,w-20,16.5f,medium),cx,y+ht-13,16.5f,WHITE,medium);
    }
    void gear(float x,float y,float r,int col){
        c.save();c.translate(x,y);c.scale(r/14,r/14);
        outline(-10,-10,20,20,10,2.6f,col);
        for(int i=0;i<8;i++){box(-2.4f,-13.4f,4.8f,4.5f,1,col);c.rotate(45);}
        outline(-3.6f,-3.6f,7.2f,7.2f,4,1.8f,col);c.restore();
    }
    void glyph(String id,float x,float y,int col){
        c.save();c.translate(x,y);
        switch(id){
            case "add":stroke(-8,0,8,0,2.3f,col);stroke(0,-8,0,8,2.3f,col);break;
            case "hide":outline(-10,-10,20,20,10,2,col);stroke(-5,0,5,0,2,col);break;
            case "move":
                stroke(0,-11,0,11,2,col);
                for(int dir:new int[]{-1,1}){stroke(-5,6*dir,0,11*dir,2,col);stroke(5,6*dir,0,11*dir,2,col);}break;
            case "visible":
                path.rewind();path.moveTo(-14,0);path.quadTo(0,-19,14,0);path.quadTo(0,19,-14,0);
                path.close();paint(col);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);c.drawPath(path,p);disc(0,0,4,col);break;
            case "search-apps": searchIcon(0,-1,col);break;
            case "entertainment":
                outline(-14,-10,28,20,4,2.3f,col);triangle(-3,0,5,col);break;
            case "audio":
                disc(-6.5f,7,5.4f,col);disc(8.5f,4,5.4f,col);
                box(-4.3f,-9,3,16,1,col);box(10.7f,-12,3,16,1,col);
                stroke(-3,-7.5f,12,-10.5f,4,col);break;
            case "guide":
                outline(-14,-8,28,18,3.5f,2.3f,col);
                stroke(-6,-14,0,-8,2,col);stroke(6,-14,0,-8,2,col);
                box(-9,12,18,2,1,col);disc(0,1,3.6f,col);break;
            case "services":
                for(int i=0;i<4;i++)box(-11+i%2*13,-11+i/2*13,9,9,2.5f,col);break;
            case "appearance":
                for(int i=0;i<3;i++){
                    float cy=-9+i*9,cx=i==1?5:-5;
                    stroke(-12,cy,cx-3,cy,2,col);stroke(cx+3,cy,12,cy,2,col);
                    outline(cx-3,cy-3,6,6,3,2,col);
                }
                break;
            case "manage":case "settings":gear(0,0,13.3f,col);break;
            case "edit":case "like":
                path.rewind();
                for(int i=0;i<10;i++){
                    double a=i*Math.PI/5-Math.PI/2;float r=(i%2==0?13:6.4f);
                    float xx=(float)Math.cos(a)*r,yy=(float)Math.sin(a)*r;
                    if(i==0)path.moveTo(xx,yy);else path.lineTo(xx,yy);
                }
                path.close();paint(col);c.drawPath(path,p);break;
            case "privacy":
                outline(-7,-13,14,17,7,2.6f,col);box(-11,-4,22,17,3,col);break;
            case "info":
                outline(-12,-12,24,24,12,2.4f,col);disc(0,-5,1.7f,col);box(-1.4f,-1,2.8f,8,1,col);break;
        }
        c.restore();
    }
    void card(Title t,float x,float y,float w,float ht,boolean focus,float z,int style){
        float radius=t.origin==Title.SHORTCUT&&style==Rail.COMMANDS?ht/2:t.origin==Title.APP?15:14;
        c.save();
        if(focus){
            float scale=1+Math.min(.05f,8f/w)*z;
            c.scale(scale,scale,x+w*.5f,y+ht*.5f);
            box(x-8,y-6,w+16,ht+16,radius+7,0x3a000000);
            outline(x-6,y-6,w+12,ht+12,radius+6,3,0x33d8eaff);
            outline(x-3.5f,y-3.5f,w+7,ht+7,radius+3.4f,3.5f,accent);
        }
        if(t.origin==Title.APP){
            appImage(t,x,y,w,ht,radius);
            gradient(x,y,w,ht,0x14ffffff,0x00ffffff,false,radius);
            outline(x+.7f,y+.7f,w-1.4f,ht-1.4f,radius,1.4f,0x38ffffff);
        }
        else if(t.origin==Title.CHANNEL||t.origin==Title.SHORTCUT&&t.id.startsWith("youtube-"))channel(t,x,y,w,ht,radius);
        else if(t.origin==Title.SHORTCUT){
            if(focus)box(x,y,w,ht,radius,accent);else glass(x,y,w,ht,radius,false);
            int fg=focus?INK:WHITE;
            boolean icon=t.id.equals("search-apps")||t.id.equals("edit")||t.id.equals("manage")||t.id.equals("visible");
            String label=fit(t.title,w-(icon?72:32),19.5f,medium);
            float cx=x+w/2;
            if(icon)glyph(t.id,cx-(measure(label,19.5f,medium)+14)*.5f,y+ht*.5f,fg);
            center(label,cx+(icon?21:0),y+ht*.5f+6.7f,19.5f,fg,medium);
        }else{
            Bitmap b=images.get(t,Artwork.CARD);
            if(b!=null){
                if(b.getWidth()<b.getHeight()){
                    c.save();clip(x,y,w,ht,radius);
                    gradient(x,y,w,ht,0xff203646,0xff111924,true);
                    contain(b,x+w*.66f,y+ht*.52f,w,ht*1.42f);
                    c.restore();
                }else banner(b,x,y,w,ht,radius);
            }else{
                int base=colors[(t.id.hashCode()&Integer.MAX_VALUE)%colors.length];
                gradient(x,y,w,ht,base,0xff121a28,true,radius);
            }
            label(t,x,y,w,ht,radius);
            if(t.progress>0){
                box(x+12,y+ht-7,w-24,3,1.5f,0x65ffffff);
                box(x+12,y+ht-7,Math.max(3,(w-24)*t.progress),3,1.5f,accent);
            }
            if(h.catalog.saved.containsKey(t.key())){
                disc(x+w-20,y+19,12,0xc5131720);check(x+w-20,y+19,6,WHITE);
            }
        }
        outline(x+.5f,y+.5f,w-1,ht-1,radius,.8f,0x17ffffff);
        c.restore();
    }
    void check(float x,float y,float d,int col){
        stroke(x-d,y,x-d*.25f,y+d*.65f,2.2f,col);stroke(x-d*.25f,y+d*.65f,x+d,y-d*.67f,2.2f,col);
    }
    float railOffset(int pos,int n,float step){
        int shown=Math.max(1,(int)((1198+18)/step));
        return Math.min(pos,Math.max(0,n-shown))*step;
    }
    void rail(Rail r,float y,boolean focused,float alpha){
        float w=width(r),ht=height(r),pitch=step(r);
        float target=railOffset(r.pos,r.list.size(),pitch);
        r.track=ease(r.track,target,59);
        int old=global;global=(int)(global*alpha);
        if(!r.name.isEmpty()&&!(h.page==APPS&&r.style==Rail.GRID)){
            float font=20.5f;
            shadow(true);
            text(fit(r.name,845,font,medium),82,y,font,focused?WHITE:0xffedf0f5,medium);
            if(focused&&r.item()!=null){
                String info="";
                if(r.style==Rail.GRID)info=r.item().title;
                else if(r.style==Rail.CHANNELS&&r.item().origin==Title.CHANNEL)info=(r.pos-1)+" / "+h.tube.subscriptions.size();
                else if(r.style!=Rail.COMMANDS&&r.list.size()>5)info=(r.pos+1)+" / "+r.list.size();
                right(fit(info,230,17.5f,medium),1196,y,17.5f,MUTED,medium);
            }
            shadow(false);
        }
        float top=y+20;
        int start=Math.max(0,(int)((r.track-80)/pitch)),end=Math.min(r.list.size(),(int)((r.track+1210)/pitch)+1);
        for(int i=start;i<end;i++){
            if(focused&&i==r.pos)continue;
            float x=82+i*pitch-r.track;
            if(x+w<0||x>1280)continue;
            card(r.list.get(i),x,top,w,ht,false,0,r.style);
        }
        if(focused&&r.item()!=null){
            float x=82+r.pos*pitch-r.track;
            card(r.item(),x,top,w,ht,true,phase(focusAt,185),r.style);
            if(r.style==Rail.APPS)center(fit(r.item().title,w+18,17,medium),x+w*.5f,top+ht+34,17,WHITE,medium);
        }
        if(r.track>5)gradient(0,top-10,55,ht+20,0xe4050609,0x00050609,true);
        global=old;
    }
    void shelves(){
        boolean grid=h.page==APPS&&!h.catalog.rails.isEmpty()&&h.catalog.rails.get(0).apps();
        boolean library=h.page==LIBRARY&&!h.catalog.rails.isEmpty();
        if(library){
            Rail r=h.rail();
            String sub="Your watchlist, likes and unfinished titles in one place.";
            if(r!=null&&r.item()!=null)sub=Title.words(r.item().title,r.item().sub);
            shadow(true);text("Your library",82,164,30,WHITE,medium);
            text(fit(sub,1110,19,regular),82,199,19,0xffe3ecf8,regular);shadow(false);
            c.save();c.clipRect(0,212,1280,720);
        }
        if(grid){
            shadow(true);
            text("Your apps",82,166,30,WHITE,medium);
            Rail active=h.rail();
            if(active!=null&&active.apps()&&active.item()!=null)
                right(fit(active.item().title,630,20,medium),1198,165,20,WHITE,medium);
            shadow(false);
            c.save();c.clipRect(0,175,1280,720);
        }
        float y=top()-scroll;
        float entrance=phase(pageStart,280);
        y+=12*(1-entrance);
        for(int i=0;i<h.catalog.rails.size();i++){
            Rail r=h.catalog.rails.get(i);
            float ht=extent(r);
            if(y>697&&h.row!=i+1)break;
            boolean active=h.row==i+1;
            float at=active||simplePage()?1f:Math.max(0,Math.min(1,(y-290)/47));
            if(simplePage()&&y<top()-8&&!active)at=Math.min(at,Math.max(0,(y-top()+50)/42));
            if(y+ht>=0&&at>.02f)rail(r,y,active,at*(.69f+.31f*entrance));
            y+=ht;
        }
        if(grid||library)c.restore();
    }
    // A 24-unit icon box and the measured label are centred as a single group.
    // Selection affects the material only. The button and its neighbours never move.
    void detailAction(int id,String label,float x,float y,float w,boolean checked,boolean focus){
        final float diameter=60,cy=y+diameter/2;
        if(focus){
            box(x-3,y-3,w+6,diameter+6,33,0x2adcefff);
            box(x,y,w,diameter,30,accent);
            outline(x+.6f,y+.6f,w-1.2f,diameter-1.2f,30,1.2f,0xb9ffffff);
        }else glass(x,y,w,diameter,30,false);
        int color=focus?INK:WHITE;
        float textWidth=measure(label,20,medium);
        float cx=x+w*.5f-(label.isEmpty()?0:(textWidth+12)*.5f);
        if(id==0)triangle(cx-6,cy,9.5f,color);
        else if(id==1){if(checked)check(cx,cy,9,color);else glyph("add",cx,cy,color);}
        else if(id==2){
            path.rewind();path.moveTo(cx,cy+9);
            path.cubicTo(cx-2.5f,cy+6.8f,cx-10.2f,cy+1.2f,cx-10.2f,cy-3.3f);
            path.cubicTo(cx-10.2f,cy-9,cx-4,cy-11,cx,cy-6.6f);
            path.cubicTo(cx+4,cy-11,cx+10.2f,cy-9,cx+10.2f,cy-3.3f);
            path.cubicTo(cx+10.2f,cy+1.2f,cx+2.5f,cy+6.8f,cx,cy+9);path.close();
            paint(checked?(focus?0xffa91c4d:0xffffa4bc):color);
            if(!checked){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setStrokeJoin(Paint.Join.ROUND);}
            c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
        }else if(id==3){
            outline(cx-11,cy-8.5f,22,17,4.2f,2,color);
            triangle(cx-2.5f,cy,4.5f,color);
        }else for(int j=-1;j<=1;j++)disc(cx+j*8,cy,2.2f,color);
        if(!label.isEmpty())text(label,cx+24,cy+7,20,color,medium);
    }
    void detail(Title t){
        Details d=h.details;
        float entrance=phase(detailStart,270);
        float target=d.row==0?0:326+Math.max(0,d.row-2)*218;
        detailScroll=ease(detailScroll,target,64);
        float amount=Math.min(1,detailScroll/326);
        int old=global;
        if(amount>0)box(0,0,1280,720,0,((int)(amount*155)<<24)|0x050b14);
        if(amount<1){
            c.save();c.translate(0,13*(1-entrance)-amount*138);
            global=(int)(old*(1-amount));
            shadow(true);brand(t.origin,t.provider,82,84,.98f);
            int size=52;while(size>32&&measure(t.title,size,light)>896)size-=2;
            text(fit(t.title,906,size,light),79,154,size,WHITE,light);
            String sub=t.sub;
            if(t.origin==Title.GUIDE)sub=Title.words(t.sub,"TVmaze");
            if(t.origin==Title.VIDEO)sub=Title.words("YouTube",t.feed);
            text(fit(sub,900,18,medium),82,197,18,0xffd9e1ec,medium);
            String summary=t.summary.isEmpty()?t.tagline:t.summary;
            boolean cast=!d.info.cast.isEmpty();
            paragraph(summary,82,241,742,20,0xffeff3f9,regular,cast?3:4,27);
            if(cast)text(fit("Starring   "+d.info.cast,760,17,medium),82,339,17,0xffd1dae7,medium);
            shadow(false);
            boolean saved=h.catalog.saved.containsKey(t.key()),liked=h.catalog.likes.containsKey(t.key());
            String[] actions={h.watchText(t),saved?"On watchlist":"Watchlist",liked?"Liked":"Like",
                t.origin==Title.VIDEO?"More videos":"Trailer",""};
            float bx=82;
            for(int i=0;i<actions.length;i++){
                String longest=i==1?"On watchlist":i==2?"Liked":actions[i];
                float w=i==4?60:Math.round(measure(longest,20,medium))+84;
                detailAction(i,actions[i],bx,373,w,i==1?saved:i==2&&liked,d.row==0&&d.button==i);
                bx+=w+16;
            }
            if(t.progress>0){
                box(83,454,284,4,2,0x50ffffff);box(83,454,284*t.progress,4,2,accent);
                text(Title.time((int)Math.ceil(t.runtime*(1-t.progress)))+" left",382,461,16,MUTED,regular);
            }
            global=old;c.restore();
        }
        if(amount>0){
            global=(int)(old*amount);
            Title current=d.target();
            text(fit(t.title,1070,34,medium),82,73,34,WHITE,medium);
            String sub=current!=null?Title.words(current.title,current.sub):"";
            text(fit(sub,1100,19,regular),82,113,19,0xffdce5f3,regular);
            global=old;
        }
        c.save();c.clipRect(0,133,1280,720);
        for(int i=0;i<d.rows.size();i++){
            float y=505+i*218-detailScroll;
            if(y<94||y>701)continue;
            rail(d.rows.get(i),y,d.row==i+1,Math.min(1,(y-94)/70));
        }
        c.restore();
    }
    void searchIcon(float x,float y,int col){
        outline(x-10,y-10,18,18,10,2.5f,col);
        stroke(x+6,y+6,x+14,y+14,2.6f,col);
    }
    void keySymbol(String key,float x,float y,int col,boolean shift){
        if(key.equals("search")){
            c.save();c.translate(x,y);c.scale(.8f,.8f);searchIcon(-1,-1,col);c.restore();
        }else if(key.equals("left")||key.equals("right")){
            c.save();c.translate(x,y);if(key.equals("left"))c.scale(-1,1);
            triangle(-4,0,7,col);c.restore();
        }else if(key.equals("space")){
            stroke(x-10,y+4,x+10,y+4,1.8f,col);stroke(x-10,y+4,x-10,y,1.8f,col);stroke(x+10,y+4,x+10,y,1.8f,col);
        }else if(key.equals("delete")){
            path.rewind();path.moveTo(x-12,y);path.lineTo(x-5,y-8);path.lineTo(x+10,y-8);
            path.lineTo(x+10,y+8);path.lineTo(x-5,y+8);path.close();
            paint(col);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);c.drawPath(path,p);
            stroke(x-2,y-3,x+4,y+3,1.7f,col);stroke(x-2,y+3,x+4,y-3,1.7f,col);
        }else if(key.equals("shift")){
            path.rewind();path.moveTo(x,y-10);path.lineTo(x+10,y);path.lineTo(x+5,y);path.lineTo(x+5,y+8);
            path.lineTo(x-5,y+8);path.lineTo(x-5,y);path.lineTo(x-10,y);path.close();
            paint(col);if(!shift){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);}c.drawPath(path,p);
        }else{
            float size=key.length()==1?25:14;
            center(key,x,y+size*.31f,size,col,regular);
        }
    }
    void keyboard(Finder f){
        TvKeys keys=f.keys;
        c.save();c.translate(0,16*(1-phase(pageStart,255)));
        glass(352,395,576,351,25,true);
        box(364,403,552,59,19,0x1ca3bbd9);
        if(f.appOnly){
            searchIcon(398,431,WHITE);text("Search apps",428,439,19,WHITE,medium);
            right(f.list.size()==1?"1 match":f.list.size()+" matches",889,438,16,MUTED,regular);
        }else for(int i=0;i<3;i++){
            boolean focused=f.area==Finder.TOOLS&&f.tool==i;
            float sx=379+i*175;
            if(focused)box(sx,410,169,44,23,accent);
            else if(f.service==i)box(sx,410,169,44,23,0x24d3e3fc);
            center(Finder.SERVICES[i],sx+84.5f,439,18.5f,focused?INK:f.service==i?WHITE:MUTED,medium);
        }
        for(int row=0;row<4;row++)for(int col=0;col<TvKeys.count(row);col++){
            float x=380+TvKeys.start(row,col)*52.7f,y=479+row*57.2f,w=TvKeys.span(row,col)*52.7f-7.3f;
            String label=keys.label(row,col);
            boolean selected=f.area==Finder.KEYS&&keys.row==row&&keys.col==col;
            int color=selected?INK:0xffd2dae5;
            if(selected)box(x-2,y+2,w+4,51,7,0x69000000);
            box(x,y,w,49,5.5f,selected?WHITE:label.equals("search")?0xff3a5069:
                label.length()>1?0xff343d48:0xff292f38);
            keySymbol(label,x+w/2,y+24,color,keys.shift);
            if(row==0&&!keys.symbols)right(TvKeys.NUM[0].substring(col,col+1),x+w-4,y+14,13,selected?0xff4e627b:0xff93a1b1,regular);
        }
        c.restore();
    }
    void search(){
        Finder f=h.finder;
        boolean typing=f.keyboard(),field=f.area==Finder.FIELD;
        float x=82,y=132,w=1116,height=70,base=176;
        if(field)box(x,y,w,height,35,accent);
        else glass(x,y,w,height,35,true);
        if(typing)outline(x+1,y+1,w-2,height-2,34,2.3f,accent);
        int col=field?INK:WHITE,secondary=field?0xff334255:0xffd2dcea;
        searchIcon(121,165,col);
        float start=161;
        if(f.query.isEmpty())text(f.appOnly?"Search your apps":"Search movies, shows, apps and videos",start,base,24,secondary,regular);
        String before=f.query.substring(0,Math.min(f.query.length(),f.keys.cursor));
        float cursor=measure(before,24,regular),shift=Math.max(0,cursor-820);
        c.save();c.clipRect(start-6,y+6,1015,y+height-6);
        if(!f.query.isEmpty())text(f.query,start-shift,base,24,col,regular);
        if(f.area==Finder.KEYS)box(start+cursor-shift-2,base-24,2.3f,30,1,accent);
        c.restore();
        if(!f.appOnly)right(Finder.SERVICES[f.service],1159,base-2,19,secondary,medium);
        boolean recent=!typing&&f.recentCount()>0;
        if(recent){
            float tx=x;
            for(int i=0;i<f.recentCount();i++){
                String term=fit(h.catalog.queries.get(i),153,17,regular);
                float chip=measure(term,17,regular)+52;
                boolean highlight=i==f.recent&&f.area==Finder.RECENT;
                int color=highlight?INK:WHITE;
                if(highlight)box(tx,230,chip,46,23,accent);else glass(tx,230,chip,46,23,false);
                outline(tx+13,245,16,16,8,1.6f,color);
                stroke(tx+21,249,tx+21,253,1.4f,color);stroke(tx+21,253,tx+25,255,1.4f,color);
                text(term,tx+38,259,17,color,regular);tx+=chip+12;
            }
        }
        if(f.list.isEmpty()){
            String msg=f.waiting?"Searching your library…":f.query.isEmpty()?"Find something to watch":"No matches on this TV";
            float at=typing?287:recent?412:349;
            center(msg,640,at,24,WHITE,medium);
            String tip=typing?(f.appOnly?"Try another app name":"Choose Google, YouTube or Spotify above the keyboard"):
                "Select the search field to type";
            center(tip,640,at+39,18,0xffe4eaf5,regular);
        }else{
            Rail r=new Rail(f.appOnly?"Your apps":f.query.isEmpty()?"Suggestions":"On this TV",f.list,
                f.appOnly?Rail.GRID:typing?Rail.SMALL:Rail.WIDE);
            r.pos=f.pos;r.track=f.scroll;
            rail(r,typing?233:recent?347:283,f.area==Finder.RESULTS,1);f.scroll=r.track;
            if(f.area==Finder.RESULTS&&f.current()!=null&&!f.appOnly){
                Title t=f.current();float line=recent?573:522;
                shadow(true);text(fit(t.title,1080,30,medium),82,line,30,WHITE,medium);
                text(fit(Title.words(t.provider,t.sub),1080,19,regular),82,line+36,19,0xffe7edf6,regular);shadow(false);
            }
        }
        if(typing)keyboard(f);
    }
    void googleMark(float x,float y,float size){
        // Text mark for the results provider.
        String name="Google";int[] hues={0xff8cb8ff,0xffff7d73,0xffffcd50,0xff8cb8ff,0xff77c994,0xffff7d73};
        for(int i=0;i<6;i++){String s=name.substring(i,i+1);text(s,x,y,size,hues[i],medium);x+=measure(s,size,medium);}
    }
    void nativeThumb(Bitmap b,GoogleResults.Result r,float x,float y,float w,float ht,float radius){
        c.save();clip(x,y,w,ht,radius);
        gradient(x,y,w,ht,colors[(r.name.hashCode()&Integer.MAX_VALUE)%colors.length],0xff111925,true);
        if(b==null){
            disc(x+w*.95f,y+ht*.97f,ht*.77f,0x10b7dbff);
            disc(x+w*.85f,y+ht*.84f,ht*.46f,0x11e1d4ff);
            if(r.video==null){
                if(w>270){
                    googleMark(x+29,y+62,29);
                    paragraph(r.name,x+29,y+128,w-54,27,WHITE,medium,2,32);
                    text(fit(r.meta,w-58,18,regular),x+29,y+ht-26,18,0xffcad7e9,regular);
                }else{
                    text("G",x+16,y+32,18,0xffd4e2f5,bold);
                    paragraph(r.name,x+16,y+77,w-32,20,WHITE,medium,2,24);
                }
            }else triangle(x+w*.47f,y+ht*.5f,ht*.12f,0xaaedf2ff);
        }else if(r.video==null&&b.getWidth()<b.getHeight()*1.12f)contain(b,x+w/2,y+ht/2,w,ht);
        else cover(b,x,y,w,ht,255,.5f,.47f);
        c.restore();outline(x+.6f,y+.6f,w-1,ht-1,radius,1,0x33ffffff);
    }
    void searchResults(){
        GoogleResults g=h.resultsScreen;
        boolean video=g.mode==GoogleResults.YOUTUBE_RESULTS;
        GoogleResults.Result r=g.focus();
        softBackground();
        shadow(true);
        if(g.channel==null)searchIcon(96,72,WHITE);
        else{
            Bitmap avatar=images.get(g.channel,Artwork.CARD);
            if(avatar!=null)banner(avatar,79,54,37,37,19);
            else{box(80,61,34,23,6,0xfff51621);triangle(93,72,6,WHITE);}
        }
        text(fit(g.query,563,28,medium),130,82,28,WHITE,medium);shadow(false);
        String[] captions={"Google","YouTube","Web results"};
        float px=722;
        if(g.channel!=null)right("Your subscriptions",1195,80,19,MUTED,medium);
        else for(int i=0;i<captions.length;i++){
            boolean focused=g.toolbar&&i==g.tab;
            float bw=i==0?125:i==1?135:174;
            if(focused)box(px,47,bw,52,27,accent);
            else if(i==g.mode)glass(px,47,bw,52,27,false);
            center(captions[i],px+bw/2,80,20,focused?INK:WHITE,medium);px+=bw+12;
        }
        if(g.loading||r==null){
            center(g.loading?(g.channel!=null?"Loading uploads…":"Searching "+captions[g.mode]+"…"):g.error,640,358,26,WHITE,regular);
            if(g.loading){
                float q=(now%1200)/1200f;
                box(445,404,390,4,2,0x44ffffff);box(445+q*310,404,80,4,2,accent);if(!h.reduceMotion)more=true;
            }else center(g.channel!=null?"Press Select to try again or Back to return.":"Select a service above or press Back to edit.",640,406,18,MUTED,regular);
            return;
        }
        int old=global;
        float anim=phase(g.changed,220);
        c.save();c.translate(0,(1-anim)*7);global=(int)(255*(.69f+.31f*anim));
        if(video)brand(Title.VIDEO,"YouTube",83,169,1f);else googleMark(82,170,27);
        float fs=38;
        while(fs>27&&measure(r.name,fs,medium)>722)fs-=1;
        float next=paragraph(r.name,81,224,723,fs,WHITE,medium,2,fs+5);
        text(fit(r.meta,714,19,medium),83,next,19,0xffc0dafa,medium);
        if(!r.summary.isEmpty())paragraph(r.summary,83,next+35,718,19,0xffe6edf7,regular,next>280?2:3,25);
        else if(video){
            triangle(84,next+33,7,accent);
            text("Select to watch on YouTube",108,next+39,18,accent,medium);
        }
        if(!r.attribution.isEmpty())text(fit(r.attribution,617,15,regular),83,398,15,MUTED,regular);
        nativeThumb(g.thumbnail(r),r,842,145,354,236,21);
        if(r.credit!=null){
            String credit=Title.words(r.credit.artist,r.credit.license);
            center(fit(credit,380,13,regular),1019,405,13,MUTED,regular);
        }
        global=old;c.restore();
        text(video?(g.channel!=null?"Latest uploads":"Videos on YouTube"):"Google Knowledge Graph",82,469,19,WHITE,medium);
        if(video)text("Press Menu for channel options",279,469,15,MUTED,regular);
        else if(!g.matched.isEmpty())text(fit("Results for “"+g.matched+"”",735,17,regular),348,469,17,MUTED,regular);
        right((g.position+1)+" / "+g.list.size(),1196,469,16,MUTED,medium);
        float pitch=252,w=232,ht=130;
        g.offset=ease(g.offset,railOffset(g.position,g.list.size(),pitch),52);
        for(int i=0;i<g.list.size();i++){
            float left=82+pitch*i-g.offset,top=491;
            if(left+w<0||left>1280)continue;
            GoogleResults.Result it=g.list.get(i);
            boolean selected=!g.toolbar&&i==g.position;
            if(selected)outline(left-4,top-4,w+8,ht+8,14,3.5f,accent);
            nativeThumb(g.thumbnail(it),it,left,top,w,ht,10);
            text(fit(it.name,w,17,medium),left,650,17,selected?WHITE:0xffdfe5f0,medium);
            text(fit(it.meta,w,14,regular),left,673,14,MUTED,regular);
        }
        if(g.expanded){
            box(0,0,1280,720,0,0xc100050e);
            glass(109,99,1062,523,36,true);
            text(fit(g.creditMode?"Image credits":r.name,905,35,regular),163,176,35,WHITE,regular);
            text(fit(g.creditMode?"Wikimedia Commons":r.meta,663,19,medium),164,213,19,accent,medium);
            float ww=g.sourceQR==null?912:636;
            if(g.creditMode&&r.credit!=null){
                SourceArt.Credit cr=r.credit;
                paragraph(cr.file.replace('_',' '),164,265,ww,20,WHITE,medium,2,25);
                paragraph(cr.artist,164,331,ww,19,WHITE,regular,3,23);
                text(cr.license,164,416,19,accent,medium);
                paragraph(cr.licenseUrl,164,448,ww,16,MUTED,regular,2,20);
            }else paragraph(r.summary.isEmpty()?r.meta:r.summary,164,268,ww,21,WHITE,regular,8,28);
            if(g.sourceQR!=null){
                float scale=getWidth()/1280f;
                int n=g.sourceQR.getWidth(),size=(int)(242*scale/n)*n;
                c.save();c.scale(1/scale,1/scale);
                int l=Math.round(977*scale-size/2f),top=Math.round(336*scale-size/2f);
                paint(WHITE);p.setFilterBitmap(false);rect.set(l,top,l+size,top+size);
                c.drawBitmap(g.sourceQR,null,rect,p);p.setFilterBitmap(true);c.restore();
                center(g.creditMode?"Open image source":"Read on your phone",977,488,17,WHITE,medium);
                if(r.credit!=null)center(g.creditMode?"←  Article  →":"←  Image credits  →",977,519,16,accent,medium);
            }
            box(162,533,155,53,27,accent);center("Done",239,567,19,INK,medium);
            text(fit(Title.words("Google Knowledge Graph",r.attribution),718,16,regular),345,565,16,MUTED,regular);
        }
    }
    void web(){
        box(0,0,1280,720,0,0xff0a1018);
        gradient(0,0,1280,190,0xff233344,0xff0a1018,false);
        text("Google",68,73,27,WHITE,medium);
        text(fit(h.web.term,610,23,regular),185,73,23,MUTED,regular);
        right("↑ ↓  Scroll      ← →  Links      Back to close",1211,72,17,MUTED,regular);
        if("loading".equals(h.web.state)){
            float q=(now%1600)/1600f;
            box(68,93,1144,2,1,0x44ffffff);box(68+q*938,93,206,2,1,accent);
            if(!h.reduceMotion)more=true;
        }
    }
    /** Text shaping for hundreds of diverse channel names runs on the feed worker.
     * Only the current profile and the current channel objects can hit these entries. */
    static final class ChannelName {
        final String label,initial;
        ChannelName(Title t,android.text.TextPaint font){
            label=TextUtils.ellipsize(t.title,font,146,TextUtils.TruncateAt.END).toString();
            initial=t.title.isEmpty()?"":t.title.substring(0,t.title.offsetByCodePoints(0,1));
        }
    }
    Map<Title,ChannelName> channelNames=Collections.emptyMap();
    static Map<Title,ChannelName> prepareNames(List<Title> rows,Typeface face){
        android.text.TextPaint font=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        font.setTextSize(16.5f);font.setTypeface(face);
        IdentityHashMap<Title,ChannelName> labels=new IdentityHashMap<>(rows.size());
        for(Title item:rows)labels.put(item,new ChannelName(item,font));
        return labels;
    }
    void directoryTile(Title t,float x,float y,boolean selected,boolean fetch){
        ChannelName entry=channelNames.get(t);
        if(selected){
            outline(x-6,y-5,178,130,11,3.3f,accent);
        }
        int base=colors[(t.id.hashCode()&Integer.MAX_VALUE)%colors.length];
        gradient(x,y,166,120,base,0xff131a24,true,7);
        float cx=x+83,cy=y+47;
        Bitmap avatar=images.channelImage(t,fetch);
        letters.setTextAlign(Paint.Align.CENTER);
        if(avatar==null){
            disc(cx,cy,33,0x34ffffff);
            if(!t.title.isEmpty())text(entry!=null?entry.initial:t.title.substring(0,t.title.offsetByCodePoints(0,1)),cx,cy+9,28,WHITE,medium);
        }else banner(avatar,cx-33,cy-33,66,66,33);
        text(entry!=null?entry.label:fit(t.title,146,16.5f,medium),cx,y+107,16.5f,WHITE,medium);
        letters.setTextAlign(Paint.Align.LEFT);
    }
    int lastDirectoryTop=-1;
    boolean lettersActive,avatarsPending;
    long waitAvatars;
    final Runnable showAvatars=this::invalidateDirectory;
    void invalidateDirectory(){if(h.panels.mode==Panels.SUBS)h.refresh();}
    final Runnable refreshDirectory=()->{avatarsPending=false;invalidateDirectory();};
    void onAvatarReady(){
        if(avatarsPending||!h.active)return;
        avatarsPending=true;
        postDelayed(refreshDirectory,48);
    }
    Bitmap directoryTint,tintSource;
    void directoryBackground(){
        if(directoryTint==null||mist!=tintSource){
            tintSource=mist;
            int base=mist==null?0xff26354a:mist.getPixel(mist.getWidth()/2,mist.getHeight()/2);
            int top=Color.rgb(19+Color.red(base)/6,27+Color.green(base)/6,40+Color.blue(base)/6);
            directoryTint=Bitmap.createBitmap(64,36,Bitmap.Config.ARGB_8888);
            Canvas low=new Canvas(directoryTint);
            Paint brush=new Paint(Paint.DITHER_FLAG);
            brush.setShader(new LinearGradient(0,0,45,36,top,0xff080b12,Shader.TileMode.CLAMP));
            low.drawRect(0,0,64,36,brush);directoryTint.setHasAlpha(false);
        }
        cover(directoryTint,0,0,1280,720,255,.5f,.5f);
    }
    void directory(){
        ChannelDirectory d=h.panels.directory;
        directoryBackground();
        if(d.top!=lastDirectoryTop||lettersActive!=d.letters){
            long delay=d.letters?1040:lettersActive?65:200;
            lastDirectoryTop=d.top;lettersActive=d.letters;
            waitAvatars=now+delay;
            removeCallbacks(showAvatars);postDelayed(showAvatars,delay+5);
        }
        boolean settled=now>=waitAvatars;
        if(d.current()!=null&&!d.letters)images.get(d.current(),Artwork.CARD,0);
        box(83,55,47,32,8,0xfff11424);triangle(101,71,8.5f,WHITE);
        text("Subscriptions",149,83,33,WHITE,regular);
        right((d.index+1)+" of "+d.channels.size(),1196,80,18,MUTED,medium);
        float start=82,width=1116f/ChannelDirectory.ABC.length();
        box(start-5,116,1126,54,28,0x253e587d);
        outline(start-5,116,1126,54,28,1.1f,0x36e1eeff);
        letters.setTextAlign(Paint.Align.CENTER);
        for(int i=0;i<d.first.length;i++){
            float cx=start+(i+.5f)*width;
            boolean on=i==d.letter;
            if(on)disc(cx,143,20,d.letters?accent:0x3ee3edff);
            text(ChannelDirectory.ABC.substring(i,i+1),cx,149.5f,18,d.first[i]<0?0x69dce5fa:on&&d.letters?INK:WHITE,medium);
        }
        letters.setTextAlign(Paint.Align.LEFT);
        int begin=d.top*ChannelDirectory.COLUMNS,end=Math.min(begin+ChannelDirectory.CAPACITY,d.channels.size());
        float speed=phase(drawerStart,160);
        for(int i=begin;i<end;i++){
            int n=i-begin;
            float x=82+(n%6)*190,y=200+(n/6)*144+(1-speed)*8;
            boolean on=!d.letters&&i==d.index;
            directoryTile(d.channels.get(i),x,y,on,settled||on);
        }
        float height=408*Math.min(1,ChannelDirectory.CAPACITY/(float)d.channels.size());
        float y=200+(408-height)*begin/Math.max(1,d.channels.size()-ChannelDirectory.CAPACITY);
        if(height<408)box(1234,Math.min(608-Math.max(8,height),y),4,Math.max(8,height),2,0x8edbe6f6);
        if(d.current()!=null)text(fit(d.current().title,455,20,medium),82,666,20,WHITE,medium);
        right(d.letters?"Choose a letter, then press Select":"Menu for A–Z    ·    Rewind or Fast Forward to jump",1196,666,17,MUTED,regular);
    }
    void channelLead(Title current){
        String label=current.title,sub;
        if(current.origin==Title.CHANNEL)sub="Browse the latest uploads from this channel";
        else if(current.id.equals("youtube-channels"))sub="Browse "+h.tube.subscriptions.size()+" channels by name";
        else if(current.id.equals("youtube-home"))sub="Open the YouTube app for your personal recommendations";
        else sub="Use your phone to reconnect your account";
        float amount=phase(focusAt,185);
        int keep=global;global=(int)(keep*(.72f+.28f*amount));c.save();c.translate(0,(1-amount)*6);
        brand(Title.VIDEO,"YouTube",82,158,.85f);
        text(fit(label,885,42,light),81,220,42,WHITE,light);
        text(sub,82,264,20,0xffdae3ef,regular);
        if(current.origin==Title.CHANNEL){
            Bitmap avatar=images.get(current,Artwork.CARD);
            if(avatar!=null)banner(avatar,1010,130,151,151,76);
        }
        c.restore();global=keep;
    }
    void page(){
        scroll=ease(scroll,targetScroll,54);compact=ease(compact,h.row>1&&!simplePage()?1:0,52,.003f);
        Title t=h.selected();
        boolean showChannel=h.rail()!=null&&h.rail().style==Rail.CHANNELS&&h.detail==null;
        if(showChannel)softBackground();else scene(t,h.detail!=null);
        if(h.detail!=null){detail(t);return;}
        c.save();c.clipRect(0,118,1280,720);
        if(h.page==SEARCH)search();
        else{
            if(!simplePage()){
                if(showChannel)channelLead(h.rail().item());
                else lead(t,h.row==-1);
            }else if(h.page==LIBRARY&&h.catalog.rails.isEmpty()){
                glass(82,205,616,257,30,true);
                text("Your library",121,279,36,WHITE,regular);
                paragraph("Open a title and choose Watchlist to save it here. Your likes and unfinished titles will appear here too.",121,331,510,21,0xffe5ecf5,regular,3,30);
            }
            shelves();
        }
        c.restore();
        tabHeader();
        if(h.row==0&&t!=null&&backdrop!=null&&h.catalog.features.size()>1&&h.rotate){
            images.get(h.catalog.features.get((h.hero+1)%h.catalog.features.size()),Artwork.HERO,4);
        }
    }
    static final String[] QUICK={"appearance","services","like","guide","privacy","settings"};
    String clockTime(){
        long bucket=System.currentTimeMillis()/60000;
        if(bucket!=minute){minute=bucket;time=android.text.format.DateFormat.format("H:mm",new Date()).toString();}
        return time;
    }
    void scenery(float x,float y,float w,float ht,float radius){
        c.save();clip(x,y,w,ht,radius);c.translate(x,y);
        gradient(0,0,w,ht,0xff111f43,0xff5378a1,false);
        gradient(0,ht*.37f,w,ht*.63f,0x000b3270,0xfff9aa8d,false);
        c.scale(w/1280,ht/720);
        if(w>500){
            for(int i=0;i<137;i++){
                float xx=(i*137+271*i*i)%1280,yy=(i*181+19*i*i)%368;
                disc(xx,yy,(i%4+1)*.32f,0x65ffffff);
            }
        }
        disc(965,237,115,0x0dffeac4);disc(965,237,82,0x16ffeac4);disc(965,237,59,0xffffefd4);
        path.rewind();path.moveTo(0,360);path.cubicTo(213,345,533,650,787,463);
        path.cubicTo(992,310,1080,537,1280,339);path.lineTo(1280,720);path.lineTo(0,720);path.close();
        paint(0xff43597f);c.drawPath(path,p);
        path.rewind();path.moveTo(0,373);path.cubicTo(176,446,246,335,431,496);
        path.cubicTo(799,726,1063,342,1280,476);path.lineTo(1280,720);path.lineTo(0,720);path.close();
        paint(0xff20355a);c.drawPath(path,p);
        path.rewind();path.moveTo(0,465);path.cubicTo(295,440,582,695,846,603);
        path.cubicTo(1031,536,1179,530,1280,498);path.lineTo(1280,720);path.lineTo(0,720);path.close();
        paint(0xff101c37);c.drawPath(path,p);
        gradient(0,481,1280,239,0x00050d1a,0xb80a1125,false);c.restore();
    }
    void photo(float x,float y,float w,float height,float radius,boolean full){
        Wallpapers gallery=h.wallpapers;
        Bitmap b=full?gallery.image:gallery.small(gallery.index);
        if(full&&b==null)b=gallery.small(gallery.index);
        if(b==null){scenery(x,y,w,height,radius);return;}
        c.save();
        if(radius>0)clip(x,y,w,height,radius);else c.clipRect(x,y,x+w,y+height);
        float a=full&&gallery.prior!=null?phase(gallery.changedAt,520):1;
        if(a<1)cover(gallery.prior,x,y,w,height,255,.5f,.5f);
        cover(b,x,y,w,height,(int)(a*255),.5f,.5f);
        if(!full)gradient(x,y,w,height,0x00060b13,0x7a060b13,false);
        c.restore();
    }
    void drawAmbientSurface(Canvas target){
        Canvas old=c;int opacity=global;long time=now;
        c=target;global=255;now=SystemClock.uptimeMillis();
        c.save();
        try{c.scale(c.getWidth()/1280f,c.getHeight()/720f);ambient();}
        finally{c.restore();c=old;global=opacity;now=time;}
    }
    void ambient(){
        photo(0,0,1280,720,0,true);
        gradient(0,337,1280,383,0x00030a14,0x8c02050a,false);
        float x=76+(System.currentTimeMillis()/60000%13)*1.4f;
        shadow(true);
        text(clockTime(),x,580,106,WHITE,light);
        text(android.text.format.DateFormat.format("EEEE, d MMMM",new Date()).toString(),x+5,628,25,WHITE,regular);
        int current=h.wallpapers.shown;
        if(current>=0){
            right(Wallpapers.TITLES[current],1201,601,20,WHITE,medium);
            right("Romain Guy",1201,628,17,0xeaffffff,regular);
        }
        shadow(false);
    }
    private static final String[] PAPER_OPTIONS={"Start ambient mode","Change photo","Use on home","Start when idle"};
    void wallpaperPanel(){
        Wallpapers g=h.wallpapers;
        int focus=h.panels.index;
        photo(0,0,1280,720,0,true);
        gradient(0,0,760,720,0x85070e1c,0x00070e1c,true);
        gradient(0,0,1280,170,0x65030a14,0x00030a14,false);
        gradient(0,170,1280,430,0x00050911,0xf7080b12,false);
        box(0,600,1280,120,0,0xf7080b12);
        shadow(true);
        text("Wallpapers",76,94,39,WHITE,medium);
        text("Ambient mode",78,130,19,0xf3ecf2ff,regular);
        int id=g.shown<0?g.index:g.shown;
        text(Wallpapers.TITLES[id],77,271,33,WHITE,regular);
        text("Romain Guy",78,307,19,0xffe1e8f8,regular);
        outline(203,288,39,23,5,1.5f,0xccebf1ff);center("4K",222.5f,305,15,WHITE,medium);
        shadow(false);
        float x=795+(1-phase(drawerStart,180))*36;
        c.save();clip(x,48,408,264,26);
        box(x,48,408,264,26,0xdf131820);
        gradient(x,48,408,264,0x20ffffff,0x04ffffff,false);c.restore();
        outline(x,48,408,264,26,1,0x38ffffff);
        for(int i=0;i<4;i++){
            float y=61+i*60;boolean on=focus==i;
            int col=on?INK:WHITE;
            if(on)box(x+13,y,382,56,28,accent);
            text(PAPER_OPTIONS[i],x+34,y+35,19,col,medium);
            if(i==0){
                stroke(x+359,y+22,x+365,y+28,2.2f,col);stroke(x+365,y+28,x+359,y+34,2.2f,col);
            }else if(i==1){
                right("‹   "+g.period()+"   ›",x+371,y+35,18,on?0xff334a62:0xffd3e4fb,medium);
            }else{
                boolean enabled=i==2?g.onHome:g.idle;
                float tx=x+327;
                box(tx,y+16,44,24,13,enabled?(on?0xff294f78:0xffaed6ff):(on?0x48000000:0x45ffffff));
                disc(tx+(enabled?32:12),y+28,8.5f,enabled?(on?WHITE:INK):(on?INK:WHITE));
            }
        }
        text("Choose a photo",78,366,22,WHITE,medium);
        String note=focus==3?"Starts after 3 minutes on For you":focus==2?"Replace spotlight backgrounds on For you":
            focus==1?"Use Left or Right to change the interval":focus==0?"Use Left and Right to browse in ambient mode":
            "Press Select to keep this photo and pause rotation";
        right(note,1202,365,16.5f,0xffd2dbea,regular);
        for(int i=0;i<Wallpapers.FILES.length;i++){
            int col=i%4,row=i/4;
            float l=78+col*285,y=389+row*144,w=269,ht=128;
            boolean focused=focus==i+Wallpapers.OPTIONS;
            Bitmap b=g.small(i);
            if(focused)outline(l-5,y-5,w+10,ht+10,17,3.4f,accent);
            if(b==null)box(l,y,w,ht,12,0xff26334a);
            else banner(b,l,y,w,ht,12);
            c.save();clip(l,y,w,ht,12);
            gradient(l,y+48,w,80,0x00030910,0xd6030910,false);c.restore();
            text(Wallpapers.TITLES[i],l+14,y+ht-14,16.5f,WHITE,medium);
            if(i==g.index){
                disc(l+w-22,y+22,12,accent);
                stroke(l+w-27,y+22,l+w-23,y+26,2,INK);stroke(l+w-23,y+26,l+w-17,y+18,2,INK);
            }
        }
    }
    void accountPanel(Panels m,float speed){
        float x=936+(1-speed)*170,w=320,left=x+12,inner=w-24;
        glass(x,24,w,672,26,true);
        boolean focused=m.index==0;
        box(left,36,inner,80,17,focused?accent:0x24e4f1ff);
        text(fit(m.heading,210,19,medium),left+20,72,19,focused?INK:WHITE,medium);
        text(m.rows.get(0).name,left+20,94,15,focused?0xff374659:MUTED,regular);
        portrait(left+inner-39,76,21,false);
        focused=m.index==1;
        box(left,128,142,96,17,focused?accent:0x26deebff);
        glyph("settings",left+29,156,focused?INK:WHITE);
        text(m.rows.get(1).name,left+17,204,16.5f,focused?INK:WHITE,medium);
        float tx=left+154;
        photo(tx,128,142,96,17,false);
        if(m.index==2)outline(tx-2,126,146,100,19,3.2f,accent);
        shadow(true);text(clockTime(),tx+14,206,25,WHITE,medium);shadow(false);
        text("Quick links",left+12,263,16,0xffd5dfed,medium);
        for(int i=3;i<m.rows.size();i++){
            float ty=279+(i-3)*66;
            boolean active=m.index==i;
            int col=active?INK:WHITE;
            if(active)box(left,ty,inner,59,15,accent);
            else box(left,ty,inner,59,15,0x0fe0efff);
            c.save();c.translate(left+29,ty+29.5f);c.scale(.77f,.77f);
            glyph(QUICK[i-3],0,0,col);c.restore();
            text(fit(m.rows.get(i).name,inner-70,16.5f,medium),left+54,ty+35,16.5f,col,medium);
        }
    }
    void panel(){
        Panels menu=h.panels;
        float speed=phase(drawerStart,240);
        box(0,0,1280,720,0,((int)(133*speed))<<24);
        if(menu.mode==Panels.ACCOUNT){accountPanel(menu,speed);return;}
        float x=782+(1-speed)*115;
        glass(x,25,472,670,34,true);
        c.save();clip(x+1,26,470,668,33);
        text(fit(menu.heading,407,28,medium),x+32,84,28,WHITE,medium);
        float y=menu.sub.isEmpty()?115:paragraph(menu.sub,x+32,120,407,18,0xffd2dce8,regular,menu.mode==Panels.ABOUT||menu.mode==Panels.REMOTE?17:5,24)+12;
        float rowHeight=56;
        int count=Math.max(1,(int)((671-y)/rowHeight));
        float shift=Math.max(0,Math.min(menu.index-2,menu.rows.size()-count));
        drawerScroll=ease(drawerScroll,shift*rowHeight,50);
        drawerCursor=ease(drawerCursor,menu.index*rowHeight,45);
        c.save();c.clipRect(x,y-3,x+472,671);
        float at=y-drawerScroll;
        box(x+20,at+drawerCursor,432,rowHeight-4,27,accent);
        for(int i=0;i<menu.rows.size();i++){
            float top=at+i*rowHeight;
            if(top<y-rowHeight||top>670)continue;
            Panels.Option option=menu.rows.get(i);
            boolean on=Math.abs(drawerCursor-i*rowHeight)<rowHeight*.45f;
            int col=on?INK:WHITE;
            float cy=top+rowHeight*.5f-2;
            float right=x+428;
            String val=option.value;
            float max=option.toggle?316:val.isEmpty()?377:367-measure(val,17,medium);
            text(fit(option.name,max,20,medium),x+43,cy+7,20,col,medium);
            if(option.toggle){
                float sx=right-42;
                box(sx,cy-12,44,24,13,option.enabled?(on?0xff25476c:0xffa4cfff):(on?0x4f000000:0x40ffffff));
                disc(sx+(option.enabled?32:12),cy,8.7f,option.enabled?(on?WHITE:INK):(on?INK:WHITE));
            }else if(!val.isEmpty())right(val,right,cy+6,17,on?0xff40556b:0xffbfccdc,medium);
        }
        c.restore();
        if(menu.rows.size()>count){
            float range=648-y;
            float hh=range*count/menu.rows.size();
            float py=y+(range-hh)*shift/Math.max(1,menu.rows.size()-count);
            box(x+461,py,3,hh,2,0x73ffffff);
        }
        c.restore();
    }
    void pairing(){
        boolean gl=h.google.step!=GoogleLogin.Step.OFF;
        GoogleLogin g=h.google;
        box(0,0,1280,720,0,0x96040911);
        glass(125,102,1030,516,40,true);
        boolean yt=gl&&g.withYouTube;
        String name=yt?"Connect YouTube":gl?"Sign in with Google":"Connect your Plex library";
        text(name,187,207,43,WHITE,regular);
        boolean failed=gl&&g.step==GoogleLogin.Step.FAILED;
        String phrase=failed?g.why:gl?(g.qr==null?("confirming".equals(g.status)?"Connecting your profile…":"Getting a secure code…"):
            yt?"Scan and enter this code. Choose the same Google account as your TV profile.":"Scan with your phone, then enter this code at Google."):"Go to plex.tv/link on your phone and enter the code below.";
        paragraph(phrase,189,264,524,23,0xffd8e5f2,regular,3,30);
        String code=gl?g.code:h.pin;
        if(code!=null&&!code.isEmpty()){
            float size=56;while(size>26&&measure(code,size,medium)>525)size--;
            text(code,187,385,size,WHITE,medium);
        }
        if(gl){
            if(g.qr!=null){
                box(771,176,312,312,23,WHITE);
                float scale=getWidth()/1280f;
                int side=(int)Math.floor(296*scale/g.qr.getWidth())*g.qr.getWidth();
                c.save();c.scale(1f/scale,1f/scale);
                int l=Math.round(927*scale-side/2f),top=Math.round(332*scale-side/2f);
                rect.set(l,top,l+side,top+side);paint(WHITE);p.setFilterBitmap(false);c.drawBitmap(g.qr,null,rect,p);p.setFilterBitmap(true);c.restore();
                int s=(int)Math.max(0,(g.expires-SystemClock.elapsedRealtime())/1000);
                center("Expires in "+s/60+" min "+s%60+" sec",927,527,17,MUTED,regular);
                float sz=18;while(sz>11&&measure(g.url,sz,medium)>527)sz-=.5f;
                text(g.url,189,427,sz,MUTED,medium);
            }else{
                disc(927,332,97,0x23ffffff);
                center(failed?"!":"G",927,360,80,WHITE,medium);
                if(!h.reduceMotion&&!failed){
                    paint(accent);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);
                    c.drawArc(831,236,1023,428,(now%1800)*.2f,83,false,p);more=true;
                }
            }
            if(yt)paragraph("Read-only access. Your connection is encrypted on this TV. People using this profile can see your subscriptions.",189,462,534,16.5f,MUTED,regular,2,22);
            else text("Only your name and picture are added to this TV.",189,470,17,MUTED,regular);
        }
        box(187,511,164,54,27,accent);center(failed?"Try again":"Cancel",269,545,19,INK,medium);
    }
    @Override protected void onDraw(Canvas canvas){
        now=SystemClock.uptimeMillis();dt=lastFrame==0?16.7f:Math.min(45,Math.max(1,now-lastFrame));lastFrame=now;
        more=false;scenic=false;global=255;accent=accents[h.theme];
        c=canvas;c.save();c.scale(getWidth()/1280f,getHeight()/720f);
        if(h.panels.mode==Panels.AMBIENT)ambient();
        else if(h.panels.mode==Panels.WALLPAPERS)wallpaperPanel();
        else if(h.web!=null)web();
        else{
            boolean showingDirectory=h.panels.mode==Panels.SUBS&&h.tube.hasSetup()&&!h.panels.directory.channels.isEmpty();
            if(h.panels.mode==Panels.LAYOUT)h.panels.editor.draw(this);
            else if(showingDirectory)directory();
            else if(h.panels.mode==Panels.PROFILES)settingsView.profiles();
            else if(h.panels.contains(Panels.SETTINGS))settingsView.settings();
            else if(h.panels.contains(Panels.PROFILES))softBackground();
            else{
                settingsView.lastMode=-1;
                if(h.resultsScreen.showing)searchResults();else page();
            }
            if(h.pin!=null||h.google.step!=GoogleLogin.Step.OFF)pairing();
            else if(h.panels.mode!=0&&h.panels.mode!=Panels.LAYOUT&&h.panels.mode!=Panels.SETTINGS&&h.panels.mode!=Panels.PROFILES&&!showingDirectory)panel();
            String msg=h.notice();
            if(!msg.isEmpty()){
                float width=Math.min(990,measure(msg,19,medium)+62);
                glass((1280-width)/2,625,width,56,28,true);center(msg,640,660,19,WHITE,medium);
            }
        }
        c.restore();h.ready();
        if(more&&h.active)postInvalidateOnAnimation();
    }
}

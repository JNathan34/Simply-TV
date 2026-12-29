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
    static final int WHITE=0xfffafafa,MUTED=0xffcecece,INK=0xff181818,BG=0xff070707;
    static final String[] TABS=Navigation.NAMES;
    static final float[] WIDTH=Navigation.WIDTH;
    final Home h;
    final Artwork images;
    final SettingsView settingsView;
    final DialogView dialogs;
    final Symbols symbols;
    final QuickView quick;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG);
    final Paint letters=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    final RectF rect=new RectF();
    final Path path=new Path();
    final Typeface regular,medium,bold,light;
    private SimplyIntro opening;
    boolean opening(){return opening!=null;}
    private long openingAt;
    void beginIntro(){
        if(h.reduceMotion||!android.animation.ValueAnimator.areAnimatorsEnabled())return;
        openingAt=0;
        opening=new SimplyIntro(medium);
    }
    void skipIntro(){
        if(opening!=null){opening=null;invalidate();}
    }
    final int[] colors={0xff123758,0xff283152,0xff312b42,0xff113b3c,0xff2b3440,0xff433632};
    final Map<String,Bitmap> badges=new HashMap<>();
    final ColorMatrixColorFilter frosted;
    float position;
    private long scrollKeyAt=-1;
    private int scrollLayer;
    private final Runnable fadeScrollBar=()->invalidate();
    void hideScrollBar(){
        if(scrollKeyAt<0)return;
        scrollKeyAt=-1;
        removeCallbacks(fadeScrollBar);
    }
    void showScrollBar(){
        scrollKeyAt=SystemClock.uptimeMillis();
        scrollLayer=h.welcome.visible?-1:h.panels.mode;
        // Let the renderer sleep while the marker is still. Only animate the fade.
        removeCallbacks(fadeScrollBar);
        postDelayed(fadeScrollBar,Navigation.SCROLL_VISIBLE_MS-(h.reduceMotion?0:Navigation.SCROLL_FADE_MS));
    }
    // Use the same low-contrast marker on every TV surface. The track is
    // 6% white and the moving thumb is 32% white before the timed fade.
    void scrollBar(float x,float y,float height){scrollMark(x,y,height,82);}
    void scrollTrack(float x,float y,float height){scrollMark(x,y,height,16);}
    private void scrollMark(float x,float y,float height,int strength){
        if(scrollKeyAt<0||scrollLayer!=(h.welcome.visible?-1:h.panels.mode))return;
        float opacity=Navigation.scrollOpacity(now-scrollKeyAt,h.reduceMotion);
        if(opacity<=0)return;
        if(!h.reduceMotion&&now-scrollKeyAt>=Navigation.SCROLL_VISIBLE_MS-Navigation.SCROLL_FADE_MS)more=true;
        box(x,y,3,height,1.5f,Math.round(strength*opacity)<<24|0xffffff);
    }
    // These fades repeat across almost every tile. Keep keys allocation-free while scrolling.
    private static final class Ramp {
        final int start,end;
        final float span;
        final Shader shader;
        Ramp(int start,int end,float span){
            this.start=start;this.end=end;this.span=span;
            shader=new LinearGradient(0,0,Math.max(0,span),Math.max(0,-span),start,end,Shader.TileMode.CLAMP);
        }
    }
    final android.util.SparseArray<Ramp> gradients=new android.util.SparseArray<>();
    final android.util.LruCache<Bitmap,BitmapShader> tiles=new android.util.LruCache<Bitmap,BitmapShader>(6*1024*1024){
        protected int sizeOf(Bitmap b,BitmapShader s){return b.getAllocationByteCount();}
    };
    final Map<String,String> trim=new LinkedHashMap<String,String>(384,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,String> eldest){return size()>480;}
    };
    Canvas c;
    int accent,global=255;
    float reveal=1,scroll,targetScroll,compact,tabX=268,tabW=WIDTH[FOR_YOU],zoom,prevZoom;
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
        ColorMatrix tint=new ColorMatrix();tint.setSaturation(.18f);
        frosted=new ColorMatrixColorFilter(tint);
        setFocusable(true);setFocusableInTouchMode(true);setSoundEffectsEnabled(false);
        regular=font(400,20);medium=font(525,19);bold=font(690,22);light=font(380,46);
        symbols=new Symbols(this);settingsView=new SettingsView(this);dialogs=new DialogView(this);quick=new QuickView(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN)skipIntro();
        if(h.touch==null)return super.onTouchEvent(event);
        h.touch.handle(event);return true;
    }
    @Override public boolean isOpaque(){return !h.floating();}
    Typeface font(int weight,int opsz){
        try{
            Typeface f=new Typeface.Builder(getContext().getAssets(),"GoogleSans.ttf")
                .setFontVariationSettings("'wght' "+weight+", 'opsz' "+opsz).build();
            if(f!=null)return f;
        }catch(Exception ignored){}
        return Typeface.create(weight>490?"sans-serif-medium":"sans-serif",weight>600?Typeface.BOLD:Typeface.NORMAL);
    }
    void reset(){
        targetScroll=scroll=compact=drawerPos=detailScroll=0;tabX=h.tabs.middle(h.nav);tabW=WIDTH[h.nav];
        enterPage();
    }
    void clearScene(){
        backdrop=prior=mist=directoryTint=tintSource=null;painted=focusTitle=null;artStart=0;trim.clear();tiles.evictAll();
        removeCallbacks(checkArtwork);removeCallbacks(showAvatars);removeCallbacks(refreshDirectory);
        lastDirectoryTop=-1;avatarsPending=false;channelNames=Collections.emptyMap();
    }
    private final Runnable checkArtwork;
    void enterPage(){
        hideScrollBar();position=0;
        targetScroll=scroll=0;pageStart=SystemClock.uptimeMillis();featureStart=pageStart;focusTitle=null;
        reconcile();
    }
    void enterDetail(){detailStart=SystemClock.uptimeMillis();detailScroll=0;focusTitle=null;reconcile();}
    void changeFeature(){featureStart=SystemClock.uptimeMillis();focusTitle=null;}
    void drawerChanged(){
        h.panels.devices.nearby.links.watch();if(h.panels.mode!=0)quick.cancel();
        drawerStart=SystemClock.uptimeMillis();drawerScroll=drawerCursor=0;
        saverFade.target(h.panels.mode==Panels.AMBIENT,h.reduceMotion||!h.active,drawerStart);
        if(h.panels.mode!=Panels.AMBIENT||h.guard.locked)saverMenu=null;
        h.wallpapers.sync();h.refresh();
    }
    boolean simplePage(){return h.page==APPS||h.page==LIBRARY;}
    float restTop(){return h.page==APPS?(h.simple?116:170):h.page==LIBRARY||!h.showSpotlight?156:344;}
    float lift(){
        if(simplePage()||!h.showSpotlight)return 0;
        if(h.page==FOR_YOU&&!h.catalog.rails.isEmpty())
            return Navigation.featuredTop(height(h.catalog.rails.get(0)))-restTop();
        return Navigation.revealLift(h.size);
    }
    float top(){return restTop()+lift()*reveal;}
    float appW(){return Navigation.tileWidth(h.size);}
    int columns(Rail r){
        if(r.style==Rail.GRID&&h.page==APPS)return Navigation.gridColumns(h.size);
        if(r.apps())return Navigation.columns(h.size);
        if(r.style==Rail.CHANNELS||r.style==Rail.MUSIC||r.style==Rail.SMALL||r.style==Rail.CATEGORIES)return 5;
        return 4;
    }
    int gap(Rail r){return r.title()||r.style==Rail.CHANNELS?24:20;}
    float width(Rail r){return Navigation.across(columns(r),gap(r));}
    float height(Rail r){return r.style==Rail.COMMANDS?PILL_HEIGHT:r.style==Rail.CATEGORIES?100:width(r)*.5625f;}
    float step(Rail r){return width(r)+gap(r);}
    float extent(Rail r){
        if(r.style==Rail.GRID){
            int idx=h.catalog.rails.indexOf(r);
            boolean end=idx<0||idx+1>=h.catalog.rails.size()||!h.catalog.rails.get(idx+1).apps();
            return height(r)+(end?71:30);
        }
        if(r.style==Rail.APPS)return height(r)+(h.rail()==r?96:60);
        return height(r)+(r.style==Rail.WIDE&&h.page==FOR_YOU&&h.size==2?50:60);
    }
    float line(int idx){
        // D-pad input may arrive during the previous lift. Target the resting row.
        float y=restTop();
        for(int i=0;i<idx&&i<h.catalog.rails.size();i++)y+=extent(h.catalog.rails.get(i));
        return y;
    }
    void reconcile(){
        Rail r=h.rail();
        targetScroll=0;
        if(r!=null){
            float y=line(h.row-1),bottom=y+height(r)+(r.apps()?57:26);
            if(simplePage()||!h.showSpotlight){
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
        float span=across?w:-height;
        if(span==0)return;
        int key=31*(31*start+end)+Float.floatToIntBits(span);
        Ramp ramp=gradients.get(key);
        if(ramp==null||start!=ramp.start||end!=ramp.end||span!=ramp.span){
            ramp=new Ramp(start,end,span);
            if(gradients.size()>110)gradients.clear();
            gradients.put(key,ramp);
        }
        c.save();c.translate(x,y);p.setStyle(Paint.Style.FILL);p.setShader(ramp.shader);p.setAlpha(global);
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
    boolean scenic,settingsSurface;
    void toggle(float x,float y,boolean value,boolean focused){
        box(x,y-12,44,24,12,value?(focused?INK:accent):(focused?0x4a101010:0x48ffffff));
        disc(x+(value?32:12),y,8.5f,value?(focused?WHITE:INK):(focused?INK:WHITE));
    }
    void chevron(float x,float y,int col){
        stroke(x-3,y-6,x+3,y,2.2f,col);stroke(x+3,y,x-3,y+6,2.2f,col);
    }
    // Sample the same area of a tiny, pre-blurred scene. No screen capture or live blur pass.
    void frost(float x,float y,float w,float ht,float r,int opacity){
        c.save();clip(x,y,w,ht,r);
        Bitmap blur=scenic?h.wallpapers.frost:mist;
        if(blur!=null){
            p.setColorFilter(frosted);
            cover(blur,0,0,1280,720,opacity,.5f,.5f);
            p.setColorFilter(null);
        }
        c.restore();
    }
    // Menus over controls or video need more separation than a wallpaper.
    // Keep just two treatments and use the same one across each surface.
    void modal(float x,float y,float w,float ht,float r){
        if(settingsSurface)settingsPane(x,y,w,ht,r);
        else sheet(x,y,w,ht,r);
    }
    void sheet(float x,float y,float w,float ht,float r){
        sheet(x,y,w,ht,r,182);
    }
    void sheet(float x,float y,float w,float ht,float r,int frostAlpha){
        // A live page or video can contain text. Let a little of it through
        // the surface, keeping the controls and focus at full opacity.
        if(h.highContrast)box(x,y,w,ht,r,0xff171717);
        else{
            boolean scene=(scenic?h.wallpapers.frost:mist)!=null;
            if(scene)frost(x,y,w,ht,r,frostAlpha);
            else box(x,y,w,ht,r,(frostAlpha<<24)|0x444444);
            gradient(x,y,w,ht,0xa6191919,0xc4090909,false,r);
            gradient(x,y,w,ht,0x19ffffff,0x08ffffff,true,r);
        }
        outline(x+.5f,y+.5f,w-1,ht-1,r,1,0x29ffffff);
    }
    // Full-page settings share the same wallpaper, shading and clear pane.
    void settingsBackground(){
        softBackground();
        gradient(0,0,1280,720,0xa8090909,0x49090909,true);
    }
    void settingsPane(float x,float y,float w,float ht,float r){
        box(x,y,w,ht,r,h.highContrast?0xff171717:0x1affffff);
        outline(x+.5f,y+.5f,w-1,ht-1,r-.5f,1,0x28ffffff);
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
        gradient(0,0,1280,207,0x6605070e,0x0005070e,false);
        gradient(0,0,890,720,0x84060910,0x00060910,true);
        gradient(0,190,1280,350,0x00050609,BG,false);
        box(0,540,1280,180,0,BG);
    }
    // Full-size scene on hub pages. Panels sample a matching blur prepared on the wallpaper worker.
    void softBackground(){
        scenic=true;
        Wallpapers g=h.wallpapers;g.request();
        Bitmap b=g.shown==g.index?g.image:g.small(g.index);
        if(b!=null)cover(b,0,0,1280,720,255,.5f,.5f);
        else gradient(0,0,1280,720,0xff363636,0xff121212,false);
        gradient(0,0,1280,720,0x73050505,0x2b050505,true);
        gradient(0,0,1280,720,0x50090909,0xa3090909,false);
    }
    void scene(Title t,boolean detailed){
        if((simplePage()||h.page==SEARCH||!h.showSpotlight)&&!detailed){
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
    Bitmap plexWord;
    Drawable plexSource;
    // Read the wordmark from the Plex app on this device. Its dark TV banner
    // contains the white letters and the yellow chevron at the correct weight.
    Bitmap plexMark(){
        Home.App app=h.all.get(PLEX);
        if(app!=null)app.prepare();
        if(app==null||app.banner==null)return null;
        if(plexSource==app.banner)return plexWord;
        plexSource=app.banner;plexWord=null;
        if(plexSource.getIntrinsicWidth()<plexSource.getIntrinsicHeight()*1.4f)return null;
        final int w=352,ht=198;
        Bitmap tile=Bitmap.createBitmap(w,ht,Bitmap.Config.ARGB_8888);
        Rect old=plexSource.copyBounds();int a=plexSource.getAlpha();
        plexSource.setBounds(0,0,w,ht);plexSource.setAlpha(255);plexSource.draw(new Canvas(tile));
        plexSource.setBounds(old);plexSource.setAlpha(a);
        int[] data=new int[w*ht];tile.getPixels(data,0,w,0,0,w,ht);
        int x0=w,x1=-1,y0=ht,y1=-1,yellow=0;
        for(int i=0;i<data.length;i++){
            int v=data[i],r=Color.red(v),g=Color.green(v),b=Color.blue(v);
            int alpha=Math.min(255,Math.max(0,(r-35)*255/213))*Color.alpha(v)/255;
            boolean gold=r>g+16&&g>b+24;
            data[i]=alpha<<24|(gold?0x00e5a00d:0x00ffffff);
            if(alpha<94)continue;
            if(gold)yellow++;
            x0=Math.min(x0,i%w);x1=Math.max(x1,i%w);y0=Math.min(y0,i/w);y1=Math.max(y1,i/w);
        }
        if(yellow>15&&x1-x0>65&&x1-x0>(y1-y0)*2&&x1-x0<(y1-y0)*5){
            tile.setPixels(data,0,w,0,0,w,ht);
            plexWord=Bitmap.createBitmap(tile,x0,y0,x1-x0+1,y1-y0+1);
        }
        return plexWord;
    }
    void youtubeMark(float x,float y,float scale){
        c.save();c.translate(x,y);c.scale(scale,scale);
        box(-13,-9,26,18,5.3f,0xffff0033);triangle(-2.9f,0,4.7f,WHITE);
        c.restore();
    }
    Bitmap badgeAsset(String name){
        if(!badges.containsKey(name)){
            Bitmap original=null;
            try(java.io.InputStream input=h.getAssets().open("badges/"+name+".webp")){
                original=BitmapFactory.decodeStream(input);
            }catch(java.io.IOException ignored){}
            badges.put(name,original);
        }
        return badges.get(name);
    }
    void appBadge(String pkg,float cx,float cy){
        String file=BBC.equals(pkg)?"iplayer":PRIME.equals(pkg)?"prime":NETFLIX.equals(pkg)?"netflix":SPOTIFY.equals(pkg)?"spotify":"";
        Bitmap badge=file.isEmpty()?null:badgeAsset(file);
        if(badge!=null){banner(badge,cx-11.5f,cy-11.5f,23,23,5.5f);return;}
        if(YOUTUBE.equals(pkg)){youtubeMark(cx,cy,.92f);return;}
        Home.App app=h.all.get(pkg);
        if(app!=null&&app.channelTile!=null){banner(app.channelTile,cx-11.5f,cy-11.5f,23,23,5.5f);return;}
        if(!LIVE.equals(pkg)&&app!=null&&app.icon!=null&&app.icon.getIntrinsicWidth()<=app.icon.getIntrinsicHeight()*1.14f){
            c.save();clip(cx-11.5f,cy-11.5f,23,23,5.5f);
            app.icon.setBounds(Math.round(cx-11.5f),Math.round(cy-11.5f),Math.round(cx+11.5f),Math.round(cy+11.5f));
            app.icon.setAlpha(global);app.icon.draw(c);c.restore();
        }else guideBadge(cx,cy);
    }
    private Bitmap videoMark,plexBadge;
    // Render each provider mark once at 3x. Reuse the same texture for the entire row.
    private Bitmap stamp(boolean video){
        Bitmap bitmap=Bitmap.createBitmap(78,78,Bitmap.Config.ARGB_8888);
        Canvas original=c;
        int opacity=global;
        try{
            c=new Canvas(bitmap);c.translate(39,39);c.scale(3,3);global=255;
            if(video)youtubeMark(0,0,.92f);
            else{
                box(-11.5f,-11.5f,23,23,6,0xe40b0d11);
                path.rewind();path.moveTo(-4.8f,-7.5f);path.lineTo(.9f,-7.5f);path.lineTo(5.7f,0);
                path.lineTo(.9f,7.5f);path.lineTo(-4.8f,7.5f);path.lineTo(0,0);path.close();
                paint(0xffe5a00d);c.drawPath(path,p);
            }
        }finally{global=opacity;c=original;}
        return bitmap;
    }
    void serviceBadge(Title t,float cx,float cy){
        if(t.origin==Title.VIDEO){
            if(videoMark==null)videoMark=stamp(true);
            contain(videoMark,cx-1,cy,26,26);
        }else if(t.origin==Title.PLEX||t.origin==Title.PREVIEW){
            if(plexBadge==null)plexBadge=stamp(false);
            contain(plexBadge,cx,cy,26,26);
        }else if(t.origin==Title.GUIDE)appBadge(h.guideApp(t.provider),cx,cy);
    }
    void guideBadge(float cx,float cy){
            box(cx-12,cy-11,24,22,6,0xe2161616);
            c.save();c.translate(cx,cy);c.scale(.54f,.54f);glyph("guide",0,0,WHITE);c.restore();
    }
    void resultInfo(Title t,float y){
        if(t.origin==Title.APP)return;
        if(t.origin==Title.PLEX||t.origin==Title.VIDEO||t.origin==Title.GUIDE){
            if(h.showBadges)serviceBadge(t,95,y-7);
            text(fit(t.sub,1050,19,regular),h.showBadges?119:82,y,19,MUTED,regular);
        }else text(fit(Title.words(t.provider,t.sub),1104,19,regular),82,y,19,MUTED,regular);
    }
    // Reuse the service lettering from For you, without the app's banner background.
    // Only six marks can be visible here. Cache their alternate ink for white focus.
    private final android.util.LruCache<Bitmap,Bitmap> focusMarks=new android.util.LruCache<>(6);
    void shortcutMark(String id,String name,float x,float y,boolean focused){
        Home.App app=h.all.get(id);
        if(app!=null)app.prepare();
        Bitmap mark=PLEX.equals(id)?plexMark():app==null?null:app.wordmark;
        if(mark==null){
            center(fit(name,168,20,medium),x,y+7,20,focused?INK:WHITE,medium);
            return;
        }
        if(focused){
            Bitmap variant=focusMarks.get(mark);
            if(variant==null){variant=ProviderMark.onLight(mark);focusMarks.put(mark,variant);}
            mark=variant;
        }
        float ratio=(float)mark.getWidth()/mark.getHeight();
        contain(mark,x,y,132,ratio<1.6f?46:ratio<3f?40:34);
    }
    // Return the drawn width for compound headings such as YouTube channels.
    float wordmark(String id,float x,float baseline,float height){
        Home.App app=h.all.get(id);
        Bitmap mark=app==null?null:app.wordmark;
        if(mark==null)return 0;
        float w=height*mark.getWidth()/mark.getHeight();
        contain(mark,x+w/2,baseline-height*.42f,w,height);
        return w;
    }
    void brand(int origin,String provider,float x,float y,float scale){
        c.save();c.translate(x,y);c.scale(scale,scale);
        if(origin==Title.VIDEO){
            if(wordmark(YOUTUBE,0,0,25)==0){
                youtubeMark(17,-8,1.30f);
                text("YouTube",42,1,24,WHITE,bold);
            }
        }else if(origin==Title.PLEX||origin==Title.PREVIEW){
            Bitmap mark=plexMark();
            if(mark!=null){float w=25f*mark.getWidth()/mark.getHeight();contain(mark,w*.5f,-9,w,25);}
            else{
                text("ple",0,0,29,WHITE,bold);
                float at=measure("ple",29,bold);
                text("x",at-.6f,0,29,WHITE,bold);
                path.rewind();path.moveTo(at,-15);path.lineTo(at+5,-15);path.lineTo(at+10,-7.5f);
                path.lineTo(at+5,0);path.lineTo(at,0);path.lineTo(at+5,-7.5f);path.close();
                paint(0xffe5a00d);c.drawPath(path,p);
            }
        }else if(origin==Title.GUIDE){
            String id=h.guideApp(provider);
            if(wordmark(id,0,0,31)==0){
                appBadge(id,12,-8);
                text(fit(provider,327,21,medium),35,0,21,WHITE,medium);
            }
        }else text(provider,0,0,22,WHITE,bold);
        c.restore();
    }
    void portrait(float x,float y,float r,boolean focused){
        if(focused){disc(x,y,r+5,accent);disc(x,y,r+2,0xff131922);}
        disc(x,y,r,0xff172338);
        if(h.accounts.photo!=null&&!h.hidePersonal){
            banner(h.accounts.photo,x-r,y-r,2*r,2*r,r);
        }else if(h.accounts.linked()&&!h.hidePersonal){
            String name=h.accounts.name.trim();if(name.isEmpty())name="G";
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
        int color=focused?INK:current?WHITE:0xffe5e5e5;
        shadow(!focused);
        if(search)assistantDots(x-40,cy,.63f);
        center(title,x+(search?16:0),cy+7.4f,21.5f,color,medium);
        shadow(false);
    }
    void headerPreview(float x,float y,float width,int page){
        float height=width*.4375f;
        photo(x,y,width,height,22,true);
        gradient(x,y,width,height,0x60000000,0x28000000,false,22);
        c.save();clip(x,y,width,height,22);c.translate(x,y);c.scale(width/1280f,width/1280f);
        for(int i=SEARCH;i<PROFILE;i++)if(h.tabs.visible(i))
            tab(TABS[i],h.tabs.middle(i),70,WIDTH[i],i==page,i==page,i==SEARCH);
        headerInfo(70);
        portrait(h.tabs.middle(PROFILE),70,28,false);
        c.restore();
    }
    void headerInfo(float cy){
        h.weather.draw(this,h.showClock?1089-measure(clockTime(),21,medium):1115,cy);
        if(h.showClock){shadow(true);right(clockTime(),1115,cy+7.4f,21,WHITE,medium);shadow(false);}
    }
    void tabHeader(){
        if(h.simple){
            h.weather.draw(this,1115,70);
            shadow(true);text(clockTime(),82,81,31,WHITE,medium);shadow(false);
            if(h.panels.mode!=Panels.ACCOUNT||quick.lastProgress<=.97f)
                portrait(h.tabs.middle(PROFILE),70,28,h.row==0);
            return;
        }
        boolean active=h.row==0&&(h.page!=SEARCH||h.finder.area==Finder.NAV);
        float cy=70;
        int target=h.nav==PROFILE?h.page:h.nav;
        tabX=ease(tabX,h.tabs.middle(target),43);tabW=ease(tabW,WIDTH[target],43);
        if(!h.tabs.visible(h.page)){
            // Explicit deep shortcuts to a hidden tab display only its title.
            text(TABS[h.page],82,cy+8,23,WHITE,medium);
            portrait(h.tabs.middle(PROFILE),cy,28,active&&h.nav==PROFILE);return;
        }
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
        if(h.panels.mode==Panels.ACCOUNT&&quick.lastProgress>.97f)return;
        headerInfo(cy);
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
    void lead(Title t){
        float v=phase(featureStart,245);
        c.save();c.translate(0,-42*compact+(lift()-5)*reveal+(1-v)*7);
        int old=global;global=(int)(old*(.66f+.34f*v));
        shadow(true);
        String title=t==null?"For you":t.title;
        if(h.rail()!=null&&h.rail().style==Rail.MUSIC){
            brand(Title.GUIDE,"Spotify",83,199,.81f);
            title=h.rail().item().title;
        }else if(t!=null)brand(t.origin,t.provider,83,199,.81f);
        int font=43;
        while(font>32&&measure(title,font,regular)>700)font-=2;
        text(fit(title,735,font,regular),80,249,font,WHITE,regular);
        String description=t==null?(h.lib.busy||h.discover.busy?"Finding something to watch…":
            "Explore your apps and services"):blurb(t);
        if(h.rail()!=null&&h.rail().style==Rail.MUSIC)description="Open in Spotify";
        text(fit(description,750,19,regular),82,286,19,0xffedf1f8,regular);
        global=old;shadow(false);
        int n=h.catalog.features.size();
        if(n>1&&h.row==0&&h.rotate){
            for(int i=0;i<n;i++){
                float x=1183-15*(n-1-i);
                disc(x,280,i==h.hero?4:3.3f,i==h.hero?WHITE:0x85ffffff);
            }
        }
        c.restore();
    }
    void triangle(float x,float y,float size,int color){
        path.rewind();path.moveTo(x,y-size);path.lineTo(x+size*1.6f,y);path.lineTo(x,y+size);path.close();paint(color);c.drawPath(path,p);
    }
    void assistantDots(float x,float y,float scale){
        c.save();c.translate(x,y);c.scale(scale,scale);
        disc(-7,-2,9,0xff4285f4);disc(10,-5,4.7f,0xffea4335);
        disc(6,7,6.3f,0xfffbbc04);disc(17,-14,3.1f,0xff34a853);
        c.restore();
    }
    void liveTile(float x,float y,float w,float ht,float radius){
        gradient(x,y,w,ht,0xff0757c2,0xff30a6d6,true,radius);
        c.save();c.translate(x+w/2,y+ht/2);c.scale(w/190,w/190);
        c.save();c.translate(-47,-1);c.scale(1.28f,1.28f);glyph("guide",0,0,WHITE);c.restore();
        text("Live TV",-18,8,24,WHITE,bold);
        c.restore();
    }
    void appstoreTile(float x,float y,float w,float ht,float r){
        box(x,y,w,ht,r,0xfffafafa);
        c.save();c.translate(x+w/2,y+ht/2);c.scale(w/190,w/190);
        // Four facets inside a single rounded play silhouette. Keep the real store name.
        String title="Appstore";
        float label=measure(title,22,medium),left=-(label+46)/2;
        c.translate(left,0);c.save();
        path.rewind();path.moveTo(0,-14);
        path.cubicTo(0,-18,3,-19.7f,6.5f,-17.7f);
        path.lineTo(32,-3.6f);path.quadTo(38,0,32,3.6f);
        path.lineTo(6.5f,17.7f);path.cubicTo(3,19.7f,0,18,0,14);path.close();
        c.clipPath(path);
        box(-1,-21,39,42,0,0xff4285f4);
        path.rewind();path.moveTo(-3,-22);path.lineTo(38,-22);path.lineTo(38,0);path.lineTo(18.6f,.4f);path.close();
        paint(0xff34a853);c.drawPath(path,p);
        path.rewind();path.moveTo(-3,22);path.lineTo(38,22);path.lineTo(38,-.25f);path.lineTo(18.6f,-.25f);path.close();
        paint(0xffea4335);c.drawPath(path,p);
        path.rewind();path.moveTo(18.4f,0);path.lineTo(37,-18.5f);path.lineTo(37,18.5f);path.close();
        paint(0xfffbbc04);c.drawPath(path,p);c.restore();
        text(title,46,7.25f,22,0xff393b3e,medium);
        c.restore();
    }
    void appImage(String pkg,float x,float y,float w,float ht,float radius){
        Home.App a=h.all.get(pkg);if(a==null)return;
        a.prepare();
        if(pkg.equals(LIVE)){liveTile(x,y,w,ht,radius);return;}
        if(pkg.equals(StoreData.AMAZON)){appstoreTile(x,y,w,ht,radius);return;}
        if(a.channelTile!=null){banner(a.channelTile,x,y,w,ht,radius);return;}
        // Silk on Fire OS ships the wide "internet" wordmark on a square teal
        // field. Use the centre strip at full width unless it has a TV banner.
        if(StoreData.SILK.equals(pkg)&&a.banner==null&&a.icon!=null){
            c.save();clip(x,y,w,ht,radius);
            int left=Math.round(x),top=Math.round(y+(ht-w)/2),side=Math.round(w);
            a.icon.setBounds(left,top,left+side,top+side);
            a.icon.setAlpha(global);a.icon.draw(c);c.restore();return;
        }
        // Fire TV's square artwork has an inset landscape wordmark. The
        // mobile image needs the full height for the BBC blocks to remain visible.
        if(pkg.equals(BBC)&&a.icon instanceof BitmapDrawable){
            Bitmap tile=((BitmapDrawable)a.icon).getBitmap();
            if(tile!=null){
                if((h.panels.devices.accessPanel.fire&&BBC.equals(a.real))||tile.getWidth()>tile.getHeight()*1.33f)
                    banner(tile,x,y,w,ht,radius);
                else{
                    box(x,y,w,ht,radius,0xff000000);
                    contain(tile,x+w/2,y+ht/2,ht*.88f,ht*.88f);
                }
                return;
            }
        }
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
            StoreData.Entry brand=StoreData.brand(pkg);
            int tint=brand==null?0xff363636:brand.tint;
            gradient(x,y,w,ht,tint,0xff141414,false);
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
        float room=h.showBadges?32:0;
        Bitmap logo=images.get(t,Artwork.LOGO);
        if(logo!=null&&logo.getWidth()>logo.getHeight()*.92f&&!t.episode){
            gradient(x,y+ht*.32f,w,ht*.68f,0x00000000,0x95000000,false,radius);
            contain(logo,x+w*.5f,y+ht*.70f,Math.min(w*.78f,w-2*room-12),ht*.405f);
            return;
        }
        gradient(x,y+ht*.32f,w,ht*.68f,0x00000000,0xe0080b13,false,radius);
        shadow(true);
        if(t.kind.equals("clip")){
            disc(x+27,y+27,16,0xb809101a);triangle(x+23,y+27,7,WHITE);
            text(fit(t.title,w-30,18,medium),x+15,y+ht-37,18,WHITE,medium);
            text(fit(t.sub,w-30-room,15,medium),x+15,y+ht-15,15,0xffcedeeb,regular);
        }else if(t.origin==Title.VIDEO){
            paragraph(name,x+13,y+ht-35,w-26-room,16.5f,WHITE,medium,2,20);
        }else if(t.origin==Title.GUIDE){
            String info=Title.words(t.season.isEmpty()?t.year:t.season,t.provider);
            text(fit(info,w-22-room,13,medium),x+12,y+ht-34,13,0xffd3e0f4,medium);
            text(fit(name,w-24-room,17,medium),x+12,y+ht-12,17,WHITE,medium);
        }else if(t.episode){
            text(fit(name,w-24-room,19,medium),x+12,y+ht-35,19,WHITE,medium);
            text(fit(t.season,w-24-room,14,medium),x+12,y+ht-15,14,MUTED,medium);
        }else{
            float type=Math.min(27,w*.103f);
            w-=room;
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
    void gear(float x,float y,float r,int col){symbols.draw("settings",x,y,r*2.16f,col);}
    void glyph(String id,float x,float y,int col){symbols.draw(id,x,y,28,col);}
    void musicCard(Title t,float x,float y,float w,float ht,float radius){
        int i=t.id.startsWith(SpotifySearch.PREFIX)?2+Math.floorMod(t.id.hashCode(),4):t.id.charAt(t.id.length()-1)-'0';
        Bitmap bg=h.wallpapers.small((i*3+2)%Wallpapers.FILES.length);
        if(bg!=null)banner(bg,x,y,w,ht,radius);
        else box(x,y,w,ht,radius,0xff454545);
        gradient(x,y,w,ht,0x37000000,0xc8000000,false,radius);
        symbols.draw(i==0?"library":i==1?"like":"music",x+28,y+28,26,WHITE);
        float font=19,room=w-(h.showBadges?57:30);
        while(font>15&&measure(t.title,font,medium)>room)font-=.5f;
        text(fit(t.title,room,font,medium),x+14,y+ht-16,font,WHITE,medium);
        if(h.showBadges)appBadge(SPOTIFY,x+w-22,y+ht-22);
    }
    // Last resort for missing, expired or portrait-only art from any service.
    // Use a scenic photograph, never another programme's artwork.
    void coverPhoto(Title t,float x,float y,float w,float ht,float radius){
        Bitmap photo=h.wallpapers.cover(t.id);
        if(photo!=null)banner(photo,x,y,w,ht,radius);
        else scenery(x,y,w,ht,radius);
    }
    void programmeCard(Title t,float x,float y,float w,float ht,float radius){
        coverPhoto(t,x,y,w,ht,radius);
        gradient(x,y,w,ht,0x29000000,0xab050506,false,radius);
        shadow(true);
        String name=t.title;
        if(name.endsWith(" on Prime Video"))name=name.substring(0,name.length()-15);
        float font=Math.min(24,ht*.178f),limit=w-34;
        float where=y+ht*.46f;
        if(measure(name,font,bold)>limit){
            int middle=name.length()/2,left=name.lastIndexOf(' ',middle),right=name.indexOf(' ',middle+1);
            int split=left<0||right>0&&right-middle<middle-left?right:left;
            if(split>0){
                String first=name.substring(0,split),second=name.substring(split+1);
                while(font>16&&(measure(first,font,bold)>limit||measure(second,font,bold)>limit))font-=1;
                center(fit(first,limit,font,bold),x+w/2,where-font*.22f,font,WHITE,bold);
                center(fit(second,limit,font,bold),x+w/2,where+font*.94f,font,WHITE,bold);
            }else center(fit(name,limit,font,bold),x+w/2,where+font*.35f,font,WHITE,bold);
        }else center(name,x+w/2,where+font*.35f,font,WHITE,bold);
        String meta=Title.words(t.season.isEmpty()?t.year:t.season,t.provider);
        text(fit(meta,w-(h.showBadges?58:24),13.5f,medium),x+14,y+ht-14,13.5f,0xffdedede,medium);
        shadow(false);
    }
    void card(Title t,float x,float y,float w,float ht,boolean focus,float z,int style){
        // Actions use the search field's fill for focus. Only artwork needs
        // the frame and scale used by the cards below.
        if(style==Rail.COMMANDS){
            String icon;
            switch(t.id){
                case "search":icon="search-apps";break;
                case "library":icon=h.lib.linked()?"refresh":"library";break;
                case "profile-apps":icon="add";break;
                case "library-rows":icon="edit";break;
                default:icon=t.id;
            }
            actionPill(t.title,icon,x,y+(ht-PILL_HEIGHT)/2,w,focus);
            return;
        }
        float radius=style==Rail.CATEGORIES?19:t.origin==Title.APP?15:14;
        c.save();
        if(focus){
            float scale=1+(h.simple&&style==Rail.GRID?.064f:Math.min(.05f,8f/w))*z;
            c.scale(scale,scale,x+w*.5f,y+ht*.5f);
            box(x-8,y-6,w+16,ht+16,radius+7,0x3a000000);
            outline(x-3.5f,y-3.5f,w+7,ht+7,radius+3.4f,3.5f,accent);
        }
        if(t.origin==Title.APP){
            if(focus)h.appOpening.focus(t.id,x,y,w,ht);
            appImage(t.id,x,y,w,ht,radius);
        }else if(style==Rail.MUSIC)musicCard(t,x,y,w,ht,radius);
        else if(style==Rail.CATEGORIES){
            Title art=h.finder.cover(t);
            Bitmap b=art==null?null:images.get(art,Artwork.CARD);
            if(b!=null)banner(b,x,y,w,ht,radius);
            else coverPhoto(t,x,y,w,ht,radius);
            gradient(x,y,w,ht,0x63050505,0xc5070707,false,radius);
            shadow(true);center(fit(t.title,w-24,21,medium),x+w/2,y+ht*.5f+7,21,WHITE,medium);shadow(false);
        }
        else if(t.origin==Title.CHANNEL||t.origin==Title.SHORTCUT&&t.id.startsWith("youtube-"))channel(t,x,y,w,ht,radius);
        else{
            Bitmap b=images.get(t,Artwork.CARD);
            boolean wide=b!=null&&ServiceData.landscape(b.getWidth(),b.getHeight());
            if(!wide&&t.origin==Title.GUIDE)programmeCard(t,x,y,w,ht,radius);
            else{
                if(wide)banner(b,x,y,w,ht,radius);
                else coverPhoto(t,x,y,w,ht,radius);
                label(t,x,y,w,ht,radius);
            }
            if(h.showBadges)serviceBadge(t,x+w-21,y+ht-(t.progress>0?24:20));
            if(t.progress>0){
                box(x+12,y+ht-7,w-24,3,1.5f,0x65ffffff);
                box(x+12,y+ht-7,Math.max(3,(w-24)*t.progress),3,1.5f,accent);
            }
            if(h.catalog.saved.containsKey(t.key())){
                disc(x+w-20,y+19,12,0xc5131720);check(x+w-20,y+19,6,WHITE);
            }
        }
        if(t.origin!=Title.APP&&style!=Rail.CATEGORIES)outline(x+.5f,y+.5f,w-1,ht-1,radius,.8f,0x17ffffff);
        c.restore();
    }
    void check(float x,float y,float d,int col){
        stroke(x-d,y,x-d*.25f,y+d*.65f,2.2f,col);stroke(x-d*.25f,y+d*.65f,x+d,y-d*.67f,2.2f,col);
    }
    // Crop in the TV safe area. The outer partial cards get a short feather only
    // while crossing a gutter. Resting cards and the focus ring need no layer.
    private static final float LEFT_EDGE=Navigation.GUTTER-14,RIGHT_EDGE=1280-LEFT_EDGE;
    private final Paint fadeBrush=edgeBrush();
    private static Paint edgeBrush(){
        Paint brush=new Paint();
        brush.setShader(new LinearGradient(0,0,66,0,0xff000000,0,Shader.TileMode.CLAMP));
        brush.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        return brush;
    }
    boolean startEdge(float x,float y,float w,float ht){
        if(Navigation.fade(x,w)<.001f)return false;
        c.saveLayer(Math.max(LEFT_EDGE,x-14),y-14,Math.min(RIGHT_EDGE,x+w+14),y+ht+16,null);
        return true;
    }
    void finishEdge(float x,float y,float w,float ht){
        c.save();
        boolean left=x<Navigation.GUTTER;
        c.translate(left?LEFT_EDGE:RIGHT_EDGE,y-14);
        if(!left)c.scale(-1,1);
        fadeBrush.setAlpha(Math.round(Navigation.fade(x,w)*255));
        c.drawRect(0,0,66,ht+30,fadeBrush);
        c.restore();c.restore();
    }
    void railTile(Rail r,int i,float top,float w,float ht,float pitch,boolean focus){
        float x=Navigation.GUTTER+i*pitch-r.track;
        if(x+w<=LEFT_EDGE||x>=RIGHT_EDGE)return;
        boolean partial=startEdge(x,top,w,ht);
        card(r.list.get(i),x,top,w,ht,focus,focus?phase(focusAt,185):0,r.style);
        if(partial)finishEdge(x,top,w,ht);
        if(focus&&r.style==Rail.APPS&&!partial)
            center(fit(r.item().title,w+18,17,medium),x+w*.5f,top+ht+34,17,WHITE,medium);
    }
    boolean searchBrand(Rail r,float y){
        if(h.page==FOR_YOU||h.page==LIBRARY){
            if(r.name.equals(Catalog.NEW_VIDEO_ROW)){brand(Title.VIDEO,"YouTube",82,y,.92f);return true;}
            if(r.name.equals(Catalog.PLEX_ROW)){brand(Title.PLEX,"Plex",82,y,.94f);return true;}
            if(r.name.equals("Movies on Plex")||r.name.equals("Shows on Plex")||r.name.equals("Highly rated on Plex")){
                String label=r.name.substring(0,r.name.length()-5);
                shadow(true);text(label,82,y,20.5f,WHITE,medium);shadow(false);
                brand(Title.PLEX,"Plex",82+measure(label,20.5f,medium)+7,y,.82f);
                return true;
            }
            if(!r.list.isEmpty()&&(r.list.get(0).origin==Title.GUIDE||r.style==Rail.MUSIC)){
                String id=h.guideApp(r.name);
                if(!LIVE.equals(id)&&wordmark(id,82,y,23)>0)return true;
            }
        }
        if(h.page!=SEARCH||h.finder.query.isEmpty()||!h.finder.browse.contains(r))return false;
        switch(r.name){
            case SearchRows.PLEX:brand(Title.PLEX,r.name,82,y,.94f);return true;
            case SearchRows.YOUTUBE:brand(Title.VIDEO,r.name,82,y,.92f);return true;
            case SearchRows.CHANNELS:
                float width=wordmark(YOUTUBE,82,y,23);
                if(width==0){brand(Title.VIDEO,r.name,82,y,.92f);width=(42+measure("YouTube",24,bold))*.92f;}
                text("channels",82+width+9,y,19,MUTED,medium);
                return true;
            case SearchRows.SPOTIFY:case SearchRows.FIVE:
            case SearchRows.PRIME:case SearchRows.BBC:case SearchRows.NETFLIX:
            case SearchRows.ITV:case SearchRows.FOUR:case SearchRows.LIVE:
                brand(Title.GUIDE,r.name,82,y,.96f);return true;
            default:return false;
        }
    }
    void rail(Rail r,float y,boolean focused,float alpha){
        float w=width(r),ht=height(r),pitch=step(r);
        float target=Navigation.windowStart(r.pos,r.list.size(),columns(r))*pitch;
        r.track=ease(r.track,target,59);
        int old=global;global=(int)(global*alpha);
        if(!r.name.isEmpty()&&!(h.page==APPS&&r.style==Rail.GRID)&&!searchBrand(r,y)){
            float font=20.5f;
            shadow(true);
            text(fit(r.name,845,font,medium),82,y,font,focused?WHITE:0xffedf0f5,medium);
            shadow(false);
        }
        float top=y+20;
        c.save();c.clipRect(LEFT_EDGE,0,RIGHT_EDGE,720);
        int start=Math.max(0,(int)(r.track/pitch)-1);
        int end=Math.min(r.list.size(),start+columns(r)+3);
        for(int i=start;i<end;i++)if(!focused||i!=r.pos)railTile(r,i,top,w,ht,pitch,false);
        if(focused&&r.pos>=0&&r.pos<r.list.size())railTile(r,r.pos,top,w,ht,pitch,true);
        c.restore();
        global=old;
    }
    void shelves(){
        boolean grid=h.page==APPS&&!h.catalog.rails.isEmpty()&&h.catalog.rails.get(0).apps();
        boolean library=h.page==LIBRARY&&!h.catalog.rails.isEmpty();
        if(library){c.save();c.clipRect(0,119,1280,720);}
        if(grid){
            if(!h.simple){
                shadow(true);text("Your apps",82,166,30,WHITE,medium);shadow(false);
            }
            c.save();c.clipRect(0,h.simple?118:175,1280,720);
        }
        float y=top()-scroll;
        float entrance=phase(pageStart,280);
        y+=12*(1-entrance);
        for(int i=0;i<h.catalog.rails.size();i++){
            Rail r=h.catalog.rails.get(i);
            float ht=extent(r);
            if(i>0&&h.page==FOR_YOU&&h.showSpotlight&&h.row==0&&reveal>.995f)break;
            if(y>697&&h.row!=i+1)break;
            boolean active=h.row==i+1;
            float at=active||simplePage()||!h.showSpotlight?1f:Math.max(0,Math.min(1,(y-290)/47));
            if((simplePage()||!h.showSpotlight)&&y<top()-8&&!active)at=Math.min(at,Math.max(0,(y-top()+50)/42));
            if(y+ht>=0&&at>.02f)rail(r,y,active,at*(.69f+.31f*entrance));
            y+=ht;
        }
        if(grid||library)c.restore();
        rowProgress(h.row-1,h.catalog.rails.size());
    }
    void rowProgress(int index,int count){
        if(count<2||index<0){position=0;return;}
        float target=Math.min(1,index/(count-1f));
        if(scrollKeyAt<0||scrollLayer!=0||h.panels.mode!=0||now-scrollKeyAt>=Navigation.SCROLL_VISIBLE_MS){
            position=target;return;
        }
        position=ease(position,target,62,.002f);
        float track=276,thumb=Math.max(27,track/count),start=246;
        scrollTrack(34,start,track);
        scrollBar(34,start+position*(track-thumb),thumb);
    }
    // A 24-unit icon box and the measured label are centred as a single group.
    // Selection affects the material only. The button and its neighbours never move.
    void detailAction(int id,String label,float x,float y,float w,boolean checked,boolean focus){
        final float cy=y+PILL_HEIGHT/2;
        glassPill(x,y,w,focus);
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
            if(t.origin==Title.VIDEO)sub=t.feed;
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
                float w=i==4?PILL_HEIGHT:Math.round(measure(longest,20,medium))+84;
                detailAction(i,actions[i],bx,375,w,i==1?saved:i==2&&liked,d.row==0&&d.button==i);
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
    void searchIcon(float x,float y,int col){symbols.draw("search-apps",x,y,30,col);}
    void keySymbol(String key,float x,float y,int col,boolean shift){
        String id=key.equals("search")?"search-apps":key.equals("delete")?"backspace":key;
        if(key.length()>1&&symbols.draw(id,x,y,26,col)){
            if(key.equals("shift")&&shift)box(x-7,y+13,14,2,1,col);
        }else{
            float size=key.length()==1?27:16;
            center(key,x,y+size*.31f,size,col,regular);
        }
    }
    void keyboard(Finder f){
        c.save();c.translate(0,19*(1-phase(f.typingAt,200)));
        // Five live matches fit above the original full-size keys. Up enters the row.
        int total=f.previewCount();
        if(total>0){
            float w=Navigation.across(5,17),ht=94;
            for(int i=0;i<total;i++){
                Title t=f.list.get(i);
                int style=t.origin==Title.APP?Rail.APPS:t.id.startsWith(SpotifySearch.PREFIX)?Rail.MUSIC:Rail.SMALL;
                card(t,82+i*(w+17),205,w,ht,f.area==Finder.PREVIEW&&i==f.preview,1,style);
            }
        }else if(f.waiting){
            dialogs.waiting(526,253,12);text("Searching Plex…",551,260,21,WHITE,medium);
        }else if(!f.query.trim().isEmpty()){
            String empty=f.canYouTube()?"Press Search to check YouTube":"No matches on this TV";
            center(empty,640,260,21,WHITE,medium);
        }else center("Enter a title, an app or a channel",640,260,21,WHITE,regular);
        settingsPane(104,315,1072,362,31);
        keyGrid(f.keys,f.area==Finder.KEYS,false);
        c.restore();
    }
    void keyGrid(TvKeys keys,boolean active,boolean password){
        for(int row=0;row<4;row++)for(int col=0;col<TvKeys.count(row);col++){
            float x=132+TvKeys.start(row,col)*102.6f,y=338+row*80,w=TvKeys.span(row,col)*102.6f-10;
            String label=keys.label(row,col);
            boolean selected=active&&keys.row==row&&keys.col==col;
            int color=selected?INK:WHITE;
            if(selected)box(x-2,y+2,w+4,73,16,0x55000000);
            box(x,y,w,70,15,selected?accent:label.equals("search")?0x65ffffff:
                label.length()>1?0x38ffffff:0x19ffffff);
            c.save();c.translate(x+w/2,y+35);c.scale(1.18f,1.18f);
            if(password&&"search".equals(label))center(keys==h.plezy.input?"Save":"Join",0,6.5f,20,color,medium);
            else keySymbol(label,0,0,color,keys.shift);c.restore();
            if(row==0&&!keys.symbols)right(TvKeys.NUM[0].substring(col,col+1),x+w-9,y+19,15,selected?0xff4e4e4e:0xffc6c6c6,regular);
        }
    }
    void playerEntry(Panels menu){
        TvKeys keys=h.plezy.input;
        settingsBackground();
        text(menu.heading,108,108,34,WHITE,medium);
        settingsPane(104,142,1072,77,25);
        symbols.draw("person",149,180,27,accent);
        float pos=measure(keys.query.substring(0,keys.cursor),23,regular),start=183-Math.max(0,pos-953);
        c.save();c.clipRect(178,150,1150,210);
        if(keys.query.isEmpty())text("Name shown in Plezy",187,188,23,MUTED,regular);
        else text(keys.query,start,188,23,WHITE,regular);
        box(start+pos,165,2,28,1,accent);c.restore();
        settingsPane(104,250,1072,429,31);
        text("Use a unique name from Plezy’s profile picker",135,303,21,MUTED,medium);
        keyGrid(keys,true,true);
    }
    void wifiEntry(Panels menu){
        TvKeys keys=menu.devices.input;
        settingsBackground();
        text(fit(menu.heading,1028,34,medium),108,108,34,WHITE,medium);
        settingsPane(104,142,1072,77,25);
        symbols.draw("privacy",149,180,27,accent);
        boolean eye=menu.devices.eyeFocused,visible=menu.devices.revealPassword;
        int count=keys.query.codePointCount(0,keys.query.length());
        String value=visible?keys.query:new String(new char[count]).replace('\0','•');
        int cursor=visible?keys.cursor:keys.query.codePointCount(0,keys.cursor);
        if(value.isEmpty())text("Wi-Fi password",183,189,24,MUTED,regular);
        else{
            float pos=measure(value.substring(0,cursor),23,regular),start=183-Math.max(0,pos-736);
            c.save();c.clipRect(178,150,939,210);
            text(value,start,188,23,WHITE,regular);if(!eye)box(start+pos,165,2,28,1,accent);c.restore();
        }
        box(957,154,205,53,27,eye?accent:0x2affffff);
        symbols.draw(visible?"hide":"visible",984,180,23,eye?INK:WHITE);
        text(visible?"Hide password":"Show password",1006,187,18.5f,eye?INK:WHITE,medium);
        settingsPane(104,250,1072,429,31);
        text(eye?"Down to return to the keyboard":"Select Join to connect",135,303,21,MUTED,medium);
        right(visible?"Hides after 15 seconds":"Menu to show password",1142,303,18,MUTED,regular);
        keyGrid(keys,!eye,true);
    }
    void miniApp(String pkg,float x,float y,float w,float ht){
        // Keep the TV banner composition at every size, including square mobile icons.
        c.save();c.translate(x,y);c.scale(w/192f,ht/108f);
        appImage(pkg,0,0,192,108,15);
        c.restore();
    }
    void updatePrompt(Panels m,float speed){
        c.save();c.translate(0,(1-speed)*21);
        modal(321,184,638,352,34);
        disc(640,250,34,0x2cffffff);symbols.draw("download",640,250,37,accent);
        center("Update available",640,332,33,WHITE,medium);
        String version=h.updates.version();
        center(version.isEmpty()?"A new version of Simply TV is ready.":"Simply TV "+version+" is ready.",640,374,21,0xffe7e7e7,regular);
        center("Would you like to install it now?",640,405,21,0xffe7e7e7,regular);
        for(int i=0;i<2;i++){
            float x=410+i*238;
            actionPill(i==0?"Install now":"Later","",x,444,222,m.index==i);
        }
        c.restore();
    }
    // Text actions and the search field share the same borderless surface.
    private static final float PILL_HEIGHT=56;
    private void glassPill(float x,float y,float w,boolean focused){
        final float r=PILL_HEIGHT/2;
        if(focused||h.highContrast){box(x,y,w,PILL_HEIGHT,r,focused?accent:0xff222222);return;}
        frost(x,y,w,PILL_HEIGHT,r,64);
        gradient(x,y,w,PILL_HEIGHT,0x38ffffff,0x21ffffff,false,r);
    }
    void actionPill(String label,String icon,float x,float y,float w,boolean focus){
        glassPill(x,y,w,focus);
        int ink=focus?INK:WHITE;
        float cy=y+PILL_HEIGHT/2,gap=icon.isEmpty()?0:36;
        String shown=fit(label,w-gap-32,20,medium);
        float left=x+(w-measure(shown,20,medium)-gap)/2;
        if(gap!=0)symbols.draw(icon,left+12,cy,25,ink);
        text(shown,left+gap,cy+7,20,ink,medium);
    }
    void microphone(float cx,float cy,int color){
        box(cx-4.8f,cy-12,9.6f,15.3f,5,color);
        paint(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.2f);p.setStrokeCap(Paint.Cap.ROUND);
        rect.set(cx-8.8f,cy-10,cx+8.8f,cy+7);
        c.drawArc(rect,0,180,false,p);c.drawLine(cx,cy+7,cx,cy+11,p);
        p.setStrokeCap(Paint.Cap.BUTT);p.setStyle(Paint.Style.FILL);
    }
    private static final int[] DOTS={0xff4285f4,0xffea4335,0xfffbbc04,0xff34a853};
    private float voiceEnergy;
    void voiceSheet(){
        VoiceInput v=h.voice;
        boolean live=v.phase==VoiceInput.READY,failed=v.phase==VoiceInput.FAILED;
        boolean preparing=v.phase==VoiceInput.STARTING||v.phase==VoiceInput.PROCESSING;
        float reveal=phase(v.entered,245);
        softBackground();
        frost(0,0,1280,720,0,(int)(135*reveal));
        gradient(0,0,1280,720,0x40000000,0x99000000,false);
        c.save();c.translate(0,(1-reveal)*18);
        global=Math.round(reveal*255);
        long age=Math.max(0,now-v.entered);
        voiceEnergy=live?ease(voiceEnergy,v.level,62,.02f):0;
        for(int i=0;i<4;i++){
            float length=0,hop=0;
            if(!h.reduceMotion){
                if(live){
                    length=voiceEnergy*35*(.66f+.34f*(float)Math.cos(age*.016+i*1.75));
                    if(voiceEnergy<.1f)hop=2.75f*(float)Math.sin(age*.004-i*.86);
                    more=true;
                }else if(preparing){
                    hop=8*(float)Math.sin(age*.009-i*.86);more=true;
                }
            }
            float cx=640+(i-1.5f)*39,cy=267+hop;
            box(cx-11,cy-11-length,22,22+2*length,11,DOTS[i]);
        }
        String title=failed?v.problem:!v.partial.isEmpty()?v.partial:live?"Listening…":
            v.phase==VoiceInput.PROCESSING?"Searching…":v.phase==VoiceInput.ASKING?"Allow microphone access":"Voice search";
        center(fit(title,1016,43,medium),640,379,43,WHITE,medium);
        String hint=live?(v.partial.isEmpty()?"Say a film, show or video title":"Press Select when you’re done"):
            failed?"Search with the TV keyboard or dictate on your phone.":v.phase==VoiceInput.ASKING?"Speak after you grant permission":
            v.phase==VoiceInput.PROCESSING?"Finding matches on your TV":"Getting ready…";
        center(hint,640,427,22,0xffeeeeee,regular);
        if(failed){
            box(423,473,204,52,26,v.tryPhone?0x42ffffff:WHITE);
            box(645,473,212,52,26,v.tryPhone?WHITE:0x42ffffff);
            symbols.draw("phone",689,499,23,v.tryPhone?INK:WHITE);
            center("Use phone",767,506,20,v.tryPhone?INK:WHITE,medium);
            center("Type instead",525,506,20,v.tryPhone?WHITE:INK,medium);
        }
        global=255;c.restore();
    }
    void search(){
        Finder f=h.finder;
        boolean typing=f.keyboard(),field=f.area==Finder.FIELD;
        boolean voice=f.area==Finder.VOICE,clear=f.area==Finder.CLEAR;
        boolean mic=h.voice.available();
        boolean phone=!mic&&h.updates.production();
        float x=82,y=133,w=mic||phone?1047:1116,ht=PILL_HEIGHT,base=169;
        float end=x+w,clearAt=end-30;
        glassPill(x,y,w,field);
        int col=field?INK:WHITE,secondary=field?0xff383838:0xffeeeeee;
        symbols.draw("search-apps",117,161,26,col);
        if(mic||phone){
            glassPill(1142,y,PILL_HEIGHT,voice);
            microphone(1170,161,voice?INK:WHITE);
        }
        float start=148;
        String before=f.query.substring(0,Math.min(f.query.length(),f.keys.cursor));
        float cursor=measure(before,22,regular),shift=Math.max(0,cursor-(end-start-120));
        c.save();c.clipRect(start-7,y+5,end-112,y+ht-5);
        if(f.query.isEmpty())text(voice?"Voice search":"Search movies, shows, apps and videos",start,base,21,secondary,regular);
        else text(f.query,start-shift,base,22,col,regular);
        if(typing)box(start+cursor-shift-4,base-25,2.5f,32,1,accent);
        c.restore();
        if(!f.query.isEmpty()){
            if(clear)disc(clearAt,161,22,accent);
            int ink=clear?INK:col;
            stroke(clearAt-6,155,clearAt+6,167,2.3f,ink);stroke(clearAt-6,167,clearAt+6,155,2.3f,ink);
        }
        if(!typing&&!field&&(f.youtubeBusy||f.waiting||f.listings.busy))dialogs.waiting(end-89,161,10);
        if(typing){keyboard(f);return;}
        boolean recent=f.recentCount()>0;
        if(recent){
            float tx=x;
            for(int i=0;i<f.recentCount();i++){
                String term=fit(h.catalog.queries.get(i),151,17,regular);
                float chip=measure(term,17,regular)+52;
                boolean highlight=i==f.recent&&f.area==Finder.RECENT;
                int color=highlight?INK:WHITE;
                box(tx,223,chip,44,22,highlight?accent:0x29ffffff);
                outline(tx+13,237,16,16,8,1.6f,color);
                stroke(tx+21,241,tx+21,245,1.4f,color);stroke(tx+21,245,tx+25,247,1.4f,color);
                text(term,tx+38,251,17,color,regular);tx+=chip+12;
            }
        }
        float startY=recent?309:240;
        if(!f.browse.isEmpty()){
            float target=0,dy=startY;
            int chosen=f.area==Finder.RESULTS?f.shelf:0;
            for(int i=0;i<=chosen;i++){
                Rail r=f.browse.get(i);
                if(i==chosen&&dy+height(r)+55>698)target=dy-startY;
                dy+=extent(r);
            }
            f.lift=ease(f.lift,target,61);
            c.save();c.clipRect(0,startY-29,1280,720);
            dy=startY-f.lift;
            for(int i=0;i<f.browse.size()&&dy<748;i++){
                Rail r=f.browse.get(i);
                if(dy+extent(r)>startY-29){
                    boolean focused=f.area==Finder.RESULTS&&f.shelf==i;
                    rail(r,dy,focused,1);
                    if(!f.query.isEmpty()&&focused&&r.item()!=null&&!r.apps()){
                        Title t=r.item();
                        shadow(true);
                        right(fit(Title.words(t.title,t.year),785,18,medium),1198,dy,18,0xffeeeeee,medium);
                        shadow(false);
                    }
                }
                dy+=extent(r);
            }
            if(!f.category.isEmpty()&&f.current()!=null){
                Title t=f.current();
                text(fit(t.title,1100,29,medium),82,startY+235,29,WHITE,medium);
                resultInfo(t,startY+272);
                paragraph(blurb(t),82,startY+318,920,20,WHITE,regular,2,28);
            }
            c.restore();
            if(f.area==Finder.RESULTS)rowProgress(f.shelf,f.browse.size());
        }else{
            boolean pending=f.waiting||f.youtubeBusy||f.listings.busy;
            String message=pending?"Searching…":f.query.isEmpty()?"Find something to watch":"No matches on this TV";
            center(message,640,352,25,WHITE,medium);
            String hint=f.videoIssue.isEmpty()?"Select the search field to type":f.videoIssue;
            if(!pending)center(hint,640,393,19,MUTED,regular);
        }
    }
    void nativeThumb(Bitmap b,GoogleResults.Result r,float x,float y,float w,float ht,float radius){
        c.save();clip(x,y,w,ht,radius);
        gradient(x,y,w,ht,colors[(r.name.hashCode()&Integer.MAX_VALUE)%colors.length],0xff111925,true);
        if(b==null){
            disc(x+w*.95f,y+ht*.97f,ht*.77f,0x10b7dbff);
            disc(x+w*.85f,y+ht*.84f,ht*.46f,0x11e1d4ff);
            triangle(x+w*.47f,y+ht*.5f,ht*.12f,0xaaedf2ff);
        }else cover(b,x,y,w,ht,255,.5f,.47f);
        c.restore();outline(x+.6f,y+.6f,w-1,ht-1,radius,1,0x33ffffff);
    }
    void searchResults(){
        GoogleResults g=h.resultsScreen;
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
        right(g.channel!=null?"Your subscriptions":"YouTube",1195,80,19,MUTED,medium);
        if(g.loading||r==null){
            center(g.loading?(g.channel!=null?"Loading uploads…":"Searching YouTube…"):g.error,640,358,26,WHITE,regular);
            if(g.loading){
                float q=(now%1200)/1200f;
                box(445,404,390,4,2,0x44ffffff);box(445+q*310,404,80,4,2,accent);if(!h.reduceMotion)more=true;
            }else center("Press Select to try again or Back to return.",640,406,18,MUTED,regular);
            return;
        }
        int old=global;
        float anim=phase(g.changed,220);
        c.save();c.translate(0,(1-anim)*7);global=(int)(255*(.69f+.31f*anim));
        brand(Title.VIDEO,"YouTube",83,169,1f);
        float fs=38;
        while(fs>27&&measure(r.name,fs,medium)>722)fs-=1;
        float next=paragraph(r.name,81,224,723,fs,WHITE,medium,2,fs+5);
        text(fit(r.meta,714,19,medium),83,next,19,0xffc0dafa,medium);
        if(!r.summary.isEmpty())paragraph(r.summary,83,next+35,718,19,0xffe6edf7,regular,next>280?2:3,25);
        else{
            triangle(84,next+33,7,accent);
            text("Select to watch on YouTube",108,next+39,18,accent,medium);
        }
        if(!r.attribution.isEmpty())text(fit(r.attribution,617,15,regular),83,398,15,MUTED,regular);
        nativeThumb(g.thumbnail(r),r,842,145,354,236,21);
        global=old;c.restore();
        text(g.channel!=null?"Latest uploads":"Videos on YouTube",82,469,19,WHITE,medium);
        text("Press Menu for channel options",279,469,15,MUTED,regular);
        float w=Navigation.across(4),pitch=w+20,ht=w*.5625f;
        g.offset=ease(g.offset,Navigation.windowStart(g.position,g.list.size(),4)*pitch,52);
        c.save();c.clipRect(LEFT_EDGE,470,RIGHT_EDGE,711);
        for(int i=0;i<g.list.size();i++){
            float left=82+pitch*i-g.offset,top=491;
            if(left+w<=LEFT_EDGE||left>=RIGHT_EDGE)continue;
            boolean edge=startEdge(left,top,w,ht+60);
            GoogleResults.Result it=g.list.get(i);
            boolean selected=i==g.position;
            if(selected)outline(left-4,top-4,w+8,ht+8,14,3.5f,accent);
            nativeThumb(g.thumbnail(it),it,left,top,w,ht,10);
            text(fit(it.name,w,17,medium),left,668,17,selected?WHITE:0xffdfe5f0,medium);
            text(fit(it.meta,w,14,regular),left,691,14,MUTED,regular);
            if(edge)finishEdge(left,top,w,ht+60);
        }
        c.restore();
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
        if(height<408)scrollBar(1234,Math.min(608-Math.max(8,height),y),Math.max(8,height));
        if(d.current()!=null)text(fit(d.current().title,455,20,medium),82,666,20,WHITE,medium);
        right(d.letters?"Choose a letter, then press Select":"Menu for A–Z    ·    Rewind or Fast Forward to jump",1196,666,17,MUTED,regular);
    }
    void channelLead(Title current){
        String label=current.title,sub;
        if(current.origin==Title.CHANNEL)sub="Browse the latest uploads from this channel";
        else if(current.id.equals("youtube-channels"))sub="Browse "+h.tube.subscriptions.size()+" channels by name";
        else sub="Show videos from your subscriptions on this TV";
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
        reveal=ease(reveal,h.row==0?1:0,78,.002f);
        scroll=ease(scroll,targetScroll,54);compact=ease(compact,h.row>1&&!simplePage()?1:0,52,.003f);
        Title t=h.selected();
        boolean showChannel=h.rail()!=null&&h.rail().style==Rail.CHANNELS&&h.detail==null;
        if(showChannel)softBackground();else scene(t,h.detail!=null);
        if(h.highContrast)box(0,0,1280,720,0,0x67000817);
        if(h.detail!=null){detail(t);return;}
        c.save();c.clipRect(0,118,1280,720);
        if(h.page==SEARCH)search();
        else if(h.profileApps.empty()){
            boolean focus=h.row>0;
            shadow(true);
            center("Your apps",640,310,40,WHITE,medium);
            center("Choose what appears on this profile. Other profiles stay the same.",640,354,21,WHITE,regular);
            shadow(false);
            Rail empty=h.catalog.rails.isEmpty()?null:h.catalog.rails.get(0);
            boolean shop=empty!=null&&empty.list.size()>1;
            int selected=focus&&empty!=null?empty.pos:-1;
            actionPill("Choose apps","add",shop?400:525,395,230,selected==0);
            if(shop)actionPill(empty.list.get(1).title,"download",650,395,230,selected==1);
        }
        else{
            if(!simplePage()&&h.showSpotlight){
                if(showChannel)channelLead(h.rail().item());
                else lead(t);
            }else if(h.page==APPS&&h.catalog.rails.isEmpty()){
                center("No visible apps",640,315,33,WHITE,medium);
                center("Press OK to choose apps",640,362,22,WHITE,regular);
            }else if(h.page==LIBRARY&&h.catalog.rails.isEmpty()){
                sheet(82,205,616,257,30);
                text("Your library",121,279,36,WHITE,regular);
                paragraph("Open a title and choose Watchlist to save it here. Your likes and unfinished titles will appear here too.",121,331,510,21,0xffe5ecf5,regular,3,30);
            }
            shelves();
        }
        c.restore();
        tabHeader();
        if(h.showSpotlight&&h.row==0&&t!=null&&backdrop!=null&&h.catalog.features.size()>1&&h.rotate){
            images.get(h.catalog.features.get((h.hero+1)%h.catalog.features.size()),Artwork.HERO,4);
        }
    }
    static String clockText(boolean twelve,Date when){
        return android.text.format.DateFormat.format(twelve?"h:mm a":"HH:mm",when).toString().toUpperCase(Locale.getDefault());
    }
    private boolean format12;
    String clockTime(){
        long bucket=System.currentTimeMillis()/60000;
        if(bucket!=minute||format12!=h.clock12){
            minute=bucket;format12=h.clock12;time=clockText(format12,new Date());
        }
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
        float a=full?gallery.mix(now):1;
        if(a<1){more=true;cover(gallery.prior,x,y,w,height,255,.5f,.5f);}
        cover(b,x,y,w,height,Math.round(a*255),.5f,.5f);
        if(!full)gradient(x,y,w,height,0x00060b13,0x7a060b13,false);
        c.restore();
    }
    final SessionPolicy.SaverFade saverFade=new SessionPolicy.SaverFade();
    private Bitmap saverMenu;
    // The page can be drawn live. A menu's rows are replaced when the saver
    // opens, so retain just the outgoing menu frame, in RAM, for the blend.
    void beforeAmbient(){
        saverMenu=null;
        if(h.reduceMotion||!h.active||h.floating()||h.guard.inaccessible()||h.pin!=null||
            h.google.step!=GoogleLogin.Step.OFF||getWidth()==0||getHeight()==0)return;
        switch(h.panels.mode){
            case Panels.ACCOUNT:case Panels.SETTINGS:case Panels.WALLPAPERS:
            case Panels.PROFILES:case Panels.PROFILE_APPS:case Panels.TIME:break;
            default:return;
        }
        if(saverFade.opacity(SystemClock.uptimeMillis())>0)return;
        Canvas old=c;
        try{
            Bitmap frame=Bitmap.createBitmap(1280,720,Bitmap.Config.RGB_565);
            Canvas buffer=new Canvas(frame);
            buffer.scale(1280f/getWidth(),720f/getHeight());
            draw(buffer);
            frame.prepareToDraw();saverMenu=frame;
        }catch(RuntimeException|OutOfMemoryError unavailable){saverMenu=null;}
        finally{c=old;}
    }
    void stopSaverFade(){
        saverMenu=null;
        saverFade.target(h.panels.mode==Panels.AMBIENT,true,SystemClock.uptimeMillis());
    }
    private void underSaver(){
        if(h.guard.inaccessible()){saverMenu=null;c.drawColor(0xff101010);}
        else if(saverMenu!=null)cover(saverMenu,0,0,1280,720,255,.5f,.5f);
        else if(h.welcome.visible)h.welcome.draw(this);
        else if(!h.panels.back.isEmpty())softBackground();
        else if(h.resultsScreen.showing)searchResults();
        else page();
    }
    boolean drawAmbientSurface(Canvas target){
        Canvas old=c;int opacity=global;long time=now;boolean before=more;
        c=target;global=255;now=SystemClock.uptimeMillis();more=false;
        c.save();
        try{c.scale(c.getWidth()/1280f,c.getHeight()/720f);ambient();return more;}
        finally{c.restore();c=old;global=opacity;now=time;more=before;}
    }
    void ambient(){
        int dim=SessionPolicy.dimAlpha(h.wallpapers.brightness);
        if(dim==255){box(0,0,1280,720,0,0xff000000);return;}
        photo(0,0,1280,720,0,true);
        gradient(0,337,1280,383,0x00030a14,0x8c02050a,false);
        long wall=System.currentTimeMillis(),minute=wall/60000;
        float drift=h.reduceMotion?1:Navigation.smooth(wall%60000/2200f);
        if(drift<1)more=true;
        float x=60+((minute-1)*17%47)*(1-drift)+(minute*17%47)*drift;
        c.save();c.translate(0,-(((minute-1)*13%43)*(1-drift)+(minute*13%43)*drift));
        shadow(true);
        text(clockTime(),x,580,106,WHITE,light);
        text(saverDate(),x+5,628,25,WHITE,regular);
        int current=h.wallpapers.shown;
        if(current>=0){
            float mix=h.wallpapers.mix(now);
            int previous=h.wallpapers.previousId;
            int original=global;
            if(previous>=0&&previous!=current&&mix<1){
                boolean outgoing=mix<.5f;
                current=outgoing?previous:current;
                global=Math.round(original*Navigation.smooth(Math.abs(mix-.5f)*2.3f));
            }
            if(global>0)right(Wallpapers.TITLES[current],1201,601,20,WHITE,medium);
            global=original;
            right("Romain Guy",1201,628,17,0xeaffffff,regular);
        }
        shadow(false);c.restore();
        if(dim>0)box(0,0,1280,720,0,dim<<24);
    }
    private static final String[] PAPER_OPTIONS={"Preview","Start after","Rotate photos","Brightness","Show on Home"};
    private static final String[] PAPER_ICONS={"play","clock","refresh","contrast","home"};
    private float paperScroll,paperShade,paperLevel;
    private long paperEntry=-1,paperMinute=-1;
    private String paperDate="";
    private String saverDate(){
        long bucket=System.currentTimeMillis()/60000;
        if(paperMinute!=bucket){
            paperMinute=bucket;
            paperDate=android.text.format.DateFormat.format("EEEE, d MMMM",new Date()).toString();
        }
        return paperDate;
    }
    void wallpaperPanel(){
        Wallpapers g=h.wallpapers;
        int focus=h.panels.index,candidate=g.candidate();
        boolean browsing=focus>=Wallpapers.OPTIONS;
        float first=Math.max(0,Math.min(candidate-2,Wallpapers.FILES.length-5));
        float shade=focus==Wallpapers.LIGHT?SessionPolicy.dimAlpha(g.brightness):0;
        if(paperEntry!=drawerStart){
            paperEntry=drawerStart;paperScroll=first;paperLevel=g.brightness;paperShade=shade;
        }
        paperScroll=ease(paperScroll,first,83,.002f);
        paperLevel=ease(paperLevel,g.brightness,55,.01f);
        paperShade=ease(paperShade,shade,90);
        float open=phase(drawerStart,245);
        // A full-bleed preview. Dimming includes the clock but never the controls.
        scenic=true;photo(0,0,1280,720,0,true);
        gradient(0,0,689,720,0x54040306,0x00040306,true);
        gradient(550,0,730,720,0x00050409,0x56050409,true);
        shadow(true);
        text(clockTime(),68,247,96,WHITE,light);
        text(saverDate(),73,294,24,WHITE,regular);
        shadow(false);
        if(paperShade>0)box(0,0,1280,720,0,Math.round(paperShade)<<24);
        gradient(0,302,1280,418,0x00080a0f,0xef080a0f,false);
        // An aligned frosted panel keeps the photo visible even on a small TV.
        float x=774+(1-open)*44;
        if(!h.highContrast){
            frost(x,54,436,352,32,164);
            box(x,54,436,352,32,0x6908090c);
        }
        settingsPane(x,54,436,352,32);
        text("Screensaver",x+29,114,29,WHITE,medium);
        boolean preview=focus==Wallpapers.PREVIEW;
        int play=preview?INK:WHITE;
        box(x+269,78,143,52,26,preview?accent:0x27ffffff);
        symbols.draw("play",x+296,104,25,play);
        text("Preview",x+317,111,19,play,medium);
        for(int i=1;i<Wallpapers.OPTIONS;i++){
            boolean on=focus==i;
            int col=on?INK:WHITE;
            float cy=176+(i-1)*60;
            if(on)box(x+14,cy-27,408,54,27,accent);
            symbols.draw(PAPER_ICONS[i],x+43,cy,24,col);
            text(PAPER_OPTIONS[i],x+71,cy+6.5f,19,col,medium);
            if(i==Wallpapers.DELAY||i==Wallpapers.ROTATE){
                String value=i==Wallpapers.DELAY?SessionPolicy.label(g.delay):g.period();
                int tone=on?INK:0xffefefef;
                symbols.draw("left",x+283,cy,22,tone);
                center(value,x+339,cy+6.3f,18.5f,tone,medium);
                symbols.draw("right",x+395,cy,22,tone);
            }else if(i==Wallpapers.ON_HOME)toggle(x+359,cy,g.onHome,on);
            else{
                float left=x+237,point=left+12.4f*paperLevel;
                box(left,cy-3,124,6,3,on?0x33000000:0x42ffffff);
                if(paperLevel>0)box(left,cy-3,point-left,6,3,col);
                disc(point,cy,7.5f,col);
                center(String.valueOf(g.brightness),x+393,cy+6.3f,18.5f,col,medium);
            }
        }
        // Keep every photo reachable along one horizontal axis. Reserve both
        // margins for navigation cues, without clipping the selected photo.
        c.save();c.translate(0,(1-open)*30);
        shadow(true);
        text(Wallpapers.TITLES[candidate],70,475,27,WHITE,medium);
        text("Romain Guy  ·  4K",71,504,17.5f,0xffe4e4e4,regular);
        String hint=browsing?(candidate==g.index&&g.interval==0?"Current photo":"Select to keep this photo"):
            focus==Wallpapers.LIGHT?"Left or right to adjust  ·  Select to preview":
            focus==Wallpapers.ROTATE?"Turn rotation off to keep one photo":
            focus==Wallpapers.DELAY?"Starts when Simply TV is idle":
            focus==Wallpapers.ON_HOME?"Use these photos as your Home background":"";
        if(!hint.isEmpty())right(hint,1208,496,17.5f,WHITE,regular);
        shadow(false);
        c.save();c.clipRect(58,518,1222,690);
        for(int i=0;i<Wallpapers.FILES.length;i++){
            Bitmap b=g.small(i);
            float l=70+(i-paperScroll)*232;
            if(l>1222||l+212<58)continue;
            boolean focused=browsing&&i==candidate;
            float w=212,y=538,ht=119.25f;
            c.save();
            if(focused)c.scale(1.04f,1.04f,l+w/2,y+ht/2);
            if(b==null)box(l,y,w,ht,15,0xff303136);
            else banner(b,l,y,w,ht,15);
            if(focused)outline(l-3,y-3,w+6,ht+6,18,3.5f,accent);
            if(i==g.index){
                disc(l+w-23,y+23,13,accent);
                symbols.draw("check",l+w-23,y+23,19,INK);
            }
            c.restore();
        }
        c.restore();
        if(first>0)symbols.draw("left",37,597.5f,31,WHITE);
        if(first+5<Wallpapers.FILES.length)symbols.draw("right",1243,597.5f,31,WHITE);
        c.restore();
    }
    void panel(){
        Panels menu=h.panels;
        float speed=phase(drawerStart,240);
        if(!settingsSurface)box(0,0,1280,720,0,((int)((menu.mode==Panels.ACCOUNT||menu.mode==Panels.QUICK_EDIT?92:121)*speed))<<24);
        if(menu.mode==Panels.ACCOUNT){quick.draw(menu,speed);return;}
        if(menu.mode==Panels.QUICK_EDIT){quick.edit(menu,speed);return;}
        if(menu.mode==Panels.PASSWORD){wifiEntry(menu);return;}
        if(menu.mode==Panels.PLAYER_NAME){playerEntry(menu);return;}
        if(menu.mode==Panels.PROMPT){updatePrompt(menu,speed);return;}
        if(DialogView.used(menu.mode)){dialogs.draw(speed);return;}
        float x=782+(1-speed)*115;
        modal(x,25,472,670,34);
        c.save();clip(x+1,26,470,668,33);
        boolean headIcon=(menu.mode==Panels.APP||menu.mode==Panels.APP_INFO)&&h.all.containsKey(menu.app);
        boolean hasMedia=h.showBadges&&menu.mode==Panels.TITLE&&menu.media!=null;
        if(hasMedia)serviceBadge(menu.media,x+53,72);
        if(headIcon)miniApp(menu.app,x+33,50,71,40);
        text(fit(menu.heading,headIcon?306:hasMedia?355:407,27,medium),x+(headIcon?118:hasMedia?86:32),82,27,WHITE,medium);
        float y=menu.sub.isEmpty()?115:paragraph(menu.sub,x+32,120,407,18,0xffd2dce8,regular,menu.mode==Panels.ABOUT||menu.mode==Panels.REMOTE?17:menu.mode==Panels.UPDATE?12:5,24)+12;
        float rowHeight=menu.mode==Panels.PINS||menu.mode==Panels.PROFILE_APPS||menu.mode==Panels.APP_UPDATES||menu.mode==Panels.MANAGE_APPS||menu.mode==Panels.QUICK_APPS?62:57;
        int count=Math.max(1,(int)((671-y)/rowHeight));
        float shift=Math.max(0,Math.min(menu.index-2,menu.rows.size()-count));
        drawerScroll=ease(drawerScroll,shift*rowHeight,50);
        drawerCursor=ease(drawerCursor,menu.index*rowHeight,45);
        c.save();c.clipRect(x,y-3,x+472,Math.min(671,y+count*rowHeight));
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
            float sx=x+43;
            if(!option.pkg.isEmpty()&&h.all.containsKey(option.pkg)){
                miniApp(option.pkg,sx-6,cy-18,64,36);sx+=74;
            }else if(!option.icon.isEmpty()){
                symbols.draw(option.icon,sx+10,cy,26,on?INK:0xffe1e1e1);sx+=40;
            }
            float cap=option.toggle?right-59:val.isEmpty()?right:right-14-measure(val,17,medium);
            text(fit(option.name,Math.max(42,cap-sx),20,medium),sx,cy+7,20,col,medium);
            if(option.toggle){
                sx=right-42;
                box(sx,cy-12,44,24,13,option.enabled?(on?INK:accent):(on?0x4f000000:0x40ffffff));
                disc(sx+(option.enabled?32:12),cy,8.7f,option.enabled?(on?WHITE:INK):(on?INK:WHITE));
            }else if(!val.isEmpty())right(val,right,cy+6,17,on?0xff494949:0xffd0d0d0,medium);
        }
        c.restore();
        if(menu.rows.size()>count){
            float range=648-y;
            float hh=range*count/menu.rows.size();
            float py=y+(range-hh)*shift/Math.max(1,menu.rows.size()-count);
            scrollBar(x+461,py,hh);
        }
        c.restore();
    }
    // Keep the quiet zone from ZXing. Whole device pixels per module keep the
    // edges sharp at both 720p and 1080p, including when the UI is scaled.
    private void qrPlate(Bitmap bits,float cx,float cy,int width){
        box(cx-width/2f,cy-width/2f,width,width,23,WHITE);
        float scale=Math.min(getWidth()/1280f,getHeight()/720f);
        int side=Math.max(1,(int)((width-14)*scale/bits.getWidth()))*bits.getWidth();
        c.save();c.scale(1f/scale,1f/scale);
        int l=Math.round(cx*scale-side/2f),top=Math.round(cy*scale-side/2f);
        rect.set(l,top,l+side,top+side);paint(WHITE);p.setFilterBitmap(false);
        c.drawBitmap(bits,null,rect,p);p.setFilterBitmap(true);c.restore();
    }
    private void phoneSheet(){
        PhoneInput form=h.phone;
        settingsBackground();settingsPane(164,143,952,434,40);
        symbols.draw("phone",240,219,31,0xffe1e8f2);
        text("Phone search",269,227,20,0xffe1e8f2,medium);
        if(!form.message.isEmpty()){
            text("Try again",225,316,40,WHITE,medium);
            paragraph(form.message,227,366,700,22,0xffeeeeee,regular,2,31);
            box(225,447,181,56,28,WHITE);center("New code",315,482,20,INK,medium);
            return;
        }
        text("Search with your phone",224,303,39,WHITE,medium);
        text("Scan with a phone on the same Wi-Fi.",226,362,23,0xfff0f0f0,regular);
        text("Tap your keyboard’s microphone, speak,",226,397,23,0xfff0f0f0,regular);
        text("then send your search.",226,430,23,0xfff0f0f0,regular);
        if(form.qr!=null){
            qrPlate(form.qr,904,360,306);
            long seconds=Math.max(0,(form.until-SystemClock.elapsedRealtime()+999)/1000);
            text("One search  ·  "+(seconds/60)+":"+(seconds%60<10?"0":"")+seconds%60+" left",227,503,18,MUTED,medium);

        }else dialogs.waiting(904,360,22);
    }
    // Every service uses the same frame. The QR and manual code always
    // belong to the same live challenge. Keep both out of navigation menus.
    void pairing(){
        GoogleLogin g=h.google;
        boolean google=g.step!=GoogleLogin.Step.OFF;
        Bitmap bits=google?g.qr:h.lib.pairingQR;
        boolean failed=google?g.step==GoogleLogin.Step.FAILED:h.pin!=null&&h.pin.isEmpty();
        String name=google?g.withYouTube?"Allow YouTube access":"Sign in with Google":"Sign in with Plex";
        settingsBackground();
        settingsPane(164,143,952,434,40);
        text(name,225,278,39,WHITE,medium);
        if(bits!=null){
            String link=google?g.url:"plex.tv/link";
            if(link.startsWith("https://"))link=link.substring(8);
            String code=google?g.code:h.pin;
            float size=25;while(size>12&&measure(link,size,regular)>480)size--;
            text(link,227,350,size,0xffe5e5e5,regular);
            size=65;while(size>16&&measure(code,size,medium)>485)size--;
            text(code,223,438,size,WHITE,medium);
            qrPlate(bits,902,360,318);
        }else if(failed){
            paragraph(google?g.why:h.lib.status,227,335,720,21,0xffededed,regular,3,28);
            box(225,438,179,56,28,accent);center("Try again",314.5f,473,20,INK,medium);
        }else{
            text(google&&"confirming".equals(g.status)?"Connecting your profile…":"Getting a secure code…",
                227,364,23,0xffe5e5e5,regular);
            dialogs.waiting(902,360,23);
        }
    }
    @Override protected void onDraw(Canvas canvas){
        h.appOpening.clearFocus();
        now=SystemClock.uptimeMillis();dt=lastFrame==0?16.7f:Math.min(45,Math.max(1,now-lastFrame));lastFrame=now;
        more=false;scenic=settingsSurface=false;global=255;accent=accents[h.theme];
        c=canvas;c.save();
        float fitScale=Math.min(getWidth()/1280f,getHeight()/720f);
        if(getWidth()*9!=getHeight()*16){
            if(!h.floating())c.drawColor(0xff000000);
            c.translate((getWidth()-1280*fitScale)/2,(getHeight()-720*fitScale)/2);
        }
        c.scale(fitScale,fitScale);c.clipRect(0,0,1280,720);
        if(opening!=null){
            if(openingAt==0)openingAt=now;
            if(h.reduceMotion||now-openingAt>=SimplyIntro.END||h.google.step!=GoogleLogin.Step.OFF)opening=null;
            else{
                more=true;
                if(now-openingAt<SimplyIntro.FADE){
                    opening.draw(c,now-openingAt,false);
                    c.restore();h.ready();if(h.active)postInvalidateOnAnimation();return;
                }
            }
        }
        boolean saving=h.panels.mode==Panels.AMBIENT;
        if(h.reduceMotion||h.floating()||h.switchingViewer!=null||h.guard.entering()||
            h.pin!=null||h.google.step!=GoogleLogin.Step.OFF)stopSaverFade();
        float saverAlpha=saverFade.opacity(now);
        if(h.floating()){
            if(h.panels.mode!=0)panel();
            quick.finish();
            String msg=h.notice();
            if(!msg.isEmpty()){
                float w=Math.min(980,measure(msg,19,medium)+62);
                sheet((1280-w)/2,625,w,56,28);center(msg,640,660,19,WHITE,medium);
            }
        }
        else if(h.switchingViewer!=null)settingsView.changingProfile();
        else if(h.guard.entering())h.guard.draw(this);
        else if(h.guard.locked&&h.panels.mode!=Panels.AMBIENT){
            // A late settings callback must never expose the underlying page while locked.
            if(h.panels.mode==Panels.PROFILES&&h.panels.rows.size()==h.panels.members.size())settingsView.profiles();
            else c.drawColor(0xff101010);
        }
        else if(h.pin!=null||h.google.step!=GoogleLogin.Step.OFF)pairing();
        else if(h.viewerStore.waiting()){
            softBackground();
            appImage(StoreData.AMAZON,528,250,224,126,18);
            center("Opening Amazon Appstore…",640,433,24,WHITE,medium);
        }
        else if(h.panels.mode==Panels.VIEWER_STORE)h.viewerStore.draw(this);
        else if(h.panels.storePicker())settingsView.profiles();
        else if(h.welcome.visible&&h.panels.mode!=Panels.AMBIENT&&h.panels.mode!=Panels.WALLPAPERS)h.welcome.draw(this);
        else if(h.panels.mode==Panels.PHONE)phoneSheet();
        else if(h.voice.showing())voiceSheet();
        else if(quick.transition()){ /* Both screens are painted together during the handoff. */ }
        else if(h.panels.mode==Panels.MOVE)h.panels.mover.draw(this);
        else if(saving){
            if(saverAlpha<1)underSaver();
            else{
                saverMenu=null;
                boolean before=more;ambient();
                // A native UHD surface drives its own frames above the UI.
                if(h.wallpapers.surfaceVisible())more=before;
            }
        }
        else if(h.panels.mode==Panels.WALLPAPERS)wallpaperPanel();
        else{
            boolean showingDirectory=h.panels.mode==Panels.SUBS&&h.tube.hasSetup()&&!h.panels.directory.channels.isEmpty();
            if(h.panels.editing())h.panels.editor.draw(this);
            else if(showingDirectory)directory();
            else if(h.panels.mode==Panels.PROFILES)settingsView.profiles();
            else if(h.panels.mode==Panels.PROFILE_APPS||DialogView.used(h.panels.mode)){
                settingsSurface=true;settingsBackground();
            }else if(h.panels.contains(Panels.SETTINGS)){
                settingsSurface=h.panels.mode!=Panels.SETTINGS&&h.pin==null&&h.google.step==GoogleLogin.Step.OFF;
                if(h.panels.mode!=Panels.PASSWORD&&h.panels.mode!=Panels.PLAYER_NAME)settingsView.settings();
            }
            else if(h.panels.contains(Panels.PROFILES))softBackground();
            else{
                settingsView.lastMode=-1;
                if(h.resultsScreen.showing)searchResults();else page();
            }
            if(h.panels.mode!=0&&!h.panels.editing()&&h.panels.mode!=Panels.SETTINGS&&h.panels.mode!=Panels.PROFILES&&!showingDirectory)panel();
            quick.finish();
            String msg=h.notice();
            if(!msg.isEmpty()){
                float width=Math.min(990,measure(msg,19,medium)+62);
                sheet((1280-width)/2,625,width,56,28);center(msg,640,660,19,WHITE,medium);
            }
        }
        // Blend the complete photo, shadows, brightness and clock as a single
        // surface. No extra layer or redraw loop while idle at either end.
        if(saving?saverAlpha<1:saverAlpha>0){
            more=true;
            if(saverAlpha>0){
                c.saveLayerAlpha(0,0,1280,720,Math.round(saverAlpha*255));
                int old=global;global=255;ambient();global=old;c.restore();
            }
        }
        if(opening!=null){
            float fading=(now-openingAt-SimplyIntro.FADE)/(float)(SimplyIntro.END-SimplyIntro.FADE);
            c.saveLayerAlpha(0,0,1280,720,Math.round(255*(1-Navigation.smooth(fading))));
            opening.draw(c,now-openingAt,false);c.restore();
        }
        else settingsView.arrival();
        h.appOpening.draw(this);
        c.restore();h.ready();
        if(more&&h.active)postInvalidateOnAnimation();
    }
}

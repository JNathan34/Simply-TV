package uk.plexpoint.tvhome;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.io.InputStream;

/** Transparent service headings, prepared once on the app icon worker. */
final class ProviderMark {
    private ProviderMark(){}
    static Bitmap onLight(Bitmap original){
        int w=original.getWidth(),h=original.getHeight();
        int[] ink=new int[w*h];
        original.getPixels(ink,0,w,0,0,w,h);
        for(int i=0;i<ink.length;i++){
            int v=ink[i],a=v>>>24;
            if(a==0)continue;
            int r=Color.red(v),g=Color.green(v),b=Color.blue(v);
            if(Math.min(r,Math.min(g,b))>215)ink[i]=a<<24|0x181818;
            else if(g>177)ink[i]=Color.argb(a,r*3/5,g*3/5,b*3/5);
        }
        return Bitmap.createBitmap(ink,w,h,Bitmap.Config.ARGB_8888);
    }
    static Bitmap load(Context context,String pkg,Drawable banner,Drawable icon){
        StoreData.Entry entry=StoreData.brand(pkg);
        if(entry==null)return null;
        String key=entry.mark;
        try{
            switch(key){
                case "itvx":case "channel4":case "channel5":case "netflix":
                    // These marks are published on a consistent single-colour field.
                    try(InputStream in=context.getAssets().open("setup/"+key+".webp")){
                        BitmapFactory.Options options=new BitmapFactory.Options();
                        options.inSampleSize=2;
                        return mask(BitmapFactory.decodeStream(in,null,options),key);
                    }
                case "prime":case "spotify":case "bbc":case "youtube":break;
                default:return null;
            }
            Drawable art=banner!=null?banner:icon;
            if(art==null||art.getConstantState()==null)return null;
            Drawable copy=art.getConstantState().newDrawable().mutate();
            float ratio=copy.getIntrinsicWidth()/(float)Math.max(1,copy.getIntrinsicHeight());
            if(ratio<.8f||ratio>2.6f)return null;
            int w=448,height=Math.round(w/ratio);
            Bitmap image=Bitmap.createBitmap(w,height,Bitmap.Config.ARGB_8888);
            copy.setBounds(0,0,w,height);copy.setAlpha(255);copy.draw(new Canvas(image));
            return mask(image,key);
        }catch(Exception unavailable){return null;}
    }
    private static int fade(int v,int from,int to){
        return Math.max(0,Math.min(255,(v-from)*255/(to-from)));
    }
    private static Bitmap mask(Bitmap b,String key){
        if(b==null)return null;
        int w=b.getWidth(),h=b.getHeight(),left=w,right=-1,top=h,bottom=-1,count=0;
        int[] pixels=new int[w*h];
        b.getPixels(pixels,0,w,0,0,w,h);
        for(int i=0;i<pixels.length;i++){
            int v=pixels[i],red=Color.red(v),green=Color.green(v),blue=Color.blue(v);
            int ink=0xffffff,a;
            switch(key){
                case "prime":a=fade(red,22,241);break;
                case "spotify":a=fade(green-red,14,166);ink=0x1ed760;break;
                case "bbc":
                    a=fade(red,132,238);
                    if(green<red*.76f)ink=0xff519b;
                    break;
                case "youtube":
                    a=fade(255-green,12,209);
                    if(red-green>40)ink=0xff0033;
                    break;
                case "netflix":a=fade(red-green,25,209);ink=0xff2634;break;
                case "itvx":a=fade(225-green,12,172);ink=0xe0ed51;break;
                case "channel4":a=fade(226-green,13,198);ink=0xa6ed8b;break;
                case "channel5":a=fade(red-blue,28,193);ink=0xffef33;break;
                default:return null;
            }
            a=a*Color.alpha(v)/255;pixels[i]=(a<<24)|ink;
            if(a<92)continue;
            int x=i%w,y=i/w;
            left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);count++;
        }
        // Unknown or updated app artwork should fall back to its readable name.
        if(count<120||left<2||top<2||right>w-3||bottom>h-3)return null;
        if(right-left<bottom-top&&!("channel4".equals(key)||"channel5".equals(key)))return null;
        if(right-left>7.6f*(bottom-top))return null;
        return Bitmap.createBitmap(pixels,(top-1)*w+left-1,w,right-left+3,bottom-top+3,Bitmap.Config.ARGB_8888);
    }
}

package uk.plexpoint.tvhome;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Centre the mark from the installed broadcaster's artwork once on the icon worker.
 * Channel 4 ships a heavily padded banner. 5 supplies a square vector as its banner. */
final class ChannelTile {
    private ChannelTile(){}
    static Bitmap render(Drawable icon,Drawable banner){
        Bitmap result=fit(icon);
        return result!=null||icon==banner?result:fit(banner);
    }
    private static Bitmap fit(Drawable art){
        if(art==null)return null;
        Rect saved=art.copyBounds();
        try{
            int h=288,w=Math.round(h*art.getIntrinsicWidth()/(float)Math.max(1,art.getIntrinsicHeight()));
            if(w<120||w>650)return null;
            Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            art.setBounds(0,0,w,h);
            art.draw(new Canvas(image));
            int background=image.getPixel(2,2);
            if(Color.alpha(background)!=255||distance(background,image.getPixel(w-3,h-3))>32)return null;
            int left=w,right=0,top=h,bottom=0;
            int[] line=new int[w];
            for(int y=0;y<h;y++){
                image.getPixels(line,0,w,0,y,w,1);
                for(int x=0;x<w;x++)if(distance(background,line[x])>72){
                    left=Math.min(left,x);right=Math.max(right,x);
                    top=Math.min(top,y);bottom=Math.max(bottom,y);
                }
            }
            if(bottom-top<18||right-left<12||left==0||top==0||right==w-1||bottom==h-1)return null;
            float factor=Math.min(390f/(right-left+1),194f/(bottom-top+1));
            Bitmap result=Bitmap.createBitmap(512,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(result);
            canvas.drawColor(background);
            canvas.translate(256,h*.5f);
            canvas.scale(factor,factor);
            canvas.translate(-(left+right+1)*.5f,-(top+bottom+1)*.5f);
            canvas.drawBitmap(image,null,new Rect(0,0,w,h),new Paint(Paint.FILTER_BITMAP_FLAG));
            return result;
        }catch(RuntimeException unavailable){return null;}
        finally{art.setBounds(saved);}
    }
    private static int distance(int a,int b){
        return Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+
            Math.abs(Color.blue(a)-Color.blue(b));
    }
}

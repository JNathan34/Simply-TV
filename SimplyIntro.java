package uk.plexpoint.tvhome;

import android.graphics.*;

/** One motion mark for the launcher and the short Fire TV handoff.
 * All geometry uses the 1280 x 720 design surface and the 96-unit ribbon.
 * Nothing is loaded from the network or decoded on a frame. */
public final class SimplyIntro {
    public static final long FADE=1280,END=1510;
    private static final String BRAND="Simply TV";
    private static final Shader.TileMode CLAMP=Shader.TileMode.CLAMP;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Path mark=new Path(),fold=new Path(),tip=new Path(),upper=new Path();
    private final Shader violet=new RadialGradient(0,0,1,0xff392c8e,0x00392c8e,CLAMP);
    private final Shader sea=new RadialGradient(0,0,1,0xff136994,0x00136994,CLAMP);
    private final Shader light=new RadialGradient(0,0,1,0xff94f3ff,0x0071d0fb,CLAMP);
    private final Shader cyan=new LinearGradient(11,17,37,48,0xff98fff5,0xff06ccdf,CLAMP);
    private final Shader ribbon=new LinearGradient(20,59,82,33,
        new int[]{0xffad86fa,0xff6479fc,0xff7cedff},new float[]{0,.28f,1},CLAMP);
    private final Shader top=new LinearGradient(7,0,68,0,
        new int[]{0xff4775f5,0xff5ca9fa,0x0071dbff},new float[]{0,.50f,1},CLAMP);
    private final Shader tail=new LinearGradient(5,91,42,77,0xff3972f5,0xff85f6ff,CLAMP);
    private final Shader sheen=new LinearGradient(-19,0,19,0,
        new int[]{0x00ffffff,0xacffffff,0x00ffffff},new float[]{0,.5f,1},CLAMP);
    private final Matrix slide=new Matrix();
    private final float width,baseline;

    public SimplyIntro(Typeface face){
        ink.setTypeface(face);ink.setTextSize(64);ink.setLetterSpacing(-.028f);
        width=ink.measureText(BRAND);
        Rect r=new Rect();ink.getTextBounds(BRAND,0,BRAND.length(),r);
        baseline=360-(r.top+r.bottom)/2f-1;
        fold.moveTo(11.3f,17.4f);fold.lineTo(40,30);fold.lineTo(36.9f,38.071f);
        fold.lineTo(11.3f,52.85f);fold.close();
        tip.moveTo(16.4f,69.766f);tip.quadTo(21.5f,66.82f,26.6f,69.766f);
        tip.lineTo(45.45f,80.65f);tip.lineTo(29,96);tip.lineTo(5,96);tip.lineTo(5,76.35f);tip.close();
        ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);ink.setStrokeWidth(20.4f);
    }
    private static float ramp(float t,float a,float b){
        float x=Math.max(0,Math.min(1,(t-a)/(b-a)));
        return x*x*(3-2*x);
    }
    private void glow(Canvas c,Shader shader,float x,float y,float rx,float ry,float amount){
        if(amount<=0)return;
        c.save();c.translate(x,y);c.scale(rx,ry);
        ink.setStyle(Paint.Style.FILL);ink.setShader(shader);ink.setAlpha(Math.min(255,Math.round(amount*255)));
        c.drawCircle(0,0,1,ink);c.restore();
    }
    private void stroke(Canvas c,Path path,Shader shader){
        ink.setShader(shader);ink.setAlpha(255);ink.setStyle(Paint.Style.STROKE);c.drawPath(path,ink);
    }
    /** The animation is time-based so a late frame never holds up navigation. */
    public void draw(Canvas c,long ms,boolean still){
        float t=still?END:Math.max(0,ms);
        float appear=ramp(t,0,195),write=ramp(t,108,764)*2,open=ramp(t,596,1060);
        float halo=appear*(1-.37f*ramp(t,705,1240));
        c.drawColor(0xff060811);
        glow(c,violet,606-104*open,397,378+90*open,306,.41f*halo);
        glow(c,sea,688+93*open,322,325+118*open,270,.35f*halo);
        if(appear<=0)return;
        float cx=640-(width+27)*.5f*open,cy=360;
        float scale=appear*(1.29f-.28f*open);
        c.save();c.translate(cx,cy);c.scale(scale,scale);c.translate(-48,-48);
        // The short cyan fold tucks behind the centreline. Both legs meet at
        // one rounded join, even at the instant the drawing changes direction.
        float flap=ramp(t,95,395);
        if(flap>0){
            c.save();c.scale(1,flap,11.3f,17.4f);
            ink.setShader(cyan);ink.setStyle(Paint.Style.FILL);ink.setAlpha(255);c.drawPath(fold,ink);c.restore();
        }
        float a=Math.min(1,write),b=Math.max(0,write-1);
        float px=21.5f+53*(a-b),py=17.4f+30.6f*write;
        mark.rewind();mark.moveTo(21.5f,17.4f);
        if(b>0)mark.lineTo(74.5f,48);
        mark.lineTo(px,py);
        if(a<=.001f){
            ink.setStyle(Paint.Style.FILL);ink.setShader(top);ink.setAlpha(255);c.drawCircle(21.5f,17.4f,10.2f,ink);
        }else{
            stroke(c,mark,ribbon);
            upper.rewind();upper.moveTo(21.5f,17.4f);upper.lineTo(21.5f+53*a,17.4f+30.6f*a);
            stroke(c,upper,top);
            if(b>.58f){c.save();c.clipPath(tip);stroke(c,mark,tail);c.restore();}
        }
        float sweep=ramp(t,698,1215);
        if(ms>END&&!still)sweep=ramp((ms-END)%2420,620,1750);
        if(sweep>0&&sweep<1){
            slide.setRotate(18);slide.postTranslate(-28+184*sweep,0);sheen.setLocalMatrix(slide);
            ink.setShader(sheen);ink.setAlpha(ms>END?82:168);ink.setStyle(Paint.Style.STROKE);c.drawPath(mark,ink);
        }
        float energy=1-ramp(t,505,817);
        glow(c,light,px,py,32,32,energy*.49f);
        c.restore();
        float title=ramp(t,678,1120);
        if(title>0){
            c.save();c.clipRect(cx+54,296,1080,424);
            ink.setShader(null);ink.setStyle(Paint.Style.FILL);ink.setColor(0xfff6f8fe);ink.setAlpha(Math.round(255*title));
            c.drawText(BRAND,cx+65-48*(1-title),baseline,ink);c.restore();
        }
    }
}

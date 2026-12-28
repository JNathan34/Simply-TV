package uk.plexpoint.tvhome;

import java.util.*;

/** Stable page IDs keep a hidden tab out of both drawing and D-pad traversal. */
final class Navigation {
    static final int SEARCH=1,FOR_YOU=2,MOVIES=3,SHOWS=4,APPS=5,LIBRARY=6,PROFILE=7;
    static final String[] NAMES={"","Search","For you","Movies","Shows","Apps","Library","Profile"};
    static final int[] OPTIONAL={MOVIES,SHOWS,LIBRARY};
    static final int DEFAULT=1<<LIBRARY;
    static final float[] WIDTH={0,140,120,118,108,96,116,56};
    int flags=DEFAULT;
    boolean visible(int i){
        switch(i){
            case MOVIES:case SHOWS:case LIBRARY:return (flags&(1<<i))!=0;
            default:return i>=SEARCH&&i<=PROFILE;
        }
    }
    void set(int i,boolean on){
        for(int page:OPTIONAL)if(i==page)flags=on?flags|1<<i:flags&~(1<<i);
    }
    int landing(int saved){
        return saved>=SEARCH&&saved<PROFILE&&visible(saved)?saved:FOR_YOU;
    }
    int next(int from,int direction){
        int step=direction<0?-1:1;
        for(int i=from+step;i>=SEARCH&&i<=PROFILE;i+=step)if(visible(i))return i;
        return from;
    }
    float middle(int page){
        if(page==PROFILE)return 1170;
        float x=60;
        for(int i=SEARCH;i<page;i++)if(visible(i))x+=WIDTH[i]+8;
        return x+WIDTH[page]/2;
    }
    /** Two-column tiles, full-width notification cards, then two footer buttons. */
    static int quick(int index,int count,int dx,int dy,int lastColumn){
        if(index<0||count<10)return 0;
        int footer=count-2;
        int col=lastColumn==0?0:1;
        if(dx!=0){
            if(index<8)return (index/2)*2+(dx>0?1:0);
            return index>=footer?footer+(dx>0?1:0):index;
        }
        if(dy>0){
            if(index<6)return index+2;
            if(index>=footer)return index;
            if(index<8)return footer==8?footer+index%2:8;
            return index+1==footer?footer+col:index+1;
        }
        if(dy<0){
            if(index<2)return index;
            if(index<8)return index-2;
            if(index>=footer)return footer>8?footer-1:6+index-footer;
            return index==8?6+col:index-1;
        }
        return index;
    }
    static int moveTo(int index,int n,int cols,int dx,int dy){
        if(n<1||cols<1)return 0;
        int row=index/cols,col=index%cols;
        if(dx!=0)return col+dx<0||col+dx>=cols||index+dx>=n?index:index+dx;
        if(dy<0)return row==0?index:index-cols;
        if(dy>0&&(row+1)*cols<n)return Math.min(index+cols,n-1);
        return index;
    }
    static ArrayList<String> order(List<String> preferred,Collection<String> installed,Set<String> hidden){
        LinkedHashSet<String> visible=new LinkedHashSet<>(preferred);
        visible.retainAll(installed);visible.addAll(installed);visible.removeAll(hidden);
        return new ArrayList<>(visible);
    }
    // At rest on the tabs, leave a safe lower margin under the second row.
    static float revealLift(int size){return size==0?46:size==2?25:36;}
    static int columns(int size){return size==0?7:size==2?5:6;}
    static float tileWidth(int size){return across(columns(size));}
    static int gridColumns(int size){return columns(size)-2;}
    static final float GUTTER=82f, ROW_SPAN=1280f-2*GUTTER;
    static float across(int count){return across(count,20);}
    static float across(int count,int gap){return (ROW_SPAN-gap*(count-1))/count;}
    // Keep the selection near the middle. Both ends stop on a whole tile.
    static int windowStart(int pos,int count,int columns){
        return Math.max(0,Math.min(pos-(columns-1)/2,count-columns));
    }
    static float fade(float left,float width){
        float over=Math.max(GUTTER-left,left+width-(1280-GUTTER));
        return Math.min(1,Math.max(0,over/46f));
    }
    // Fire OS reports its wake and HDMI power controls as non-virtual keyboards.
    // Require actual navigation controls or an alphabetic keyboard.
    static boolean controller(boolean virtual,boolean dpad,boolean gamepad,boolean fullKeyboard){
        return !virtual&&(dpad||gamepad||fullKeyboard);
    }
    static float smooth(float t){
        t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);
    }
    /** Adjust only occupied slots. A hidden row or a late feed keeps its place. */
    static List<String> arrange(Collection<String> loaded,List<String> oldOrder,
                                List<String> visible,Set<String> muted){
        ArrayList<String> current=new ArrayList<>(new LinkedHashSet<>(loaded));
        LinkedHashSet<String> slots=new LinkedHashSet<>(visible);
        slots.retainAll(current);slots.removeAll(muted);
        Iterator<String> next=slots.iterator();
        for(int i=0;i<current.size();i++)if(slots.contains(current.get(i)))current.set(i,next.next());
        for(String name:oldOrder)if(!current.contains(name))current.add(name);
        return current;
    }
}

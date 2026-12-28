package uk.plexpoint.tvhome;

import java.util.*;

/** Stable page IDs keep a hidden tab out of both drawing and D-pad traversal. */
final class Navigation {
    static final int SEARCH=1,FOR_YOU=2,MOVIES=3,SHOWS=4,APPS=5,LIBRARY=6,PROFILE=7;
    static final String[] NAMES={"","Search","For you","Movies","Shows","Apps","Library","Profile"};
    static final int[] OPTIONAL={SEARCH,FOR_YOU,MOVIES,SHOWS,APPS,LIBRARY};
    // Older layouts stored only the optional tabs. Store the three formerly
    // fixed tabs as hidden bits so those layouts keep their navigation.
    static final int FIXED_BEFORE=(1<<SEARCH)|(1<<FOR_YOU)|(1<<APPS);
    static final int MASK=FIXED_BEFORE|(1<<MOVIES)|(1<<SHOWS)|(1<<LIBRARY);
    private static final int REQUIRED=(1<<FOR_YOU)|(1<<APPS);
    static final int DEFAULT=1<<LIBRARY;
    static final float[] WIDTH={0,140,120,118,108,96,116,56};
    int flags=DEFAULT;
    static boolean valid(int flags){return (flags&~MASK)==0&&(flags&REQUIRED)!=REQUIRED;}
    void restore(int raw){flags=valid(raw)?raw:DEFAULT;}
    boolean visible(int i){
        switch(i){
            case SEARCH:case FOR_YOU:case APPS:return (flags&(1<<i))==0;
            case MOVIES:case SHOWS:case LIBRARY:return (flags&(1<<i))!=0;
            default:return i>=SEARCH&&i<=PROFILE;
        }
    }
    boolean set(int i,boolean on){
        if(i<SEARCH||i>=PROFILE)return false;
        int bit=1<<i;
        int next=(on!=((bit&FIXED_BEFORE)!=0))?flags|bit:flags&~bit;
        if(!valid(next))return false;
        flags=next;return true;
    }
    int landing(int saved){
        return saved>=SEARCH&&saved<PROFILE&&visible(saved)?saved:visible(FOR_YOU)?FOR_YOU:APPS;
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
    static final int SETTINGS_ROWS=7;
    static int settingsOffset(int count,int selected){
        return Math.max(0,Math.min(selected-SETTINGS_ROWS/2,count-SETTINGS_ROWS));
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
    static String recentOpen(String existing,Collection<String> installed,String id){
        LinkedHashSet<String> opened=new LinkedHashSet<>();
        if(installed.contains(id))opened.add(id);
        for(String saved:existing.split(",")){
            if(opened.size()>=64)break;
            if(installed.contains(saved))opened.add(saved);
        }
        return String.join(",",opened);
    }
    static ArrayList<String> order(List<String> preferred,Collection<String> installed,Set<String> hidden){
        LinkedHashSet<String> visible=new LinkedHashSet<>(preferred);
        visible.retainAll(installed);visible.addAll(installed);visible.removeAll(hidden);
        return new ArrayList<>(visible);
    }
    // Rest the first shelf at the bottom of the spotlight while For you
    // has focus. A manually chosen first shelf can be any size.
    static float featuredTop(float cardHeight){return 646-cardHeight;}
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
    static final int SCROLL_VISIBLE_MS=2000,SCROLL_FADE_MS=180;
    static float scrollOpacity(long age,boolean reduceMotion){
        if(age<0||age>=SCROLL_VISIBLE_MS)return 0;
        return reduceMotion?1:smooth((SCROLL_VISIBLE_MS-age)/(float)SCROLL_FADE_MS);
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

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
    static int columns(int size){return size==0?7:size==2?5:6;}
    static float tileWidth(int size){return across(columns(size));}
    static int gridColumns(int size){return columns(size)-2;}
    static float across(int count){
        return (1116-20f*(count-1))/count;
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

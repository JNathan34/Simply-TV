package uk.plexpoint.tvhome;

import java.util.*;

/** Draft Home pins. The Apps grid and the Home destination are independent. */
final class SetupApps {
    static final int COLS=5;
    final ArrayList<String> items=new ArrayList<>();
    final LinkedHashSet<String> picked=new LinkedHashSet<>();
    private int anchor;
    int focus;
    boolean ready(){return focus==items.size();}
    int row(){return (ready()?anchor:focus)/COLS;}
    int start(){return Math.max(0,row()-1)*COLS;}
    void load(List<String> offers,List<String> pins){
        items.clear();items.addAll(offers);
        picked.clear();picked.addAll(pins);picked.retainAll(items);
        focus=anchor=0;
    }
    void move(int dx,int dy){
        if(ready()){
            if(dy<0||dx<0)focus=anchor;
            return;
        }
        int count=items.size(),next=focus;
        if(dx<0)next=Math.max(0,focus-1);
        if(dx>0)next=focus+1;
        if(dy<0&&focus>=COLS)next=focus-COLS;
        if(dy>0)next=(row()+1)*COLS>=count?count:Math.min(count-1,focus+COLS);
        if(next==count)anchor=focus;
        focus=next;
    }
    void toggle(){
        if(ready())return;
        String pkg=items.get(focus);
        if(!picked.remove(pkg))picked.add(pkg);
    }
    String missing(Set<String> installed){
        for(String id:picked)if(!installed.contains(id))return id;
        return "";
    }
    // Keep apps outside this catalogue, such as local media players, in their original positions.
    List<String> pins(List<String> previous,List<String> available){
        LinkedHashSet<String> pins=new LinkedHashSet<>();
        for(String id:previous)if(!items.contains(id)||picked.contains(id))pins.add(id);
        pins.addAll(picked);
        pins.retainAll(available);
        return new ArrayList<>(pins);
    }
}

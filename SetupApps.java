package uk.plexpoint.tvhome;

import java.util.*;

/** Draft Home pins. The Apps grid and the Home destination are independent. */
final class SetupApps {
    static final int VISIBLE=5;
    final ArrayList<String> items=new ArrayList<>();
    final LinkedHashSet<String> picked=new LinkedHashSet<>();
    private int anchor;
    int focus;
    boolean ready(){return focus==items.size();}
    int current(){return ready()?anchor:focus;}
    int start(){return Navigation.windowStart(current(),items.size(),VISIBLE);}
    void load(List<String> offers,List<String> pins){
        items.clear();
        for(String id:offers)if(!StoreData.shop(id))items.add(id);
        picked.clear();picked.addAll(pins);picked.retainAll(items);
        focus=anchor=0;
    }
    // An optional PC catalogue can arrive after this page is already open.
    // Retain the user's checked items and the exact tile under the cursor.
    void refresh(List<String> offers){
        boolean onButton=ready()&&!items.isEmpty();
        int old=current();
        String id=items.isEmpty()?"":items.get(old);
        load(offers,new ArrayList<>(picked));
        int i=items.indexOf(id);
        anchor=i>=0?i:Math.max(0,Math.min(old,items.size()-1));
        focus=onButton?items.size():anchor;
    }
    void move(int dx,int dy){
        if(items.isEmpty())return;
        if(ready()){
            if(dy<0)focus=anchor;
        }else if(dy>0){
            // Continue is always directly below the current app.
            anchor=focus;focus=items.size();
        }else if(dx!=0){
            focus=Math.max(0,Math.min(focus+dx,items.size()-1));
        }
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

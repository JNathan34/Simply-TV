package uk.plexpoint.tvhome;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Six-column TV directory. Alphabet jumps and D-pad movement share the same sorted list. */
final class ChannelDirectory {
    static final int COLUMNS=6,ROWS=3,CAPACITY=COLUMNS*ROWS;
    static final String ABC="#ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    final ArrayList<Title> channels=new ArrayList<>();
    final int[] first=new int[ABC.length()];
    int index,letter,top;
    boolean letters;
    List<Title> from;
    private static final Pattern MARK=Pattern.compile("\\p{M}+");
    private static final Pattern START=Pattern.compile("^[^\\p{L}\\p{N}]+");
    static String normal(String s){
        String name=Normalizer.isNormalized(s,Normalizer.Form.NFD)?s:Normalizer.normalize(s,Normalizer.Form.NFD);
        return START.matcher(MARK.matcher(name).replaceAll("")).replaceFirst("").toUpperCase(Locale.ROOT);
    }
    static int section(String key){
        return key.isEmpty()?0:Math.max(0,ABC.indexOf(key.charAt(0)));
    }
    static int bound(int n,int size){return Math.max(0,Math.min(n,size-1));}
    void clear(){from=null;channels.clear();Arrays.fill(first,-1);index=letter=top=0;letters=false;}
    void load(List<Title> input,boolean reset){
        if(from==input){
            if(reset){top=0;letters=false;move(0,true);}
            return;
        }
        String selected=reset||current()==null?"":current().id;
        clear();from=input;
        final Map<Title,String> keys=new IdentityHashMap<>();
        for(Title t:input){keys.put(t,normal(t.title));channels.add(t);}
        channels.sort((a,b)->{
            String x=keys.get(a),y=keys.get(b);
            int d=section(x)-section(y);return d==0?x.compareTo(y):d;
        });
        for(int i=0;i<channels.size();i++){
            Title t=channels.get(i);int group=section(keys.get(t));
            if(first[group]==-1)first[group]=i;
            if(t.id.equals(selected))index=i;
        }
        move(index,true);
    }
    Title current(){return channels.isEmpty()?null:channels.get(bound(index,channels.size()));}
    private void move(int target,boolean jump){
        index=bound(target,channels.size());
        if(channels.isEmpty())return;
        int row=index/COLUMNS;
        if(jump)top=row;
        else if(row<top)top=row;
        else if(row>=top+ROWS)top=row-ROWS+1;
        int max=Math.max(0,(channels.size()+COLUMNS-1)/COLUMNS-ROWS);
        top=Math.max(0,Math.min(max,top));
        for(int i=0;i<first.length;i++)if(first[i]>=0&&first[i]<=index)letter=i;
    }
    void jump(int dir){
        if(channels.isEmpty())return;
        for(int i=1;i<=ABC.length();i++){
            int next=Math.floorMod(letter+i*dir,ABC.length());
            if(first[next]>=0){move(first[next],true);return;}
        }
    }
    void horizontal(int dir){if(letters)jump(dir);else if(dir==-1&&index==0)letters=true;else move(index+dir,false);}
    void vertical(int dir){
        if(letters){if(dir==1)letters=false;return;}
        if(dir==-1&&index<COLUMNS){letters=true;return;}
        if(dir>0&&index/COLUMNS==(channels.size()-1)/COLUMNS)return;
        move(index+dir*COLUMNS,false);
    }
    boolean open(){if(letters){letters=false;return false;}return current()!=null;}
}

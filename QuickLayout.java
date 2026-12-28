package uk.plexpoint.tvhome;

import java.util.*;

/** Stable tile identities allow the visual grouping to change without reindexing notifications. */
final class QuickLayout {
    static final int COUNT=6;
    static final String[] CONTROLS={"ambient","network","live","bluetooth","sound","access","display","remotes",
        "apps","pins","updates","clock","about","shortcuts","space"};
    private final String[] id=new String[COUNT];
    private int compact;
    boolean above;
    QuickLayout(boolean live,String encoded){
        String[] parts=encoded.split(",",-1);
        for(int i=0;i<COUNT;i++)id[i]=!live&&i==2?"display":CONTROLS[i];
        if(parts.length!=COUNT+2)return;
        Set<String> used=new HashSet<>();
        for(int i=0;i<COUNT;i++)
            if(!used.add(parts[i])||!Arrays.asList(CONTROLS).contains(parts[i])&&
                !(parts[i].startsWith("app:")&&parts[i].length()>4))return;
        try{compact=Integer.parseInt(parts[COUNT])&63;}catch(NumberFormatException invalid){return;}
        above="1".equals(parts[COUNT+1]);
        System.arraycopy(parts,0,id,0,COUNT);
    }
    String encode(){return String.join(",",id)+","+compact+","+(above?1:0);}
    String get(int slot){return id[slot];}
    boolean square(int slot){return (compact&(1<<slot))!=0;}
    void resize(int slot){compact^=1<<slot;}
    void swap(int a,int b){
        if(square(a)!=square(b)){resize(a);resize(b);}
        String old=id[a];id[a]=id[b];id[b]=old;
    }
    void move(int from,int to){
        int step=Integer.signum(to-from);
        for(int i=from;i!=to;i+=step)swap(i,i+step);
    }
    void replace(int slot,String key){
        for(int i=0;i<COUNT;i++)if(id[i].equals(key)){swap(i,slot);return;}
        id[slot]=key;
    }
    static int navigate(int i,int count,int dx,int dy,int col,boolean first){
        if(!first||count<=10||dy==0)return Navigation.quick(i,count,dx,dy,col);
        int foot=count-2;
        if(dy>0){
            if(i<2)return 8;
            if(i<6)return i+2;
            if(i<8)return foot+i%2;
            if(i<foot)return i+1==foot?2+col:i+1;
            return i;
        }
        if(i<2)return i;
        if(i<4)return foot-1;
        if(i<8)return i-2;
        if(i<foot)return i==8?col:i-1;
        return 6+i-foot;
    }
    static int place(int i,int dx,int dy){
        return Navigation.moveTo(i,COUNT,2,dx,dy);
    }
}

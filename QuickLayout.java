package uk.plexpoint.tvhome;

import java.util.*;

/** Six fixed slots. Legacy layouts retain their tile order and app pins. */
final class QuickLayout {
    static final int COUNT=6;
    static final String[] CONTROLS={"ambient","network","live","bluetooth","sound","access","display","remotes",
        "apps","pins","updates","clock","about","shortcuts","space"};
    private final String[] id=new String[COUNT];
    QuickLayout(boolean live,String encoded){
        String[] parts=encoded.split(",",-1);
        for(int i=0;i<COUNT;i++)id[i]=!live&&i==2?"display":CONTROLS[i];
        if(parts.length!=COUNT+2)return;
        Set<String> used=new HashSet<>();
        for(int i=0;i<COUNT;i++)
            if(!used.add(parts[i])||!Arrays.asList(CONTROLS).contains(parts[i])&&
                !(parts[i].startsWith("app:")&&parts[i].length()>4))return;
        // The last two fields used to resize tiles and move notifications.
        // Preserve the wire format so a downgrade keeps the user's order.
        System.arraycopy(parts,0,id,0,COUNT);
    }
    String encode(){return String.join(",",id)+",0,0";}
    String get(int slot){return id[slot];}
    private void swap(int a,int b){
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
    static int place(int i,int dx,int dy){
        return Navigation.moveTo(i,COUNT,2,dx,dy);
    }
}

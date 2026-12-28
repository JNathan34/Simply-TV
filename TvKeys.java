package uk.plexpoint.tvhome;

/** TV keyboard geometry is shared by drawing and directional focus. */
final class TvKeys {
    static final String[] ABC={"qwertyuiop","asdfghjkl,","^zxcvbnm.<"};
    static final String[] NUM={"1234567890","@#$%&-+()/","^!?*':;=.<"};
    static final String[] MORE={"1234567890","~£€¥_<>[]\\","^|{}€\"%@.<"};
    static final String[] ACTION={"?123","left","right","space","-","_","search"};
    static final int[] EDGE={0,1,2,3,6,7,8,10};
    int row,col,anchor,cursor;
    boolean symbols,shift;
    String query="";
    private final boolean literal;
    TvKeys(){this(false);}
    TvKeys(boolean literal){this.literal=literal;}
    static int count(int r){return r==3?7:10;}
    static int start(int r,int i){return r==3?EDGE[i]:i;}
    static int span(int r,int i){return r==3?EDGE[i+1]-EDGE[i]:1;}
    String label(int r,int i){
        if(r==3)return i==0&&symbols?"ABC":ACTION[i];
        if(r==2&&i==0)return symbols?(shift?"1/2":"2/2"):"shift";
        if(r==2&&i==9)return "delete";
        char v=(symbols?(shift?MORE:NUM):ABC)[r].charAt(i);
        return String.valueOf(!symbols&&shift?Character.toUpperCase(v):v);
    }
    void reset(){row=col=anchor=cursor=0;symbols=shift=false;query="";}
    void set(String value){query=value;cursor=value.length();shift=false;}
    void horizontal(int dir){
        col=Math.floorMod(col+dir,count(row));
        anchor=start(row,col)+(dir<0?span(row,col)-1:0);
    }
    void vertical(int dir){
        row=Math.max(0,Math.min(3,row+dir));
        col=0;while(col+1<count(row)&&anchor>=start(row,col+1))col++;
    }
    void type(int cp){
        if(cp<0){
            if(cursor>0){
                int before=query.offsetByCodePoints(cursor,-1);
                query=query.substring(0,before)+query.substring(cursor);cursor=before;
            }
        }else if(cp>=32&&Character.isValidCodePoint(cp)&&!Character.isISOControl(cp)&&query.length()+Character.charCount(cp)<=96){
            if(!literal&&cp==' '&&(cursor==0||query.charAt(cursor-1)==' '||cursor<query.length()&&query.charAt(cursor)==' '))return;
            String value=new String(Character.toChars(cp));
            query=query.substring(0,cursor)+value+query.substring(cursor);cursor+=value.length();
        }
    }
    boolean press(boolean hold){
        if(hold&&row==0&&!symbols){type(NUM[0].charAt(col));return false;}
        if(row==2&&col==0)shift=!shift;
        else if(row==2&&col==9){if(hold)set("");else type(-1);}
        else if(row!=3){type(label(row,col).codePointAt(0));if(!symbols)shift=false;}
        else switch(col){
            case 0:symbols=!symbols;shift=false;break;
            case 1:if(cursor>0)cursor=query.offsetByCodePoints(cursor,-1);break;
            case 2:if(cursor<query.length())cursor=query.offsetByCodePoints(cursor,1);break;
            case 3:type(' ');break;
            case 4:type('-');break;
            case 5:type('_');break;
            case 6:return true;
        }
        return false;
    }
}

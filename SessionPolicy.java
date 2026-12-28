package uk.plexpoint.tvhome;

/** Clock-free policy for the two independent inactivity timers. A zero delay means off. */
final class SessionPolicy {
    static final int[] MINUTES={0,1,3,5,10,15,30,60};
    static int minutes(int delay){
        for(int option:MINUTES)if(delay==option)return delay;
        return 0;
    }
    static int next(int value,int direction){
        int i=0;
        while(i<MINUTES.length&&value!=MINUTES[i])i++;
        return MINUTES[Math.floorMod(i+direction,MINUTES.length)];
    }
    static String label(int delay){return delay==0?"Off":delay==60?"1 hour":delay+" min";}
    static boolean due(int delay,long since,long now){
        return delay>0&&since>=0&&now>=since&&now-since>=delay*60_000L;
    }
    static boolean needPicker(boolean first,boolean always,boolean hasPin,int interval,long interaction,long now){
        return always||first&&hasPin||!first&&due(interval,interaction,now);
    }
    static int brightness(int level){return Math.max(0,Math.min(10,level));}
    static int dimAlpha(int level){return Math.round((10-brightness(level))*25.5f);}
    static int retrySeconds(int errors){return errors<5?0:Math.min(300,30<<Math.min(4,errors-5));}
    static int move(int pos,int dx,int dy){
        int col=Math.min(2,Math.max(0,pos%3+dx));
        int row=Math.min(3,Math.max(0,pos/3+dy));
        return 3*row+col;
    }
    static boolean includeGuest(boolean hide,int profiles){return !hide||profiles<1;}
    private SessionPolicy(){}
}

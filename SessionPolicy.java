package uk.plexpoint.tvhome;

/** Clock-free policy for the two independent inactivity timers. A zero delay means off. */
final class SessionPolicy {
    static final int[] MINUTES={0,1,3,5,10,15,30,60};
    static boolean bootIntro(int seen,int boot,long elapsed){
        return seen>=0&&boot>=0&&seen!=boot&&elapsed>=0&&elapsed<180_000L;
    }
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
    // Only a visible TV window should own the idle timer. Phones and other
    // apps retain their system timeout. Manual power/sleep still works.
    static boolean ownsIdle(boolean tv,boolean active,int minutes,boolean ambient,boolean pairing){
        return tv&&active&&(minutes>0||ambient||pairing);
    }
    static boolean needPicker(boolean first,boolean hasPin,int interval,long interaction,long now){
        return first?hasPin:due(interval,interaction,now);
    }
    static int brightness(int level){return Math.max(0,Math.min(10,level));}
    /** A timed dissolve. Accelerate an existing transition on another tap
     * without jumping to either endpoint or stacking several full photos. */
    static final class PhotoFade {
        static final int AUTO=2000,MANUAL=840,PREVIEW=270;
        long start;
        int duration;
        void begin(long now,int ms){start=now;duration=ms;}
        float amount(long now){
            if(duration<=0)return 1;
            float p=Math.max(0,Math.min(1,(now-start)/(float)duration));
            return p*p*(3-2*p);
        }
        long hurry(long now){
            if(duration>260&&now<start+duration){
                start=now-Math.round((now-start)*260f/duration);
                duration=260;
            }
            return Math.max(0,start+duration-now);
        }
    }
    /** A remote can send alternately rounded readings over GATT and broadcasts.
     * Only show a one-point change if it persists across time. */
    static final class Battery {
        private int level=-1,candidate=-1;
        private long since,last;
        void reset(){level=candidate=-1;since=last=0;}
        int accept(int reading,long now){
            if(reading<0||reading>100)return level;
            if(level<0||now<last||now-last>=3600000L||Math.abs(reading-level)>1||reading==level){
                candidate=-1;level=reading;
            }else if(candidate!=reading){
                since=now;candidate=reading;
            }else if(now-since>=90000L){
                level=reading;candidate=-1;
            }
            last=now;
            return level;
        }
    }
    static int dimAlpha(int level){return Math.round((10-brightness(level))*25.5f);}
    /** A reversible clock, independent of display refresh rate and idle timers. */
    static final class SaverFade {
        static final int ENTER=540,LEAVE=320;
        private long started;
        private float at;
        private boolean entering;
        private float progress(long now){
            float elapsed=Math.max(0,now-started);
            return entering?Math.min(1,at+elapsed/ENTER):Math.max(0,at-elapsed/LEAVE);
        }
        void target(boolean on,boolean instant,long now){
            if(instant){at=on?1:0;started=now;}
            else if(on!=entering){at=progress(now);started=now;}
            entering=on;
        }
        float opacity(long now){return Navigation.smooth(progress(now));}
    }
    static int retrySeconds(int errors){return errors<5?0:Math.min(300,30<<Math.min(4,errors-5));}
    static int move(int pos,int dx,int dy){
        int col=Math.min(2,Math.max(0,pos%3+dx));
        int row=Math.min(3,Math.max(0,pos/3+dy));
        return 3*row+col;
    }
    static boolean includeGuest(boolean hide,int profiles){return !hide||profiles<1;}
    private SessionPolicy(){}
}

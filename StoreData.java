package uk.plexpoint.tvhome;

/** Map installed phone and television apps to stable service IDs across platforms. */
final class StoreData {
    static final String AMAZON="com.amazon.venezia",PLAY="com.android.vending",SILK="com.amazon.cloud9";
    static final String FOUR="uk.co.freeview.ch4_vod",FIVE="com.mobileiq.demand5";
    // Fire OS supplies launcher activities for these system surfaces even on
    // sticks where the associated service is unavailable. Match exact IDs.
    static boolean systemShortcut(String pkg){
        return "com.amazon.shoptv.firetv.client".equals(pkg)||"com.amazon.shoptv.client".equals(pkg)||
            "com.amazon.firetv.troubleshooting".equals(pkg)||"com.amazon.audiohome".equals(pkg)||
            "com.amazon.dummy.music".equals(pkg)||"com.amazon.minitv.android.app".equals(pkg)||
            "com.amazon.gamehub".equals(pkg)||
            "com.amazon.tv.launcher".equals(pkg)||"com.amazon.ftv.profilepicker".equals(pkg)||
            "com.amazon.ftv.screensaver".equals(pkg)||"com.amazon.ssm".equals(pkg)||
            "com.amazon.smarthomemapviewapp".equals(pkg)||"com.amazon.vizzini.ftvcds".equals(pkg)||
            "com.android.documentsui".equals(pkg)||"com.android.providers.downloads.ui".equals(pkg);
    }
    static boolean channel(String pkg){return FOUR.equals(pkg)||"com.channel4.ondemand".equals(pkg)||FIVE.equals(pkg);}
    static boolean shop(String id){return AMAZON.equals(id)||PLAY.equals(id);}
    static final class Entry {
        final String label,mark,service,tv,phone,fire;
        final int tint;
        Entry(String label,String mark,int tint,String fire,String tv,String phone){
            this.label=label;this.mark=mark;this.tint=tint;this.tv=tv;
            this.phone=phone.isEmpty()?tv:phone;this.fire=fire;
            service=fire.isEmpty()?tv:fire;
        }
        boolean matches(String pkg){return pkg.equals(tv)||pkg.equals(phone)||!fire.isEmpty()&&pkg.equals(fire);}
    }
    static final Entry[] APPS={
        new Entry("Netflix","netflix",0xff811523,"com.netflix.ninja","com.netflix.ninja","com.netflix.mediaclient"),
        new Entry("YouTube","youtube",0xff912724,"com.amazon.firetv.youtube","com.google.android.youtube.tv","com.google.android.youtube"),
        new Entry("Plex","plex",0xff94520e,"com.plexapp.android","com.plexapp.android",""),
        new Entry("Prime Video","prime",0xff0b4b82,"com.amazon.firebat","com.amazon.amazonvideo.livingroom","com.amazon.avod.thirdpartyclient"),
        new Entry("Disney+","disney",0xff034849,"","com.disney.disneyplus",""),
        new Entry("BBC iPlayer","bbc",0xff702258,"uk.co.bbc.iplayer","bbc.iplayer.android",""),
        new Entry("Spotify","spotify",0xff135a38,"com.spotify.tv.android","com.spotify.tv.android","com.spotify.music"),
        new Entry("YouTube Music","ytmusic",0xff631a2c,"","com.google.android.youtube.tvmusic","com.google.android.apps.youtube.music"),
        new Entry("Twitch","twitch",0xff552682,"","tv.twitch.android.app",""),
        new Entry("Crunchyroll","crunchyroll",0xff914129,"","com.crunchyroll.crunchyroid",""),
        new Entry("Tubi","tubi",0xff4f1b8a,"","com.tubitv",""),
        new Entry("Plezy","plezy",0xff7f381f,"","com.edde746.plezy",""),
        new Entry("VLC","vlc",0xff88420f,"","org.videolan.vlc",""),
        new Entry("Kodi","kodi",0xff234b75,"","org.xbmc.kodi",""),
        new Entry("ITVX","itvx",0xff50531b,"","uk.co.freeview.itv","air.ITVMobilePlayer"),
        new Entry("Channel 4","channel4",0xff104432,"",FOUR,"com.channel4.ondemand"),
        new Entry("Apple TV","appletv",0xff292929,"com.apple.atve.amazon.appletv","com.apple.atve.androidtv.appletv","com.apple.atve.androidtv.appletv"),
        new Entry("NOW","now",0xff065258,"com.bskyb.nowtv.beta","com.bskyb.nowtv.beta",""),
        new Entry("Paramount+","paramount",0xff0064ff,"com.cbs.ca","com.cbs.ca","com.cbs.app"),
        new Entry("5","channel5",0xff12253f,FIVE,FIVE,"")
    };
    /** Keep the catalogue independent of installed activities and existing Home pins. */
    static final String[] POPULAR={"youtube","netflix","plex","disney","prime",
        "bbc","itvx","channel4","channel5","spotify","appletv","now","paramount","tubi","twitch"};
    static Entry featured(String mark){
        for(Entry item:APPS)if(item.mark.equals(mark))return item;
        throw new IllegalArgumentException("Unknown app");
    }
    static String storePackage(Entry e,boolean amazon,boolean television){
        if(!amazon)return television?e.tv:e.phone;
        if(!e.fire.isEmpty())return e.fire;
        if("channel4".equals(e.mark)||"itvx".equals(e.mark))return e.phone;
        return e.tv;
    }
    static Entry brand(String pkg){
        for(Entry entry:APPS)if(entry.matches(pkg))return entry;
        return null;
    }
    static String canonical(String pkg){
        Entry app=brand(pkg);
        return app==null?pkg:app.service;
    }
    private StoreData(){}
}

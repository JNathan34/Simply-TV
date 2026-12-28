package uk.plexpoint.tvhome;

/** Map installed phone and television apps to stable service IDs across platforms. */
final class StoreData {
    static final String AMAZON="com.amazon.venezia",PLAY="com.android.vending";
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
        new Entry("Channel 4","channel4",0xff104432,"","uk.co.freeview.ch4_vod","com.channel4.ondemand")
    };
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

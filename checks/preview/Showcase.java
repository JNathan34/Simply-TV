package uk.plexpoint.tvhome;

import android.graphics.*;
import java.io.InputStream;
import java.util.*;

/** Offline screenshot fixture. No account, network permission, TV launcher entry or Home intent. */
final class Showcase {
    private static Bitmap read(Home h,String file)throws Exception{
        try(InputStream in=h.getAssets().open("sample/"+file+".png")){
            return BitmapFactory.decodeStream(in);
        }
    }
    static void load(Home h){
        try{
            h.pref.edit().putString("local.sample.plex.account","sample").putStringSet("identity.profiles",Collections.singleton("sample"))
                .putString("identity.name.sample","Alex").putString("identity.active","sample").apply();
            h.accounts.active="sample";
            h.pref.edit().putStringSet(h.personal("appsSelected"),new LinkedHashSet<>(h.all.keySet())).apply();
            h.profileApps.load();
            h.lib.profile();h.lib.server="sample";
            h.accounts.name="Alex";
            h.catalog.profile();
            h.rotate=true;h.spotlight=2;
            Bitmap collage=read(h,"programmes");
            Bitmap hero=read(h,"featured");
            String[][] films={
                {"Signal Beyond","Science fiction, Adventure","The first radio signal in a century is coming from the wrong side of the sky.",
                 "Far from Earth, a flight engineer hears a transmission from a lost expedition. With a storm closing in, she has one night to trace the signal across a planet she thought was empty."},
                {"Wild Neighbours","Nature, Documentary","A season in the treetops with the red pandas of the eastern Himalayas.",
                 "As the mist clears over the forest, a red panda and her cubs set out to find a new home among the branches."},
                {"Postcards from June","Animation, Adventure","A young pilot delivers one last letter to a town above the sea.",
                 "On the last day of summer, June takes to the skies to find the sender of a curious invitation."},
                {"After Midnight","Crime, Mystery","One witness saw the last train leave. Now he's missing.",
                 "An unmarked envelope and an abandoned taxi lead a night detective to the railway station where his career began."},
                {"Polar Sky","Travel, Nature","A winter crossing beneath the northern lights.",
                 "Two friends take a tent and a camera to the far north to follow the aurora through the longest night of the year."}
            };
            for(int i=0;i<films.length;i++){
                String[] m=films[i];
                Title t=new Title(Title.PLEX,String.valueOf(100+i),m[0]);
                t.kind=i==1||i==4?"show":"movie";
                t.provider="Plex";t.server=h.lib.server;t.art="memory-"+i;t.logo="mark-"+i;
                t.year="2026";t.genre=m[1];t.score=i==0?7.4f:9.9f-i*.42f;
                t.cast=i==0||i==3?"Lena Vale, Noah Reed, Isla Ellis":"";
                t.runtime=i==0?118:i==1?44:94;t.rating="PG";
                t.sub=Title.words(t.year,t.rating,Title.time(t.runtime),t.genre);
                t.tagline=m[2];t.summary=m[3];
                int w=collage.getWidth()/2,ht=collage.getHeight()/2;
                Bitmap art=i==0?hero:Bitmap.createBitmap(collage,(i-1)%2*w+3,(i-1)/2*ht+3,w-6,ht-6);
                Bitmap card=Bitmap.createScaledBitmap(art,512,288,true);
                h.art.memory.put(Artwork.CARD+"|sample|"+t.art,card);
                h.art.memory.put(Artwork.HERO+"|sample|"+t.art,h.art.stage(art,t));
                h.art.memory.put(Artwork.LOGO+"|sample|"+t.logo,wordmark(h,i));
                (t.kind.equals("movie")?h.lib.movies:h.lib.shows).add(t);
                h.lib.rated.add(t);h.lib.recent.add(t);
            }
            int[] locations={1,3,7};
            String[] stories={"The Summit","Across the Bay","River of Time"};
            for(int i=0;i<locations.length;i++){
                Title documentary=new Title(Title.PLEX,String.valueOf(200+i),stories[i]);
                documentary.kind="movie";documentary.provider="Plex";documentary.server=h.lib.server;
                documentary.art="landscape-"+i;documentary.year="2025";documentary.genre="Documentary";
                documentary.runtime=80+i*4;documentary.score=6.2f-i*.3f;
                documentary.sub=Title.words(documentary.year,Title.time(documentary.runtime),documentary.genre);
                try(InputStream in=h.getAssets().open("wallpapers/"+Wallpapers.FILES[locations[i]]+".jpg")){
                    BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=4;
                    Bitmap photo=BitmapFactory.decodeStream(in,null,options);
                    h.art.memory.put(Artwork.CARD+"|sample|"+documentary.art,Bitmap.createScaledBitmap(photo,512,288,true));
                    h.art.memory.put(Artwork.HERO+"|sample|"+documentary.art,h.art.stage(photo,documentary));
                }
                h.lib.movies.add(documentary);h.lib.recent.add(documentary);
            }
            Title progress=Title.load(h.lib.recent.get(3).json());progress.progress=.38f;
            progress.section="1";h.lib.sections.put("1","Movies");h.lib.sections.put("2","Shows");
            h.lib.watching.add(progress);
            for(int i:new int[]{1,5,6,7}){
                Title next=Title.load(h.lib.recent.get(i).json());next.section=i==1?"2":"1";
                next.progress=.14f+(i%3)*.33f;h.lib.watching.add(next);
            }
            h.lib.applyFilter();
            for(int i:new int[]{4,2,1}){
                Title watch=h.lib.recent.get(i);h.catalog.saved.put(watch.key(),watch);
            }
            // Exercise badges, channel navigation and the Library with the same local illustrations.
            for(int i=0;i<5;i++){
                Title base=h.lib.recent.get(i);
                Title video=Title.load(base.json());video.origin=Title.VIDEO;video.kind="video";video.logo="";
                video.id="sampleFilm"+i;video.provider="YouTube";video.feed="Field Notes";video.sub=video.feed;
                video.air=1000+i;video.title+=" · Behind the scenes";
                h.tube.uploads.add(video);
                Title guide=Title.load(base.json());guide.origin=Title.GUIDE;guide.kind="show";guide.logo="";
                guide.provider=i%2==0?"BBC One":"BBC Two";guide.season=(18+i)+":00";
                guide.sub=Title.words(guide.season,guide.provider);guide.air=1000+i;
                h.discover.guide.add(guide);
                for(String provider:new String[]{"Prime Video","Netflix"}){
                    int order=(i+("Netflix".equals(provider)?3:1))%5;
                    Title sample=Title.load(h.lib.recent.get(order).json());
                    sample.id=provider+i;sample.origin=Title.GUIDE;sample.kind="show";sample.logo="";
                    sample.provider=sample.sub=provider;
                    ("Netflix".equals(provider)?h.services.netflix:h.services.prime).add(sample);
                }
            }
            for(String channel:new String[]{"Field Notes","City Stories","Night Sky","Inside the Studio","The Sound Lab"}){
                Title t=new Title(Title.CHANNEL,"sample"+h.tube.subscriptions.size(),channel);
                t.channelId=t.id;h.tube.subscriptions.add(t);
            }
            h.catalog.invalidate();h.loaded();h.resetHome();
            if(h.getIntent().getBooleanExtra("sample_wifi",false)){
                // No location, Wi-Fi or internet permission in this fixture.
                h.panels.devices.nearby.target=new Nearby.Choice("Example Wi-Fi","WPA");
                h.panels.devices.password();
            }
        }catch(Exception e){throw new IllegalStateException("Missing offline sample",e);}
    }
    private static Bitmap wordmark(Home h,int id){
        Bitmap logo=Bitmap.createBitmap(490,158,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(logo);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);p.setShadowLayer(5,0,3,0xe8000000);
        switch(id){
            case 0:
                p.setTypeface(h.screen.medium);p.setTextSize(42);p.setLetterSpacing(.35f);
                c.drawText("SIGNAL",245,63,p);p.setTextSize(58);p.setLetterSpacing(.21f);c.drawText("BEYOND",245,130,p);break;
            case 1:
                p.setTypeface(h.screen.bold);p.setTextSize(95);p.setLetterSpacing(.1f);
                c.drawText("WILD",245,90,p);p.setLetterSpacing(.16f);p.setTextSize(41);p.setColor(0xffffe5a8);
                c.drawText("NEIGHBOURS",245,141,p);break;
            case 2:
                p.setTypeface(Typeface.create("serif",Typeface.BOLD_ITALIC));p.setTextSize(61);p.setColor(0xfffff0cf);
                c.drawText("Postcards",245,70,p);p.setTextSize(54);c.drawText("from June",245,127,p);break;
            case 3:
                p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));p.setLetterSpacing(.08f);p.setTextSize(48);
                c.drawText("AFTER",245,57,p);p.setTextSize(83);p.setColor(0xffffd4d6);c.drawText("MIDNIGHT",245,136,p);break;
            default:
                p.setTypeface(h.screen.medium);p.setTextSize(48);p.setLetterSpacing(.23f);
                c.drawText("POLAR SKY",245,109,p);
        }
        return logo;
    }
}

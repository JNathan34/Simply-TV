package uk.plexpoint.tvhome;

import java.util.*;

final class SetupAppsCheck {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        for(int count=0;count<=400;count++){
            List<String> apps=new ArrayList<>();
            for(int i=0;i<count;i++)apps.add("app."+i);
            List<String> pins=new ArrayList<>(apps);
            pins.add("no.longer.installed");
            SetupApps grid=new SetupApps();
            grid.load(apps,pins);
            check(grid.pins(pins,apps).equals(apps));
            for(int i=0;i<count;i++){
                check(grid.focus==i&&grid.start()<=i&&i<grid.start()+SetupApps.COLS*2);
                grid.toggle();check(!grid.picked.contains(apps.get(i)));
                grid.move(1,0);
            }
            check(grid.ready()&&grid.picked.isEmpty()&&pins.size()==count+1);
            grid.move(0,-1);check(grid.focus==Math.max(count-1,0));
            if(count==0)continue;
            grid.toggle();check(!grid.picked.isEmpty());
            check(grid.pins(pins,apps).equals(Collections.singletonList(apps.get(count-1))));
            check(grid.pins(pins,Collections.emptyList()).isEmpty());
            for(int i=0;i<Math.min(count,SetupApps.COLS);i++){
                grid.load(apps,pins);
                for(int x=0;x<i;x++)grid.move(1,0);
                for(int row=0;row<count;row+=SetupApps.COLS)grid.move(0,1);
                check(grid.ready());
                grid.move(0,-1);
                check(grid.focus>=0&&grid.focus<count&&grid.focus/SetupApps.COLS==(count-1)/SetupApps.COLS);
            }
        }
        List<String> offers=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(String mark:StoreData.POPULAR){
            StoreData.Entry e=StoreData.featured(mark);
            check(seen.add(e.service)&&!StoreData.shop(e.service)&&!StoreData.systemShortcut(e.service));
            for(boolean amazon:new boolean[]{true,false})for(boolean tv:new boolean[]{true,false})
                check(StoreData.canonical(StoreData.storePackage(e,amazon,tv)).equals(e.service));
            offers.add(e.service);
        }
        check(seen.size()==15&&seen.containsAll(Arrays.asList(StoreData.FIVE,StoreData.FOUR,
            "uk.co.bbc.iplayer","com.amazon.firetv.youtube","com.plexapp.android")));
        check(StoreData.storePackage(StoreData.featured("channel4"),true,true).equals("com.channel4.ondemand"));
        check(StoreData.storePackage(StoreData.featured("itvx"),true,true).equals("air.ITVMobilePlayer"));
        SetupApps grid=new SetupApps();
        Set<String> installed=new HashSet<>();
        List<String> old=Arrays.asList("media.local","com.plexapp.android");
        grid.load(offers,old);installed.addAll(old);
        check(grid.missing(installed).isEmpty());
        grid.toggle();grid.move(1,0);grid.toggle();
        check(grid.missing(installed).equals("com.amazon.firetv.youtube"));
        installed.add("com.amazon.firetv.youtube");
        check(grid.missing(installed).equals("com.netflix.ninja"));
        grid.toggle();
        check(grid.missing(installed).isEmpty());
        check(grid.pins(old,new ArrayList<>(installed)).equals(Arrays.asList("media.local","com.plexapp.android","com.amazon.firetv.youtube")));
        System.out.println("Setup selection passed for 0 to 400 apps, 15 store entries, aliases, downloads and skipping.");
    }
}

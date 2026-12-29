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
                check(grid.focus==i&&grid.start()<=i&&i<grid.start()+SetupApps.VISIBLE);
                int start=grid.start();
                grid.move(0,1);
                check(grid.ready()&&grid.current()==i&&grid.start()==start);
                grid.move(1,0);grid.move(-1,0);grid.move(0,1);
                check(grid.ready()&&grid.start()==start);
                grid.move(0,-1);check(grid.focus==i);
                grid.toggle();check(!grid.picked.contains(apps.get(i)));
                grid.move(1,0);
            }
            if(count>0)check(!grid.ready()&&grid.focus==count-1);
            grid.move(0,1);
            check(grid.ready()&&grid.picked.isEmpty()&&pins.size()==count+1);
            grid.move(0,-1);check(grid.focus==Math.max(count-1,0));
            if(count==0)continue;
            grid.toggle();check(!grid.picked.isEmpty());
            check(grid.pins(pins,apps).equals(Collections.singletonList(apps.get(count-1))));
            check(grid.pins(pins,Collections.emptyList()).isEmpty());
            for(int i=count-1;i>=0;i--){check(grid.focus==i);grid.move(-1,0);}
            check(grid.focus==0&&grid.start()==0);
        }
        SetupApps fixed=new SetupApps();
        List<String> withStores=Arrays.asList(StoreData.PLAY,"video.local",StoreData.AMAZON);
        fixed.load(withStores,withStores);
        check(fixed.items.equals(Collections.singletonList("video.local")));
        check(fixed.picked.equals(Collections.singleton("video.local")));
        fixed.load(Arrays.asList(StoreData.PLAY,StoreData.AMAZON),withStores);
        check(fixed.items.isEmpty()&&fixed.ready()&&fixed.picked.isEmpty());
        fixed.refresh(Arrays.asList("one","two"));
        check(!fixed.ready()&&fixed.focus==0);
        fixed.move(1,0);fixed.toggle();fixed.move(0,1);
        fixed.refresh(Arrays.asList("first","one","two",StoreData.AMAZON));
        check(fixed.ready()&&fixed.current()==2&&fixed.picked.equals(Collections.singleton("two")));
        fixed.move(0,-1);check(fixed.focus==2);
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
        System.out.println("Horizontal setup passed for 0 to 400 apps, one Down to Continue, return focus, fixed stores, downloads and skipping.");
    }
}

package uk.plexpoint.tvhome;

import java.util.*;
import org.json.JSONObject;
import static uk.plexpoint.tvhome.DriveLayoutCheck.check;

/** Offline checks for the D-pad, layout persistence, notifications and optional weather. */
public final class DashboardCheck {
    private static Set<String> set(String... entries){return new HashSet<>(Arrays.asList(entries));}
    private static void directions(){
        for(boolean first:new boolean[]{false,true})for(int n=0;n<=14;n++)for(int col=0;col<=1;col++){
            int count=10+(n==0?0:n+1);
            ArrayList<Integer> path=new ArrayList<>(),alerts=new ArrayList<>();
            if(n>0)for(int i=0;i<=n;i++)alerts.add(8+i); // Clear all, then each notification
            path.add(col);
            if(first)path.addAll(alerts);
            for(int r=1;r<=3;r++)path.add(r*2+col);
            if(!first)path.addAll(alerts);
            path.add(count-2+col);
            for(int i=0;i<path.size();i++){
                int at=path.get(i);
                for(int d:new int[]{1,-1}){
                    int next=QuickLayout.navigate(at,count,0,d,col,first);
                    int target=path.get(Math.max(0,Math.min(path.size()-1,i+d)));
                    check(next==target,"vertical movement "+n+"/"+i+"/"+d);
                    int edge=QuickLayout.navigate(at,count,d,0,col,first);
                    check(edge==(alerts.contains(at)?at:at-col+(d>0?1:0)),"horizontal controls");
                }
            }
        }
    }
    private static void layouts(){
        String fallback=new QuickLayout(false,"").encode();
        check(fallback.contains("display"),"no Live TV placeholder");
        check(new QuickLayout(false,"live,live,live,live,live,live,0,1").encode().equals(fallback),"reject duplicates");
        check(new QuickLayout(false,"x,y,z,1,2,3,0,0").encode().equals(fallback),"reject unknown actions");
        for(int mask=0;mask<64;mask++)for(int from=0;from<6;from++)for(int to=0;to<6;to++){
            QuickLayout layout=new QuickLayout(true,"");
            layout.above=mask%2==1;
            for(int j=0;j<6;j++)if((mask&(1<<j))!=0)layout.resize(j);
            String original=layout.encode();
            boolean size=layout.square(from);
            String item=layout.get(from);
            layout.move(from,to);
            QuickLayout copy=new QuickLayout(false,layout.encode());
            check(item.equals(copy.get(to))&&size==copy.square(to),"tile keeps its size");
            copy.move(to,from);
            check(copy.encode().equals(original),"can undo drop");
            copy.replace(from,"app:com.example.video");
            copy.replace(to,"app:com.example.video");
            check(Arrays.stream(copy.encode().split(",")).filter(s->s.startsWith("app:")).count()==1,"one pin per app");
        }
        check(QuickLayout.place(1,1,0)==1&&QuickLayout.place(3,0,-1)==1&&QuickLayout.place(4,0,1)==4,"grid edges");
    }
    private static void notifications(){
        String a="app.one:1:1",b="app.two:2:2",c="app.one:1:6";
        check(AppManager.changes(null,Arrays.asList(a,b),"").isEmpty(),"silent first run");
        check(AppManager.changes(set(a),Arrays.asList(a,b),"").equals(Arrays.asList("+"+b)),"new installation");
        check(AppManager.changes(set(a,b),Arrays.asList(c,b),"+"+a+",+"+b).equals(Arrays.asList("="+c,"+"+b)),"latest update wins");
        check(AppManager.changes(set(c),Arrays.asList(c),"").isEmpty(),"dismissed stays dismissed");
        check(AppManager.changes(set(a,b),Arrays.asList(b),"+"+a).isEmpty(),"remove stale notice");
        check(AppManager.changes(set(a),Arrays.asList("app.one:8:8"),"").get(0).startsWith("+"),"reinstalled");
        ArrayList<String> many=new ArrayList<>();
        for(int i=1;i<40;i++)many.add("a"+i+":1:"+i);
        List<String> notes=AppManager.changes(set(),many,"");
        check(notes.size()==12&&notes.get(0).equals("+a39:1:39"),"newest first with fixed limit");
    }
    private static void weather()throws Exception{
        String forecast=Weather.forecast(new JSONObject().put("lat",51.52712).put("lon",-0.1284));
        check(forecast.contains("latitude=51.5&longitude=-0.1&current="),"coarse location only");
        try{Weather.forecast(new JSONObject().put("lat",996).put("lon",0));throw new AssertionError("invalid location");}
        catch(java.io.IOException expected){}
        JSONObject values=new JSONObject().put("temperature_2m",-1.7).put("is_day",0).put("weather_code",71);
        Weather.Reading snow=new Weather.Reading(new JSONObject().put("current",values));
        check(snow.temperature.equals("-2°C")&&!snow.day&&snow.code==71,"night weather");
    }
    @SuppressWarnings("deprecation")
    private static void archiveSigning(){
        int parse=android.content.pm.PackageManager.GET_SIGNATURES;
        int current=android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES;
        for(int sdk=26;sdk<=36;sdk++){
            int flags=Updates.archiveFlags(sdk);
            check((flags&parse)!=0,"archive requests certificate collection");
            check(((flags&current)!=0)==(sdk>=28),"current signers on Android 9 and newer");
        }
        System.out.println("APK archive signing flags passed for Android API levels 26 to 36.");
    }
    public static void main(String[] args)throws Exception{
        directions();layouts();notifications();weather();archiveSigning();
        System.out.println("Quick settings passed. Both notification positions, 2,304 tile layouts, app change events and weather.");
    }
}

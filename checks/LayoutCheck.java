package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;
import static uk.plexpoint.tvhome.Navigation.*;

/** Pure-Java checks for tab focus, row positions and untrusted media metadata. */
final class LayoutCheck {
    static int passed=0;
    static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        passed++;
    }
    static void nav(){
        Navigation t=new Navigation();
        check(!t.visible(MOVIES)&&!t.visible(SHOWS)&&t.visible(LIBRARY),"default tabs");
        for(int mask=0;mask<8;mask++){
            for(int j=0;j<3;j++)t.set(OPTIONAL[j],(mask&(1<<j))!=0);
            t.set(SEARCH,false);t.set(APPS,false);t.set(FOR_YOU,false);
            check(t.visible(SEARCH)&&t.visible(APPS)&&t.visible(FOR_YOU),"core pages cannot disappear");
            check(t.next(SEARCH,-1)==SEARCH&&t.next(PROFILE,1)==PROFILE,"edges");
            int count=1,page=SEARCH;
            while(page!=PROFILE){
                int n=t.next(page,1);check(n>page&&t.visible(n)&&t.next(n,-1)==page,"D-pad round trip");
                check(t.middle(n)-WIDTH[n]/2>t.middle(page)+WIDTH[page]/2,"no overlaps");
                page=n;count++;
            }
            check(count==4+Integer.bitCount(mask),"no blind focus stops");
        }
        for(int i=0;i<3;i++){
            check(Math.abs(columns(i)*tileWidth(i)+(columns(i)-1)*20-1116)<.02f,"aligned tile sizes");
            check(Math.abs(gridColumns(i)*across(gridColumns(i))+(gridColumns(i)-1)*20-1116)<.02f,"aligned app grid");
        }
        List<String> loaded=Arrays.asList("a","b","c","d","new");
        Set<String> muted=Collections.singleton("b");
        List<String> pending=Arrays.asList("d","c","missing","a");
        check(Navigation.arrange(loaded,Arrays.asList("b","a","paused"),pending,muted)
            .equals(Arrays.asList("d","b","c","a","new","paused")),"hidden, arriving and unavailable feeds");
        check(Navigation.arrange(loaded,Collections.emptyList(),Arrays.asList("a","b","d","c","d"),muted)
            .equals(Arrays.asList("a","b","d","c","new")),"skip duplicates");
    }
    static JSONObject media(String kind,String id,String title)throws Exception{
        return new JSONObject().put("ratingKey",id).put("type",kind).put("title",title);
    }
    static JSONObject page(JSONObject... rows)throws Exception{
        return new JSONObject().put("Metadata",new JSONArray(Arrays.asList(rows)));
    }
    static void film()throws Exception{
        Title t=Title.plex(media("movie","17","Sample"));t.server="test";
        FilmInfo f=new FilmInfo(t);
        check(f.trailer()==null&&f.actorPath().isEmpty(),"empty metadata safe");
        JSONObject lead=new JSONObject().put("id",200).put("tag","Alex Test");
        JSONObject extra=media("clip","89","Behind the scenes").put("subtype","behind-the-scenes");
        JSONObject trailer=media("clip","73","Preview").put("extraType",1)
            .put("thumb","/library/metadata/73/thumb/456").put("art","https://example.org");
        JSONObject m=media("movie","17","Sample").put("Role",new JSONArray().put(lead))
            .put("Extras",page(extra,trailer,trailer,media("clip","17","Self"),media("clip","0/related","Bad")))
            .put("librarySectionID","9");
        f.read(page(media("movie","22","Wrong")));
        check(!f.fetched,"foreign metadata");
        f.read(page(m));
        check(f.fetched&&f.extras.size()==2,"deduplicate clips and reject invalid IDs");
        check(f.trailer()!=null&&f.trailer().id.equals("73")&&f.trailer().server.equals(t.server),"trailer first");
        check(f.trailer().art.equals("/library/metadata/73/thumb/456"),"use private thumbnail");
        check(f.actor.equals("Alex Test")&&f.actorPath().startsWith("/library/sections/9/all?type=1&actor=200&"),"lead actor query");
        f.read(page(m.put("librarySectionID","9?type=2")));
        check(f.actorPath().isEmpty(),"no arbitrary section query");
        JSONObject next=media("movie","19","Second");
        JSONObject related=page(m,media("show","20","Wrong type"),next,next,media("movie","../21","Bad"))
                .put("hubIdentifier","movie.similar");
        f.readHubs(new JSONObject().put("Hub",new JSONArray().put(related)
            .put(page(media("movie","54","Other")).put("hubIdentifier","movie.actor").put("title","More with Someone Else"))));
        check(f.similar.size()==1&&f.actorTitles.isEmpty(),"filtered related hubs");
        Title a=Title.plex(m);check(FilmInfo.starring(a,"Alex Test")&&!FilmInfo.starring(a,"Alex"),"exact cast match");
    }
    public static void main(String[] args)throws Exception{
        nav();film();System.out.println("Passed "+passed+" tab, row, sizing and title detail checks.");
    }
}

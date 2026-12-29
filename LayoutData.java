package uk.plexpoint.tvhome;

import java.util.*;
import org.json.*;

/** Portable appearance only. No general-purpose import of SharedPreferences. */
final class LayoutData {
    static final int LIMIT=65536;
    static final String NAME="Simply TV layout.json";
    static final String[] SWITCHES={"contrast","navSound","clock12","badges","showSpotlight","clock","rotate",
        "recent","resume","appsFirst","youtubePicks","motion","paperHome"};
    static final String[] NUMBERS={"topTabs","landing","theme","size","spotlight","paper","paperTime","paperDelay","paperBrightness"};
    static final String[] APPS={"fav","appOrder","homeUnpinned"};
    private static final String[] PERSONAL={"simpleMode","recentApps"};
    static final String[] ROWS={"compactOrder","compactHidden","libraryOrder","libraryHidden"};
    private static final int TAB_MASK=Navigation.MASK;
    private static final int[] MAX={TAB_MASK,6,3,2,3,7,4,60,10};
    private static final int[] DEFAULT={Navigation.DEFAULT,Navigation.FOR_YOU,0,1,0,0,2,3,7};
    private static final Set<String> enabled=new HashSet<>(Arrays.asList("navSound","showSpotlight",
        "rotate","resume","recent","youtubePicks"));
    private static boolean has(String[] names,String key){
        for(String n:names)if(n.equals(key))return true;
        return false;
    }
    static boolean watches(String key,String prefix){
        if(key==null)return false;
        if(key.startsWith(prefix)){
            String field=key.substring(prefix.length());
            return has(SWITCHES,field)||has(NUMBERS,field)||has(APPS,field)||has(ROWS,field)
                ||has(PERSONAL,field)||field.equals("appsSelected");
        }
        return false;
    }
    private static void require(boolean valid)throws JSONException{
        if(!valid)throw new JSONException("Unsupported layout");
    }
    private static int number(Object raw,int i)throws JSONException{
        require(raw instanceof Integer||raw instanceof Long);
        long n=((Number)raw).longValue();
        require(n>=0&&n<=MAX[i]);
        if(i==0)require(Navigation.valid((int)n));
        if(i==1)require(n>=1);
        if(i==7)require(SessionPolicy.minutes((int)n)==n);
        return (int)n;
    }
    private static List<String> items(JSONArray array,boolean apps)throws JSONException{
        require(array.length()<=(apps?400:140));
        LinkedHashSet<String> names=new LinkedHashSet<>();
        for(int i=0;i<array.length();i++){
            Object raw=array.get(i);
            require(raw instanceof String);
            String name=(String)raw;
            require(name.length()>0&&name.length()<=180);
            if(apps){
                require(name.matches("[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)*"));
                if(StoreData.systemShortcut(name))continue;
            }else{
                for(int j=0;j<name.length();j++)require(!Character.isISOControl(name.charAt(j)));
            }
            names.add(name);
        }
        return new ArrayList<>(names);
    }
    private static JSONArray fromSet(Object source)throws JSONException{
        if(source==null)return new JSONArray();
        require(source instanceof Set);
        List<String> values=new ArrayList<>();
        for(Object v:(Set<?>)source){require(v instanceof String);values.add((String)v);}
        Collections.sort(values);return new JSONArray(values);
    }
    static JSONObject capture(Map<String,?> saved,String prefix,boolean clock12,long timestamp)throws JSONException{
        JSONObject body=new JSONObject();
        for(String key:SWITCHES){
            boolean def=key.equals("clock12")?clock12:enabled.contains(key);
            Object v=saved.get(prefix+key);
            body.put(key,v instanceof Boolean?v:def);
        }
        for(String key:PERSONAL)body.put(key,Boolean.TRUE.equals(saved.get(prefix+key)));
        for(int i=0;i<NUMBERS.length;i++){
            Object raw=saved.get(prefix+NUMBERS[i]);
            body.put(NUMBERS[i],number(raw==null?DEFAULT[i]:raw,i));
        }
        Set<String> selected=null;
        if(saved.containsKey(prefix+"appsSelected")){
            selected=new LinkedHashSet<>(items(fromSet(saved.get(prefix+"appsSelected")),true));
            body.put("appsSelected",new JSONArray(selected));
        }
        for(String key:APPS){
            Object raw=saved.get(prefix+key);
            JSONArray values=new JSONArray();
            if(key.equals("homeUnpinned"))values=fromSet(raw);
            else if(raw instanceof String&&!((String)raw).isEmpty())values=new JSONArray(Arrays.asList(((String)raw).split(",")));
            List<String> names=items(values,true);
            if(selected!=null)names.retainAll(selected);
            body.put(key,new JSONArray(names));
        }
        for(String key:ROWS){
            Object raw=saved.get(prefix+key);
            if(key.equals("libraryHidden")&&raw==null)raw=Collections.singleton("Spotify");
            JSONArray values=key.endsWith("Hidden")?fromSet(raw):raw==null?new JSONArray():new JSONArray((String)raw);
            body.put(key,new JSONArray(items(values,false)));
        }
        return new JSONObject().put("format",1).put("saved",timestamp).put("layout",body);
    }
    static Map<String,Object> decode(JSONObject file,String prefix)throws JSONException{
        require(file.length()==3&&file.get("format") instanceof Integer&&file.getInt("format")==1);
        Object stamp=file.get("saved");
        require((stamp instanceof Long||stamp instanceof Integer)&&file.getLong("saved")>0);
        JSONObject body=file.getJSONObject("layout");
        int extra=body.has("appsSelected")?1:0;
        for(String key:PERSONAL)if(body.has(key))extra++;
        require(body.length()==SWITCHES.length+NUMBERS.length+APPS.length+ROWS.length+extra);
        Map<String,Object> result=new LinkedHashMap<>();
        for(String key:SWITCHES){
            Object value=body.get(key);require(value instanceof Boolean);
            result.put(prefix+key,value);
        }
        for(String key:PERSONAL)if(body.has(key)){
            Object value=body.get(key);require(value instanceof Boolean);
            result.put(prefix+key,value);
        }
        if(body.has("appsSelected"))
            result.put(prefix+"appsSelected",new LinkedHashSet<>(items(body.getJSONArray("appsSelected"),true)));
        for(int i=0;i<NUMBERS.length;i++)result.put(prefix+NUMBERS[i],number(body.get(NUMBERS[i]),i));
        Navigation tabs=new Navigation();tabs.flags=(Integer)result.get(prefix+"topTabs");
        result.put(prefix+"landing",tabs.landing((Integer)result.get(prefix+"landing")));
        for(String key:APPS){
            boolean set=key.equals("homeUnpinned");
            // Accept the original layout file without hiding apps on the new device.
            boolean legacy=set&&!body.has(key);
            List<String> names=items(body.getJSONArray(legacy?"hiddenApps":key),true);
            if(legacy)names.clear();
            result.put(prefix+key,set?new LinkedHashSet<>(names):String.join(",",names));
        }
        for(String key:ROWS){
            List<String> values=items(body.getJSONArray(key),false);
            if(key.equals("compactHidden"))values.remove("Your apps");
            if(key.equals("libraryHidden")&&!body.has("simpleMode"))values.add("Spotify");
            result.put(prefix+key,key.endsWith("Hidden")?new LinkedHashSet<>(values):new JSONArray(values).toString());
        }
        return result;
    }
    // A pre-release layout stored a hidden-app list and hid the YouTube rail
    // by default. An upgrade expands the installed app list. Only recognise
    // that migration for an already tracked file at the exact saved instant.
    static boolean migrated(JSONObject remote,JSONObject local,String prefix)throws JSONException{
        Map<String,Object> old=decode(remote,prefix),now=decode(local,prefix);
        if(remote.getLong("saved")!=local.getLong("saved")||
                !remote.getJSONObject("layout").has("hiddenApps")||
                !local.getJSONObject("layout").has("homeUnpinned"))return false;
        for(String name:new String[]{"fav","appOrder"}){
            String before=(String)old.remove(prefix+name),after=(String)now.remove(prefix+name);
            ArrayList<String> ids=new ArrayList<>(Arrays.asList(after.split(",")));
            if(!before.isEmpty())for(String id:before.split(",")){
                int pos=ids.indexOf(id);
                if(pos<0)return false;
                ids.subList(0,pos+1).clear();
            }
        }
        if("[]".equals(old.get(prefix+"compactOrder"))&&
                !((Set<?>)now.get(prefix+"compactHidden")).contains("New on YouTube"))
            ((Set<?>)old.get(prefix+"compactHidden")).remove("New on YouTube");
        return old.equals(now);
    }
    private LayoutData(){}
}

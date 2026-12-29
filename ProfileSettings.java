package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import java.util.*;

/** Move the old TV-wide appearance into independent viewer preferences once.
 * Device controls, sign-in state, update policy and package inventory stay shared. */
final class ProfileSettings {
    static void migrate(SharedPreferences prefs,Accounts accounts){
        if(prefs.getBoolean("personalSettings",false))return;
        Map<String,?> previous=prefs.getAll();
        SharedPreferences.Editor edit=prefs.edit();
        Set<String> owners=accounts.ids();
        owners.add(accounts.active);
        List<String> fields=new ArrayList<>(Arrays.asList(LayoutData.SWITCHES));
        fields.addAll(Arrays.asList(LayoutData.NUMBERS));
        fields.addAll(Arrays.asList("simpleMode","paperIdle","weatherEnabled","session.after","guide"));
        for(String name:previous.keySet())if(name.matches("channel[.][0-9]+"))fields.add(name);
        for(String name:fields){
            Object value=previous.get(name);
            if(value==null)continue;
            String field=name.equals("guide")||name.startsWith("channel.")?"feeds."+name:name;
            for(String owner:owners){
                String key="local."+owner+"."+field;
                if(previous.containsKey(key))continue;
                if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
                if(value instanceof Integer)edit.putInt(key,(Integer)value);
            }
            edit.remove(name);
        }
        for(String owner:owners){
            String key="local."+owner+".libraryHidden";
            if(!previous.containsKey(key))continue;
            Set<String> muted=new HashSet<>(prefs.getStringSet(key,Collections.emptySet()));
            muted.add("Spotify");
            edit.putStringSet(key,muted);
        }
        edit.putBoolean("personalSettings",true).apply();
    }
    private ProfileSettings(){}
}

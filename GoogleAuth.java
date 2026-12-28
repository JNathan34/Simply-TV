package uk.plexpoint.tvhome;

import java.io.IOException;
import java.util.Arrays;
import okhttp3.*;
import org.json.JSONObject;

/** Private legacy TV credentials stay on the TV. A refresh token is bound to its original issuer. */
final class GoogleAuth {
    // Forks can supply another origin or leave it empty for a private TV client.
    static final String RELAY="https://simply-tv-signin.jacobnathan1718.workers.dev";
    static final String DRIVE="https://www.googleapis.com/auth/drive.file";
    static final String YOUTUBE="https://www.googleapis.com/auth/youtube.readonly";
    static final String DEVICE="urn:ietf:params:oauth:grant-type:device_code";
    private final String client,secret;
    private final boolean hosted;

    private GoogleAuth(Home h,boolean relay)throws Exception{
        hosted=relay;
        if(hosted){
            if(!RELAY.startsWith("https://"))throw new IOException();
            client=secret="";
        }else{
            String local=h.pref.getString("deviceAuth","");
            if(local.isEmpty())throw new IOException();
            JSONObject cfg=new JSONObject(h.lib.unprotect(local));
            client=cfg.getString("client_id");secret=cfg.getString("client_secret");
        }
    }
    static boolean available(Home h){
        return !RELAY.isEmpty()||!h.pref.getString("deviceAuth","").isEmpty();
    }
    static GoogleAuth signIn(Home h)throws Exception{
        // A private client deliberately provisioned on this version takes precedence.
        // Existing refresh grants keep their own issuer even when defaults change.
        boolean personal=h.pref.getBoolean("privateGoogleClient",false)&&h.pref.contains("deviceAuth");
        return new GoogleAuth(h,!RELAY.isEmpty()&&!personal);
    }
    static boolean hasScope(String list,String scope){
        return Arrays.asList(list.trim().split("\\s+")).contains(scope);
    }
    static String scopes(String feature){
        if("youtube".equals(feature))return "openid "+YOUTUBE;
        if("home".equals(feature))return "openid profile "+DRIVE+" "+YOUTUBE;
        return "openid profile"+("layout".equals(feature)?" "+DRIVE:"");
    }
    String grant(Home h,String owner,String refresh)throws Exception{
        if(refresh.isEmpty())throw new IOException();
        JSONObject sealed=new JSONObject().put("owner",owner).put("refresh",refresh)
            .put("issuer",hosted?RELAY:"local");
        return h.lib.protect(sealed.toString());
    }
    private Request request(String operation,FormBody body){
        String url=hosted?RELAY+"/"+operation:"https://oauth2.googleapis.com/"+("start".equals(operation)?"device/code":"token");
        return new Request.Builder().url(url).post(body).header("Cache-Control","no-store").build();
    }
    Request start(String feature){
        FormBody.Builder f=new FormBody.Builder();
        if(hosted)f.add("feature",feature);
        else f.add("client_id",client).add("scope",scopes(feature));
        return request("start",f.build());
    }
    Request poll(String deviceCode){
        FormBody.Builder f=new FormBody.Builder().add("device_code",deviceCode);
        if(!hosted)f.add("client_id",client).add("client_secret",secret).add("grant_type",DEVICE);
        return request("token",f.build());
    }
    static Request refresh(Home h,JSONObject grant)throws Exception{
        String issuer=grant.optString("issuer","local");
        if(!"local".equals(issuer)&&(!issuer.equals(RELAY)||issuer.isEmpty()))throw new IOException();
        GoogleAuth source=new GoogleAuth(h,!"local".equals(issuer));
        FormBody.Builder form=new FormBody.Builder().add("refresh_token",grant.getString("refresh"));
        if(!source.hosted)form.add("client_id",source.client).add("client_secret",source.secret)
            .add("grant_type","refresh_token");
        return source.request("refresh",form.build());
    }
}

package uk.plexpoint.tvhome;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import okhttp3.*;
import okio.Buffer;
import org.json.*;

/** A closed, in-process Drive fixture. The interceptor never calls proceed(). */
public final class DriveLayoutCheck {
    static final String ID="layout_42";
    static int sequence;
    static String stored;
    static boolean expired,tooLarge,conflict,duplicate;
    static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
    static String file(){
        return "{\"id\":\""+ID+"\",\"version\":\""+sequence+"\",\"size\":\""+stored.length()+"\","
            +"\"ownedByMe\":true,\"shared\":false,\"trashed\":false,\"mimeType\":\"application/json\","
            +"\"appProperties\":{\"simplyTvLayout\":\"1\"}}";
    }
    static Response respond(Request request,int code,String body){
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(code).body(ResponseBody.create(body,MediaType.parse("application/json"))).build();
    }
    static Response fixture(Interceptor.Chain chain)throws IOException{
        Request r=chain.request();HttpUrl u=r.url();
        check(u.isHttps(),"HTTPS");
        if(u.host().equals("token.test")){
            check(r.header("Authorization")==null,"never relay bearer token");
            if(expired)return respond(r,400,"{}");
            return respond(r,200,"{\"access_token\":\"mock\",\"scope\":\"openid "+GoogleAuth.DRIVE+"\"}");
        }
        check(u.host().equals("www.googleapis.com"),"Drive only");
        check("Bearer mock".equals(r.header("Authorization")),"missing token");
        if("GET".equals(r.method())){
            if(u.encodedPath().endsWith("/"+ID)){
                check("media".equals(u.queryParameter("alt")),"media");
                return respond(r,200,tooLarge?String.join("",Collections.nCopies(66000,"x")):stored);
            }
            check("drive".equals(u.queryParameter("spaces")),"My Drive");
            check(u.queryParameter("q").equals("trashed = false and appProperties has { key='simplyTvLayout' and value='1' }"),"private app tag");
            check(u.queryParameter("fields").contains("ownedByMe,shared,appProperties,mimeType,trashed"),"requested metadata");
            return respond(r,200,"{\"files\":["+(stored==null?"":file())+(duplicate?","+file():"")+"]}");
        }
        Buffer b=new Buffer();r.body().writeTo(b);String body=b.readUtf8();
        check(u.encodedPath().startsWith("/upload/drive/v3/files"),"upload endpoint");
        if("POST".equals(r.method())){
            check(stored==null&&u.queryParameter("uploadType").equals("multipart"),"single create");
            check(r.body().contentType().toString().startsWith("multipart/related"),"metadata and layout");
            check(body.contains("\"appProperties\":{\"simplyTvLayout\":\"1\"}")&&body.contains("Simply TV layout.json"),"tagged file");
            check(!body.contains("\"parents\"")&&"true".equals(u.queryParameter("ignoreDefaultVisibility")),"no domain sharing");
            int pos=body.indexOf("\r\n\r\n",body.indexOf("application/json",body.indexOf(LayoutData.NAME)));
            stored=body.substring(pos+4,body.indexOf("\r\n--",pos));
        }else{
            check(r.method().equals("PATCH")&&u.encodedPath().endsWith("/"+ID),"single revision update");
            check("media".equals(u.queryParameter("uploadType")),"media patch");
            if(conflict)return respond(r,412,"{}");
            stored=body;
        }
        sequence++;
        return respond(r,200,file());
    }
    public static void main(String[] args)throws Exception{
        OkHttpClient http=new OkHttpClient.Builder().dns(host->{throw new AssertionError("Network attempt");})
            .addInterceptor(DriveLayoutCheck::fixture).build();
        Request refresh=new Request.Builder().url("https://token.test/token").build();
        DriveLayout store=new DriveLayout(http,()->true,refresh);
        check(store.latest()==null,"new TV");
        String first=LayoutData.capture(Collections.emptyMap(),"local.one.",true,100).toString();
        DriveLayout.File v1=store.upload(null,first.getBytes(StandardCharsets.UTF_8));
        check(first.equals(stored)&&v1.revision.equals(ID+".1"),"initial save");
        check(store.latest().revision.equals(v1.revision),"version");
        check(store.download(v1).getLong("saved")==100,"read back");
        DriveLayout.File content=new DriveLayout.File(new JSONObject(file()).put("headRevisionId","content_A"));
        DriveLayout.File meta=new DriveLayout.File(new JSONObject(file()).put("headRevisionId","content_A").put("version","3"));
        DriveLayout.File edited=new DriveLayout.File(new JSONObject(file()).put("headRevisionId","content_B").put("version","4"));
        check(content.matches(v1.revision)&&meta.matches(content.revision),"upgrade and metadata changes");
        check(!edited.matches(content.revision)&&!edited.matches(v1.revision),"protect other TV edits");
        String second=LayoutData.capture(Collections.singletonMap("local.one.paper",6),"local.one.",true,200).toString();
        DriveLayout.File v2=store.upload(v1,second.getBytes(StandardCharsets.UTF_8));
        check(v2.revision.equals(ID+".2"),"new revision");
        check(LayoutData.decode(store.download(v2),"local.two.").get("local.two.paper").equals(6),"new device restore");
        check(stored.equals(second),"roundtrip");
        duplicate=true;
        try{store.latest();throw new AssertionError("ambiguous backup");}catch(DriveLayout.Problem good){}
        duplicate=false;
        for(String field:new String[]{"ownedByMe","shared","trashed","mimeType","appProperties"}){
            Object value=field.equals("mimeType")?"text/plain":field.equals("appProperties")?new JSONObject():!field.equals("ownedByMe");
            JSONObject bad=new JSONObject(file()).put(field,value);
            try{new DriveLayout.File(bad);throw new AssertionError(field);}catch(DriveLayout.Problem good){}
            bad.remove(field);
            try{new DriveLayout.File(bad);throw new AssertionError("missing "+field);}catch(DriveLayout.Problem good){}
        }
        check(GoogleAuth.scopes("layout").equals("openid profile https://www.googleapis.com/auth/drive.file"),"per-file only");
        conflict=true;
        try{store.upload(v2,second.getBytes(StandardCharsets.UTF_8));throw new AssertionError();}
        catch(DriveLayout.Problem good){}
        try{store.upload(v2,new byte[65537]);throw new AssertionError();}catch(DriveLayout.Problem good){}
        tooLarge=true;
        try{store.download(v2);throw new AssertionError();}catch(IOException good){}
        try{new DriveLayout(http,()->false,refresh);throw new AssertionError();}catch(InterruptedIOException good){}
        expired=true;
        try{new DriveLayout(http,()->true,refresh);throw new AssertionError();}catch(DriveLayout.Problem good){}
        check(!GoogleAuth.hasScope(GoogleAuth.DRIVE+"extra",GoogleAuth.DRIVE),"exact scopes");
        check(!GoogleAuth.scopes("layout").contains("youtube"),"backup only on existing profile");
        check(GoogleAuth.scopes("home").equals("openid profile "+GoogleAuth.DRIVE+" "+GoogleAuth.YOUTUBE),"one sign-in for new Google profiles");
        check(YouTubeData.readOnly(GoogleAuth.scopes("home"))&&!YouTubeData.readOnly(GoogleAuth.scopes("layout")),"respect partial consent");
        check(!GoogleAuth.scopes("profile").contains("drive"),"optional Drive");
        System.out.println("Drive fixture passed. Create, update, restore, limits, conflict, expiry and cancellation.");
    }
}

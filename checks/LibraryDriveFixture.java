package uk.plexpoint.tvhome;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import okhttp3.*;
import okio.Buffer;
import org.json.*;

/** One isolated, authenticated Drive, shared by multiple simulated TV clients. */
final class LibraryDriveFixture {
    static final String TOKEN="test-read";
    static void require(boolean value,String why){if(!value)throw new AssertionError(why);}
    static final class Doc {
        final String id,writer;
        int version=1;
        String content;
        boolean shared;
        Doc(String id,String writer,String content){this.id=id;this.writer=writer;this.content=content;}
        JSONObject info()throws JSONException{
            return new JSONObject().put("id",id).put("version",""+version).put("size",content.getBytes(StandardCharsets.UTF_8).length)
                .put("ownedByMe",true).put("shared",shared).put("trashed",false).put("mimeType","application/json")
                .put("appProperties",new JSONObject().put("simplyTvLibrary","1").put("simplyTvWriter",writer));
        }
    }
    final Map<String,Doc> docs=new LinkedHashMap<>();
    volatile int creates,patches,reads,lists;
    volatile boolean drop,duplicate,torn,mutate,incomplete;
    private static Response json(Request req,String body){
        return new Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("test")
            .body(ResponseBody.create(body,MediaType.parse("application/json"))).build();
    }
    private static String text(RequestBody body)throws IOException{
        Buffer buffer=new Buffer();body.writeTo(buffer);return buffer.readUtf8();
    }
    synchronized Response answer(Interceptor.Chain chain)throws IOException{
        Request req=chain.request();HttpUrl url=req.url();
        if(url.host().equals("model.test"))return json(req,"{\"access_token\":\""+TOKEN+"\",\"scope\":\""+GoogleAuth.DRIVE+"\"}");
        require(url.isHttps()&&url.host().equals("www.googleapis.com"),"unrecognised endpoint");
        require(("Bearer "+TOKEN).equals(req.header("Authorization")),"wrong token");
        require("no-store".equals(req.header("Cache-Control")),"unprotected cache");
        require(!url.toString().contains(TOKEN),"token in URL");
        try{
            String path=url.encodedPath();
            if(path.equals("/drive/v3/files")){
                require("GET".equals(req.method())&&"drive".equals(url.queryParameter("spaces")),"Library list");
                require("trashed = false and appProperties has { key='simplyTvLibrary' and value='1' }".equals(url.queryParameter("q")),"tag");
                lists++;
                JSONArray items=new JSONArray();
                for(Doc file:docs.values()){
                    items.put(file.info());if(duplicate)items.put(file.info());
                }
                return json(req,new JSONObject().put("files",items).put("incompleteSearch",incomplete).toString());
            }
            String id=path.substring(path.lastIndexOf('/')+1);
            Doc doc=docs.get(id);
            if(path.startsWith("/drive/v3/files/")){
                require(doc!=null&&"GET".equals(req.method())&&"media".equals(url.queryParameter("alt")),"unexpected download");
                reads++;
                if(mutate)doc.version++;
                return json(req,torn?"{}":doc.content);
            }
            require(path.startsWith("/upload/drive/v3/files"),"unexpected destination");
            if("POST".equals(req.method())){
                require("multipart".equals(url.queryParameter("uploadType"))&&"true".equals(url.queryParameter("ignoreDefaultVisibility")),"privacy");
                MultipartBody body=(MultipartBody)req.body();
                require(body.size()==2&&body.type().toString().equals("multipart/related"),"multipart metadata");
                JSONObject meta=new JSONObject(text(body.part(0).body()));
                JSONObject tags=meta.getJSONObject("appProperties");
                String writer=tags.getString("simplyTvWriter");
                require("1".equals(tags.getString("simplyTvLibrary"))&&tags.length()==2,"tags");
                require(meta.getString("name").equals("Simply TV Library "+writer.substring(0,8)+".json")&&!meta.has("parents"),"private file");
                id="file_"+(++creates);doc=new Doc(id,writer,text(body.part(1).body()));docs.put(id,doc);
            }else{
                require("PATCH".equals(req.method())&&doc!=null&&!doc.shared&&"media".equals(url.queryParameter("uploadType")),"wrong write");
                doc.content=text(req.body());doc.version++;patches++;
            }
            require(doc.writer.equals(new JSONObject(doc.content).getString("writer")),"write on behalf of other device");
            if(drop)throw new IOException("Lost upload response");
            return json(req,doc.info().toString());
        }catch(JSONException e){throw new IOException(e);}
    }
    DriveLayout client()throws Exception{
        OkHttpClient client=new OkHttpClient.Builder().retryOnConnectionFailure(false)
            .dns(host->{throw new AssertionError("No network in this fixture");}).addInterceptor(this::answer).build();
        return new DriveLayout(client,()->true,new Request.Builder().url("https://model.test/refresh").build());
    }
}

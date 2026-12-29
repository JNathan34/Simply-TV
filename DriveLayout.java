package uk.plexpoint.tvhome;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import okhttp3.*;
import org.json.*;

/** Private, app-created files in My Drive. File contents only travel between the TV and Google. */
final class DriveLayout {
    private static final String FILES="https://www.googleapis.com/drive/v3/files";
    private static final String UPLOAD="https://www.googleapis.com/upload/drive/v3/files";
    private static final String FIELDS="id,version,headRevisionId,size,ownedByMe,shared,appProperties,mimeType,trashed";
    private static final String TAG="simplyTvLayout";
    private static final MediaType JSON=MediaType.parse("application/json; charset=utf-8");
    static final class Problem extends IOException {Problem(String reason){super(reason);}}
    static final class File {
        final String id,revision,legacy,writer;
        final long size;
        File(JSONObject data)throws Exception{this(data,false);}
        File(JSONObject data,boolean library)throws Exception{
            if(!data.optBoolean("ownedByMe")||data.optBoolean("shared",true)||data.optBoolean("trashed",true))
                throw new Problem("Keep Simply TV files private in My Drive. Check sharing before trying again.");
            JSONObject tags=data.optJSONObject("appProperties");
            if(tags==null||!"1".equals(tags.optString(library?LibraryChoices.TAG:TAG))||
                tags.has(library?TAG:LibraryChoices.TAG)||!"application/json".equals(data.optString("mimeType")))
                throw new Problem("This file isn’t a Simply TV backup.");
            writer=library?tags.getString(LibraryChoices.WRITER):"";
            if(library&&!LibraryChoices.writer(writer))throw new Problem("Check the Simply TV Library files in Drive.");
            id=data.getString("id");
            String version=data.getString("version");
            if(!id.matches("[A-Za-z0-9_-]{4,256}")||!version.matches("[0-9]{1,24}"))throw new IOException();
            legacy=id+"."+version;
            // Drive also changes version for metadata-only updates. The current
            // content revision is stable while the layout bytes are unchanged.
            String head=data.optString("headRevisionId","");
            revision=head.matches("[a-zA-Z0-9_=-]{1,512}")?id+"#"+head:legacy;
            size=data.getLong("size");
            if(size<1||size>(library?LibraryChoices.LIMIT:LayoutData.LIMIT))throw new Problem("This Drive file has an unexpected size.");
        }
        boolean matches(String known){return revision.equals(known)||legacy.equals(known);}
    }
    interface Session { boolean valid(); }
    private final OkHttpClient client;
    private final Session current;
    private final String access;
    DriveLayout(OkHttpClient c,Session session,Request refresh)throws Exception{
        this(c,session,refresh,null);
    }
    DriveLayout(OkHttpClient c,Session session,Request refresh,java.util.function.Consumer<String> onAuthorized)throws Exception{
        client=c;current=session;
        JSONObject r=call(refresh);
        if(!r.has("access_token")||!GoogleAuth.hasScope(r.optString("scope",GoogleAuth.DRIVE),GoogleAuth.DRIVE))
            throw new Problem("Reconnect Google Drive to continue.");
        access=r.getString("access_token");
        if(onAuthorized!=null&&current.valid())onAuthorized.accept(access);
    }
    private JSONObject call(Request request)throws Exception{
        return call(request,LayoutData.LIMIT);
    }
    private JSONObject call(Request request,int limit)throws Exception{
        if(!current.valid()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        try(Response res=client.newCall(request).execute()){
            if(res.code()==401||res.code()==400)throw new Problem("Reconnect Google Drive to continue.");
            if(res.code()==403)throw new Problem("Drive access is unavailable. Check your Google permissions.");
            if(res.code()==404||res.code()==412)throw new Problem("Your backup changed on another TV. Check Drive again.");
            if(!res.isSuccessful()||res.body()==null)throw new IOException();
            if(res.body().contentLength()>limit)throw new IOException();
            try(InputStream in=res.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){
                    if(n+out.size()>limit)throw new IOException();
                    out.write(b,0,n);
                }
                if(!current.valid())throw new InterruptedIOException();
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }
    }
    private Request.Builder file(HttpUrl.Builder url){
        return new Request.Builder().url(url.build()).header("Authorization","Bearer "+access)
            .header("Cache-Control","no-store");
    }
    File latest()throws Exception{
        // The app-private tag survives a rename. A matching filename alone is never enough.
        HttpUrl.Builder url=HttpUrl.get(FILES).newBuilder().addQueryParameter("spaces","drive")
            .addQueryParameter("q","trashed = false and appProperties has { key='"+TAG+"' and value='1' }")
            .addQueryParameter("orderBy","modifiedTime desc").addQueryParameter("pageSize","2")
            .addQueryParameter("fields","nextPageToken,incompleteSearch,files("+FIELDS+")");
        JSONObject result=call(file(url).build());
        if(result.optBoolean("incompleteSearch"))throw new IOException();
        JSONArray items=result.getJSONArray("files");
        if(items.length()>1||result.has("nextPageToken"))
            throw new Problem("Check My Drive for duplicate Simply TV backups before syncing.");
        return items.length()==0?null:new File(items.getJSONObject(0));
    }
    JSONObject download(File remote)throws Exception{
        return call(file(HttpUrl.get(FILES).newBuilder().addPathSegment(remote.id)
            .addQueryParameter("alt","media")).build(),remote.writer.isEmpty()?LayoutData.LIMIT:LibraryChoices.LIMIT);
    }
    SortedMap<String,File> libraries()throws Exception{
        HttpUrl.Builder url=HttpUrl.get(FILES).newBuilder().addQueryParameter("spaces","drive")
            .addQueryParameter("q","trashed = false and appProperties has { key='"+LibraryChoices.TAG+"' and value='1' }")
            .addQueryParameter("pageSize","64")
            .addQueryParameter("fields","nextPageToken,incompleteSearch,files("+FIELDS+")");
        JSONObject response=call(file(url).build());
        if(response.optBoolean("incompleteSearch")||response.has("nextPageToken"))throw new IOException();
        JSONArray list=response.getJSONArray("files");
        SortedMap<String,File> files=new TreeMap<>();
        long bytes=0;
        for(int i=0;i<list.length();i++){
            File item=new File(list.getJSONObject(i),true);
            bytes+=item.size;
            if(bytes>4L*LibraryChoices.LIMIT)throw new Problem("Your Library is too large to sync on this TV.");
            if(files.put(item.writer,item)!=null)throw new Problem("Check Drive for duplicate Simply TV Library files.");
        }
        return files;
    }
    File upload(File remote,byte[] bytes)throws Exception{
        return write(remote,bytes,"");
    }
    File saveLibrary(File remote,byte[] bytes,String writer)throws Exception{
        if(!LibraryChoices.writer(writer))throw new IOException();
        return write(remote,bytes,writer);
    }
    private File write(File remote,byte[] bytes,String writer)throws Exception{
        boolean library=!writer.isEmpty();
        if(remote!=null&&!remote.writer.equals(writer))throw new IOException();
        if(bytes.length>(library?LibraryChoices.LIMIT:LayoutData.LIMIT))throw new Problem("This file is too large to back up.");
        HttpUrl.Builder url=HttpUrl.get(UPLOAD).newBuilder().addQueryParameter("fields",FIELDS);
        RequestBody body=RequestBody.create(bytes,JSON);
        if(remote!=null){
            url.addPathSegment(remote.id).addQueryParameter("uploadType","media");
            File changed=new File(call(file(url).patch(body).build()),library);
            if(!remote.id.equals(changed.id)||!writer.equals(changed.writer))throw new IOException();
            return changed;
        }
        // No parent means the user's My Drive root. Do not inherit domain-wide defaults.
        url.addQueryParameter("ignoreDefaultVisibility","true");
        JSONObject tags=new JSONObject().put(library?LibraryChoices.TAG:TAG,"1");
        if(library)tags.put(LibraryChoices.WRITER,writer);
        String name=library?"Simply TV Library "+writer.substring(0,8)+".json":LayoutData.NAME;
        JSONObject metadata=new JSONObject().put("name",name).put("mimeType","application/json")
            .put("appProperties",tags);
        MultipartBody multipart=new MultipartBody.Builder(UUID.randomUUID().toString())
            .setType(MediaType.parse("multipart/related"))
            .addPart(RequestBody.create(metadata.toString(),JSON)).addPart(body).build();
        File created=new File(call(file(url.addQueryParameter("uploadType","multipart")).post(multipart).build()),library);
        if(!writer.equals(created.writer))throw new IOException();
        return created;
    }
}

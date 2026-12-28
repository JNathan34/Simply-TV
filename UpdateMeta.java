package uk.plexpoint.tvhome;

import java.io.*;
import java.net.URI;
import java.security.MessageDigest;
import java.util.Locale;
import org.json.JSONObject;

/** Release descriptions never get to choose a package, asset, download host or arbitrary path. */
final class UpdateMeta {
    static final String PACKAGE="uk.plexpoint.tvhome";
    static final String BASE="https://github.com/JNathan34/Simply-TV/releases/";
    static final String FEED=BASE+"latest/download/Simply-TV-update.json";
    static final int MAX=96*1024*1024;
    final String name,digest;
    final int code,bytes;
    UpdateMeta(String raw)throws Exception{
        JSONObject data=new JSONObject(raw);
        if(!PACKAGE.equals(data.getString("package"))||!"Simply-TV.apk".equals(data.getString("apk")))
            throw new IOException("Unexpected release");
        name=data.getString("version");digest=data.getString("sha256");
        long n=number(data,"versionCode"),size=number(data,"bytes");
        if(!name.matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}")||n<1||n>2100000000L||
            !digest.matches("[0-9a-f]{64}")||size<1||size>MAX)throw new IOException("Invalid release");
        code=(int)n;bytes=(int)size;
    }
    private static long number(JSONObject data,String field)throws Exception{
        Object raw=data.get(field);
        if(!(raw instanceof Integer||raw instanceof Long))throw new IOException("Invalid number");
        return ((Number)raw).longValue();
    }
    boolean newer(long current){return current>0&&code>current;}
    String apk(){return BASE+"download/v"+name+"/Simply-TV.apk";}
    static boolean allowed(URI next){
        if(!"https".equals(next.getScheme())||next.getRawUserInfo()!=null||next.getPort()!=-1||next.getFragment()!=null)return false;
        if("github.com".equals(next.getHost()))return next.toASCIIString().startsWith(BASE)&&
            !next.getRawPath().contains("..")&&!next.getRawPath().contains("%")&&next.getRawQuery()==null;
        return "release-assets.githubusercontent.com".equals(next.getHost())||"objects.githubusercontent.com".equals(next.getHost());
    }
    void copy(InputStream in,OutputStream out)throws Exception{
        copy(in,out,null);
    }
    void copy(InputStream in,OutputStream out,java.util.function.IntConsumer progress)throws Exception{
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        byte[] block=new byte[32768];int total=0;
        for(int n;(n=in.read(block))!=-1;){
            if(n>bytes-total||Thread.interrupted())throw new IOException("Interrupted or oversized");
            hash.update(block,0,n);out.write(block,0,n);total+=n;
            if(progress!=null)progress.accept(total);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:hash.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
        if(total!=bytes||!digest.equals(hex.toString()))throw new IOException("Incomplete or changed");
    }
}

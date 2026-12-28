package uk.plexpoint.tvhome;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** One temporary, same-subnet search form. Never accepts commands, keys, audio or files. */
final class PhoneLink implements Closeable {
    static final int SECONDS=120;
    private final ServerSocket server=new ServerSocket();
    private volatile Socket peer;
    private final int prefix;
    private final byte[] address,page,token;
    private final String host;
    final String url;
    private final long expires;
    PhoneLink(Inet4Address local,int prefix,byte[] html)throws IOException{
        if((!local.isSiteLocalAddress()&&!local.isLoopbackAddress())||prefix<8||prefix>32)
            throw new IOException("Private network required");
        this.prefix=prefix;address=local.getAddress();page=html;
        byte[] random=new byte[24];new SecureRandom().nextBytes(random);
        StringBuilder key=new StringBuilder();
        for(byte b:random)key.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));
        token=key.toString().getBytes(StandardCharsets.US_ASCII);
        try{server.bind(new InetSocketAddress(local,0),3);}
        catch(IOException|RuntimeException error){close();throw error;}
        host=local.getHostAddress()+":"+server.getLocalPort();
        // Fragments don't go in HTTP paths, server logs or Referer headers.
        url="http://"+host+"/#"+key;
        expires=System.nanoTime()+TimeUnit.SECONDS.toNanos(SECONDS);
    }
    boolean allows(InetAddress remote){
        if(!(remote instanceof Inet4Address)||(!remote.isSiteLocalAddress()&&!remote.isLoopbackAddress()))return false;
        byte[] other=remote.getAddress();
        for(int i=0;i<4&&prefix>8*i;i++){
            int shift=Math.max(0,8*(i+1)-prefix);
            if((((other[i]^address[i])&255)>>shift)!=0)return false;
        }
        return true;
    }
    private static int remaining(long until)throws SocketTimeoutException{
        long millis=TimeUnit.NANOSECONDS.toMillis(until-System.nanoTime());
        if(millis<=0)throw new SocketTimeoutException();
        return (int)Math.min(millis,3000);
    }
    String await()throws IOException{
        try{
            while(!server.isClosed()&&System.nanoTime()<expires){
                try{
                    server.setSoTimeout(remaining(expires));
                    try(Socket socket=server.accept()){
                        peer=socket;
                        if(server.isClosed()||!allows(socket.getInetAddress()))continue;
                        String text;
                        try{text=handle(socket);}
                        catch(IOException invalid){continue;}
                        if(text!=null&&!server.isClosed()&&System.nanoTime()<expires)return text;
                    }finally{peer=null;}
                }catch(SocketTimeoutException timeout){/* Idle socket or expired form. */}
                catch(SocketException closed){if(!server.isClosed())throw closed;}
            }
            return null;
        }finally{close();}
    }
    private String handle(Socket socket)throws IOException{
        long deadline=Math.min(expires,System.nanoTime()+TimeUnit.SECONDS.toNanos(4));
        socket.setSoTimeout(remaining(deadline));
        InputStream in=new BufferedInputStream(socket.getInputStream(),2048);
        StringBuilder headers=new StringBuilder();
        int last=0;
        while(last!=0x0d0a0d0a){
            int c=in.read();
            if(c<0||c>126||(c<32&&c!=13&&c!=10)||headers.length()>=8192||System.nanoTime()>deadline)
                return reject(socket);
            last=(last<<8)|c;headers.append((char)c);
        }
        String[] lines=headers.toString().split("\r\n");
        Map<String,String> fields=new HashMap<>();
        for(int n=1;n<lines.length;n++){
            int i=lines[n].indexOf(':');
            if(i<1||i>80)return reject(socket);
            String name=lines[n].substring(0,i).toLowerCase(java.util.Locale.US);
            if(!name.matches("[a-z0-9-]+")||fields.put(name,lines[n].substring(i+1).trim())!=null)return reject(socket);
        }
        if(!host.equals(fields.get("host"))||fields.containsKey("transfer-encoding")||fields.containsKey("expect"))return reject(socket);
        if("GET / HTTP/1.1".equals(lines[0])){
            reply(socket,"200 OK",page);return null;
        }
        if(!"POST /search HTTP/1.1".equals(lines[0])||!("http://"+host).equals(fields.get("origin"))||
           !"text/plain".equalsIgnoreCase(fields.get("content-type"))||!fields.containsKey("x-simply-key")||
           !MessageDigest.isEqual(token,fields.get("x-simply-key").getBytes(StandardCharsets.US_ASCII)))return reject(socket);
        String length=fields.get("content-length");
        if(length==null||!length.matches("[1-9][0-9]{0,2}")||Integer.parseInt(length)>384)return reject(socket);
        byte[] bytes=new byte[Integer.parseInt(length)];
        for(int at=0;at<bytes.length;){
            socket.setSoTimeout(remaining(deadline));
            int got=in.read(bytes,at,bytes.length-at);
            if(got<1)return reject(socket);
            at+=got;
        }
        String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().trim();
        if(text.isEmpty()||text.length()>96||text.matches("(?s).*[\\p{Cc}\\p{Zl}\\p{Zp}\\u202a-\\u202e\\u2066-\\u2069].*")||
           System.nanoTime()>=deadline)return reject(socket);
        reply(socket,"204 No Content",null);
        return text;
    }
    private static String reject(Socket peer)throws IOException{reply(peer,"403 Forbidden",null);return null;}
    private static void reply(Socket socket,String status,byte[] body)throws IOException{
        OutputStream out=socket.getOutputStream();
        String headers="HTTP/1.1 "+status+"\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"+
            "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nPermissions-Policy: microphone=(), camera=(), geolocation=()\r\n"+
            "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n"+
            (body==null?"":"Content-Type: text/html; charset=utf-8\r\nContent-Length: "+body.length+"\r\n")+"\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        if(body!=null)out.write(body);
        out.flush();
    }
    @Override public void close(){
        try{server.close();}catch(IOException ignored){}
        Socket socket=peer;
        if(socket!=null)try{socket.close();}catch(IOException ignored){}
    }
}

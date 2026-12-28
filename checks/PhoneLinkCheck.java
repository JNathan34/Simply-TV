package uk.plexpoint.tvhome;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.*;

public final class PhoneLinkCheck {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static final Inet4Address LOCAL;
    static{
        try{LOCAL=(Inet4Address)InetAddress.getByName("127.0.0.1");}
        catch(Exception e){throw new AssertionError(e);}
    }
    private static String request(URI url,String bytes)throws Exception{
        try(Socket s=new Socket(LOCAL,url.getPort())){
            s.setSoTimeout(3000);
            s.getOutputStream().write(bytes.getBytes(StandardCharsets.UTF_8));
            s.shutdownOutput();
            BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));
            StringBuilder response=new StringBuilder();String row;
            while((row=r.readLine())!=null)response.append(row).append('\n');
            return response.toString();
        }
    }
    private static String post(URI uri,String term){
        return "POST /search HTTP/1.1\r\nHost: "+uri.getAuthority()+"\r\nOrigin: http://"+uri.getAuthority()+
            "\r\nContent-Type: text/plain\r\nX-Simply-Key: "+uri.getFragment()+
            "\r\nContent-Length: "+term.getBytes(StandardCharsets.UTF_8).length+"\r\n\r\n"+term;
    }
    private static void denied(URI url,String body)throws Exception{
        check(request(url,body).startsWith("HTTP/1.1 403 "),"unexpected request accepted");
    }
    public static void main(String[] args)throws Exception{
        byte[] page=Files.readAllBytes(Paths.get(args[0]));
        ExecutorService pool=Executors.newSingleThreadExecutor();
        String first;
        try{
            try(PhoneLink link=new PhoneLink(LOCAL,25,page)){
                Future<String> result=pool.submit(link::await);
                URI url=new URI(link.url);first=url.getFragment();
                check(link.allows(InetAddress.getByName("127.0.0.127"))&&!link.allows(InetAddress.getByName("127.0.0.128")),"local subnet");
                check(!link.allows(InetAddress.getByName("192.168.1.5"))&&!link.allows(InetAddress.getByName("::1")),"wrong networks");
                String open="GET / HTTP/1.1\r\nHost: "+url.getAuthority()+"\r\n\r\n";
                String answer=request(url,open);
                check(answer.contains("200 OK")&&answer.contains("Search your TV")&&answer.contains("no-store")&&
                      answer.contains("microphone=()")&&!answer.contains(first),"private form");
                denied(url,open.replace("GET /","GET /?x=test"));
                denied(url,open.replace("GET /","GET /files"));
                String term="What’s new on Plex?";
                String body=post(url,term);
                denied(url,body.replace(first,"wrong"));
                denied(url,body.replace("Origin: http://","Origin: https://"));
                denied(url,body.replace("Host: ","Host: localhost:1\r\nOther: "));
                denied(url,body.replace("Content-Type:", "Transfer-Encoding: chunked\r\nContent-Type:"));
                denied(url,body.replace("POST /search","POST /press"));
                denied(url,body.replace("text/plain","application/json"));
                denied(url,body.replace("Content-Length: ","Content-Length: 100\r\nContent-Length: "));
                denied(url,post(url," "));
                denied(url,post(url,"show\nmore"));
                denied(url,post(url,new String(new char[99]).replace('\0','a')));
                check(!result.isDone(),"code survives invalid requests");
                check(request(url,body).contains("204 No Content"),"receipt");
                check(term.equals(result.get(3,TimeUnit.SECONDS)),"UTF-8 dictation");
                try{request(url,body);throw new AssertionError("replayed search");}catch(IOException expected){}
            }
            try(PhoneLink next=new PhoneLink(LOCAL,24,page)){
                Future<String> result=pool.submit(next::await);
                URI uri=new URI(next.url);
                check(!first.equals(uri.getFragment()),"fresh code");
                denied(uri,post(uri,"search").replace(uri.getFragment(),first));
                try(Socket idle=new Socket(LOCAL,uri.getPort())){
                    idle.getOutputStream().write('G');next.close();
                    check(result.get(2,TimeUnit.SECONDS)==null,"cancel while reading");
                }
            }
        }finally{pool.shutdownNow();}
        System.out.println("Phone search passed: subnet, origin, body limits, single use, cancel and Unicode.");
    }
}

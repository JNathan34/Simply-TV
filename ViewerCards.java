package uk.plexpoint.tvhome;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Only the shell on the paired TV can join the two ends of these pipes.
 * Portraits and names travel directly from one copy of Simply TV to the
 * other. The Windows controller receives only an acknowledgement.
 */
final class ViewerCards {
    private static final String ROOT="content://uk.plexpoint.tvhome.viewers/";
    private static final int MAGIC=0x53545632,MAX_CARDS=32,MAX_PHOTO=75000;
    private static final long TTL=30000;
    static final class Card {
        final String handle,name;
        final boolean pinned;
        final Bitmap image;
        Card(String handle,String name,boolean pinned,Bitmap image){
            this.handle=handle;this.name=name;this.pinned=pinned;this.image=image;
        }
    }
    final String nonce;
    final LinkedHashMap<String,Card> people=new LinkedHashMap<>();
    private ViewerCards(String nonce){this.nonce=nonce;}

    static boolean valid(Uri uri,String mode,int uid){
        if(uid!=2000||uri==null)return false;
        String path=uri.toString();
        if(!path.startsWith(ROOT)||path.length()>128)return false;
        String route=path.substring(ROOT.length());
        return ("r".equals(mode)||"w".equals(mode))&&route.matches("(cards|choice)/[a-f0-9]{32}")
            ||"r".equals(mode)&&route.matches("ready/[a-f0-9]{32}");
    }
    // A new tag for every session, used only inside the Stick. No raw Google
    // ID, password, PIN, tokens, app preferences or history leave their owner.
    static String handle(String nonce,String id){
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(
                ("Simply TV viewer\n"+nonce+"\n"+id).getBytes(StandardCharsets.US_ASCII));
            return Base64.encodeToString(hash,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static Set<String> ids(SharedPreferences pref){
        return new LinkedHashSet<>(pref.getStringSet("identity.profiles",Collections.emptySet()));
    }
    private static String label(String name){
        // Never turn an email address into a household display name.
        String clean=name.replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim();
        return clean.isEmpty()||clean.length()>120||clean.contains("@")?"Profile":clean;
    }
    private static Bitmap portrait(byte[] raw){
        if(raw.length==0||raw.length>MAX_PHOTO)return null;
        BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(raw,0,raw.length,info);
        if(info.outWidth<1||info.outHeight<1||info.outWidth>384||info.outHeight>384)return null;
        return BitmapFactory.decodeByteArray(raw,0,raw.length);
    }
    static void send(SharedPreferences pref,String nonce,DataOutputStream out)throws IOException{
        ArrayList<String> ids=new ArrayList<>(ids(pref));
        ids.removeIf(id->!id.matches("[0-9a-f]{64}"));
        Collections.sort(ids);
        if(ids.size()>MAX_CARDS)throw new IOException();
        out.writeInt(MAGIC);out.writeUTF(nonce);out.writeInt(ids.size());
        for(String id:ids){
            out.writeUTF(handle(nonce,id));
            out.writeUTF(label(pref.getString("identity.name."+id,"Profile")));
            out.writeBoolean(pref.contains("local."+id+".pin"));
            byte[] bytes=new byte[0];
            try{
                String text=pref.getString("identity.image."+id,"");
                if(text.length()<=100000)bytes=Base64.decode(text,Base64.NO_WRAP);
            }catch(IllegalArgumentException ignored){}
            if(bytes.length>MAX_PHOTO)bytes=new byte[0];
            out.writeInt(bytes.length);out.write(bytes);
        }
    }
    static ViewerCards receive(String nonce,DataInputStream in)throws IOException{
        if(in.readInt()!=MAGIC||!nonce.equals(in.readUTF()))throw new IOException();
        ViewerCards cards=new ViewerCards(nonce);
        int n=in.readInt();
        if(n<0||n>MAX_CARDS)throw new IOException();
        for(int i=0;i<n;i++){
            String tag=in.readUTF(),name=label(in.readUTF());
            if(!tag.matches("[a-zA-Z0-9_-]{43}")||cards.people.containsKey(tag))throw new IOException();
            boolean pin=in.readBoolean();
            int len=in.readInt();
            if(len<0||len>MAX_PHOTO)throw new IOException();
            byte[] photo=new byte[len];in.readFully(photo);
            cards.people.put(tag,new Card(tag,name,pin,portrait(photo)));
        }
        if(in.read()!=-1)throw new IOException();
        return cards;
    }
    static final class Choice {
        final String nonce,tag,shop;
        final long time=SystemClock.elapsedRealtime();
        Choice(String nonce,String tag,String shop){this.nonce=nonce;this.tag=tag;this.shop=shop;}
        boolean fresh(String expected){return nonce.equals(expected)&&SystemClock.elapsedRealtime()-time<TTL;}
        String resolve(SharedPreferences pref){
            for(String id:ids(pref))if(tag.equals(handle(nonce,id)))return id;
            return null;
        }
    }
    // Only a store front or a listing on the registered viewer. Never accept
    // an intent, URI, search string or shell argument from the other user.
    static boolean destination(String shop){
        if(shop==null||"store".equals(shop))return true;
        if(shop.startsWith("update."))return ViewerShelf.pkg(shop.substring(7));
        for(StoreData.Entry app:StoreData.APPS)if(app.mark.equals(shop))return true;
        return false;
    }
    private static Choice outbound,inbound;
    static synchronized void offer(String nonce,String tag,String shop){outbound=new Choice(nonce,tag,shop);}
    static synchronized void cancel(){outbound=null;}
    private static synchronized void writeChoice(String nonce,DataOutputStream out)throws IOException{
        if(outbound==null||!outbound.fresh(nonce))throw new IOException();
        out.writeInt(MAGIC);out.writeUTF(nonce);out.writeUTF(outbound.tag);
        out.writeUTF(outbound.shop==null?"":outbound.shop);
        outbound=null;
    }
    static void readChoice(SharedPreferences pref,String nonce,DataInputStream in)throws IOException{
        if(in.readInt()!=MAGIC||!nonce.equals(in.readUTF()))throw new IOException();
        String tag=in.readUTF(),target=in.readUTF(),shop=target.isEmpty()?null:target;
        if(!destination(shop)||in.read()!=-1)throw new IOException();
        Choice request=new Choice(nonce,tag,shop);
        if(request.resolve(pref)==null)throw new IOException();
        synchronized(ViewerCards.class){
            inbound=request;ViewerCards.class.notifyAll();
        }
    }
    static synchronized String take(SharedPreferences pref,String nonce){
        Choice next=consume(nonce);
        return next==null?null:next.resolve(pref);
    }
    static synchronized Choice consume(String nonce){
        if(inbound==null||!inbound.fresh(nonce))return null;
        Choice next=inbound;inbound=null;
        return next;
    }
    static synchronized boolean armed(){
        if(inbound!=null&&!inbound.fresh(inbound.nonce))inbound=null;
        return inbound!=null;
    }
    private static synchronized boolean ready(String nonce)throws IOException{
        // The shell's writer may return just before our pipe reader wakes.
        long until=SystemClock.elapsedRealtime()+1500;
        while(inbound==null||!inbound.fresh(nonce)){
            long left=until-SystemClock.elapsedRealtime();
            if(left<=0)return false;
            try{ViewerCards.class.wait(left);}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException();}
        }
        return true;
    }
    static ParcelFileDescriptor pipe(SharedPreferences pref,Uri uri,String mode)throws FileNotFoundException{
        String op=uri.getPathSegments().get(0),nonce=uri.getPathSegments().get(1);
        boolean read="r".equals(mode);
        try{
            ParcelFileDescriptor[] pair=ParcelFileDescriptor.createPipe();
            new Thread(()->{
                try{
                    if(read){
                        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(
                                new ParcelFileDescriptor.AutoCloseOutputStream(pair[1])))){
                            if("cards".equals(op))send(pref,nonce,out);
                            else if("choice".equals(op))writeChoice(nonce,out);
                            else if("ready".equals(op)&&ready(nonce))out.writeBytes("READY "+nonce+"\n");
                        }
                    }else{
                        try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                                new ParcelFileDescriptor.AutoCloseInputStream(pair[0])))){
                            if("cards".equals(op))ViewerLink.accept(receive(nonce,in));
                            else if("choice".equals(op))readChoice(pref,nonce,in);
                        }
                    }
                }catch(IOException|RuntimeException ignored){ /* Interrupted or stale TV exchange. */ }
            },"Viewer cards").start();
            return pair[read?0:1];
        }catch(IOException failed){throw new FileNotFoundException();}
    }
}

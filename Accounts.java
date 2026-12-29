package uk.plexpoint.tvhome;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.MGF1ParameterSpec;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;

/** Local profiles from TV device authorisation or the optional PC companion.
 * Neither a Google token nor a password is part of the profile transport. */
final class Accounts {
    static final String GUEST="guest";
    private static final String ACTIVE="identity.active", IDS="identity.profiles";
    final Home home;
    private final SharedPreferences pref;
    private final AtomicBoolean pairing=new AtomicBoolean();
    private volatile LocalServerSocket pending;
    String active=GUEST, name="Guest";
    Bitmap photo;

    Accounts(Home home){
        this.home=home;pref=home.pref;
        activate(pref.getString(ACTIVE,GUEST),false);
        if(ids().size()>1)pref.edit().putBoolean("identity.sharedTV",true).apply();
    }
    // Android preview channels cannot identify the viewer who published them.
    // Once shared, the TV can still be signed into a different person in the player.
    boolean allowDeviceChannels(){
        return !pref.getBoolean("identity.sharedTV",false)&&(linked()||ids().isEmpty());
    }
    boolean linked(){return !active.equals(GUEST);}
    String prefix(){return "local."+active+".";}
    Set<String> ids(){
        return new LinkedHashSet<>(pref.getStringSet(IDS,java.util.Collections.emptySet()));
    }
    String displayName(String id){return pref.getString("identity.name."+id,"Google profile");}
    Bitmap picture(String id){
        if(id==null||id.equals(GUEST))return null;
        try{
            byte[] data=Base64.decode(pref.getString("identity.image."+id,""),Base64.NO_WRAP);
            return BitmapFactory.decodeByteArray(data,0,data.length);
        }catch(Exception ignored){return null;}
    }
    void activate(String id,boolean save){
        if(id==null||!ids().contains(id))id=GUEST;
        active=id;name=linked()?displayName(id):"Guest";
        photo=picture(id);
        if(save){
            SharedPreferences.Editor edit=pref.edit().putString(ACTIVE,id);
            if(!linked()&&!ids().isEmpty())edit.putBoolean("identity.sharedTV",true);
            edit.apply();
        }
    }
    void remove(){
        if(!linked())return;
        Set<String> ids=ids();ids.remove(active);
        SharedPreferences.Editor edit=pref.edit().putStringSet(IDS,ids).putBoolean("identity.sharedTV",true)
            .remove("identity.name."+active).remove("identity.image."+active);
        for(String k:pref.getAll().keySet())if(k.startsWith(prefix()))edit.remove(k);
        edit.putString(ACTIVE,GUEST).apply();activate(GUEST,false);
    }
    String accept(byte[] profile,String youtube,boolean includeYouTube) throws Exception {
        JSONObject data=new JSONObject(new String(profile,StandardCharsets.UTF_8));
        String id=data.getString("id"),display=data.getString("name").trim(),picture=data.optString("photo","");
        if(!id.matches("[a-f0-9]{64}")||display.length()==0||display.length()>120||
           picture.length()>100000||data.length()!=3)throw new IOException("Malformed profile");
        if(!picture.isEmpty()){
            byte[] raw=Base64.decode(picture,Base64.NO_WRAP);
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(raw,0,raw.length,bounds);
            if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>384||bounds.outHeight>384)
                throw new IOException("Invalid portrait");
        }
        Set<String> ids=ids();
        boolean adding=!ids.contains(id);
        if(picture.isEmpty()&&ids.contains(id))picture=pref.getString("identity.image."+id,"");
        ids.add(id);
        SharedPreferences.Editor edit=pref.edit().putStringSet(IDS,ids).putString("identity.name."+id,display)
            .putString("identity.image."+id,picture);
        if(ids.size()>1)edit.putBoolean("identity.sharedTV",true);
        // An empty selection is deliberate. An existing account signing in
        // again must retain its own apps, even if that selection is empty.
        if(adding)edit.putStringSet("local."+id+".appsSelected",java.util.Collections.emptySet())
            .putBoolean("local."+id+".welcome.review",true);
        if(adding&&!includeYouTube)edit.putBoolean("local."+id+".yt.hidden",true);
        if(includeYouTube&&!youtube.isEmpty())edit.putString("local."+id+".yt.grant",youtube).remove("local."+id+".yt.expired")
            .remove("local."+id+".yt.off");
        if(!edit.commit())
            throw new IOException("Storage unavailable");
        return id;
    }
    void close(){
        LocalServerSocket s=pending;
        if(s!=null)try{s.close();}catch(IOException ignored){}
    }
    void pair(String channel){
        if(channel==null||!channel.matches("[a-f0-9]{32}")||!pairing.compareAndSet(false,true))return;
        Thread pc=new Thread(()->{
            LocalServerSocket server=null;
            try{
                server=new LocalServerSocket("pptv."+channel);pending=server;
                final LocalServerSocket session=server;
                home.handler.postDelayed(()->{
                    if(pending==session)close();
                },45000);
                try(LocalSocket client=server.accept()){
                    int uid=client.getPeerCredentials().getUid();
                    if(uid!=2000&&uid!=0)throw new IOException("Only the authorised Android bridge can pair");
                    client.setSoTimeout(15000);
                    DataOutputStream out=new DataOutputStream(client.getOutputStream());
                    DataInputStream in=new DataInputStream(new BufferedInputStream(client.getInputStream()));
                    // A fresh encryption key for each short ADB session. Nothing to persist.
                    KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);
                    KeyPair key=gen.generateKeyPair();
                    byte[] pub=key.getPublic().getEncoded();
                    out.writeInt(pub.length);out.write(pub);out.flush();
                    byte[] wrapped=new byte[256],iv=new byte[12];
                    in.readFully(wrapped);in.readFully(iv);
                    int count=in.readInt();if(count<16||count>115000)throw new IOException("Profile size");
                    byte[] packet=new byte[count];in.readFully(packet);
                    Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
                    rsa.init(Cipher.DECRYPT_MODE,key.getPrivate(),new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT));
                    Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
                    aes.init(Cipher.DECRYPT_MODE,new SecretKeySpec(rsa.doFinal(wrapped),"AES"),new GCMParameterSpec(128,iv));
                    aes.updateAAD(channel.getBytes(StandardCharsets.US_ASCII));
                    byte[] clear=aes.doFinal(packet);
                    JSONObject payload=new JSONObject(new String(clear,StandardCharsets.UTF_8));
                    if(payload.length()==1&&payload.optBoolean("probe",false)){
                        out.writeByte(1);out.flush();return;
                    }
                    if(payload.has("tv_client")||payload.has("search_key")){
                        // Validate everything before committing either value. An invalid
                        // search key must not leave the TV with a partially updated client.
                        SharedPreferences.Editor changes=pref.edit();
                        int fields=0;
                        if(payload.has("tv_client")){
                            JSONObject setup=payload.getJSONObject("tv_client");
                            if(!setup.getString("client_id").matches("[0-9]{6,}-[A-Za-z0-9_-]{10,}\\.apps\\.googleusercontent\\.com")
                                ||!setup.getString("client_secret").matches("[a-zA-Z0-9_-]{18,128}")||setup.length()!=2)
                                throw new IOException("Invalid setup");
                            String encrypted=home.lib.protect(setup.toString());
                            if(!new JSONObject(home.lib.unprotect(encrypted)).getString("client_id").equals(setup.getString("client_id")))
                                throw new IOException("Cannot save setup");
                            changes.putString("deviceAuth",encrypted).putBoolean("privateGoogleClient",true);fields++;
                        }
                        if(payload.has("search_key")){
                            String keyText=payload.getString("search_key");
                            if(!keyText.matches("[A-Za-z0-9_-]{32,120}"))throw new IOException("Invalid API setup");
                            String encrypted=home.lib.protect(keyText);
                            if(!home.lib.unprotect(encrypted).equals(keyText))throw new IOException("Cannot save API setup");
                            changes.putString("nativeSearch",encrypted);fields++;
                        }
                        if(payload.length()!=fields||!changes.commit())throw new IOException("Cannot save configuration");
                        out.writeByte(1);out.flush();return;
                    }
                    String id=accept(clear,"",true);
                    out.writeByte(1);out.flush();
                    home.runOnUiThread(()->{
                        if(!home.isDestroyed())home.guard.imported(id,"Signed in with Google");
                    });
                }
            }catch(Exception e){
                android.util.Log.w("PPTV","Profile transfer failed ("+e.getClass().getSimpleName()+")");
            }finally{
                if(server!=null)try{server.close();}catch(IOException ignored){}
                pending=null;pairing.set(false);
            }
        },"TV profile import");pc.setDaemon(true);pc.start();
    }
}

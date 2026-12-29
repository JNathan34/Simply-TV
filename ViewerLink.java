package uk.plexpoint.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One pipe to the already authorised ADB controller. It accepts a viewer
 * change or a selection from a fixed list of TV apps offered for this session.
 * No account, key event, shell command or user ID goes over the pipe.
 */
public final class ViewerLink extends ContentProvider {
    static final String PEER="other-android-user";
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static volatile Session current;
    private static final class Session {
        final boolean secondary;
        final String nonce;
        final Set<String> offered;
        String selected;
        final CountDownLatch request=new CountDownLatch(1);
        Session(Uri uri){
            List<String> path=uri.getPathSegments();
            secondary=path.get(1).equals("second");nonce=path.get(2);
            offered=path.size()>3?new HashSet<>(Arrays.asList(path.get(3).split("[.]"))):Collections.emptySet();
        }
    }
    static boolean connected(){return current!=null;}
    static boolean secondary(){Session s=current;return s!=null&&s.secondary;}
    static String destination(){return secondary()?"Main viewer":"Second viewer";}
    static boolean valid(Uri uri,String mode,int uid){
        if(uid!=2000||!"r".equals(mode)||uri==null)return false;
        String value=uri.toString();
        if(value.length()>384||!value.matches(
            "content://uk[.]plexpoint[.]tvhome[.]viewers/v1/(main|second)/[0-9a-f]{32}(/[a-z0-9]{1,16}([.][a-z0-9]{1,16}){0,23})?"))return false;
        List<String> path=uri.getPathSegments();
        if(path.size()==3)return true;
        if(!"second".equals(path.get(1)))return false;
        for(String mark:path.get(3).split("[.]")){
            boolean found=false;
            for(StoreData.Entry e:StoreData.APPS)if(e.mark.equals(mark)){found=true;break;}
            if(!found)return false;
        }
        return true;
    }
    static boolean offered(String pkg){
        Session s=current;
        if(s==null||!s.secondary||s.offered.isEmpty())return false;
        StoreData.Entry e=StoreData.brand(pkg);
        return e!=null&&s.offered.contains(e.mark);
    }
    static boolean addApp(Home h,String pkg){
        if(h.floating()||!h.active||!h.hasWindowFocus()||h.guard.inaccessible()||
            !h.welcome.localChoice(pkg)||h.all.containsKey(pkg))return false;
        synchronized(ViewerLink.class){
            if(!offered(pkg)||current.request.getCount()==0)return false;
            current.selected=StoreData.brand(pkg).mark;
            current.request.countDown();
            return true;
        }
    }
    @Override public boolean onCreate(){return true;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!valid(uri,mode,Binder.getCallingUid()))throw new FileNotFoundException();
        return connect(uri);
    }
    static ParcelFileDescriptor connect(Uri uri)throws FileNotFoundException{
        Session next=new Session(uri);
        try{
            ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
            synchronized(ViewerLink.class){
                Session old=current;
                current=next;
                if(old!=null)old.request.countDown();
            }
            new Thread(()->write(next,pipe[1]),"Viewer switch").start();
            return pipe[0];
        }catch(IOException failed){throw new FileNotFoundException();}
    }
    private static void write(Session session,ParcelFileDescriptor pipe){
        try(OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(pipe)){
            if(current!=session)return;
            out.write(("READY "+session.nonce+"\n").getBytes(StandardCharsets.US_ASCII));
            ui.post(ViewerLink::refresh);
            while(current==session){
                if(session.request.await(4,TimeUnit.SECONDS)){
                    String action=session.selected==null?"SWITCH":"ADD "+session.selected;
                    if(current==session)out.write((action+" "+session.nonce+"\n").getBytes(StandardCharsets.US_ASCII));
                    return;
                }
                // A short heartbeat detects a disconnected reader, even while idle.
                out.write(new byte[]{'.','\n'});
            }
        }catch(IOException disconnected){ /* The controller closed its ADB stream. */ }
        catch(InterruptedException stopped){Thread.currentThread().interrupt();}
        finally{
            synchronized(ViewerLink.class){if(current==session)current=null;}
            ui.post(ViewerLink::refresh);
        }
    }
    private static void refresh(){
        Home h=Home.launcher();
        if(h==null||h.isDestroyed()||h.panels==null||h.welcome==null)return;
        if(h.switchingViewer!=null){
            // A new reader in this same Android user means the PC returned
            // without a switch. Give control back immediately.
            Session replacement=current;
            if(replacement!=null&&replacement.request.getCount()>0&&h.active&&h.hasWindowFocus()){
                end(h);
                h.toast("Couldn’t switch viewers. Try again.");
            }
            return;
        }
        Panels p=h.panels;
        if(p.mode==Panels.PROFILES){
            boolean add=p.index>=p.members.size();
            String selected=add?"":p.members.get(p.index);
            p.listProfiles();p.build();
            int found=p.members.indexOf(selected);
            p.index=add?p.rows.size()-1:found>=0?found:Math.max(0,p.members.indexOf(h.accounts.active));
        }
        if(h.welcome.visible)h.welcome.connectionChanged();
        h.refresh();
    }
    static void request(Home h){
        if(h.floating()||h.switchingViewer!=null||!h.active||!h.hasWindowFocus())return;
        Session session=current;
        if(session==null||session.request.getCount()==0){refresh();return;}
        h.switchingViewer=session.secondary?"Main viewer":"Second viewer";
        h.viewerSince=SystemClock.uptimeMillis();
        h.handler.postDelayed(h.viewerTimeout,45000);
        session.request.countDown();
        h.refresh();
    }
    static void end(Home h){
        h.handler.removeCallbacks(h.viewerTimeout);
        if(h.switchingViewer==null)return;
        h.switchingViewer=null;
        refresh();
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){return null;}
    @Override public Uri insert(Uri uri,ContentValues data){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String where,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues data,String where,String[] args){throw new UnsupportedOperationException();}
    @Override public String getType(Uri uri){return null;}
}

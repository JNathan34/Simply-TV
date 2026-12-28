package uk.plexpoint.tvhome;

import android.graphics.Bitmap;
import android.net.*;
import android.os.SystemClock;
import android.view.WindowManager;
import java.io.*;
import java.net.Inet4Address;

/** QR entry is explicitly opened on the TV. Leaving the screen invalidates the whole session. */
final class PhoneInput {
    private final Home h;
    private int generation;
    private PhoneLink current;
    private boolean secure;
    Bitmap qr;
    String message="";
    long until;
    PhoneInput(Home home){h=home;}
    void start(){
        if(!h.active||h.simple||h.guard.handles()||h.welcome.visible||h.pin!=null||
                h.google.step!=GoogleLogin.Step.OFF)return;
        if(!h.updates.production()){h.toast("Offline preview");return;}
        h.voice.stop();h.panels.open(Panels.PHONE);
        h.guard.touch();h.interacted();
        int flag=WindowManager.LayoutParams.FLAG_SECURE;
        secure=(h.getWindow().getAttributes().flags&flag)==0;
        h.getWindow().addFlags(flag);
        final int ticket=++generation;
        final String profile=h.accounts.active;
        Thread worker=new Thread(()->receive(ticket,profile),"SimplyTV phone search");
        worker.setDaemon(true);worker.start();
        h.refresh();
    }
    private LinkAddress address(){
        ConnectivityManager cm=h.getSystemService(ConnectivityManager.class);
        Network network=cm.getActiveNetwork();
        if(network==null)return null;
        NetworkCapabilities cap=cm.getNetworkCapabilities(network);
        if(cap==null||cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||
           !(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))return null;
        LinkProperties link=cm.getLinkProperties(network);
        if(link!=null)for(LinkAddress ip:link.getLinkAddresses())
            if(ip.getAddress() instanceof Inet4Address&&ip.getAddress().isSiteLocalAddress()&&ip.getPrefixLength()>=8)return ip;
        return null;
    }
    private boolean active(int ticket,String profile){
        return generation==ticket&&h.active&&!h.isDestroyed()&&h.panels.mode==Panels.PHONE&&
            !h.guard.handles()&&!h.simple&&profile.equals(h.accounts.active);
    }
    private void receive(int ticket,String profile){
        try{
            LinkAddress local=address();
            if(local==null){fail(ticket,"Connect this TV to your home network and turn off any VPN.");return;}
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try(InputStream in=h.getAssets().open("phone.html")){
                byte[] buf=new byte[2048];int size;
                while((size=in.read(buf))!=-1)data.write(buf,0,size);
            }
            final PhoneLink link;
            synchronized(this){
                if(ticket!=generation)return;
                current=link=new PhoneLink((Inet4Address)local.getAddress(),local.getPrefixLength(),data.toByteArray());
            }
            try(PhoneLink session=link){
                long end=SystemClock.elapsedRealtime()+PhoneLink.SECONDS*1000L;
                Bitmap bits=GoogleLogin.makeQR(session.url);
                h.handler.post(()->{
                    if(!active(ticket,profile)){session.close();return;}
                    qr=bits;until=end;h.refresh();
                });
                String text=session.await();
                if(text==null){fail(ticket,"This code expired. Press Select to try again.");return;}
                h.handler.post(()->{
                    if(!active(ticket,profile))return;
                    h.panels.close();h.details.clear();h.resultsScreen.close();
                    h.selectPage(Home.SEARCH);h.finder.enter();h.voice.submit(text);
                });
            }
        }catch(Exception problem){fail(ticket,"Couldn’t open phone search. Check your Wi-Fi and try again.");}
    }
    private void fail(int ticket,String why){
        h.handler.post(()->{
            if(generation!=ticket||h.panels.mode!=Panels.PHONE)return;
            qr=null;message=why;h.refresh();
        });
    }
    synchronized void stop(){
        generation++;
        if(current!=null){current.close();current=null;}
        if(secure)h.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        qr=null;until=0;message="";secure=false;
    }
}

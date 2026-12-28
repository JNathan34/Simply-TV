package uk.plexpoint.tvhome;

import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.util.*;

/** A temporary, top-level Google results surface under our native TV navigation.
 * No Chrome/Silk intent, JS bridge, page parsing, injected scripts or account access. */
final class WebResults {
    final Home home;
    WebView view;
    String state="loading",term="";
    boolean disposed;
    WebResults(Home h){home=h;}
    boolean allowed(Uri uri){
        if(uri==null||!"https".equalsIgnoreCase(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1)return false;
        String host=uri.getHost();
        if("consent.google.com".equals(host)||"consent.google.co.uk".equals(host))return true;
        if(!"www.google.com".equals(host)&&!"www.google.co.uk".equals(host))return false;
        String p=uri.getPath();
        return "/search".equals(p)||"/".equals(p)||"/preferences".equals(p)||"/sorry/index".equals(p);
    }
    void update(String value){if(!disposed){state=value;home.refresh();}}
    @SuppressLint("SetJavaScriptEnabled") void show(String text){
        term=text;
        view=new WebView(home);
        view.setBackgroundColor(0xff11151e);
        WebSettings s=view.getSettings();
        s.setAllowContentAccess(false);s.setAllowFileAccess(false);s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setSaveFormData(false);
        s.setMediaPlaybackRequiresUserGesture(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportZoom(false);s.setBuiltInZoomControls(false);s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);s.setTextZoom(110);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
        view.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
                if(!r.isForMainFrame())return false;
                Uri uri=r.getUrl();
                if(allowed(uri))return false;
                if(r.hasGesture()&&"https".equals(uri.getScheme())&&
                    ("www.youtube.com".equals(uri.getHost())||"m.youtube.com".equals(uri.getHost()))){
                    home.openApp(Home.YOUTUBE,uri);return true;
                }
                home.toast("This TV shows Google results only");return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest req){
                if(req.isForMainFrame()&&!allowed(req.getUrl()))
                    return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public void onPageStarted(WebView w,String url,Bitmap icon){update("loading");}
            @Override public void onPageFinished(WebView w,String url){
                if(disposed||"offline".equals(state))return;
                String host=Uri.parse(url).getHost();
                update(host!=null&&host.startsWith("consent.")?"consent":"ready");
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError error){
                if(r.isForMainFrame())update("offline");
            }
            @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail detail){
                if(!disposed){home.closeWeb();home.toast("Couldn’t display Google results");}return true;
            }
        });
        view.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest r){r.deny();}
            @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){cb.onReceiveValue(null);return true;}
        });
        view.setDownloadListener((url,agent,disposition,mime,len)->home.toast("Downloads are off"));
        view.setOnLongClickListener(v->true);
        float scale=home.screen.getHeight()/720f;
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-1);
        lp.setMargins((int)(64*scale),(int)(114*scale),(int)(64*scale),(int)(36*scale));
        view.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){
            o.setRoundRect(0,0,v.getWidth(),v.getHeight(),18*scale);
        }});
        view.setClipToOutline(true);view.setFocusable(true);view.setFocusableInTouchMode(true);
        home.frame.addView(view,lp);view.requestFocus();
        view.setAlpha(0f);view.animate().alpha(1f).setDuration(home.reduceMotion?0:200).start();
        Uri address=Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q",text).appendQueryParameter("hl","en-GB").build();
        view.loadUrl(address.toString());home.refresh();
    }
    boolean handle(KeyEvent event){
        int code=event.getKeyCode();
        if(code==KeyEvent.KEYCODE_DPAD_RIGHT||code==KeyEvent.KEYCODE_DPAD_LEFT){
            KeyEvent tab=new KeyEvent(event.getDownTime(),event.getEventTime(),event.getAction(),
                KeyEvent.KEYCODE_TAB,event.getRepeatCount(),code==KeyEvent.KEYCODE_DPAD_LEFT?KeyEvent.META_SHIFT_ON:0);
            view.dispatchKeyEvent(tab);return true;
        }
        if(code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_UP){
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                int amount=Math.max(72,view.getHeight()/4);
                view.scrollBy(0,code==KeyEvent.KEYCODE_DPAD_DOWN?amount:-amount);
            }
            return true;
        }
        if(code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||code==KeyEvent.KEYCODE_MEDIA_REWIND){
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                if(code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)view.pageDown(false);
                else view.pageUp(false);
            }
            return true;
        }
        return false;
    }
    void pause(){if(view!=null)view.onPause();}
    void resume(){if(view!=null)view.onResume();}
    void close(){
        disposed=true;
        if(view!=null){
            home.frame.removeView(view);view.stopLoading();view.clearHistory();view.setWebChromeClient(null);
            view.setWebViewClient(new WebViewClient());view.destroy();view=null;
        }
    }
}

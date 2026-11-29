package one.tv.pruebas;

import android.app.Activity;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.media.tv.TvView;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.util.Log;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    static final String READ = "android.permission.READ_TV_LISTINGS";
    static final String PORTAL = "https://hbbtv.lovestv.es/lovestv3-4.0.0/";
    final ArrayList<Channel> channels = new ArrayList<>();
    static class Channel {
        long id;
        String name, number, input;
        Channel(Cursor c) {
            id = c.getLong(0); name = c.getString(1); number = c.getString(2); input = c.getString(3);
        }
    }
    FrameLayout screen;
    TextView status;
    TextView portalHint;
    final Runnable hideHint = () -> portalHint.setVisibility(View.GONE);
    void dismissHint() {
        portalHint.removeCallbacks(hideHint);
        hideHint.run();
    }
    TvView tv;
    WebView web;
    String design;
    int index;
    Runnable hide;
    void report(String message, boolean transientMessage) {
        Log.i("OnePruebas",message);
        status.removeCallbacks(hide);
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        if (transientMessage) status.postDelayed(hide, 4000);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        screen = new FrameLayout(this);
        tv = new TvView(this);
        status = new TextView(this);
        status.setTextColor(-1); status.setBackgroundColor(0xd0202228);
        status.setPadding(24,12,24,12); status.setTextSize(18);
        screen.addView(tv); screen.addView(status,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START));
        portalHint = new TextView(this);
        portalHint.setText("●  LOVEStv   ·   Pulsa el botón azul");
        portalHint.setTextColor(0xffffffff);
        portalHint.setTextSize(16);
        portalHint.setBackgroundColor(0xee123d70);
        portalHint.setPadding(24,12,24,12);
        portalHint.setVisibility(View.GONE);
        screen.addView(portalHint,new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.CENTER_VERTICAL));
        setContentView(screen);
        hide = () -> status.setVisibility(View.GONE);
        tv.setCallback(new TvView.TvInputCallback() {
            @Override public void onVideoAvailable(String input) { if(web==null && !channels.isEmpty()) {
                report(label(),true);
                portalHint.removeCallbacks(hideHint);
                portalHint.setVisibility(View.VISIBLE);
                portalHint.postDelayed(hideHint,8000);
            } }
            @Override public void onVideoUnavailable(String input,int reason) { dismissHint(); if(web==null) report("TDT · Vídeo no disponible ("+reason+")",false); }
            @Override public void onConnectionFailed(String input) { dismissHint(); report("TDT · Falló la conexión al sintonizador",false); }
        });
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(getAssets().open("design41.js"),"UTF-8"))) {
            StringBuilder b = new StringBuilder(); String line;
            while ((line=reader.readLine())!=null) b.append(line).append('\n');
            design=b.toString();
        } catch(IOException e) { throw new IllegalStateException(e); }
        if(checkSelfPermission(READ)==PackageManager.PERMISSION_GRANTED) loadChannels();
        else requestPermissions(new String[]{READ},1);
    }
    @Override public void onRequestPermissionsResult(int r,String[] names,int[] grants) {
        super.onRequestPermissionsResult(r,names,grants);
        if(r==1 && grants.length>0 && grants[0]==0) loadChannels();
        else report("TDT · Permiso de canales denegado. Azul: probar portal",false);
    }
    void loadChannels() {
        try(Cursor c=getContentResolver().query(TvContract.Channels.CONTENT_URI,
            new String[]{"_id","display_name","display_number","input_id","service_type","type"},null,null,null)) {
            if(c!=null) while(c.moveToNext()) {
                String type=c.getString(5), input=c.getString(3);
                if(input!=null && !"SERVICE_TYPE_AUDIO".equals(c.getString(4)) &&
                    ("TYPE_DVB_T".equals(type)||"TYPE_DVB_T2".equals(type)||input.contains("TDTVInputService")))
                    channels.add(new Channel(c));
            }
        } catch(RuntimeException e) { report("TDT · "+e.getClass().getSimpleName()+" al leer canales. Azul: probar portal",false); return; }
        if(channels.isEmpty()) { report("TDT · Sin canales terrestres visibles. Azul: probar portal",false); return; }
        Collections.sort(channels, (a,b) -> {
            String x=String.valueOf(a.number), y=String.valueOf(b.number);
            boolean nx=x.matches("[0-9]+"), ny=y.matches("[0-9]+");
            if(nx && ny) return new java.math.BigInteger(x).compareTo(new java.math.BigInteger(y));
            if(nx!=ny) return nx ? -1 : 1;
            return x.compareTo(y);
        });
        tune();
    }
    String label(){Channel c=channels.get(index); return c.number+" · "+c.name;}
    void tune(){
        Channel c=channels.get(index);
        dismissHint();
        report("Sintonizando "+label(),false);
        tv.tune(c.input,TvContract.buildChannelUri(c.id));
    }
    void openPortal(){
        dismissHint();
        WebView w=new WebView(this); web=w;
        w.setBackgroundColor(0); w.getSettings().setJavaScriptEnabled(true);
        w.getSettings().setDomStorageEnabled(true);
        w.getSettings().setAllowFileAccess(false); w.getSettings().setAllowContentAccess(false);
        // The broadcast portal uses a 1280 x 720 CSS canvas. Lay it out at
        // one physical pixel per CSS pixel before fitting it to the TV surface.
        w.getSettings().setUseWideViewPort(true);
        w.getSettings().setLoadWithOverviewMode(false);
        w.getSettings().setTextZoom(100);
        w.setInitialScale(100);
        w.setPivotX(0); w.setPivotY(0);
        screen.addView(w,1,new FrameLayout.LayoutParams(1280,720,Gravity.TOP|Gravity.LEFT));
        View.OnLayoutChangeListener fit = (v,l,t,r,b,ol,ot,or_,ob) -> fitPortal(w);
        screen.addOnLayoutChangeListener(fit);
        w.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) { screen.removeOnLayoutChangeListener(fit); }
        });
        fitPortal(w);
        w.setWebViewClient(new WebViewClient(){
            boolean failed;
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){ failed=false; }
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error){
                if(req.isForMainFrame() && web==v){ failed=true; report("LOVEStv · "+error.getDescription()+" · Atrás para volver",false); }
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse res){
                if(req.isForMainFrame() && web==v){ failed=true; report("LOVEStv · HTTP "+res.getStatusCode()+" · Atrás para volver",false); }
            }
            @Override public void onPageFinished(WebView v,String url){
                if(web!=v || failed)return;
                if(url.startsWith(PORTAL)) v.evaluateJavascript(design,null);
                report("Página cargada · Atrás para volver a TDT",true);
            }
        });
        w.requestFocus(); report("Abriendo LOVEStv…",false); w.loadUrl(PORTAL);
    }
    void fitPortal(WebView w) {
        int width=screen.getWidth(), height=screen.getHeight();
        if(width<=0 || height<=0) return;
        float scale=Math.min(width/1280f,height/720f);
        w.setScaleX(scale); w.setScaleY(scale);
        w.setTranslationX((width-1280*scale)/2);
        w.setTranslationY((height-720*scale)/2);
    }
    void closePortal(){
        WebView w=web; web=null; screen.removeView(w); w.stopLoading(); w.destroy(); tv.requestFocus();
        report(channels.isEmpty()?"TDT · Sin canal seleccionado":label(),true);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(web!=null && k==KeyEvent.KEYCODE_BACK){if(e.getAction()==KeyEvent.ACTION_UP)closePortal();return true;}
        if(web==null && k==KeyEvent.KEYCODE_PROG_BLUE){if(e.getAction()==KeyEvent.ACTION_UP)openPortal();return true;}
        if(web!=null && k>=KeyEvent.KEYCODE_PROG_RED && k<=KeyEvent.KEYCODE_PROG_BLUE){
            int code=403+k-KeyEvent.KEYCODE_PROG_RED;
            String type=e.getAction()==KeyEvent.ACTION_UP?"keyup":"keydown";
            web.evaluateJavascript("(function(){var e=new KeyboardEvent('"+type+"',{bubbles:true,cancelable:true});Object.defineProperty(e,'keyCode',{get:function(){return "+code+"}});Object.defineProperty(e,'which',{get:function(){return "+code+"}});(document.activeElement||document).dispatchEvent(e)})()",null);return true;
        }
        if(web==null && (k==KeyEvent.KEYCODE_CHANNEL_UP || k==KeyEvent.KEYCODE_CHANNEL_DOWN)){
            if(e.getAction()==KeyEvent.ACTION_DOWN && e.getRepeatCount()==0 && !channels.isEmpty()){
                index=(index+(k==KeyEvent.KEYCODE_CHANNEL_UP?1:-1)+channels.size())%channels.size(); tune();
            }return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onDestroy(){ dismissHint(); if(web!=null)closePortal(); status.removeCallbacks(hide);tv.reset();super.onDestroy(); }
}

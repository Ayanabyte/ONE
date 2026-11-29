package one.tv.pruebas;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.View;
import android.widget.FrameLayout;
import java.lang.reflect.Proxy;
import java.lang.reflect.Method;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;

final class TclPortal {
    private final MainActivity activity;
    private final FrameLayout layer;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HashMap<Integer,Integer> keys = new HashMap<>();
    private View scaledBrowser;
    private int scaledWidth;
    private boolean forwardingBlue;
    private String design;
    private void applyDesign() {
        if (scaledBrowser == null || design == null) return;
        try {
            Object url = scaledBrowser.getClass().getMethod("getUrl").invoke(scaledBrowser);
            if (!String.valueOf(url).startsWith("https://hbbtv.lovestv.es/lovestv3-4.0.0/")) return;
            for (Method m : scaledBrowser.getClass().getMethods()) {
                if (m.getName().equals("evaluateJavascript") && m.getParameterTypes().length == 2
                    && m.getParameterTypes()[0] == String.class) {
                    m.invoke(scaledBrowser,design,null);
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) { Log.d("OnePruebas","Diseño LOVEStv",e); }
    }
    private void afterBlue() {
        main.postDelayed(this::applyDesign,500);
        main.postDelayed(this::applyDesign,2000);
        main.postDelayed(this::applyDesign,5000);
    }
    private Object engine, browser, listener;
    private int session;
    private boolean attempted, ready;
    private int consumed = -1;
    private String diagnostic = "Esperando señal TDT";

    TclPortal(MainActivity activity, FrameLayout layer) {
        this.activity = activity;
        this.layer = layer;
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(activity.getAssets().open("design41.js"),"UTF-8"))) {
            StringBuilder source=new StringBuilder();
            String line;
            while ((line=reader.readLine())!=null) source.append(line).append('\n');
            design=source.toString();
        } catch(java.io.IOException e){Log.w("OnePruebas","Leer diseño LOVEStv",e);}
        layer.getViewTreeObserver().addOnGlobalLayoutListener(()->fitBrowser(layer));
    }

    private void fitBrowser(View view) {
        int width = layer.getWidth();
        if(width<=0) return;
        if(view.getClass().getSimpleName().contains("WebView") && (view!=scaledBrowser || width!=scaledWidth)) {
            try {
                Object settings=view.getClass().getMethod("getSettings").invoke(view);
                settings.getClass().getMethod("setUseWideViewPort",boolean.class).invoke(settings,true);
                settings.getClass().getMethod("setLoadWithOverviewMode",boolean.class).invoke(settings,false);
                view.getClass().getMethod("setInitialScale",int.class).invoke(view,Math.round(width*100f/1280));
                scaledBrowser=view; scaledWidth=width;
                main.post(this::applyDesign);
            } catch(ReflectiveOperationException | RuntimeException e){ Log.d("OnePruebas","Escala del navegador",e); }
        }
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) fitBrowser(group.getChildAt(i));
        }
    }

    private Object instance(String name) throws ReflectiveOperationException {
        return Class.forName(name).getMethod("getInstance",Context.class).invoke(null,activity);
    }

    void start() {
        if(attempted) return;
        attempted = true;
        int current = ++session;
        diagnostic = "Inicializando HbbTV de TCL";
        try {
            try {
                activity.getPackageManager().getApplicationInfo("com.tcl.android.webview",0);
                Log.i("OnePruebas","Proveedor web TCL visible");
            } catch(android.content.pm.PackageManager.NameNotFoundException e) {
                Log.w("OnePruebas","Proveedor com.tcl.android.webview no visible",e);
            }
            engine = instance("com.tcl.hbbtv.HbbtvServer");
            Log.i("OnePruebas","HbbtvServer.init="+engine.getClass().getMethod("init").invoke(engine));
            Class<?> map = Class.forName("com.tcl.tvmanager.vo.TCLKeyMap$EnTCLKeyMap");
            int[] codes = {19,20,21,22,23,66,4,186,183,184,185};
            String[] names = {"UP","DOWN","LEFT","RIGHT","OK","OK","BACK","BLUE","RED","GREEN","YELLOW"};
            for(int i=0;i<codes.length;i++) {
                Object value = map.getField("EN_TCL_KEY_"+names[i]).get(null);
                keys.put(codes[i],((Number)map.getMethod("getValue").invoke(value)).intValue());
            }
            browser = instance("com.tcl.tbrowser.Tbrowser");
            Class<?> callback = Class.forName("com.tcl.tbrowser.TbrowserInitEventListener");
            listener = Proxy.newProxyInstance(callback.getClassLoader(),new Class[]{callback},(obj,method,args)->{
                if(method.getDeclaringClass()!=Object.class) Log.i("OnePruebas","Tbrowser callback: "+method.getName());
                switch(method.getName()) {
                    case "hashCode": return System.identityHashCode(obj);
                    case "equals": return obj==args[0];
                    case "toString": return "ONE Tbrowser";
                    case "onSuccess": main.post(()->{
                        if(session!=current || ready) return;
                        try {
                            engine.getClass().getMethod("start").invoke(engine);
                            ready=true;
                            diagnostic="HbbTV iniciado";
                        } catch(ReflectiveOperationException | RuntimeException | LinkageError e){ fail(e); }
                    }); break;
                    case "onFailure": main.post(()->{
                        if(session==current) fail(new IllegalStateException("Tbrowser rechazó la sesión"));
                    }); break;
                }
                return null;
            });
            browser.getClass().getMethod("setTbrowserInitEventListener",callback).invoke(browser,listener);
            browser.getClass().getMethod("initTbrowser",Context.class,ViewGroup.class,boolean.class)
                .invoke(browser,activity,layer,false);
            main.postDelayed(()->{
                if(current==session && !ready){
                    diagnostic="Tbrowser sigue sin confirmar el inicio";
                    activity.report(diagnostic,true);
                }
            },15000);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError e) { fail(e); }
    }

    private void fail(Throwable e) {
        Log.w("OnePruebas","HbbTV TCL",e);
        Throwable reason=e.getCause()==null?e:e.getCause();
        close();
        attempted=true;
        diagnostic="HbbTV TCL · "+reason;
        activity.report(diagnostic,false);
    }

    boolean handleKey(KeyEvent e) {
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_PROG_BLUE && (forwardingBlue || !ready)) {
            if(e.getAction()==KeyEvent.ACTION_DOWN) forwardingBlue=true;
            boolean handled=activity.tv.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_UP){
                forwardingBlue=false;
                afterBlue();
                Log.i("OnePruebas","Azul a la sesión TDT, dispatch="+handled);
            }
            return true;
        }
        if(e.getAction()==KeyEvent.ACTION_UP && consumed==k){consumed=-1;return true;}
        if(e.getAction()!=KeyEvent.ACTION_DOWN) return false;
        if(!ready || !keys.containsKey(k)) return false;
        try {
            Object accepted=engine.getClass().getMethod("handleKey",int.class,int.class)
                .invoke(engine,keys.get(k),0);
            if(Boolean.TRUE.equals(accepted)){consumed=k;if(k==KeyEvent.KEYCODE_PROG_BLUE) afterBlue();return true;}
        } catch(ReflectiveOperationException | RuntimeException | LinkageError error){ fail(error); }
        return false;
    }

    private void release(Object target,String method) {
        if(target==null)return;
        try {target.getClass().getMethod(method).invoke(target);}
        catch(ReflectiveOperationException | RuntimeException | LinkageError e){ Log.w("OnePruebas",method,e); }
    }

    void close() {
        session++;
        main.removeCallbacksAndMessages(null);
        if(ready) release(engine,"stopAsync");
        release(browser,"destoryPage");
        layer.removeAllViews();
        scaledBrowser=null;
        engine=null;browser=null;listener=null;keys.clear();
        forwardingBlue=false;consumed=-1;ready=false;attempted=false;
        diagnostic="Esperando señal TDT";
    }
}

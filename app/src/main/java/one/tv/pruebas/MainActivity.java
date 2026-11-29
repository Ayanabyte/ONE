package one.tv.pruebas;

import android.app.Activity;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.media.tv.TvView;
import android.view.*;
import android.widget.*;
import android.util.Log;
import java.util.*;

public class MainActivity extends Activity {
    static final String READ = "android.permission.READ_TV_LISTINGS";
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
    TvView tv;
    FrameLayout browserLayer;
    TclPortal portal;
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
        browserLayer = new FrameLayout(this);
        screen.addView(browserLayer,1,new FrameLayout.LayoutParams(-1,-1));
        portal = new TclPortal(this,browserLayer);
        setContentView(screen);
        hide = () -> status.setVisibility(View.GONE);
        tv.setCallback(new TvView.TvInputCallback() {
            @Override public void onVideoAvailable(String input) {
                if (!channels.isEmpty()) {
                    report(label(), true);
                    portal.start();
                }
            }
            @Override public void onVideoUnavailable(String input,int reason) {
                report("TDT · Vídeo no disponible ("+reason+")",false);
            }
            @Override public void onConnectionFailed(String input) {
                report("TDT · Falló la conexión al sintonizador",false);
            }
        });
        if(checkSelfPermission(READ)==PackageManager.PERMISSION_GRANTED) loadChannels();
        else requestPermissions(new String[]{READ},1);
    }
    @Override public void onRequestPermissionsResult(int r,String[] names,int[] grants) {
        super.onRequestPermissionsResult(r,names,grants);
        if(r==1 && grants.length>0 && grants[0]==0) loadChannels();
        else report("TDT · Permiso de canales denegado",false);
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
        } catch(RuntimeException e) { report("TDT · "+e.getClass().getSimpleName()+" al leer canales",false); return; }
        if(channels.isEmpty()) { report("TDT · Sin canales terrestres visibles",false); return; }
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
        portal.close();
        report("Sintonizando "+label(),false);
        tv.tune(c.input,TvContract.buildChannelUri(c.id));
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(portal!=null && portal.handleKey(e)) return true;
        if(k==KeyEvent.KEYCODE_CHANNEL_UP || k==KeyEvent.KEYCODE_CHANNEL_DOWN){
            if(e.getAction()==KeyEvent.ACTION_DOWN && e.getRepeatCount()==0 && !channels.isEmpty()){
                index=(index+(k==KeyEvent.KEYCODE_CHANNEL_UP?1:-1)+channels.size())%channels.size(); tune();
            }return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onDestroy(){ portal.close(); status.removeCallbacks(hide);tv.reset();super.onDestroy(); }
}

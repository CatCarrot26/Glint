package local.glint;

import android.app.ActivityManager;
import android.content.*;
import android.net.TrafficStats;
import android.os.*;
import android.provider.Settings;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.Executors;

/** Observes existing system events only. No alarm, wake lock, shell or network. */
final class PowerLog {
    static final String USB="android.hardware.usb.action.USB_STATE", CHANGE="local.glint.POWER_STATE";
    static final String HEADER="time,event,elapsed_ms,uptime_ms,interactive,plug,status,level_pct,battery_C,thermal_status,voltage_mV,current_uA,charge_uAh,net_W,interval_W,awake_pct,brightness_setting,power_save,rx_bytes,tx_bytes,available_MiB,glint_cpu_ms,keep_screen,dim,"+FeatureMeter.FIELDS;
    static final int MAX=1024*1024;
    static final java.util.concurrent.ExecutorService writer=Executors.newSingleThreadExecutor();
    static volatile String error="";
    static volatile long generation;
    static PowerLog instance;
    static boolean enabled(Context c){return c.getSharedPreferences("power_log",0).getBoolean("on",false);}
    static void sync(Context c){
        if(enabled(c)){
            if(instance==null){
                instance=new PowerLog(c.getApplicationContext());
                instance.start();
            }
        }else if(instance!=null){
            PowerLog p=instance;
            instance=null;

            if(p.recording)p.listen(false);
            p.main.removeCallbacks(p.finishTest);
            if(p.recording)p.sample("off",true);
        }
    }
    final Context app;
    final PowerManager pm;
    final BatteryManager bm;
    final Handler main=new Handler(Looper.getMainLooper());
    final Runnable finishTest=()->endTest();
    final PowerManager.OnThermalStatusChangedListener thermal=this::thermalChanged;
    boolean usb,recording,testing,ready;
    Intent battery;
    long last=-1,up,charge;
    int mv,plug=-1,level=-1,temp=-999,heat=-1;
    private PowerLog(Context c){
        app=c;pm=c.getSystemService(PowerManager.class);bm=c.getSystemService(BatteryManager.class);
    }
    private void start(){
        battery=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        usb=connected(app.registerReceiver(null,new IntentFilter(USB)));
        ready=true;
        switchMode();
    }
    static boolean connected(Intent i){
        return i!=null&&PowerMath.usb(i.getBooleanExtra("connected",false),i.getBooleanExtra("configured",false),i.getBooleanExtra("adb",false));
    }
    void trial(){
        if(!usb||testing)return;
        testing=true;
        switchMode();
        main.postDelayed(finishTest,60000);
    }
    private void endTest(){
        testing=false;switchMode();
    }
    private final BroadcastReceiver events=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(recording)PowerLog.this.onReceive(c,i);
        }
    };
    private void listen(boolean on){
        if(on){
            IntentFilter f=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            Intent sticky=app.registerReceiver(events,f,Context.RECEIVER_NOT_EXPORTED);
            if(sticky!=null)battery=sticky;
            heat=pm.getCurrentThermalStatus();
            pm.addThermalStatusListener(thermal);
        }else{
            app.unregisterReceiver(events);
            pm.removeThermalStatusListener(thermal);
        }
    }
    private void switchMode(){
        boolean want=!usb||testing;
        if(want!=recording){
            recording=want;
            listen(want);
            if(want){last=-1;sample(testing?"trial":"start",false);}
            else sample("pause",true);
        }
        UsbAwakeService.refreshNotification();
        app.sendBroadcast(new Intent(CHANGE).setPackage(app.getPackageName()));
    }
    private void thermalChanged(int status){
        if(instance!=this||heat==status)return;
        heat=status;
        if(recording)sample("thermal",false);
    }
    // All inputs, including recovery from delayed broadcasts, use the same snapshot as the overlay.
    void reconcile(boolean now){
        if(!ready||instance!=this||now==usb)return;
        if(testing){
            main.removeCallbacks(finishTest);
            testing=false;
            sample("trial_end",true);
            recording=false;
            listen(false);
        }
        usb=now;
        battery=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        switchMode();
    }
    private void onReceive(Context c,Intent i){
        if(!ready||instance!=this)return;
        String a=i.getAction();
        if(Intent.ACTION_BATTERY_CHANGED.equals(a) && i.getIntExtra("plugged",-1)!=plug)
            AwakeMonitor.recheck();
        if(!recording)return;
        if(Intent.ACTION_BATTERY_CHANGED.equals(a)){
            battery=i;
            if(!recording)return;
            int next=i.getIntExtra("plugged",0);
            boolean changed=level!=i.getIntExtra("level",-1)||Math.abs(temp-i.getIntExtra("temperature",-999))>=10;
            if(next!=plug||PowerMath.due(SystemClock.elapsedRealtime()-last,pm.isInteractive(),changed))
                sample(next!=plug?"supply":"battery",false);
        }else if(recording){
            sample(Intent.ACTION_SCREEN_ON.equals(a)?"screen_on":Intent.ACTION_SCREEN_OFF.equals(a)?"screen_off":"saver",false);
        }
    }
    private static String fmt(double v){return Double.isFinite(v)?String.format(Locale.ROOT,"%.3f",v):"";}
    private void sample(String event,boolean stop){
        long time=SystemClock.elapsedRealtime(), awake=SystemClock.uptimeMillis();
        long dt=last<0?0:time-last;
        if(!"battery".equals(event))battery=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        Intent b=battery==null?new Intent():battery;
        int supply=b.getIntExtra("plugged",-1),volts=b.getIntExtra("voltage",-1);
        int ua=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        int q=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        int pct=b.getIntExtra("level",-1),scale=b.getIntExtra("scale",100);
        level=pct;temp=b.getIntExtra("temperature",-999);
        String mean=plug==0&&supply==0?fmt(PowerMath.watts(dt,charge,q,volts,mv)):"";
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(mem);
        String row=String.join(",",OffsetDateTime.now().withNano(0).toString(),event,""+time,""+awake,
                pm.isInteractive()?"1":"0",""+supply,""+b.getIntExtra("status",-1),
                pct<0||scale<=0?"":""+Math.round(100f*pct/scale),temp==-999?"":""+(temp/10.0),""+heat,
                volts<=0?"":""+volts,ua==Integer.MIN_VALUE?"":""+ua,q<=0?"":""+q,
                ua==Integer.MIN_VALUE||volts<=0?"":fmt(ua*(double)volts/1e9),mean,
                dt<=0?"":fmt(Math.min(100,100.0*(awake-up)/dt)),
                ""+Settings.System.getInt(app.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1),
                pm.isPowerSaveMode()?"1":"0",""+TrafficStats.getTotalRxBytes(),""+TrafficStats.getTotalTxBytes(),
                ""+(mem.availMem/1048576),""+android.os.Process.getElapsedCpuTime(),
                UsbAwakeService.keepingScreenOn?"1":"0",UsbAwakeService.lowBrightnessActive?"1":"0");
        boolean first=last<0;
        last=time;up=awake;charge=q;mv=volts;plug=supply;
        long epoch=generation;
        UsageLog.sample(app,event);
        Intent req=new Intent(FeatureMeter.ACTION).setPackage("com.android.systemui")
                .putExtra("start",first).putExtra("stop",stop);
        try{
            app.sendOrderedBroadcast(req,null,new BroadcastReceiver(){
                @Override public void onReceive(Context c,Intent i){
                    Bundle data=getResultExtras(false);
                    enqueue(row,data==null?null:data.getLongArray("metrics"),epoch);
                }
            },main,0,null,null);
        }catch(RuntimeException denied){enqueue(row,null,epoch);}
    }
    private void enqueue(String row,long[] values,long epoch){
        writer.execute(()->{
            if(epoch!=generation)return;
            StringBuilder text=new StringBuilder(row);
            for(int n=0;n<FeatureMeter.COUNT+3;n++){
                text.append(',');
                if(values!=null&&values.length>n)text.append(values[n]);
            }
            try{append(app,epoch,text.append('\n').toString());error="";}
            catch(IOException e){error="写入失败，请检查存储空间";}
        });
    }
    static File file(Context c,boolean previous){return new File(c.getFilesDir(),previous?"power-prev.csv":"power.csv");}
    static synchronized void append(Context c,long epoch,String line)throws IOException{
        if(epoch!=generation)return;
        File f=file(c,false);
        if(f.length()>=MAX&&!f.renameTo(file(c,true)))throw new IOException("rotate");
        boolean fresh=f.length()==0;
        try(FileOutputStream stream=new FileOutputStream(f,true)){
            stream.write(((fresh?HEADER+"\n":"")+line).getBytes(StandardCharsets.UTF_8));
        }
    }
    static synchronized String read(Context c)throws IOException{
        StringBuilder b=new StringBuilder(HEADER).append('\n');
        for(boolean previous:new boolean[]{true,false}){
            File f=file(c,previous);
            if(f.isFile())try(BufferedReader in=new BufferedReader(new FileReader(f))){
                in.readLine();String line;
                while((line=in.readLine())!=null)b.append(line).append('\n');
            }
        }
        return b.toString();
    }
    static synchronized boolean clear(Context c){
        generation++;
        boolean ok=UsageLog.clear(c);
        for(boolean previous:new boolean[]{true,false}){
            File f=file(c,previous);if(f.exists()&&!f.delete())ok=false;
        }
        return ok;
    }
}

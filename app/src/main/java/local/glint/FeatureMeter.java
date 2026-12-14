package local.glint;

import android.app.Application;
import android.content.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicLongArray;

/** SystemUI counters. No I/O, IPC or clocks on the frame path. */
final class FeatureMeter {
    static final String ACTION="local.glint.SAMPLE", PERMISSION="local.glint.permission.SAMPLE";
    static final int RELAY=0, LIGHT=1, ICON=2, BOOST=3, RINGS=4, FRAME=5, LOCK=6,
            TINT=7, GLASS=8, FINGER=9, STACK=10, COUNT=11;
    static final String FIELDS="relay,light_frames,icon_draws,boost,ring_starts,ring_draws,ring_lock_requests,status_updates,glass_updates,fingerprint_edits,stack_calculations,ring_ms,systemui_cpu_ms,systemui_pid";
    private static final AtomicLongArray counts=new AtomicLongArray(COUNT);
    private static volatile boolean enabled;
    private static long since=-1, total;
    static void hit(int i){ if(enabled)counts.incrementAndGet(i); }
    static void ring(boolean on){
        if(!enabled)return;
        if(on && since<0){since=SystemClock.elapsedRealtime();hit(RINGS);}
        if(!on && since>=0){total+=SystemClock.elapsedRealtime()-since;since=-1;}
    }
    static void install(LockscreenModule mod)throws ReflectiveOperationException{
        mod.protect(Application.class.getDeclaredMethod("attach",Context.class),chain->{
            Object result=chain.proceed();
            Context c=(Context)chain.getArg(0);
            if(!"com.android.systemui".equals(c.getPackageName()))return result;
            try {
                c.registerReceiver(new BroadcastReceiver(){
                    @Override public void onReceive(Context ctx,Intent it){
                        if(!ACTION.equals(it.getAction())||!isOrderedBroadcast())return;
                        if(it.getBooleanExtra("start",false)||!enabled){
                            for(int i=0;i<COUNT;i++)counts.set(i,0);
                            total=0;since=-1;
                        }
                        enabled=!it.getBooleanExtra("stop",false);
                        long[] out=new long[COUNT+3];
                        for(int i=0;i<COUNT;i++)out[i]=counts.get(i);
                        out[COUNT]=total+(since<0?0:SystemClock.elapsedRealtime()-since);
                        out[COUNT+1]=android.os.Process.getElapsedCpuTime();
                        out[COUNT+2]=android.os.Process.myPid();
                        getResultExtras(true).putLongArray("metrics",out);
                    }
                },new IntentFilter(ACTION),PERMISSION,null,Context.RECEIVER_EXPORTED);
            }catch(RuntimeException e){mod.warn("功耗计数不可用",e);}
            return result;
        });
    }
}

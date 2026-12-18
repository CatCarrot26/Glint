package local.glint;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.view.*;

final class Halo extends Drawable implements Runnable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private View view;
    private long start,limit,breath,period;
    private float r;
    static int standaloneColor(String type,int accent){
        if("pastel".equals(type))return PulseRenderer.lightColor(type,accent);
        return "follow".equals(type)?accent:0xffe4eeff;
    }
    void place(PulseRenderer.Metrics m,String position,int rgb){
        // Xiaomi 17 Pro vendor FOD rect (528,1889,163,163) at 1220 x 2656.
        boolean fp="fingerprint".equals(position);
        // SystemUI finger_circle_image_aod has 150 visible px at 440 dpi.
        // Keep the outside edge fixed when changing stroke width.
        float radius=fp?m.w/1220f*(150f*520/440)/2:m.camR*1.51f;
        int x=Math.round(fp?m.w*609.5f/1220:m.camX);
        int y=Math.round(fp?m.h*1970.5f/2656:m.camY);
        int b=(int)Math.ceil(radius)+1;
        setBounds(x-b,y-b,x+b,y+b);
        configure(radius,rgb,fp);
    }
    private SharedPreferences prefs;
    private PowerManager power;
    private String mode;
    private long check;
    private PowerManager.WakeLock drawLock;
    private int frames;
    private static final String TAG="GlintHalo";
    static boolean visible(View v){
        if(v==null||!v.isShown()||!v.isAttachedToWindow()||v.getWindowVisibility()!=0||v.getDisplay()==null)return false;
        int s=v.getDisplay().getState();
        return s==Display.STATE_DOZE||s==Display.STATE_DOZE_SUSPEND;
    }
    void start(View v,SharedPreferences p,int accent){
        if(view!=null||!visible(v)||v.getWidth()<1)return;
        String type=p.getString("ring","white");
        if("off".equals(type))return;
        prefs=p;power=v.getContext().getSystemService(PowerManager.class);
        var m=PulseRenderer.resolveMetrics(v,v.getWidth(),v.getHeight(),p.getInt(Settings.CAM_Y_OFFSET,0),p.getInt(Settings.CAM_R_OFFSET,0));
        place(m,p.getString("ring_position","camera"),standaloneColor(type,accent));
        int x=getBounds().centerX(),y=getBounds().centerY();
        start=SystemClock.elapsedRealtime();
        limit=p.getInt("limit",0)==0?Long.MAX_VALUE:Timing.value(p,"limit",60,5,1800)*1000L;
        breath=Timing.value(p,"breath",40,10,80)*100L;
        period=breath+Timing.value(p,"gap",0,0,120)*500L;
        // DRAW_WAKE_LOCK is the same level as the OEM createDrawInner(). Do not borrow the host lock.
        try{
            drawLock=power.newWakeLock(128,"Glint:RingFrame");
            drawLock.setReferenceCounted(false);
        }catch(RuntimeException e){android.util.Log.w(TAG,"draw unavailable",e);return;}
        FeatureMeter.ring(true);frames=0;view=v;check=0;v.getOverlay().add(this);run();
        android.util.Log.i(TAG,"start "+x+","+y+" r="+r+" state="+v.getDisplay().getState());
    }
    void stop(){
        View v=view;view=null;
        if(v!=null){
            FeatureMeter.ring(false);v.removeCallbacks(this);v.getOverlay().remove(this);
            try{if(drawLock!=null&&drawLock.isHeld())drawLock.release();}catch(RuntimeException ignored){}
            drawLock=null;
            android.util.Log.i(TAG,"stop frames="+frames+" elapsed="+(SystemClock.elapsedRealtime()-start));
            if(ended!=null)ended.run();
        }
    }
    public void run(){
        if(view==null)return;
        try{
            long now=SystemClock.elapsedRealtime(),elapsed=now-start;
            if(!visible(view)||elapsed>=limit){stop();return;}
            if(now>=check){
                check=now+3000;mode=Timing.night(prefs);
                if(power==null||power.isInteractive()||power.isPowerSaveMode()||"off".equals(mode)
                    ||!prefs.getBoolean(Settings.PULSE,true)||"off".equals(prefs.getString("ring","white"))){stop();return;}
            }
            boolean dim=!"normal".equals(mode);
            long end=Night.limit(limit,dim);
            if(elapsed>=end){stop();return;}
            long cycle=Night.period(period,breath,dim);
            long t=elapsed%cycle;
            int next=RingTiming.alpha(t,breath,dim);
            if(next!=alpha){
                // Allow a short compositor transaction even when the panel has entered DOZE_SUSPEND.
                if(view.getDisplay().getState()==Display.STATE_DOZE_SUSPEND&&!drawLock.isHeld()){drawLock.acquire(36);FeatureMeter.hit(FeatureMeter.LOCK);}
                setAlpha(next);
                view.invalidate(getBounds());
            }
            // Anchor updates to the cycle, avoiding drift from delayed callbacks.
            long delay=RingTiming.delay(t,breath,cycle,dim,next);
            view.postDelayed(this,Math.min(end-elapsed,delay));
        }catch(RuntimeException ex){stop();}
    }
    Runnable ended;
    boolean live(){return view!=null;}
    private int alpha;
    @Override public void draw(Canvas c){
        if(alpha==0)return;
        FeatureMeter.hit(FeatureMeter.FRAME); if(view!=null&&(++frames==1||frames==20))android.util.Log.i(TAG,"draw frame="+frames+" alpha="+alpha+" clip="+c.getClipBounds());
        paint.setAlpha(alpha);
        c.drawCircle(getBounds().centerX(),getBounds().centerY(),r,paint);
    }
    void configure(float outerRadius,int rgb,boolean fingerprint){
        float stroke=outerRadius*(fingerprint ? 10f/88.64f : .46f/1.51f);
        r=outerRadius-stroke/2;
        paint.setColor(rgb);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
    }
    public void setAlpha(int a){if(alpha!=a){alpha=a;invalidateSelf();}}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}

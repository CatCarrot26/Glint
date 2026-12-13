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
    private int color;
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
        r=m.camR;color="follow".equals(type)?accent:0xffe4eeff;
        int x=Math.round(m.camX),y=Math.round(m.camY),b=(int)Math.ceil(r*2.5);
        setBounds(x-b,y-b,x+b,y+b);
        configure(r,color);
        start=SystemClock.elapsedRealtime();limit=p.getInt("limit",0)==0?Long.MAX_VALUE:Timing.value(p,"limit",60,5,1800)*1000L;
        breath=Timing.value(p,"breath",40,10,80)*100L;
        period=breath+Timing.value(p,"gap",0,0,120)*500L;
        // DRAW_WAKE_LOCK is the same level as the OEM createDrawInner(). Do not borrow the host lock.
        try{
            drawLock=power.newWakeLock(128,"Glint:RingFrame");
            drawLock.setReferenceCounted(false);
        }catch(RuntimeException e){android.util.Log.w(TAG,"draw unavailable",e);return;}
        frames=0;view=v;check=0;v.getOverlay().add(this);run();
        android.util.Log.i(TAG,"start "+x+","+y+" r="+r+" state="+v.getDisplay().getState());
    }
    void stop(){
        View v=view;view=null;
        if(v!=null){
            v.removeCallbacks(this);v.getOverlay().remove(this);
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
            long t=elapsed%period;
            double p=(double)t/breath;
            int next=brightness(p,"dim".equals(mode));
            if(next!=alpha||elapsed==0){
                // Allow a short compositor transaction even when the panel has entered DOZE_SUSPEND.
                if(view.getDisplay().getState()==Display.STATE_DOZE_SUSPEND&&!drawLock.isHeld())drawLock.acquire(36);
                setAlpha(next);
                view.invalidate(getBounds());
            }
            // Anchor updates to the cycle, avoiding drift from delayed callbacks.
            long delay=t>=breath?period-t:Math.min(breath-t,50-t%50);
            view.postDelayed(this,Math.min(limit-elapsed,delay));
        }catch(RuntimeException ex){stop();}
    }
    static int brightness(double p,boolean dim){
        double f=p>=1?0:p<.4?(1-Math.cos(Math.PI*p/.4))/2:(1+Math.cos(Math.PI*(p-.4)/.6))/2;
        return (int)(f*(dim?65:235));
    }
    Runnable ended;
    boolean live(){return view!=null;}
    private int alpha;
    @Override public void draw(Canvas c){
        if(alpha==0)return;
        if(view!=null&&(++frames==1||frames==20))android.util.Log.i(TAG,"draw frame="+frames+" alpha="+alpha+" clip="+c.getClipBounds());
        paint.setAlpha(alpha);
        c.drawCircle(getBounds().centerX(),getBounds().centerY(),r*1.28f,paint);
    }
    void configure(float radius,int rgb){
        r=radius;
        // Constant geometry: inner radius 1.05r, outer radius 1.51r.
        paint.setColor(rgb);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r*.46f);
    }
    public void setAlpha(int a){if(alpha!=a){alpha=a;invalidateSelf();}}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}

package local.glint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.DisplayCutout;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import java.util.List;

/** Shared OLED rendering engine for AOD notifications, MIUI preview, and Glint live preview. */
final class PulseRenderer {
    int[] counts=new int[0];
    String layout="sat",badges="number";
    private final Paint badgePaint=new Paint(3), beam=new Paint(3);
    private final RectF area=new RectF();
    private void badge(Canvas c,int i,float x,float y,float size,double a){
        if(i>=counts.length||counts[i]==0||"off".equals(badges)||i>0&&"main".equals(badges))return;
        int number=counts[i];
        boolean dot=number<0||"dot".equals(badges);
        float h=size*(dot?.22f:i>0?.48f:.366f),w=!dot&&number>99?1.49f*h:h;
        x+=.42f*size-(w-h)*.4f;y-=.42f*size;
        area.set(x-w/2,y-h/2,x+w/2,y+h/2);
        badgePaint.setColor(withAlpha(0xff3326,a));
        c.drawRoundRect(area,h/2,h/2,badgePaint);
        if(dot)return;
        badgePaint.setColor(withAlpha(0xffffff,a));badgePaint.setTextSize(h*.59f);
        badgePaint.setTextAlign(Paint.Align.CENTER);
        c.drawText(number>99?"99+":Integer.toString(number),x,y-(badgePaint.ascent()+badgePaint.descent())/2,badgePaint);
    }
    private final Paint sunPaint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private int sunColor,sunCore;
    private void drawSun(Canvas c,float x,float y,int core,int halo,double a){
        if(sunPaint.getShader()==null||sunColor!=halo||sunCore!=core){
            sunColor=halo;sunCore=core;
            sunPaint.setShader(new RadialGradient(0,0,54,
                new int[]{core|0xff000000,core|0xf8000000,(halo&0xffffff)|0x88000000,
                (halo&0xffffff)|0x30000000,halo&0xffffff},
                new float[]{0,.058f,.17f,.47f,1},Shader.TileMode.CLAMP));
        }
        sunPaint.setAlpha(opacity(a));
        c.save();c.translate(x,y);c.drawCircle(0,0,54,sunPaint);c.restore();
    }
    private static boolean dawnTiming(String style) {
        return "dawn".equals(style) || (style != null && style.startsWith("aurora_"));
    }

    // Reuse contours and a unit bloom across frames. No offscreen layer or blur pass.
    private final Path contour = new Path();
    private final float[] heights = new float[81];
    private final Paint bloom = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private int bloomTint;
    private static float bell(float x) { return (float)Math.exp(-x*x); }

    private void glow(Canvas c, float x, float y, float rx, float ry, double angle, double alpha) {
        if (alpha < .002) return;
        bloom.setAlpha(opacity(alpha));
        c.save();
        c.translate(x,y);
        c.rotate((float)Math.toDegrees(angle));
        c.scale(rx,ry);
        c.drawRect(-1,-1,1,1,bloom);
        c.restore();
    }

    private void drawVeil(Canvas c,float y,float curve,float lean,float strength,double a,int halo){
        beam.setStyle(Paint.Style.FILL);
        for(int k=0;k<20;k++){
            float f=(k+.5f)/20;
            beam.setColor(withAlpha(halo,a*strength*(1-f)/10));
            if(beam.getAlpha()==0) continue;
            contour.rewind();
            contour.moveTo(-200,y+curve*40000);
            contour.quadTo(0,y-curve*40000,200,y+curve*40000);
            for(int j=80;j>=0;j--){
                float x=j*5-200,h=heights[j]*f;
                contour.lineTo(x+lean*h,y+curve*x*x-h);
            }
            contour.close();
            c.drawPath(contour,beam);
        }
    }

    private void aurora(Canvas c, Metrics m, String style, float cy, double p, double a,
                        int core, int mid, int halo) {
        if (a <= 0) return;
        if (bloom.getShader() == null || bloomTint != mid) {
            bloomTint = mid;
            int rgb = mid & 0xffffff;
            bloom.setShader(new RadialGradient(0,0,1,
                new int[]{rgb|0xff000000,rgb|0xa8000000,rgb|0x30000000,rgb|0x06000000,rgb},
                new float[]{0,.19f,.5f,.8f,1},Shader.TileMode.CLAMP));
        }
        float q=(float)Dawn.travel(p), d=2*q-1, u=135*d, scale=m.w/360f;
        float y, curve, strength, lean=0, radius, power, width=1.2f, edge=.64f;
        float spread=30+135*q;
        boolean wave=style.startsWith("aurora_wave_");
        float span=96, peak=100, softness=14;
        switch(style) {
            case "aurora_mist","aurora_silk","aurora_haze","aurora_wave_mist","aurora_wave_silk","aurora_wave_haze","aurora_shore" -> {
                y=118-27*d; curve=.00155f; strength=.44f; lean=-.22f;
                radius=85; power=.94f; edge=.7f;
                if(wave){ strength=.39f; lean=-.20f; }
                switch(style){
                    case "aurora_mist" -> strength=.42f;
                    case "aurora_silk" -> strength=.31f;
                    case "aurora_haze" -> { strength=.46f; lean=-.12f; }
                    case "aurora_wave_silk" -> { span=98; peak=111; softness=17; lean=-.25f; }
                    case "aurora_wave_haze" -> { span=121; peak=87; softness=22; lean=-.16f; }
                }
            }
            case "aurora_morning" -> {
                y=123-22*d; curve=.00112f; strength=.49f; u=0;
                radius=spread*.69f; power=.85f;
            }
            case "aurora_lake" -> {
                y=119-26*d; curve=.00068f; strength=.54f; u=0;
                radius=65+68*q; power=.9f;
            }
            case "aurora_merge" -> {
                y=128-20*d; curve=.00146f; strength=.52f; u=157*(1-q);
                radius=67; power=.72f; edge=.73f;
            }
            default -> {
                y=147-29*d; curve=-.00245f; strength=.56f; u*=-.72f;
                radius=91; power=.95f; edge=.79f; width=1.45f;
            }
        }
        c.save();
        c.translate(m.w*.5f,cy+30*scale);
        c.scale(scale,scale);
        float centerX=u+7*(float)Math.sin(3*d);
        for(int j=0;j<heights.length;j++){
            float x=j*5-200;
            heights[j]=switch(style){
                case "aurora_mist" -> 9+94*bell((x-centerX)/94);
                case "aurora_silk" -> 9+110*bell((x-centerX)/98);
                case "aurora_haze" -> 6+67*bell((x-centerX)/131);
                case "aurora_wave_mist","aurora_wave_silk","aurora_wave_haze" ->
                    12+bell((x-u)/span)*(106+.56f*Mist.lift(x,d,style));
                case "aurora_shore" -> 12+110*bell((x-u)/88);
                case "aurora_morning" -> 12+85*bell(x/spread);
                case "aurora_lake" -> 21+96*bell(x/(58+90*q));
                case "aurora_merge" -> 21+57.12f*(bell((x-u)/60)+bell((x+u)/60));
                default -> 16+91*bell((x-u)/112);
            };
        }
        drawVeil(c,y,curve,lean,strength,a,halo);
        if(style.equals("aurora_silk")){
            float center=u-16+15*(float)Math.sin(3*d);
            for(int j=0;j<heights.length;j++)
                heights[j]=5+127*bell((j*5-200-center)/45);
            drawVeil(c,y,curve,-.32f,.17f,a,mid);
        }
        if(wave){
            c.save();
            contour.rewind();
            contour.moveTo(-200,-240);
            contour.lineTo(-200,y+curve*40000-1);
            contour.quadTo(0,y-curve*40000-1,200,y+curve*40000-1);
            contour.lineTo(200,-240);
            contour.close();
            c.clipPath(contour);
            for(int x=-216;x<=216;x+=3){
                float k=bell((x-u)/span);
                if(k<.025f) continue;
                float h=14+k*(peak+Mist.lift(x,d,style));
                glow(c,x-7,y+curve*x*x-h*.53f,softness,h*.73f,lean,1.02*k*a/softness);
            }
            c.restore();
        }
        contour.rewind();
        contour.moveTo(-200,y+curve*40000);
        contour.quadTo(0,y-curve*40000,200,y+curve*40000);
        beam.setStyle(Paint.Style.STROKE);
        for(int j=3;j>=0;j--){
            beam.setStrokeWidth(width*(j==3?19:j==2?8:j==1?3:1));
            beam.setColor(withAlpha(j==0?core:j==1?mid:halo,a*edge*(j==3?.026:j==2?.071:j==1?.15:1)));
            c.drawPath(contour,beam);
        }
        float z=y+curve*u*u;
        double angle=Math.atan(2*curve*u);
        glow(c,u,z,radius,style.equals("aurora_bay")?17:13,angle,power*a);
        if(style.equals("aurora_merge")) {
            glow(c,-u,z,radius,14,-angle,power*a);
        } else if(style.equals("aurora_shore")){
            for(int x=-180;x<=180;x+=4){
                float k=bell((x-u)/86);
                float h=12+k*(float)(77+27*Math.sin(.106*x-3*d)+13*Math.cos(.23*x-d));
                glow(c,x-5,y+curve*x*x-h*.48f,3,h*.72f,-.2,.38*k*a);
            }
        } else if(style.equals("aurora_lake")){
            for(int j=1;j<17;j++){
                float f=j/17f;
                glow(c,13*f*(float)Math.sin(j*4+4*d),y+9+j*6+5*q,
                    10+80*(1-f)+19*(float)Math.cos(j*3+d*3),2.8f,0,.64*(1-f)*a);
            }
        }
        c.restore();
    }

    private void selected(Canvas c,Metrics m,String style,float cy,double p,double a,int core,int mid,int halo){
        float u=m.w/360f,q=(float)(p*(1.42-.42*p)),r=96+19*q;
        c.save();c.translate(m.w/2,cy+29*u);c.scale(u,u);
        float x=0,y=0;
        beam.setStyle(Paint.Style.STROKE);beam.setStrokeCap(Paint.Cap.ROUND);
        if("dawn".equals(style)){
            q=(float)Dawn.travel(p);
            float h=111-42*q;x=q*236-118;
            y=h+580-(float)Math.sqrt(580*580-x*x);
            area.set(-580,h,580,h+1160);
            for(int j=5;j>=1;j--){
                beam.setColor(withAlpha(j==1?core:halo,a*(j==1?1:.24/j)));
                beam.setStrokeWidth(j==1?1.85f:j*j*2);c.drawArc(area,250,40,false,beam);
            }
        }else if("comet".equals(style)){
            c.rotate(-26);area.set(-145,-83,145,83);
            beam.setStrokeWidth(1);beam.setColor(withAlpha(mid,.22*a));c.drawOval(area,beam);
            float angle=-198+348*q;
            for(int j=0;j<32;j++){
                float k=1-j/32f;beam.setColor(withAlpha(mid,k*k*a));beam.setStrokeWidth(.6f+2*k);
                c.drawArc(area,angle-j*4,-4.2f,false,beam);
            }
            x=145*(float)Math.cos(Math.toRadians(angle));y=83*(float)Math.sin(Math.toRadians(angle));
        }else{
            boolean moon="crescent".equals(style);
            float angle=-171+192*q;
            area.set(-r,-r,r,r);
            if(!moon){
                beam.setColor(withAlpha(mid,.74*a));beam.setStrokeWidth(1.5f);c.drawOval(area,beam);
            }
            for(int j=0;j<11;j++){
                float span=moon?(1-j*.083f)*(164-51*q):j*9+12;
                beam.setColor(withAlpha(j<3?core:mid,a*(moon?.27:.14)));beam.setStrokeWidth(moon?2+j*.9f:2+j*.43f);
                c.drawArc(area,angle-span/2,span,false,beam);
            }
            x=r*(float)Math.cos(Math.toRadians(angle));y=r*(float)Math.sin(Math.toRadians(angle));
            if(moon){c.restore();return;}
        }
        if("dawn".equals(style)){
            drawSun(c,x,y,core,halo,a);
            c.restore();return;
        }
        beam.setStyle(Paint.Style.FILL);
        for(int j=14;j>0;j--){
            beam.setColor(withAlpha(j<=2?core:halo,a*(j<=2?.94:.5/j)));
            c.drawCircle(x,y,2.4f*j,beam);
        }
        beam.setColor(withAlpha(core,.7*a));c.drawOval(x-24,y-1,x+24,y+1,beam);
        c.restore();
    }
    static final int DEFAULT_ACCENT = 0xFFEAF2FF;
    private static final int MAX_ICON_ALPHA = 235;
    private static final ColorMatrixColorFilter MONO_WHITE = new ColorMatrixColorFilter(new float[]{
        0.299f, 0.587f, 0.114f, 0f, 165f,
        0.299f, 0.587f, 0.114f, 0f, 165f,
        0.299f, 0.587f, 0.114f, 0f, 165f,
        0f,     0f,     0f,     1f, 0f
    });

    static final class Metrics {
        float w, h, cornerR, camX, camY, camR, cutoutBottom;
    }

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF rectF = new RectF();
    private final ColorMatrix satMatrix = new ColorMatrix();
    private final float[] pt0 = new float[2];
    private final float[] pt1 = new float[2];

    PulseRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    static Metrics resolveMetrics(View view, int width, int height) {
        return resolveMetrics(view, width, height, 0, 0);
    }

    static Metrics resolveMetrics(View view, int width, int height, int camYOffsetPx, int camROffsetPx) {
        Metrics m = new Metrics();
        m.w = width;
        m.h = height;
        m.cornerR = width * (190f / 1220f);
        m.camX = width * 0.5f;
        m.camR = width * (33.5f / 1220f);
        m.camY = height * (83f / 2656f);
        m.cutoutBottom = height * (150f / 2656f);

        float scale = width / 1220f;
        if (view != null) {
            int displayW = view.getResources().getDisplayMetrics().widthPixels;
            if (displayW > 0 && width >= displayW * 0.9f) {
                scale = 1f;
                WindowInsets insets = view.getRootWindowInsets();
                if (insets != null) {
                    RoundedCorner tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
                    if (tl != null && tl.getRadius() > 0) m.cornerR = tl.getRadius();
                    DisplayCutout cutout = insets.getDisplayCutout();
                    if (cutout != null) {
                        applyHyperOsCutout(view, cutout, width, m);
                    }
                }
            }
        }
        m.camY = Math.max(m.camR + 2f, m.camY + camYOffsetPx * scale);
        m.camR = Math.max(4f, m.camR + camROffsetPx * scale);
        return m;
    }

    /** Universal punch-hole detector for all HyperOS/MIUI devices (center, left, or right cutout). */
    private static void applyHyperOsCutout(View view, DisplayCutout cutout, int width, Metrics m) {
        // 1. Prefer exact circular/pill cutout path when ROM provides real top margin (cb.top > 4px)
        Path path = cutout.getCutoutPath();
        if (path != null) {
            RectF cb = new RectF();
            path.computeBounds(cb, true);
            if (!cb.isEmpty() && cb.top > 4f && cb.width() > 8f && cb.height() > 8f
                    && cb.bottom < width * 0.35f) {
                m.camX = cb.centerX();
                m.camY = cb.centerY();
                m.camR = Math.min(cb.width(), cb.height()) * 0.5f;
                m.cutoutBottom = cb.bottom;
                return;
            }
        }
        // 2. HyperOS standard top-anchored cutout rect: combine boundingRectTop with SystemUI status bar paddings
        Rect top = cutout.getBoundingRectTop();
        if (top.isEmpty() || top.width() <= 0 || top.bottom <= 0) return;

        m.camX = top.exactCenterX();
        m.cutoutBottom = top.bottom;

        float padTop = readSystemUiDimenPx(view, "status_bar_padding_top", -1f);
        float padBottom = readSystemUiDimenPx(view, "status_bar_padding_bottom", -1f);
        if (padTop >= 0f && padBottom >= 0f && (padTop + padBottom) < top.bottom * 0.85f) {
            m.camY = (padTop + (top.bottom - padBottom)) * 0.5f;
        } else {
            m.camY = top.bottom * 0.553f;
        }
        float rawR = Math.min(top.width(), top.height()) * 0.45f;
        m.camR = Math.max(width * 0.020f, Math.min(width * 0.045f, rawR));
    }

    private static float readSystemUiDimenPx(View view, String dimenName, float fallback) {
        try {
            var res = view.getContext().getResources();
            int id = res.getIdentifier(dimenName, "dimen", LockscreenModule.SYSTEM_UI);
            if (id != 0) return res.getDimension(id);
            var sysCtx = view.getContext().createPackageContext(LockscreenModule.SYSTEM_UI, 0);
            var sysRes = sysCtx.getResources();
            id = sysRes.getIdentifier(dimenName, "dimen", LockscreenModule.SYSTEM_UI);
            if (id != 0) return sysRes.getDimension(id);
        } catch (Exception ignored) {
        }
        return fallback;
    }

    static float iconBaseSize(Metrics m) {
        return Math.max(16f, m.w * 0.145f);
    }

    static float iconCenterY(Metrics m, String pos, float baseSize) {
        if ("20".equals(pos)||"33".equals(pos)||"62".equals(pos)||"75".equals(pos))return m.h*Integer.parseInt(pos)/100f;
        if (Settings.POS_CUTOUT.equals(pos)) {
            return m.cutoutBottom + baseSize * 1.15f;
        }
        if (Settings.POS_CENTER.equals(pos)) {
            return m.h * 0.50f;
        }
        return m.h * 0.39f;
    }

    static int extractAccent(Drawable drawable) {
        if (drawable == null) return DEFAULT_ACCENT;
        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Drawable copy = drawable.getConstantState() != null
                    ? drawable.getConstantState().newDrawable().mutate()
                    : drawable;
            Rect old = copy.copyBounds();
            copy.setBounds(0, 0, 16, 16);
            copy.draw(c);
            if (!old.isEmpty()) copy.setBounds(old);

            float[] bucketWeight = new float[12];
            float[] bucketR = new float[12];
            float[] bucketG = new float[12];
            float[] bucketB = new float[12];
            float[] hsv = new float[3];
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int px = bmp.getPixel(x, y);
                    if ((px >>> 24) < 128) continue;
                    Color.colorToHSV(px, hsv);
                    if (hsv[1] < 0.16f || hsv[2] < 0.18f) continue;
                    int b = Math.min(11, (int) (hsv[0] / 30f));
                    float w = hsv[1] * hsv[1] * hsv[2];
                    bucketWeight[b] += w;
                    bucketR[b] += Color.red(px) * w;
                    bucketG[b] += Color.green(px) * w;
                    bucketB[b] += Color.blue(px) * w;
                }
            }
            int best = -1;
            float bestW = 0f;
            for (int i = 0; i < 12; i++) {
                if (bucketWeight[i] > bestW) {
                    bestW = bucketWeight[i];
                    best = i;
                }
            }
            if (best < 0 || bestW <= 0f) return DEFAULT_ACCENT;
            int r = Math.round(bucketR[best] / bestW);
            int g = Math.round(bucketG[best] / bestW);
            int b = Math.round(bucketB[best] / bestW);
            Color.RGBToHSV(r, g, b, hsv);
            hsv[1] = Math.min(0.92f, Math.max(0.45f, hsv[1]));
            hsv[2] = Math.max(0.82f, hsv[2]);
            return Color.HSVToColor(255, hsv);
        } catch (RuntimeException ignored) {
            return DEFAULT_ACCENT;
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    static double pulseWidth(double p) {
        p = clamp01(p);
        if (p < 0.3) {
            double d = (0.3 - p) / 0.3;
            return 1.0 - d * d * d;
        }
        double d = (p - 0.3) / 0.7;
        double s = 1.0 - d * d;
        return s * s;
    }

    static double pulseBright(double p) {
        p = clamp01(p);
        if (p < 0.3) {
            double d = (0.3 - p) / 0.3;
            return 1.0 - d * d * d * d;
        }
        double d = (p - 0.3) / 0.7;
        double s = 1.0 - d * d;
        return s * (1.0 - d * d * d);
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    private final Halo syncedRing = new Halo();
    static int lightColor(String mode,int accent){
        return mixColor(0xFFFFFF,accent,colorMix(mode)*.85f);
    }
    void drawNotification(Canvas canvas,Metrics m,String style,String mode,int accent,String iconPos,
                          double progress,long totalMs,long breathMs,boolean syncCamera,String brightness){
        double gain=intensity<1f || "normal".equals(brightness)?1:("high".equals(brightness)?2.2:1.6);
        boolean fingerprint=Settings.FP_RING.equals(style);
        if(!fingerprint && !Settings.CAMERA_RING.equals(style)){
            lightGain=gain;
            try { drawLight(canvas,m,style,mode,accent,iconPos,progress); }
            finally { lightGain=1; }
            if(!syncCamera)return;
        }
        int alpha=RingTiming.syncedAlpha(progress,totalMs,breathMs,intensity<1f);
        if(alpha==0)return;
        if(gain>1)alpha=(int)Math.round(255*RingTiming.brighten(alpha/235.0,gain));
        syncedRing.place(m,fingerprint?"fingerprint":"camera",lightColor(mode,accent));
        syncedRing.setAlpha(alpha);
        syncedRing.draw(canvas);
    }

    private static float colorMix(String colorMode) {
        if ("pastel".equals(colorMode)) return .55f;
        if (Settings.COLOR_WHITE.equals(colorMode)) return 0f;
        if (Settings.COLOR_VIVID.equals(colorMode)) return 0.85f;
        return 0.35f; // tinted default
    }

    private static int mixColor(int baseRgb, int accentRgb, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(Color.red(baseRgb) * (1f - t) + Color.red(accentRgb) * t);
        int g = Math.round(Color.green(baseRgb) * (1f - t) + Color.green(accentRgb) * t);
        int b = Math.round(Color.blue(baseRgb) * (1f - t) + Color.blue(accentRgb) * t);
        return Color.rgb(r, g, b);
    }

    float intensity=1;
    private double lightGain=1;
    private int opacity(double a){
        return (int)Math.round(255*intensity*RingTiming.brighten(clamp01(a),lightGain));
    }
    private int withAlpha(int rgb, double a) {
        int alpha = opacity(a);
        return (alpha << 24) | (rgb & 0x00FFFFFF);
    }

    private void drawLight(Canvas canvas, Metrics m, String lightStyle, String colorMode,
                   int accentColor, String iconPos, double p) {
        p = clamp01(p);
        float mix = colorMix(colorMode);
        int core = mixColor(0xFFFFFF, accentColor, mix * 0.36f);
        int mid = lightColor(colorMode,accentColor);
        int halo = mixColor(0xE1EAFA, accentColor, Math.min(1f, mix * 1.15f));

        double width = pulseWidth(p);
        double bright = dawnTiming(lightStyle)?Dawn.light(p):pulseBright(p);
        float baseSize = iconBaseSize(m);
        float iconCx = m.w * 0.5f;
        float iconCy = iconCenterY(m, iconPos, baseSize);

        String style = Settings.normalizeLight(lightStyle);
        switch (style) {
            case "aurora_shore","aurora_morning","aurora_lake","aurora_merge","aurora_bay",
                 "aurora_mist","aurora_silk","aurora_haze","aurora_wave_mist","aurora_wave_silk","aurora_wave_haze" ->
                aurora(canvas,m,style,iconCy,p,bright,core,mid,halo);
            case "dawn","comet","eclipse","crescent" -> selected(canvas,m,style,iconCy,p,bright,core,mid,halo);
            case Settings.LIGHT_DUAL_DROP -> drawDualDrop(canvas, m, iconCx, iconCy, p, bright, core, mid, halo);
            case Settings.LIGHT_SILK_ELLIPSE -> drawSilkEllipse(canvas, m, iconCx, iconCy, p, width, bright, core, mid, halo);
            case Settings.LIGHT_ACOUSTIC_MIST -> drawAcousticMist(canvas, m, iconCx, iconCy, p, bright, core, mid, halo);
            case Settings.LIGHT_TOP_DROP -> drawTopDrop(canvas, m, iconCx, iconCy, p, core, mid, halo);
            case Settings.LIGHT_SPRING_WAVE -> drawSpringWave(canvas, m, p, bright, core, mid, halo);
            case Settings.LIGHT_PERIMETER -> drawPerimeter(canvas, m, p, bright, core, halo);
            case Settings.LIGHT_EDGE_WHITE -> drawEdgeGlow(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_TIGHT_HALO -> drawTightHalo(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_HORIZON -> drawHorizon(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_ZENITH_MOON -> drawZenithMoon(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_HALO_RIPPLE -> drawHaloRipple(canvas, m, p, width, bright, core, mid, halo);
            case Settings.LIGHT_LUNAR_VEIL -> drawLunarVeil(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_CUTOUT_TWINS -> drawCutoutTwins(canvas, m, p, width, bright, core, mid, halo);
            case Settings.LIGHT_STAR_MOON_DUO -> drawStarMoonDuo(canvas, m, width, bright, core, mid, halo);
            case Settings.LIGHT_ZENITH_STAR -> drawZenithStar(canvas, m, width, bright, core, mid, halo);
            default -> drawPond(canvas, m, iconCx, iconCy, p, width, bright, core, mid, halo);
        }
    }

    private void drawImpactBloom(Canvas canvas, float cx, float cy, double pLocal, float w, int core, int mid) {
        if (pLocal <= 0.0 || pLocal >= 1.0) return;
        double a = Math.sin(pLocal * Math.PI) * (1.0 - pLocal * 0.30);
        float r = w * (float) (0.12 + 0.22 * pLocal);
        if (r <= 1f || a <= 0.004) return;
        fillPaint.setShader(new RadialGradient(cx, cy, r,
                new int[]{withAlpha(core, 0.60 * a), withAlpha(mid, 0.26 * a), 0},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, fillPaint);
        fillPaint.setShader(null);
    }

    /** Pure soft-feathered radial water wave band (no sharp thin line). */
    private void drawWaterRing(Canvas canvas, float cx, float cy, float rad, float band,
                               double energy, float scaleY, int core, int mid, int halo) {
        if (energy <= 0.004 || rad <= 1f) return;
        canvas.save();
        canvas.translate(cx, cy);
        if (scaleY != 1f) canvas.scale(1f, scaleY);

        float innerR = Math.max(0.5f, rad - band * 1.15f);
        float outerR = rad + band * 0.34f;
        float s0 = innerR / outerR;
        fillPaint.setShader(new RadialGradient(0f, 0f, outerR,
                new int[]{
                    0,
                    withAlpha(halo, 0.14 * energy),
                    withAlpha(mid, 0.36 * energy),
                    withAlpha(core, 0.72 * energy),
                    withAlpha(mid, 0.20 * energy),
                    0
                },
                new float[]{
                    s0,
                    s0 + (1f - s0) * 0.38f,
                    s0 + (1f - s0) * 0.68f,
                    s0 + (1f - s0) * 0.80f,
                    s0 + (1f - s0) * 0.91f,
                    1f
                }, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, outerR, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();
    }

    private void drawPond(Canvas canvas, Metrics m, float cx, float cy, double p,
                          double width, double bright, int core, int mid, int halo) {
        drawImpactBloom(canvas, cx, cy, p / 0.26, m.w, core, mid);
        float auraR = m.w * (float) (0.48 + 0.16 * width);
        if (auraR > 1f && bright > 0.004) {
            fillPaint.setShader(new RadialGradient(cx, cy, auraR,
                    new int[]{withAlpha(mid, 0.25 * bright), withAlpha(halo, 0.09 * bright), 0},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, auraR, fillPaint);
            fillPaint.setShader(null);
        }
        double[][] waves = {
            {0.00, 0.78, 0.92, 1.00, 0.11},
            {0.13, 0.74, 0.76, 0.68, 0.085},
            {0.27, 0.68, 0.60, 0.42, 0.065}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.75);
            float rad = m.w * (float) (0.11 + wv[2] * ease);
            double energy = Math.min(1.0, rp / 0.12) * Math.pow(1.0 - rp, 1.35) * wv[3];
            drawWaterRing(canvas, cx, cy, rad, m.w * (float) (wv[4] * (0.75 + 0.55 * ease)),
                    energy, 1f, core, mid, halo);
        }
    }

    private void drawDualDrop(Canvas canvas, Metrics m, float cx, float cy, double p,
                              double bright, int core, int mid, int halo) {
        drawImpactBloom(canvas, cx, cy, p / 0.20, m.w, core, mid);
        drawImpactBloom(canvas, cx, cy, (p - 0.34) / 0.22, m.w, core, mid);
        double beat2 = p > 0.34 ? Math.sin(Math.min(1.0, (p - 0.34) / 0.30) * Math.PI) * 0.25 : 0.0;
        double auraA = Math.min(1.0, bright + beat2 * (1.0 - p));
        float auraR = m.w * 0.56f;
        if (auraA > 0.004) {
            fillPaint.setShader(new RadialGradient(cx, cy, auraR,
                    new int[]{withAlpha(mid, 0.24 * auraA), withAlpha(halo, 0.08 * auraA), 0},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, auraR, fillPaint);
            fillPaint.setShader(null);
        }
        double[][] waves = {
            {0.00, 0.62, 0.88, 0.96, 0.10},
            {0.10, 0.58, 0.68, 0.55, 0.075},
            {0.34, 0.62, 0.82, 0.78, 0.095},
            {0.45, 0.52, 0.58, 0.44, 0.070}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.6);
            float rad = m.w * (float) (0.10 + wv[2] * ease);
            double energy = Math.min(1.0, rp / 0.11) * Math.pow(1.0 - rp, 1.30) * wv[3];
            drawWaterRing(canvas, cx, cy, rad, m.w * (float) (wv[4] * (0.70 + 0.50 * ease)),
                    energy, 1f, core, mid, halo);
        }
    }

    private void drawSilkEllipse(Canvas canvas, Metrics m, float cx, float cy, double p,
                                 double width, double bright, int core, int mid, int halo) {
        drawImpactBloom(canvas, cx, cy, p / 0.26, m.w, core, mid);
        if (bright > 0.004) {
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(1f, 1.62f);
            float auraR = m.w * 0.55f;
            fillPaint.setShader(new RadialGradient(0f, 0f, auraR,
                    new int[]{withAlpha(mid, 0.25 * bright), withAlpha(halo, 0.09 * bright), 0},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, auraR, fillPaint);
            fillPaint.setShader(null);
            canvas.restore();
        }
        double[][] waves = {
            {0.00, 0.82, 0.78, 0.98, 0.13},
            {0.15, 0.76, 0.64, 0.64, 0.10},
            {0.30, 0.68, 0.48, 0.38, 0.08}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.5);
            float rad = m.w * (float) (0.10 + wv[2] * ease);
            double energy = Math.min(1.0, rp / 0.13) * Math.pow(1.0 - rp, 1.30) * wv[3];
            drawWaterRing(canvas, cx, cy, rad, m.w * (float) (wv[4] * (0.75 + 0.55 * ease)),
                    energy, 1.62f, core, mid, halo);
        }
    }

    private void drawAcousticMist(Canvas canvas, Metrics m, float cx, float cy, double p,
                                  double bright, int core, int mid, int halo) {
        if (bright > 0.004) {
            float auraR = m.w * 0.65f;
            fillPaint.setShader(new RadialGradient(cx, cy, auraR,
                    new int[]{withAlpha(core, 0.30 * bright), withAlpha(mid, 0.14 * bright), 0},
                    new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, auraR, fillPaint);
            fillPaint.setShader(null);
        }
        double[][] waves = {
            {0.00, 0.84, 0.86, 0.92, 0.22},
            {0.18, 0.76, 0.70, 0.65, 0.18},
            {0.36, 0.64, 0.54, 0.42, 0.15}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.2);
            float rad = m.w * (float) (0.10 + wv[2] * ease);
            double energy = Math.sin(Math.min(1.0, rp) * Math.PI) * Math.pow(1.0 - rp, 0.6) * wv[3];
            if (energy <= 0.004) continue;
            float halfT = m.w * (float) (wv[4] * (0.65 + 0.55 * ease));
            float innerR = Math.max(0.5f, rad - halfT);
            float outerR = rad + halfT;
            float s0 = innerR / outerR;
            fillPaint.setShader(new RadialGradient(cx, cy, outerR,
                    new int[]{0, withAlpha(halo, 0.22 * energy), withAlpha(core, 0.54 * energy),
                            withAlpha(mid, 0.18 * energy), 0},
                    new float[]{s0, s0 + (1f - s0) * 0.35f, s0 + (1f - s0) * 0.52f,
                            s0 + (1f - s0) * 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, outerR, fillPaint);
            fillPaint.setShader(null);
        }
    }

    private void drawTopDrop(Canvas canvas, Metrics m, float cx, float cy, double p,
                             int core, int mid, int halo) {
        double dropEnd = 0.14;
        if (p < dropEnd) {
            double dp = p / dropEnd;
            double yEase = dp * dp * (1.25 - 0.25 * dp);
            float startY = m.camY + m.camR + 2f;
            float dy = startY + (cy - startY) * (float) Math.min(1.0, yEase);
            double dropA = Math.sin(Math.min(1.0, dp * 1.15) * Math.PI * 0.85);

            float originR = m.w * 0.14f;
            fillPaint.setShader(new RadialGradient(m.camX, startY, originR,
                    new int[]{withAlpha(core, 0.55 * (1.0 - dp)), 0},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(m.camX, startY, originR, fillPaint);
            fillPaint.setShader(null);

            float trailLen = m.w * (float) (0.11 + 0.16 * dp);
            float trailTop = Math.max(startY, dy - trailLen);
            if (dy > trailTop + 1f) {
                strokePaint.setShader(new LinearGradient(cx, trailTop, cx, dy,
                        new int[]{0, withAlpha(mid, 0.35 * dropA), withAlpha(core, 0.92 * dropA)},
                        new float[]{0f, 0.70f, 1f}, Shader.TileMode.CLAMP));
                strokePaint.setStrokeWidth(Math.max(2f, m.w * 0.012f));
                canvas.drawLine(cx, trailTop, cx, dy, strokePaint);
                strokePaint.setShader(null);
            }

            float headR = Math.max(6f, m.w * 0.055f);
            fillPaint.setShader(new RadialGradient(cx, dy, headR,
                    new int[]{withAlpha(core, 0.98 * dropA), withAlpha(mid, 0.45 * dropA), 0},
                    new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, dy, headR, fillPaint);
            fillPaint.setShader(null);
        } else {
            double rpAll = (p - dropEnd) / (1.0 - dropEnd);
            drawPond(canvas, m, cx, cy, rpAll, pulseWidth(rpAll), pulseBright(rpAll), core, mid, halo);
        }
    }

    private void drawTightHalo(Canvas canvas, Metrics m, double width, double bright,
                               int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float unit = Math.max(1f, m.w / 166f);
        float ringR = m.camR + unit * (float) (1.35 + 0.55 * width);
        float bloomR = m.camR + m.w * (float) (0.11 + 0.08 * width);

        fillPaint.setShader(new RadialGradient(m.camX, m.camY, bloomR,
                new int[]{
                    withAlpha(core, 0.72 * bright),
                    withAlpha(mid, 0.36 * bright),
                    withAlpha(halo, 0.11 * bright),
                    0
                },
                new float[]{
                    Math.min(0.85f, (m.camR * 0.92f) / bloomR),
                    Math.min(0.90f, (m.camR * 0.92f) / bloomR + 0.22f),
                    Math.min(0.95f, (m.camR * 0.92f) / bloomR + 0.52f),
                    1f
                }, Shader.TileMode.CLAMP));
        canvas.drawCircle(m.camX, m.camY, bloomR, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(mid, 0.42 * bright));
        strokePaint.setStrokeWidth(unit * (float) (3.4 + 1.2 * width));
        canvas.drawCircle(m.camX, m.camY, ringR, strokePaint);

        strokePaint.setColor(withAlpha(core, 0.98 * bright));
        strokePaint.setStrokeWidth(unit * (float) (1.45 + 0.45 * width));
        canvas.drawCircle(m.camX, m.camY, ringR, strokePaint);
    }

    private void drawPerimeter(Canvas canvas, Metrics m, double p, double bright, int core, int halo) {
        if (bright <= 0.004) return;
        float unit = Math.max(1f, m.w / 166f);
        float pad = unit * 1.6f;

        rectF.set(pad, pad, m.w - pad, m.h - pad);
        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(halo, 0.16 * bright));
        strokePaint.setStrokeWidth(unit * 1.2f);
        canvas.drawRoundRect(rectF, Math.max(4f, m.cornerR - pad), Math.max(4f, m.cornerR - pad), strokePaint);

        double head = Math.min(1.0, p * 1.25);
        double tailLen = 0.42;
        int steps = 42;
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < steps; i++) {
                double frac = (double) i / steps;
                double tPos = head - (1.0 - frac) * tailLen;
                double tNext = tPos + tailLen / steps;
                if (tNext < 0.0 || tPos > 1.0) continue;
                sampleHalfPerimeter(m.w, m.h, m.cornerR, pad, Math.max(0.0, tPos), side, pt0);
                sampleHalfPerimeter(m.w, m.h, m.cornerR, pad, Math.min(1.0, tNext), side, pt1);
                double segAlpha = Math.pow(frac, 1.8) * bright;

                strokePaint.setColor(withAlpha(halo, 0.30 * segAlpha));
                strokePaint.setStrokeWidth(unit * 7.0f);
                canvas.drawLine(pt0[0], pt0[1], pt1[0], pt1[1], strokePaint);

                strokePaint.setColor(withAlpha(core, 0.96 * segAlpha));
                strokePaint.setStrokeWidth(unit * 1.75f);
                canvas.drawLine(pt0[0], pt0[1], pt1[0], pt1[1], strokePaint);
            }
        }
    }

    private void drawEdgeGlow(Canvas canvas, Metrics m, double width, double bright,
                              int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float spread = m.w * (float) (0.08 + 0.30 * width);
        float topInset = m.h * (float) (0.10 * (1.0 - width));
        float bandR = Math.max(1f, (m.h - topInset * 2f) * 0.48f);
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(side < 0 ? 0f : m.w, m.h * 0.5f);
            canvas.scale(spread / bandR, 1f);
            fillPaint.setShader(new RadialGradient(0f, 0f, bandR,
                    new int[]{
                        withAlpha(core, 0.96 * bright),
                        withAlpha(mid, 0.50 * bright),
                        withAlpha(halo, 0.14 * bright),
                        0
                    },
                    new float[]{0f, 0.30f, 0.66f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, bandR, fillPaint);
            fillPaint.setShader(null);
            canvas.restore();
        }
    }

    private void drawHorizon(Canvas canvas, Metrics m, double width, double bright,
                             int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float riseY = m.h + m.h * (float) (0.14 - 0.18 * width);
        float radX = m.w * (float) (0.72 + 0.18 * width);
        float radY = Math.max(1f, m.h * (float) (0.28 + 0.12 * width));
        canvas.save();
        canvas.translate(m.w * 0.5f, riseY);
        canvas.scale(radX / radY, 1f);
        fillPaint.setShader(new RadialGradient(0f, 0f, radY,
                new int[]{
                    withAlpha(core, 0.96 * bright),
                    withAlpha(mid, 0.48 * bright),
                    withAlpha(halo, 0.14 * bright),
                    0
                },
                new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, radY, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();

        float unit = Math.max(1f, m.w / 166f);
        strokePaint.setShader(new LinearGradient(m.w * 0.15f, m.h, m.w * 0.85f, m.h,
                new int[]{0, withAlpha(core, 0.88 * bright), 0},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        strokePaint.setStrokeWidth(unit * 2.2f);
        canvas.drawLine(m.w * 0.16f, m.h - unit * 1.8f, m.w * 0.84f, m.h - unit * 1.8f, strokePaint);
        strokePaint.setShader(null);
    }

    private void drawZenithMoon(Canvas canvas, Metrics m, double width, double bright,
                                int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float dropY = -m.h * (float) (0.13 - 0.17 * width);
        float radX = m.w * (float) (0.74 + 0.18 * width);
        float radY = Math.max(1f, m.h * (float) (0.27 + 0.13 * width));
        canvas.save();
        canvas.translate(m.w * 0.5f, dropY);
        canvas.scale(radX / radY, 1f);
        fillPaint.setShader(new RadialGradient(0f, 0f, radY,
                new int[]{
                    withAlpha(core, 0.94 * bright),
                    withAlpha(mid, 0.46 * bright),
                    withAlpha(halo, 0.13 * bright),
                    0
                },
                new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, radY, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();

        float unit = Math.max(1f, m.w / 166f);
        strokePaint.setShader(new LinearGradient(m.w * 0.15f, 0f, m.w * 0.85f, 0f,
                new int[]{0, withAlpha(core, 0.85 * bright), 0},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        strokePaint.setStrokeWidth(unit * 2.2f);
        canvas.drawLine(m.w * 0.16f, unit * 1.8f, m.w * 0.84f, unit * 1.8f, strokePaint);
        strokePaint.setShader(null);
    }

    private float drawCutoutRim(Canvas canvas, Metrics m, double width, double bright, int core, int mid) {
        float unit = Math.max(1f, m.w / 166f);
        float ringR = m.camR + unit * (float) (1.35 + 0.50 * width);
        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(mid, 0.42 * bright));
        strokePaint.setStrokeWidth(unit * (float) (3.2 + 1.0 * width));
        canvas.drawCircle(m.camX, m.camY, ringR, strokePaint);

        strokePaint.setColor(withAlpha(core, 0.98 * bright));
        strokePaint.setStrokeWidth(unit * (float) (1.45 + 0.40 * width));
        canvas.drawCircle(m.camX, m.camY, ringR, strokePaint);
        return ringR;
    }

    // === 月泉涌波 (Bottom semicircular soft ripples) ===
    private void drawSpringWave(Canvas canvas, Metrics m, double p, double bright,
                                int core, int mid, int halo) {
        float ox = m.w * 0.5f, oy = m.h + 2f;
        float baseR = m.w * 0.75f;
        if (bright > 0.004) {
            fillPaint.setShader(new RadialGradient(ox, oy, baseR,
                    new int[]{withAlpha(core, 0.65 * bright), withAlpha(mid, 0.22 * bright), 0},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(ox, oy, baseR, fillPaint);
            fillPaint.setShader(null);
        }
        double[][] waves = {
            {0.00, 0.84, 0.56, 0.96, 0.16},
            {0.16, 0.76, 0.46, 0.66, 0.13},
            {0.32, 0.66, 0.35, 0.42, 0.10}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.5);
            float rad = m.w * 0.12f + m.h * (float) (wv[2] * ease);
            double energy = Math.min(1.0, rp / 0.12) * Math.pow(1.0 - rp, 1.3) * wv[3];
            drawWaterRing(canvas, ox, oy, rad, m.w * (float) (wv[4] * (0.7 + 0.5 * ease)),
                    energy, 1f, core, mid, halo);
        }
    }

    // === 星环微涟 (Tight camera breathing halo + single soft ripple) ===
    private void drawHaloRipple(Canvas canvas, Metrics m, double p, double width, double bright,
                                int core, int mid, int halo) {
        if (bright > 0.004) {
            float bloomR = m.camR + m.w * (float) (0.10 + 0.08 * width);
            fillPaint.setShader(new RadialGradient(m.camX, m.camY, bloomR,
                    new int[]{withAlpha(core, 0.72 * bright), withAlpha(mid, 0.34 * bright),
                            withAlpha(halo, 0.10 * bright), 0},
                    new float[]{Math.min(0.85f, (m.camR * 0.9f) / bloomR),
                            Math.min(0.90f, (m.camR * 0.9f) / bloomR + 0.24f),
                            Math.min(0.95f, (m.camR * 0.9f) / bloomR + 0.55f), 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(m.camX, m.camY, bloomR, fillPaint);
            fillPaint.setShader(null);
        }
        float ringR = drawCutoutRim(canvas, m, width, bright, core, mid);
        double rp = (p - 0.10) / 0.82;
        if (rp > 0.0 && rp < 1.0) {
            double ease = 1.0 - Math.pow(1.0 - rp, 2.6);
            float rad = ringR + m.w * (float) (0.44 * ease);
            double energy = Math.min(1.0, rp / 0.14) * Math.pow(1.0 - rp, 1.4) * 0.76;
            drawWaterRing(canvas, m.camX, m.camY, rad, m.w * 0.095f, energy, 1f, core, mid, halo);
        }
    }

    // === 月华倾瀑 (Tight camera ring + rounded feathered moonlight veil descending) ===
    private void drawLunarVeil(Canvas canvas, Metrics m, double width, double bright,
                               int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float reachY = m.h * (float) (0.18 + 0.30 * width);
        float spreadX = m.w * (float) (0.36 + 0.24 * width);
        float ry = Math.max(1f, reachY * 0.72f);
        canvas.save();
        canvas.translate(m.camX, m.camY + reachY * 0.32f);
        canvas.scale(spreadX / ry, 1f);
        fillPaint.setShader(new RadialGradient(0f, -reachY * 0.22f, ry,
                new int[]{withAlpha(core, 0.64 * bright), withAlpha(mid, 0.30 * bright),
                        withAlpha(halo, 0.09 * bright), 0},
                new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, ry, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();
        drawCutoutRim(canvas, m, width, bright, core, mid);
    }

    // === 4. 挖孔双涟 (Tight camera ring + twin soft staggered ripples) ===
    private void drawCutoutTwins(Canvas canvas, Metrics m, double p, double width, double bright,
                                 int core, int mid, int halo) {
        if (bright > 0.004) {
            float bloomR = m.camR + m.w * (float) (0.10 + 0.08 * width);
            fillPaint.setShader(new RadialGradient(m.camX, m.camY, bloomR,
                    new int[]{withAlpha(core, 0.72 * bright), withAlpha(mid, 0.32 * bright), 0},
                    new float[]{Math.min(0.85f, (m.camR * 0.9f) / bloomR),
                            Math.min(0.92f, (m.camR * 0.9f) / bloomR + 0.28f), 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(m.camX, m.camY, bloomR, fillPaint);
            fillPaint.setShader(null);
        }
        float ringR = drawCutoutRim(canvas, m, width, bright, core, mid);
        double[][] waves = {
            {0.06, 0.78, 0.56, 0.80, 0.095},
            {0.22, 0.70, 0.42, 0.52, 0.075}
        };
        for (double[] wv : waves) {
            double rp = (p - wv[0]) / wv[1];
            if (rp <= 0.0 || rp >= 1.0) continue;
            double ease = 1.0 - Math.pow(1.0 - rp, 2.6);
            float rad = ringR + m.w * (float) (wv[2] * ease);
            double energy = Math.min(1.0, rp / 0.14) * Math.pow(1.0 - rp, 1.4) * wv[3];
            drawWaterRing(canvas, m.camX, m.camY, rad, m.w * (float) (wv[4] * (0.75 + 0.45 * ease)),
                    energy, 1f, core, mid, halo);
        }
    }

    // === 星月同辉 (Tight top cutout starlight ring + quiet bottom lunar moonrise) ===
    private void drawStarMoonDuo(Canvas canvas, Metrics m, double width, double bright,
                                 int core, int mid, int halo) {
        if (bright <= 0.004) return;
        float bloomR = m.camR + m.w * (float) (0.12 + 0.08 * width);
        fillPaint.setShader(new RadialGradient(m.camX, m.camY, bloomR,
                new int[]{withAlpha(core, 0.76 * bright), withAlpha(mid, 0.34 * bright), 0},
                new float[]{Math.min(0.85f, (m.camR * 0.9f) / bloomR),
                        Math.min(0.92f, (m.camR * 0.9f) / bloomR + 0.28f), 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(m.camX, m.camY, bloomR, fillPaint);
        fillPaint.setShader(null);
        drawCutoutRim(canvas, m, width, bright, core, mid);

        float riseY = m.h + m.h * (float) (0.16 - 0.16 * width);
        float radX = m.w * (float) (0.64 + 0.16 * width);
        float radY = Math.max(1f, m.h * (float) (0.22 + 0.10 * width));
        canvas.save();
        canvas.translate(m.w * 0.5f, riseY);
        canvas.scale(radX / radY, 1f);
        fillPaint.setShader(new RadialGradient(0f, 0f, radY,
                new int[]{withAlpha(core, 0.88 * bright), withAlpha(mid, 0.42 * bright),
                        withAlpha(halo, 0.11 * bright), 0},
                new float[]{0f, 0.34f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, radY, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();

        float unit = Math.max(1f, m.w / 166f);
        strokePaint.setShader(new LinearGradient(m.w * 0.20f, m.h, m.w * 0.80f, m.h,
                new int[]{0, withAlpha(core, 0.78 * bright), 0},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        strokePaint.setStrokeWidth(unit * 1.9f);
        canvas.drawLine(m.w * 0.22f, m.h - unit * 1.8f, m.w * 0.78f, m.h - unit * 1.8f, strokePaint);
        strokePaint.setShader(null);
    }

    // === 天光星环 (Top lunar crescent + tight breathing cutout starlight ring) ===
    private void drawZenithStar(Canvas canvas, Metrics m, double width, double bright,
                                int core, int mid, int halo) {
        if (bright <= 0.004) return;
        // Soft top-edge lunar crescent descending smoothly behind the punch-hole
        drawZenithMoon(canvas, m, width * 0.92, bright * 0.86, core, mid, halo);

        // Crisp tight-hugging starlight ring & intimate corona around the front camera lens
        float bloomR = m.camR + m.w * (float) (0.11 + 0.07 * width);
        fillPaint.setShader(new RadialGradient(m.camX, m.camY, bloomR,
                new int[]{withAlpha(core, 0.78 * bright), withAlpha(mid, 0.32 * bright), 0},
                new float[]{Math.min(0.85f, (m.camR * 0.9f) / bloomR),
                        Math.min(0.92f, (m.camR * 0.9f) / bloomR + 0.28f), 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(m.camX, m.camY, bloomR, fillPaint);
        fillPaint.setShader(null);
        drawCutoutRim(canvas, m, width, bright, core, mid);
    }

    void drawIconCluster(Canvas canvas, Metrics m, List<Drawable> icons, int primaryAccent,
                         boolean multiEnabled, String iconStyle, String lightStyle,
                         String iconPos, double p) {
        if (icons == null || icons.isEmpty()) return;
        p = clamp01(p);
        double iconP = p;
        double alphaFactor;
        if (Settings.LIGHT_TOP_DROP.equals(lightStyle)) {
            if (p < 0.14) return;
            iconP = (p - 0.14) / 0.86;
            alphaFactor = pulseBright(iconP);
        } else if (Settings.LIGHT_DUAL_DROP.equals(lightStyle)) {
            double beat2 = p > 0.34 ? Math.sin(Math.min(1.0, (p - 0.34) / 0.30) * Math.PI) * 0.25 : 0.0;
            alphaFactor = Math.min(1.0, pulseBright(p) + beat2 * (1.0 - p));
        } else {
            alphaFactor = dawnTiming(lightStyle)?Dawn.light(p):pulseBright(p);
        }
        if (alphaFactor <= 0.005) return;

        alphaFactor*=intensity;
        int totalCount = multiEnabled ? icons.size() : 1;
        float baseSize = iconBaseSize(m);
        float cx = m.w * 0.5f;
        float cy = iconCenterY(m, iconPos, baseSize);
        float primaryScale = totalCount == 1 ? 1.0f : 0.96f;
        float primaryY = totalCount == 1 ? cy : cy - baseSize * 0.14f;

        String style = iconStyle != null ? iconStyle : Settings.ICON_CRYSTAL;
        drawSingleIcon(canvas, icons.get(0), primaryAccent, cx, primaryY, baseSize * primaryScale,
                alphaFactor, style, iconP, false);

        badge(canvas,0,cx,primaryY,baseSize*primaryScale,alphaFactor);
        if (totalCount <= 1) return;

        int secondaryTotal = totalCount - 1;
        int overflow = secondaryTotal > 4 ? (secondaryTotal - 3) : 0;
        int visibleIcons = overflow > 0 ? 3 : secondaryTotal;
        int slotCount = visibleIcons + (overflow > 0 ? 1 : 0);

        float[] sizeTable = {0f, 0.50f, 0.47f, 0.44f, 0.41f};
        float[] gapTable = {0f, 0f, 0.54f, 0.47f, 0.40f};
        float miniS = baseSize * sizeTable[slotCount];
        float gap = miniS * gapTable[slotCount];
        float rowW = slotCount * miniS + (slotCount - 1) * gap;
        float startX = cx - rowW * 0.5f + miniS * 0.5f;
        float baseRowY = primaryY + baseSize * 1.17f;

        for (int i = 0; i < slotCount; i++) {
            float mx = startX + i * (miniS + gap);
            float normPos = slotCount > 1 ? ((i / (float) (slotCount - 1)) * 2f - 1f) : 0f;
            float arcDrop = slotCount >= 3 ? (normPos * normPos * miniS * 0.16f) : 0f;
            float my = baseRowY + arcDrop;

            if("sat".equals(layout)){
                double angle=normPos*(slotCount==2?.44:1.04)+(p-.5)*.26;
                mx=cx+baseSize*1.24f*(float)Math.sin(angle);
                my=primaryY+baseSize*(.25f+1.17f*(float)Math.cos(angle));
            }else if("flat".equals(layout))my-=arcDrop;
            if (overflow > 0 && i == slotCount - 1) {
                drawOverflowPill(canvas, mx, my, miniS, overflow, alphaFactor);
            } else {
                drawSingleIcon(canvas, icons.get(i + 1), DEFAULT_ACCENT, mx, my, miniS,
                        alphaFactor, style, iconP, true);
                badge(canvas,i+1,mx,my,miniS,alphaFactor);
            }
        }
    }

    private void drawSingleIcon(Canvas canvas, Drawable drawable, int accent, float cx, float cy,
                                float size, double alphaFactor, String style, double p, boolean secondary) {
        if (drawable == null || alphaFactor <= 0.005) return;
        float scale = 1f;
        float offsetY = 0f;
        if (Settings.ICON_CRYSTAL.equals(style) || Settings.ICON_CHROMA.equals(style)) {
            double lift = p < 0.3
                    ? (1.0 - Math.pow(1.0 - p / 0.3, 3.0))
                    : (1.0 - 0.32 * ((p - 0.3) / 0.7));
            scale = (float) (0.85 + 0.15 * lift);
            offsetY = (float) ((1.0 - lift) * size * 0.25);
        }

        float drawY = cy + offsetY;
        float s = size * scale;
        float half = s * 0.5f;
        float corner = "planet".equals(style)?half:s * 0.24f;

        if (!secondary) {
            if (Settings.ICON_CRYSTAL.equals(style)) {
                float glowR = s * 1.45f;
                fillPaint.setShader(new RadialGradient(cx, drawY, glowR,
                        new int[]{withAlpha(accent, 0.42 * alphaFactor), withAlpha(accent, 0.13 * alphaFactor), 0},
                        new float[]{0.12f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, drawY, glowR, fillPaint);
                fillPaint.setShader(null);
            } else if (Settings.ICON_CHROMA.equals(style)) {
                float sat = (float) Math.pow(clamp01(alphaFactor), 1.5);
                int haloC = mixColor(0xEBF0F8, accent, sat);
                float glowR = s * 1.32f;
                fillPaint.setShader(new RadialGradient(cx, drawY, glowR,
                        new int[]{withAlpha(haloC, 0.32 * alphaFactor), 0},
                        new float[]{0.12f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, drawY, glowR, fillPaint);
                fillPaint.setShader(null);
            } else if (Settings.ICON_MONO.equals(style)) {
                float glowR = s * 1.25f;
                fillPaint.setShader(new RadialGradient(cx, drawY, glowR,
                        new int[]{withAlpha(0xFFFFFF, 0.24 * alphaFactor), 0},
                        new float[]{0.10f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, drawY, glowR, fillPaint);
                fillPaint.setShader(null);
            }
        }

        int drawAlpha = (int) Math.round(MAX_ICON_ALPHA * clamp01(alphaFactor));
        if (drawAlpha <= 0) return;

        canvas.save();
        rectF.set(cx - half, drawY - half, cx + half, drawY + half);
        if (Settings.ICON_MONO.equals(style)) {
            fillPaint.setShader(null);
            fillPaint.setColor(withAlpha(0xFFFFFF, 0.09 * alphaFactor));
            canvas.drawRoundRect(rectF, corner, corner, fillPaint);
        }

        clipPath.reset();
        clipPath.addRoundRect(rectF, corner, corner, Path.Direction.CW);
        canvas.clipPath(clipPath);

        if (Settings.ICON_MONO.equals(style)) {
            drawable.setColorFilter(MONO_WHITE);
        } else if (Settings.ICON_CHROMA.equals(style)) {
            satMatrix.setSaturation((float) Math.pow(clamp01(alphaFactor), 1.8));
            drawable.setColorFilter(new ColorMatrixColorFilter(satMatrix));
        } else {
            drawable.clearColorFilter();
        }
        drawable.setAlpha(drawAlpha);
        drawable.setBounds(Math.round(cx - half), Math.round(drawY - half),
                Math.round(cx + half), Math.round(drawY + half));
        if("mark".equals(style)&&drawable instanceof android.graphics.drawable.AdaptiveIconDrawable adaptive&&adaptive.getForeground()!=null){
            Drawable fg=adaptive.getForeground();int old=fg.getAlpha();fg.setAlpha(drawAlpha);fg.draw(canvas);fg.setAlpha(old);
        }else drawable.draw(canvas);
        if("rim".equals(style)||"planet".equals(style)){
            beam.setStyle(Paint.Style.STROKE);beam.setStrokeWidth(s*.052f);
            beam.setColor(withAlpha(0xffffff,.64*alphaFactor));
            canvas.drawRoundRect(rectF,corner,corner,beam);
            float xx=cx+half*(float)Math.cos(p*4-3),yy=drawY+half*(float)Math.sin(p*4-3);
            beam.setStyle(Paint.Style.FILL);
            for(int j=1;j<=7;j++){beam.setColor(withAlpha(0xffffff,alphaFactor*.07));canvas.drawCircle(xx,yy,s*j*.054f,beam);}
        }
        drawable.clearColorFilter();
        canvas.restore();

        // Crisp optical rim for crystal / chroma / monochrome
        if (Settings.ICON_CRYSTAL.equals(style) || Settings.ICON_CHROMA.equals(style)) {
            float strokeW = Math.max(1f, s * 0.032f);
            rectF.set(cx - half + strokeW * 0.5f, drawY - half + strokeW * 0.5f,
                    cx + half - strokeW * 0.5f, drawY + half - strokeW * 0.5f);
            strokePaint.setShader(new LinearGradient(rectF.left, rectF.top, rectF.right, rectF.bottom,
                    new int[]{
                        withAlpha(0xFFFFFF, 0.70 * alphaFactor),
                        withAlpha(0xFFFFFF, 0.12 * alphaFactor),
                        withAlpha(0xFFFFFF, 0.32 * alphaFactor)
                    },
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            strokePaint.setStrokeWidth(strokeW);
            canvas.drawRoundRect(rectF, corner, corner, strokePaint);
            strokePaint.setShader(null);
        } else if (Settings.ICON_MONO.equals(style)) {
            float strokeW = Math.max(1f, s * 0.036f);
            rectF.set(cx - half + strokeW * 0.5f, drawY - half + strokeW * 0.5f,
                    cx + half - strokeW * 0.5f, drawY + half - strokeW * 0.5f);
            strokePaint.setShader(null);
            strokePaint.setColor(withAlpha(0xFFFFFF, 0.44 * alphaFactor));
            strokePaint.setStrokeWidth(strokeW);
            canvas.drawRoundRect(rectF, corner, corner, strokePaint);
        }
    }

    private void drawOverflowPill(Canvas canvas, float cx, float cy, float size, int overflow, double alpha) {
        float half = size * 0.5f;
        float corner = size * 0.28f;
        rectF.set(cx - half, cy - half, cx + half, cy + half);
        fillPaint.setShader(null);
        fillPaint.setColor(withAlpha(0xFFFFFF, 0.14 * alpha));
        canvas.drawRoundRect(rectF, corner, corner, fillPaint);

        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(0xFFFFFF, 0.38 * alpha));
        strokePaint.setStrokeWidth(Math.max(1f, size * 0.045f));
        canvas.drawRoundRect(rectF, corner, corner, strokePaint);

        textPaint.setColor(withAlpha(0xFFFFFF, 0.92 * alpha));
        textPaint.setTextSize(Math.max(10f, size * 0.44f));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textY = cy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText("+" + overflow, cx, textY, textPaint);
    }

    private static void sampleHalfPerimeter(float w, float h, float r, float pad,
                                            double t, int side, float[] out) {
        float x0 = pad, y0 = pad, rw = w - pad * 2f, rh = h - pad * 2f;
        float rad = Math.max(4f, r - pad);
        float topHalf = rw * 0.5f - rad;
        float arc = (float) (Math.PI * 0.5 * rad);
        float sideLen = rh - 2f * rad;
        float total = topHalf + arc + sideLen + arc + topHalf;
        float d = (float) (clamp01(t) * total);
        float cx = w * 0.5f;

        if (d <= topHalf) {
            out[0] = cx + side * d;
            out[1] = y0;
            return;
        }
        d -= topHalf;
        if (d <= arc) {
            double a = -Math.PI * 0.5 + (d / arc) * (Math.PI * 0.5);
            float ccx = side > 0 ? (x0 + rw - rad) : (x0 + rad);
            out[0] = ccx + side * (float) Math.cos(a) * rad;
            out[1] = y0 + rad + (float) Math.sin(a) * rad;
            return;
        }
        d -= arc;
        if (d <= sideLen) {
            out[0] = side > 0 ? (x0 + rw) : x0;
            out[1] = y0 + rad + d;
            return;
        }
        d -= sideLen;
        if (d <= arc) {
            double a = (d / arc) * (Math.PI * 0.5);
            float ccx = side > 0 ? (x0 + rw - rad) : (x0 + rad);
            out[0] = ccx + side * (float) Math.cos(a) * rad;
            out[1] = y0 + rh - rad + (float) Math.sin(a) * rad;
            return;
        }
        d -= arc;
        out[0] = (side > 0 ? (x0 + rw - rad) : (x0 + rad)) - side * d;
        out[1] = y0 + rh;
    }
}

package local.glint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PreviewView extends View {
        int breath=40;
        Map<String,String> stringValues=new LinkedHashMap<>();
        Map<String,Boolean> boolValues=new LinkedHashMap<>();
        int previewAppIndex, previewCount=3, camYOffset, camROffset, duration=80;
        private final android.graphics.Rect visibleBounds=new android.graphics.Rect();
        private final List<Drawable> cluster=new ArrayList<>(7);
        private final int[] previewBadges={11,2,3,1,5};
        private final PulseRenderer renderer = new PulseRenderer();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path screenClip = new Path();
        private final RectF screenRect = new RectF();
        private final SampleIconDrawable[] samplePool = {
            new SampleIconDrawable(0xFF07C160, 0), // WeChat green
            new SampleIconDrawable(0xFF3B82F6, 1), // Messages blue
            new SampleIconDrawable(0xFFF43F5E, 2), // Music crimson
            new SampleIconDrawable(0xFFF59E0B, 3), // Mail amber
            new SampleIconDrawable(0xFF8B5CF6, 4), // Calendar violet
            new SampleIconDrawable(0xFF0EA5E9, 5), // Pay sky
            new SampleIconDrawable(0xFFEC4899, 6)  // Note pink
        };
        private long startMs = SystemClock.uptimeMillis() - 1200L;

        PreviewView(Context context) {
            super(context);
        }

        void restart() {
            startMs = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            PulseRenderer.Metrics m = PulseRenderer.resolveMetrics(null, w, h, camYOffset, camROffset);

            canvas.save();
            screenRect.set(0, 0, w, h);
            screenClip.reset();
            screenClip.addRoundRect(screenRect, m.cornerR, m.cornerR, Path.Direction.CW);
            canvas.clipPath(screenClip);

            // Pure OLED black
            canvas.drawColor(Color.BLACK);

            long period=Math.max(30,duration)*100L;
            long elapsed = (SystemClock.uptimeMillis() - startMs) % period;
            double progress = elapsed / (double)period;

            String lightStyle = stringValues.getOrDefault(Settings.LIGHT_STYLE, Settings.LIGHT_POND);
            String colorMode = stringValues.getOrDefault(Settings.COLOR_MODE, Settings.COLOR_TINTED);
            String iconStyle = stringValues.getOrDefault(Settings.ICON_STYLE, Settings.ICON_CRYSTAL);
            String iconPos = stringValues.getOrDefault(Settings.ICON_POS, Settings.POS_GOLDEN);
            boolean showLight = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.PULSE, true));
            boolean showIcon = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.ICON, true));
            boolean multi = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.MULTI_ICON, true));

            SampleIconDrawable primary = samplePool[previewAppIndex % samplePool.length];
            int accentColor = primary.accentColor;

            if (showLight) {
                renderer.drawNotification(canvas,m,lightStyle,colorMode,accentColor,iconPos,
                        progress,period,breath*100L,boolValues.getOrDefault("ring_sync",true),stringValues.getOrDefault("light_gain","bright"));
            }

            if (showIcon) {
                cluster.clear();
                cluster.add(primary);
                for (int i = 0; i < samplePool.length && cluster.size() < previewCount; i++) {
                    if (i != previewAppIndex) cluster.add(samplePool[i]);
                }
                renderer.counts=previewBadges;
                renderer.layout=stringValues.getOrDefault("layout","sat");
                renderer.badges=stringValues.getOrDefault("badges","number");
                renderer.drawIconCluster(canvas, m, cluster, accentColor, multi,
                        iconStyle, lightStyle, iconPos, progress);
            }

            // Punch-hole camera dot
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF040406);
            canvas.drawCircle(m.camX, m.camY, m.camR, paint);
            if (!Settings.usesCutout(lightStyle)) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                paint.setColor(0x22FFFFFF);
                canvas.drawCircle(m.camX, m.camY, m.camR, paint);
            }
            canvas.restore();

            if(isShown() && getWindowVisibility()==VISIBLE && (showLight || showIcon) && getLocalVisibleRect(visibleBounds)) postInvalidateOnAnimation();
        }

    /** Crisp vector sample icon for the built-in SettingsActivity live preview. */
    private static final class SampleIconDrawable extends Drawable {
        final int accentColor;
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private int alpha = 255;

        SampleIconDrawable(int accentColor, int kind) {
            this.accentColor = accentColor;
            this.kind = kind;
        }

        @Override
        public void draw(Canvas canvas) {
            var b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            float s = Math.min(b.width(), b.height());
            int r = Color.red(accentColor), g = Color.green(accentColor), bl = Color.blue(accentColor);
            int topC = Color.argb(alpha, Math.min(255, r + 26), Math.min(255, g + 26), Math.min(255, bl + 26));
            int botC = Color.argb(alpha, Math.max(0, r - 22), Math.max(0, g - 22), Math.max(0, bl - 22));

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, topC, botC, Shader.TileMode.CLAMP));
            rf.set(b);
            canvas.drawRoundRect(rf, s * 0.24f, s * 0.24f, paint);
            paint.setShader(null);

            int fg = Color.argb(Math.round(alpha * 0.96f), 255, 255, 255);
            paint.setColor(fg);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            if (kind == 0) { // chat bubbles
                rf.set(cx - s * 0.36f, cy - s * 0.24f, cx + s * 0.08f, cy + s * 0.12f);
                canvas.drawOval(rf, paint);
                rf.set(cx - s * 0.02f, cy - s * 0.04f, cx + s * 0.34f, cy + s * 0.25f);
                canvas.drawOval(rf, paint);
            } else if (kind == 1) { // single bubble
                rf.set(cx - s * 0.28f, cy - s * 0.24f, cx + s * 0.28f, cy + s * 0.18f);
                canvas.drawOval(rf, paint);
                canvas.drawCircle(cx - s * 0.14f, cy + s * 0.22f, s * 0.07f, paint);
            } else if (kind == 2) { // music note
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.5f, s * 0.10f));
                canvas.drawLine(cx - s * 0.08f, cy + s * 0.16f, cx - s * 0.08f, cy - s * 0.22f, paint);
                canvas.drawLine(cx - s * 0.08f, cy - s * 0.22f, cx + s * 0.20f, cy - s * 0.27f, paint);
                canvas.drawLine(cx + s * 0.20f, cy - s * 0.27f, cx + s * 0.20f, cy + s * 0.08f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx - s * 0.15f, cy + s * 0.18f, s * 0.10f, paint);
                canvas.drawCircle(cx + s * 0.13f, cy + s * 0.10f, s * 0.10f, paint);
            } else if (kind == 3) { // mail
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.4f, s * 0.085f));
                rf.set(cx - s * 0.27f, cy - s * 0.18f, cx + s * 0.27f, cy + s * 0.18f);
                canvas.drawRoundRect(rf, s * 0.06f, s * 0.06f, paint);
                canvas.drawLine(rf.left + s * 0.04f, rf.top + s * 0.04f, cx, cy + s * 0.04f, paint);
                canvas.drawLine(cx, cy + s * 0.04f, rf.right - s * 0.04f, rf.top + s * 0.04f, paint);
            } else { // geometric dot / badge
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.4f, s * 0.09f));
                canvas.drawCircle(cx, cy, s * 0.22f, paint);
            }
        }

        @Override public void setAlpha(int alpha) { this.alpha = alpha; }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

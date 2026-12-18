package local.glint;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import static local.glint.LockscreenModule.field;

final class Pulse {
    private static final String WAVE = "com.miui.aod.widget.notification.";
    private static final ColorMatrixColorFilter WHITE = new ColorMatrixColorFilter(new float[]{
        0, 0, 1, 0, 0,
        0, 0, 1, 0, 0,
        0, 0, 1, 0, 0,
        0, 0, 0, 1, 0
    });

    private final WeakHashMap<Class<?>, Boolean> installed = new WeakHashMap<>();
    private final LockscreenModule module;
    private final SharedPreferences prefs;
    private final PulseRenderer renderer = new PulseRenderer();
    private final CenterIcon centerIcon;
    private final WeakHashMap<Object,Long> times = new WeakHashMap<>();
    private final WeakHashMap<Object,String> modes = new WeakHashMap<>();

    private WeakReference<Object> activeDoze = new WeakReference<>(null);
    private volatile boolean boosting, internalBrightness;
    private volatile int savedBrightness;

    Pulse(LockscreenModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
        this.centerIcon = new CenterIcon(prefs, renderer);
    }

    private synchronized void connect(ClassLoader loader, boolean system) throws ReflectiveOperationException {
        var view = loader.loadClass("com.miui.aod.widget.NotificationAnimationView");
        if (installed.put(view, true) != null) return;
        module.attempt("中央图标", () -> centerIcon.install(module, loader, system));
        module.attempt("微光动效", () -> animation(loader));
        if (system) module.attempt("息屏提亮", () -> boost(loader));
    }

    void install(ClassLoader loader, boolean system) throws ReflectiveOperationException {
        if (!system) {
            connect(loader, false);
            module.attempt("微光预览", () -> preview(loader));
            return;
        }
        var factory = loader.loadClass("com.android.systemui.shared.plugins.PluginInstance$PluginFactory");
        var app = field(factory, "pluginAppInfo");
        module.protect(factory.getDeclaredMethod("createClassLoader"), chain -> {
            Object result = chain.proceed();
            if (result instanceof ClassLoader plugin && app.get(chain.getThisObject()) instanceof ApplicationInfo info
                    && LockscreenModule.AOD.equals(info.packageName)) {
                module.attempt("息屏插件", () -> connect(plugin, true));
            }
            return result;
        });
    }

    private synchronized void animation(ClassLoader loader) throws ReflectiveOperationException {
        var blue = loader.loadClass(WAVE + "BlueWaveDrawer");
        var wave = blue.getSuperclass();
        var shader = field(wave, "mShaderDrawable");
        var first = field(wave, "mLastFrameTime");
        var frame = wave.getDeclaredMethod("onAnimationDraw", Canvas.class, long.class);
        var duration = wave.getDeclaredMethod("getDuration");
        var constructor = blue.getDeclaredConstructor(Context.class);

        module.protect(constructor, chain -> {
            Object result = chain.proceed();
            times.put(chain.getThisObject(),Timing.duration(prefs));
            modes.put(chain.getThisObject(),Timing.night(prefs));
            if (prefs.getBoolean(Settings.PULSE,true)&&shader.get(chain.getThisObject()) instanceof Drawable image) {
                image.mutate().setColorFilter(WHITE);
            }
            return result;
        });

        module.protect(frame, chain -> {
            if (!blue.isInstance(chain.getThisObject())) return chain.proceed();
            if (!prefs.getBoolean(Settings.PULSE, true)) return chain.proceed();

            long now = (long) chain.getArg(1);
            long start = first.getLong(chain.getThisObject());
            if (start < 0) {
                first.setLong(chain.getThisObject(), now);
                start = now;
            }
            long elapsed = now - start;
            long total=times.getOrDefault(chain.getThisObject(),8000L)*1000000L;
            String mode=modes.get(chain.getThisObject());
            boolean silent="ring".equals(mode)||"off".equals(mode);
            renderer.intensity=silent?0f:"dim".equals(mode)?.28f:1f;
            if(elapsed>=total||silent&&elapsed>100000000L) {
                // Let the ROM release its draw lock and invoke the end / repeat callback.
                return chain.proceed(new Object[]{chain.getArg(0), start + 4_801_000_000L});
            }
            if (chain.getArg(0) instanceof Canvas canvas) {
                double progress = Math.max(0.0, Math.min(1.0, elapsed / (double)total));
                String lightStyle = prefs.getString(Settings.LIGHT_STYLE, Settings.LIGHT_POND);
                String colorMode = prefs.getString(Settings.COLOR_MODE, Settings.COLOR_TINTED);
                String iconPos = prefs.getString(Settings.ICON_POS, Settings.POS_GOLDEN);
                View host = centerIcon.currentHost();
                int accent = centerIcon.currentAccent();
                int camYOff = prefs.getInt(Settings.CAM_Y_OFFSET, 0);
                int camROff = prefs.getInt(Settings.CAM_R_OFFSET, 0);
                PulseRenderer.Metrics metrics = PulseRenderer.resolveMetrics(
                        host, canvas.getWidth(), canvas.getHeight(), camYOff, camROff);
                if(!silent){
                    FeatureMeter.hit(FeatureMeter.LIGHT);
                    renderer.drawNotification(canvas,metrics,lightStyle,colorMode,accent,iconPos,
                            progress,total/1000000L,Timing.value(prefs,"breath",40,10,80)*100L,
                            prefs.getBoolean("ring_sync",true),prefs.getString("light_gain","bright"));
                }
            }
            return true;
        });

        module.protect(duration, chain -> {
            if (blue.isInstance(chain.getThisObject()) && prefs.getBoolean(Settings.PULSE, true)) {
                return times.getOrDefault(chain.getThisObject(),8000L);
            }
            return chain.proceed();
        });
    }

    private void boost(ClassLoader loader) throws ReflectiveOperationException {
        var dozeClass = loader.loadClass("com.miui.aod.doze.DozeService");
        var dreamUtils = loader.loadClass("com.miui.aod.utils.DreamServiceUtils");
        var animationView = loader.loadClass("com.miui.aod.widget.NotificationAnimationView");
        var blue = loader.loadClass(WAVE + "BlueWaveDrawer");
        var currentBrightness = field(dozeClass, "mCurrentBrightness");
        var screenState = field(dozeClass, "mScreenState");
        var drawerField = field(animationView, "mDrawer");
        var setBrightness = dozeClass.getDeclaredMethod("setDozeScreenBrightness", int.class);
        var getHigh = dreamUtils.getDeclaredMethod("getDefaultHighBrightness");

        module.protect(dozeClass.getDeclaredMethod("dreamingStarted", ViewGroup.class), chain -> {
            activeDoze = new WeakReference<>(chain.getThisObject());
            boosting = false;
            savedBrightness = 0;
            return chain.proceed();
        });
        module.protect(dozeClass.getDeclaredMethod("dreamingStopped"), chain -> {
            if (activeDoze.get() == chain.getThisObject()) {
                boosting = false;
                savedBrightness = 0;
                activeDoze.clear();
            }
            return chain.proceed();
        });
        module.protect(setBrightness, chain -> {
            activeDoze = new WeakReference<>(chain.getThisObject());
            if (!internalBrightness && boosting) {
                int high = (int) getHigh.invoke(null);
                int incoming = (int) chain.getArg(0);
                if (incoming > 0 && incoming != high) savedBrightness = incoming;
                return chain.proceed(new Object[]{high});
            }
            return chain.proceed();
        });
        module.protect(animationView.getDeclaredMethod("startAnimation"), chain -> {
            Object result = chain.proceed();
            if (!"normal".equals(Timing.night(prefs))||!prefs.getBoolean(Settings.AOD_BOOST, true)) return result;
            if (!prefs.getBoolean(Settings.PULSE, true) && !prefs.getBoolean(Settings.ICON, true)) return result;
            if (!blue.isInstance(drawerField.get(chain.getThisObject()))) return result;
            Object doze = activeDoze.get();
            if (doze == null) return result;
            int high = (int) getHigh.invoke(null);
            int current = currentBrightness.getInt(doze);
            if (current > 0 && current != high) savedBrightness = current;
            FeatureMeter.hit(FeatureMeter.BOOST); boosting = true;
            if (current != high) {
                internalBrightness = true;
                try { setBrightness.invoke(doze, high); }
                finally { internalBrightness = false; }
            }
            return result;
        });
        module.protect(animationView.getDeclaredMethod("stopAnimation"), chain -> {
            Object result = chain.proceed();
            if (!boosting) return result;
            boosting = false;
            Object doze = activeDoze.get();
            int restore = savedBrightness;
            savedBrightness = 0;
            if (doze != null && restore > 0 && screenState.getInt(doze) != 1) {
                internalBrightness = true;
                try { setBrightness.invoke(doze, restore); }
                finally { internalBrightness = false; }
            }
            return result;
        });
    }

    private void preview(ClassLoader loader) throws ReflectiveOperationException {
        var manager = loader.loadClass(WAVE + "NotificationStyleManager");
        var row = loader.loadClass("com.miui.aod.components.DrawableData");
        var holder = loader.loadClass("com.miui.aod.components.widget.NotificationAnimationSelectView$ColorHolder");
        var name = field(row, "mName");
        var icon = field(holder, "mIcon");
        module.protect(manager.getDeclaredMethod("getDrawableTitle", Context.class, row), chain -> {
            if (!"blue_wave".equals(name.get(chain.getArg(1)))) return chain.proceed();
            Context context = (Context) chain.getArg(0);
            return "zh".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage())
                    ? "微光" : "Glint";
        });
        module.protect(holder.getDeclaredMethod("bindDrawable", row, boolean.class), chain -> {
            Object result = chain.proceed();
            var image = (ImageView) icon.get(chain.getThisObject());
            if ("blue_wave".equals(name.get(chain.getArg(0)))) image.setColorFilter(WHITE);
            else if (image.getColorFilter() == WHITE) image.clearColorFilter();
            return result;
        });
        var provider = loader.loadClass("com.miui.aod.settings.SettingsProvider");
        module.protect(provider.getDeclaredMethod("getNotifyThumbnailBitmap", String.class), chain -> {
            Object result = chain.proceed();
            if (!"blue_wave".equals(chain.getArg(0)) || !(result instanceof Bitmap original)) return result;
            Bitmap input = original.getConfig() == Bitmap.Config.HARDWARE
                    ? original.copy(Bitmap.Config.ARGB_8888, false) : original;
            if (input == null) return result;
            Bitmap output = Bitmap.createBitmap(input.getWidth(), input.getHeight(), Bitmap.Config.ARGB_8888);
            output.setDensity(input.getDensity());
            Paint paint = new Paint();
            paint.setColorFilter(WHITE);
            new Canvas(output).drawBitmap(input, 0, 0, paint);
            return output;
        });
    }
}

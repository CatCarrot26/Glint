package local.glint;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import static local.glint.LockscreenModule.field;

/** Tracks active notification icons & dominant accent color, drawing adaptive fade-in/out clusters. */
final class CenterIcon {
    private static final long DEFAULT_DURATION_NS = 8_000_000_000L;

    private final SharedPreferences prefs;
    private final Delivery delivery;
    void cluster(View v,List<Drawable.ConstantState> states,int[] counts,boolean initial){
        renderer.counts=counts;
        if(initial){display(v,states);return;}
        if(host.get()!=v)return;
        var list=new ArrayList<Drawable>();
        for(var st:states)list.add(st.newDrawable(v.getResources()).mutate());
        attached=list;
    }
    private final PulseRenderer renderer;

    private WeakReference<View> host = new WeakReference<>(null);
    private List<Drawable> attached = List.of();
    private volatile int primaryAccent = PulseRenderer.DEFAULT_ACCENT;
    private long staleFrame;
    private long startFrame = -1L;
    private long durationNs = DEFAULT_DURATION_NS;

    private Drawable.ConstantState pendingIcon;
    private String pendingPkg;
    private long pendingAt;

    private Field frameTime, drawerField;
    private Method getDuration;
    private Field icon, packageName, postTime, foreground;

    CenterIcon(SharedPreferences prefs, PulseRenderer renderer) {
        this.prefs = prefs;
        this.renderer = renderer;delivery=new Delivery(prefs,this);
    }

    int currentAccent() {
        return primaryAccent;
    }

    View currentHost() {
        return host.get();
    }

    void install(LockscreenModule module, ClassLoader loader, boolean system)
            throws ReflectiveOperationException {
        var animation = loader.loadClass("com.miui.aod.widget.NotificationAnimationView");
        frameTime = field(animation, "mFrameTime");
        drawerField = field(animation, "mDrawer");
        getDuration = loader.loadClass("com.miui.aod.widget.NotificationAnimationView$AnimationDrawer")
                .getDeclaredMethod("getDuration");

        module.protect(animation.getDeclaredMethod("stopAnimation"), chain -> {
            if (host.get() == chain.getThisObject()) clear();
            return chain.proceed();
        });
        module.protect(animation.getDeclaredMethod("onDraw", Canvas.class), chain -> {
            Object result = chain.proceed();
            View view = (View) chain.getThisObject();
            List<Drawable> icons = attached;
            if (!icons.isEmpty() && host.get() == view && chain.getArg(0) instanceof Canvas canvas) {
                if (renderer.intensity>0 && prefs.getBoolean(Settings.ICON, true)) {
                    FeatureMeter.hit(FeatureMeter.ICON); draw(view, icons, canvas, !system);
                }
            }
            return result;
        });

        if (!system) {
            module.protect(animation.getDeclaredMethod("startAnimation"), chain -> {
                Object result = chain.proceed();
                View view = (View) chain.getThisObject();
                Object current = drawerField.get(view);
                if (current != null && current.getClass().getName().endsWith(".BlueWaveDrawer")) {
                    display(view, previewSamples(view.getContext()));
                }
                return result;
            });
            return;
        }

        var aod = loader.loadClass("com.miui.aod.AODView");
        var viewField = field(aod, "mAnimationView");
        var regular = field(aod, "mNotificationArray");
        var focus = field(aod, "mLastFocusNotifications");
        var running = field(animation, "mAnimationRunning");
        var controller = loader.loadClass("com.miui.aod.notification.NotificationController");
        var data = loader.loadClass(controller.getName() + "$NotificationData");
        icon = field(data, "mIconDrawable");
        packageName = field(data, "mPackageName");
        postTime = field(data, "mPostTime");
        foreground = field(data, "mIsForegroundService");

        module.attempt("通知接力",()->delivery.install(module,loader));
        module.protect(aod.getDeclaredMethod("showAnimate", String.class), chain -> {
            Object result = chain.proceed();
            Object owner = chain.getThisObject();
            Drawable.ConstantState fresh = pendingIcon;
            String freshPkg = pendingPkg;
            long freshAt = pendingAt;
            pendingIcon = null;
            pendingPkg = null;

            if (!(viewField.get(owner) instanceof View view) || !running.getBoolean(view)) return result;
            if(delivery.begin(owner,view))return result;
            renderer.counts=new int[0];
            String source = (String) chain.getArg(0);
            boolean useFresh = fresh != null && (SystemClock.elapsedRealtime() - freshAt <= 1500);
            List<Drawable.ConstantState> states = collectCluster(
                    regular.get(owner), focus.get(owner),
                    useFresh ? fresh : null,
                    useFresh && freshPkg != null ? freshPkg : source);
            if (display(view, states)) {
                module.info("息屏通知已绘制来源图标 (" + states.size() + ")");
            }
            return result;
        });

        module.attempt("通知来源识别", () -> {
            var wrap = loader.loadClass(controller.getName() + "$NotificationWrap");
            var previous = field(controller, "mLastNotificationWrap");
            var entries = field(wrap, "mNotifications");
            module.protect(controller.getDeclaredMethod("getChangeType", wrap), chain -> {
                Object result = chain.proceed();
                pendingIcon = null;
                pendingPkg = null;
                if ((int) result != 1 && (int) result != 3) return result;
                Object old = previous.get(chain.getThisObject());
                List<?> before = old == null ? List.of() : (List<?>) entries.get(old);
                List<?> now = (List<?>) entries.get(chain.getArg(0));
                long newest = Long.MIN_VALUE;
                for (Object item : now) {
                    if (foreground.getBoolean(item) || postTime.getLong(item) <= newest || before.contains(item)) {
                        continue;
                    }
                    newest = postTime.getLong(item);
                    pendingIcon = state(item);
                    pendingPkg = (String) packageName.get(item);
                }
                pendingAt = SystemClock.elapsedRealtime();
                return result;
            });
        });
    }

    private record Entry(String pkg, long time, Drawable.ConstantState state) {}

    private List<Drawable.ConstantState> collectCluster(Object regularItems, Object focusItems,
                                                        Drawable.ConstantState freshState, String primaryPkg)
            throws IllegalAccessException {
        LinkedHashMap<String, Entry> byPkg = new LinkedHashMap<>();
        gather(regularItems, byPkg);
        gather(focusItems, byPkg);

        List<Entry> sorted = new ArrayList<>(byPkg.values());
        sorted.sort(Comparator.comparingLong(Entry::time).reversed());

        List<Drawable.ConstantState> ordered = new ArrayList<>();
        if (freshState != null) {
            ordered.add(freshState);
        } else if (primaryPkg != null) {
            Entry match = byPkg.get(primaryPkg);
            if (match != null) ordered.add(match.state());
        }
        for (Entry e : sorted) {
            if (primaryPkg != null && primaryPkg.equals(e.pkg()) && !ordered.isEmpty()) continue;
            ordered.add(e.state());
            if (ordered.size() >= 12) break;
        }
        return ordered;
    }

    private void gather(Object items, LinkedHashMap<String, Entry> byPkg) throws IllegalAccessException {
        if (!(items instanceof List<?> list)) return;
        for (Object item : list) {
            if (foreground.getBoolean(item)) continue;
            Drawable.ConstantState st = state(item);
            if (st == null) continue;
            String pkg = (String) packageName.get(item);
            if (pkg == null) pkg = "unknown_" + System.identityHashCode(item);
            long time = postTime.getLong(item);
            Entry prev = byPkg.get(pkg);
            if (prev == null || time > prev.time()) {
                byPkg.put(pkg, new Entry(pkg, time, st));
            }
        }
    }

    private List<Drawable.ConstantState> previewSamples(Context context) {
        List<Drawable.ConstantState> out = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        Drawable own = context.getApplicationInfo().loadIcon(pm);
        if (own != null && own.getConstantState() != null) out.add(own.getConstantState());
        String[] extras = {"com.android.mms", "com.android.calendar", "com.android.settings"};
        for (String pkg : extras) {
            try {
                Drawable d = pm.getApplicationIcon(pkg);
                if (d != null && d.getConstantState() != null) out.add(d.getConstantState());
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            }
            if (out.size() >= 3) break;
        }
        return out;
    }

    private Drawable.ConstantState state(Object item) throws IllegalAccessException {
        return icon.get(item) instanceof Drawable image ? image.getConstantState() : null;
    }

    private void clear() {
        attached = List.of();
        startFrame = -1L;
        staleFrame = 0L;
        host.clear();
    }

    private boolean display(View view, List<Drawable.ConstantState> states) {
        clear();
        host = new WeakReference<>(view);
        if (states == null || states.isEmpty()) {
            primaryAccent = PulseRenderer.DEFAULT_ACCENT;
            return false;
        }
        List<Drawable> drawables = new ArrayList<>(states.size());
        for (Drawable.ConstantState st : states) {
            if (st != null) drawables.add(st.newDrawable(view.getResources()).mutate());
        }
        if (drawables.isEmpty()) {
            primaryAccent = PulseRenderer.DEFAULT_ACCENT;
            return false;
        }
        attached = drawables;
        primaryAccent = PulseRenderer.extractAccent(drawables.get(0));
        durationNs = resolveDurationNs(view);
        try {
            staleFrame = frameTime.getLong(view);
        } catch (ReflectiveOperationException ignored) {
            staleFrame = 0L;
        }
        startFrame = -1L;
        view.invalidate();
        return true;
    }

    private long resolveDurationNs(View view) {
        try {
            Object drawer = drawerField.get(view);
            if (drawer != null && getDuration.invoke(drawer) instanceof Long ms && ms > 0) {
                return ms * 1_000_000L;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return DEFAULT_DURATION_NS;
    }

    private void draw(View view, List<Drawable> icons, Canvas canvas, boolean repeat)
            throws IllegalAccessException {
        long now = frameTime.getLong(view);
        if (now <= 0 || now == staleFrame) return;
        if (startFrame < 0) startFrame = now;
        long elapsed = Math.max(0L, now - startFrame);
        long total = durationNs > 0 ? durationNs : DEFAULT_DURATION_NS;
        if (repeat) {
            elapsed %= total;
        } else if (elapsed >= total) {
            return;
        }
        double progress = (double) elapsed / (double) total;
        int camYOff = prefs.getInt(Settings.CAM_Y_OFFSET, 0);
        int camROff = prefs.getInt(Settings.CAM_R_OFFSET, 0);
        PulseRenderer.Metrics metrics = PulseRenderer.resolveMetrics(
                view, view.getWidth(), view.getHeight(), camYOff, camROff);
        boolean multi = prefs.getBoolean(Settings.MULTI_ICON, true);
        String iconStyle = prefs.getString(Settings.ICON_STYLE, Settings.ICON_CRYSTAL);
        String lightStyle = prefs.getString(Settings.LIGHT_STYLE, Settings.LIGHT_POND);
        String iconPos = prefs.getString(Settings.ICON_POS, Settings.POS_GOLDEN);
        renderer.layout=prefs.getString("layout","sat");renderer.badges=prefs.getString("badges","number");
        renderer.drawIconCluster(canvas, metrics, icons, primaryAccent, multi, iconStyle, lightStyle, iconPos, progress);
    }
}

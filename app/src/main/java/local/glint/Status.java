package local.glint;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import io.github.libxposed.api.XposedInterface.Hooker;
import static local.glint.LockscreenModule.field;

final class Status {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SceneState scene = new SceneState();
    private final ThreadLocal<Boolean> lockTint = new ThreadLocal<>();
    private volatile WeakReference<Object> primary = new WeakReference<>(null);
    private Method tint;
    private boolean queued;
    private boolean last;

    void install(LockscreenModule module,ClassLoader loader) throws ReflectiveOperationException {
        var dispatcher = loader.loadClass("com.android.systemui.statusbar.phone.DarkIconDispatcherImpl");
        var receiver = loader.loadClass("com.android.systemui.plugins.DarkIconDispatcher$DarkReceiver");
        var observer = loader.loadClass("com.miui.systemui.functions.MiuiTopActivityObserver");
        var keyguard = loader.loadClass("com.android.systemui.statusbar.policy.KeyguardStateControllerImpl");
        var bar = loader.loadClass("com.android.systemui.statusbar.phone.MiuiKeyguardStatusBarView");
        var state = field(observer,"mState");
        var top = field(loader.loadClass(observer.getName()+"$TaskInfoState"),"topActivity");
        var showing = field(keyguard,"mShowing");
        var light = field(bar,"mLightLockScreenWallpaper");
        DispatchFrame.validate(dispatcher);
        tint = dispatcher.getDeclaredMethod("applyIconTint");
        tint.setAccessible(true);
        Hooker desktop = chain -> {
            if (chain.getThisObject() != primary.get() || !scene.forceDesktop(0)) return chain.proceed();
            try (var frame = DispatchFrame.open(chain.getThisObject())) {
                return chain.proceed();
            }
        };
        for (var constructor : dispatcher.getDeclaredConstructors()) {
            if (constructor.getParameterCount()==0 || constructor.getParameterTypes()[0]!=int.class) continue;
            module.protect(constructor, chain -> {
                Object result = chain.proceed();
                if ((int)chain.getArg(0)==0) {
                    primary = new WeakReference<>(chain.getThisObject());
                    refresh(true);
                }
                return result;
            });
        }
        module.protect(tint,desktop);
        for (String name : new String[]{"addDarkReceiver","applyDark","reapply"})
            module.protect(dispatcher.getDeclaredMethod(name,receiver),desktop);
        for (String name : new String[]{"getLightModeIconColorSingleTone","getDarkModeIconColorSingleTone"})
            module.protect(dispatcher.getDeclaredMethod(name), chain -> {
                if (chain.getThisObject()==primary.get() && (scene.forceDesktop(0) || lockTint.get()!=null)) return -1;
                return chain.proceed();
            });
        Hooker track = chain -> {
            Object result = chain.proceed();
            Object current = state.get(chain.getThisObject());
            ComponentName activity = current == null ? null : (ComponentName)top.get(current);
            scene.setTop(activity == null ? null : activity.getPackageName(),activity == null ? null : activity.getClassName());
            refresh(false);
            return result;
        };
        for (var constructor : observer.getDeclaredConstructors()) module.protect(constructor,track);
        module.protect(observer.getDeclaredMethod("updateTopActivity",boolean.class,ActivityManager.RunningTaskInfo.class),track);
        Hooker lock = chain -> {
            Object result = chain.proceed();
            scene.setLocked(showing.getBoolean(chain.getThisObject()));
            refresh(false);
            return result;
        };
        for (var constructor : keyguard.getDeclaredConstructors()) module.protect(constructor,lock);
        module.protect(keyguard.getDeclaredMethod("notifyKeyguardState",boolean.class,boolean.class),lock);
        module.protect(bar.getDeclaredMethod("updateIconsAndTextColors"),chain -> {
            View view = (View)chain.getThisObject();
            if (view.getDisplay()!=null && view.getDisplay().getDisplayId()!=0) return chain.proceed();
            boolean saved = light.getBoolean(view);
            Boolean previous = lockTint.get();
            light.setBoolean(view,false);
            lockTint.set(true);
            try { return chain.proceed(); }
            finally {
                if (previous==null) lockTint.remove(); else lockTint.set(previous);
                light.setBoolean(view,saved);
            }
        });
    }

    private synchronized void refresh(boolean force) {
        if (queued || (!force && last==scene.forceDesktop(0))) return;
        queued = true;
        FeatureMeter.hit(FeatureMeter.TINT); main.post(this::apply);
    }

    private void apply() {
        synchronized (this) {
            queued = false;
            last = scene.forceDesktop(0);
        }
        Object owner = primary.get();
        if (owner == null) return;
        try { tint.invoke(owner); }
        catch (ReflectiveOperationException | RuntimeException e) { android.util.Log.w("Glint","状态栏刷新失败",e); }
    }
}

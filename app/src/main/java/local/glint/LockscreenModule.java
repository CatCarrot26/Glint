package local.glint;

import android.os.Process;
import android.util.Log;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.util.List;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.*;

public final class LockscreenModule extends XposedModule {
    static final String SYSTEM_UI = "com.android.systemui";
    static final String AOD = "com.miui.aod";
    private String process;
    private boolean initialized;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        if (!param.isSystemServer() && Process.myUid() / 100000 == 0) process = param.getProcessName();
    }

    @Override public synchronized void onPackageReady(PackageReadyParam param) {
        if (initialized || process == null || !param.isFirstPackage()) return;
        boolean system = SYSTEM_UI.equals(process) && SYSTEM_UI.equals(param.getPackageName());
        boolean editor = (AOD + ":keyguardeditor").equals(process);
        if (!system && !(AOD.equals(param.getPackageName()) && (editor || AOD.equals(process)))) return;
        initialized = true;
        ClassLoader loader = param.getClassLoader();
        try {
            var prefs = getRemotePreferences(Settings.GROUP);
            if (system) {
                attempt("功耗计数", () -> FeatureMeter.install(this));
                if (prefs.getBoolean(Settings.STATUS, true)) attempt("状态栏", () -> new Status().install(this, loader));
                if (prefs.getBoolean(Settings.GLASS, true)) attempt("白玻璃", () -> new Glass().install(this, loader));
                if (prefs.getBoolean(Settings.HIDE_ICON, true)) attempt("指纹图标", () -> FingerprintIcon.install(this, loader));
                if (prefs.getBoolean(Settings.STACK_SINK, true)) attempt("通知下沉", () -> StackSink.install(this, loader));
            } else if (prefs.getBoolean(Settings.HISTORY, true)) {
                attempt("壁纸组", () -> {
                    var oldest = loader.loadClass("com.miui.keyguard.editor.data.db.TemplateHistoryDao_Impl")
                            .getDeclaredMethod("getOldestHistory", int.class);
                    if (oldest.getReturnType() != List.class) throw new NoSuchMethodException("history");
                    protect(oldest, chain -> (int) chain.getArg(0) > 0 ? List.of() : chain.proceed());
                });
            }
            if (!editor) {
                attempt("息屏动画", () -> new Pulse(this, prefs).install(loader, system));
            }
        } catch (RuntimeException | LinkageError e) {
            warn("读取配置失败", e);
        }
    }

    interface Setup { void run() throws ReflectiveOperationException; }

    void attempt(String name, Setup setup) {
        try {
            setup.run();
            info(process + " · " + name);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warn(name + " 不可用", error);
        }
    }

    void protect(Executable target, Hooker hooker) {
        hook(target).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(hooker);
    }

    static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    void info(String message) { log(Log.INFO, "Glint", message); }
    void warn(String message, Throwable error) { log(Log.WARN, "Glint", message, error); }
}

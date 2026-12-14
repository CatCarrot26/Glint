package local.glint;


import java.lang.reflect.Method;


import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.Hooker;

final class StackSink {
    private static final String LOCK_Y_LAMBDA =
            "com.android.keyguard.panel.KeyguardPanelViewController$nsslLockYPosition_delegate$lambda$";
    private static final String STACK =
            "com.android.systemui.statusbar.notification.stack.";
    private static final String MAX_NOTIFICATIONS = STACK
            + "ui.viewmodel.SharedNotificationContainerViewModel"
            + "$getMaxNotifications$$inlined$combineTransform$1$2";
    private static final String EXTRA_SHELF = STACK
            + "domain.interactor.SharedNotificationContainerInteractor$useExtraShelfSpace$1";
    private static final String KEYGUARD_SETTINGS = "com.miui.keyguard.KeyguardCommonSettingObserver";

    private final LockscreenModule module;
    private final ClassLoader loader;
    private final ThreadLocal<Boolean> calculatingMax = new ThreadLocal<>();

    private StackSink(LockscreenModule module, ClassLoader loader) {
        this.module = module;
        this.loader = loader;
    }

    static void install(LockscreenModule module, ClassLoader loader)
            throws ReflectiveOperationException {
        StackSink sink = new StackSink(module, loader);
        sink.installMaxNotifications();
        sink.installExtraShelf();
        sink.installLockPosition();
    }

    private void installMaxNotifications() {
        try {
            Method calculate = find(MAX_NOTIFICATIONS).getDeclaredMethod("invokeSuspend", Object.class);
            Method setting = find(KEYGUARD_SETTINGS).getDeclaredMethod("getFingerApplyForKeyguard");
            if (calculate.getReturnType() != Object.class
                    || (setting.getReturnType() != boolean.class && setting.getReturnType() != Boolean.class)) {
                throw new NoSuchMethodException("锁屏通知数量计算方法签名不匹配");
            }
            var settingHook = module.hook(setting).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.TRUE.equals(calculatingMax.get())
                            ? Boolean.FALSE : chain.proceed());
            try {
                install(calculate, chain -> {
                    FeatureMeter.hit(FeatureMeter.STACK); Boolean previous = calculatingMax.get();
                    calculatingMax.set(Boolean.TRUE);
                    try {
                        return chain.proceed();
                    } finally {
                        if (previous == null) {
                            calculatingMax.remove();
                        } else {
                            calculatingMax.set(previous);
                        }
                    }
                });
            } catch (RuntimeException | LinkageError error) {
                settingHook.unhook();
                throw error;
            }
            module.info("已注册锁屏堆叠通知数量计算 Hook");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            module.warn("当前 ROM 的锁屏通知数量计算路径不可用", error);
        }
    }

    private void installExtraShelf() {
        try {
            Method extraShelf = find(EXTRA_SHELF).getDeclaredMethod("invokeSuspend", Object.class);
            if (extraShelf.getReturnType() != Object.class) {
                throw new NoSuchMethodException("锁屏通知额外预留空间方法签名不匹配");
            }
            install(extraShelf, chain -> Boolean.FALSE);
            module.info("已注册锁屏通知额外预留空间 Hook");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            module.warn("当前 ROM 的锁屏通知额外预留空间路径不可用", error);
        }
    }

    private void installLockPosition() throws ReflectiveOperationException {
        Class<?> position = find(LOCK_Y_LAMBDA + "102$$inlined$combine$1$3");
        Method invoke = position.getDeclaredMethod("invoke", Object.class, Object.class, Object.class);
        install(invoke, chain -> {
            if (!(chain.getArg(1) instanceof Object[] values) || values.length != 7
                    || !Boolean.TRUE.equals(values[5]) || !Boolean.TRUE.equals(values[6])
                    || !(values[0] instanceof Number) || !(values[4] instanceof Integer)) {
                return chain.proceed();
            }
            Object[] copy = values.clone();
            copy[6] = Boolean.FALSE;
            return chain.proceed(new Object[]{chain.getArg(0), copy, chain.getArg(2)});
        });
        module.info("已注册通知位置");
    }

    private void install(Method method, Hooker hooker) {
        module.hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(hooker);
    }

    private Class<?> find(String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

}

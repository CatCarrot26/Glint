package local.glint;


import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;


/* loaded from: classes.dex */
public final class DispatchFrame implements AutoCloseable {
    private Accessor accessor;
    private boolean closed;
    private final ThreadPool owner;
    private int savedContrastTint;
    private float savedDarkIntensity;
    private int savedDarkSingle;
    private int savedIconTint;
    private int savedLightSingle;
    private boolean savedUseTint;
    private Object target;
    private static final ConcurrentHashMap<Class<?>, Accessor> CACHE = new ConcurrentHashMap<>();
    private static final ThreadLocal<ThreadPool> POOL = ThreadLocal.withInitial(ThreadPool::new);

    private static final class Accessor {
        final Field contrastTint;
        final Field darkIntensity;
        final Field darkSingleTone;
        final Field iconTint;
        final Field lightContrastColor;
        final Field lightSingleTone;
        final Field useTint;

        Accessor(Class<?> cls) throws ReflectiveOperationException {
            this.darkIntensity = typedField(cls, "mDarkIntensity", Float.TYPE);
            this.iconTint = typedField(cls, "mIconTint", Integer.TYPE);
            this.lightSingleTone = typedField(cls, "mLightModeIconColorSingleTone", Integer.TYPE);
            this.darkSingleTone = typedField(cls, "mDarkModeIconColorSingleTone", Integer.TYPE);
            this.contrastTint = typedField(cls, "mContrastTint", Integer.TYPE);
            this.useTint = typedField(cls, "mUseTint", Boolean.TYPE);
            this.lightContrastColor = typedField(cls, "mLightModeContrastColor", Integer.TYPE);
        }

        private static Field typedField(Class<?> cls, String str, Class<?> cls2) throws ReflectiveOperationException {
            Field declaredField = cls.getDeclaredField(str);
            if (declaredField.getType() != cls2) {
                throw new NoSuchFieldException(str + " type mismatch");
            }
            declaredField.setAccessible(true);
            return declaredField;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    static final class ThreadPool {
        int depth;
        final DispatchFrame[] slots = new DispatchFrame[4];

        ThreadPool() {
            int i = 0;
            while (true) {
                DispatchFrame[] dispatchFrameArr = this.slots;
                if (i >= dispatchFrameArr.length) {
                    return;
                }
                dispatchFrameArr[i] = new DispatchFrame(this);
                i++;
            }
        }

        DispatchFrame acquire() {
            int i = this.depth;
            this.depth = i + 1;
            DispatchFrame[] dispatchFrameArr = this.slots;
            return i < dispatchFrameArr.length ? dispatchFrameArr[i] : new DispatchFrame(this);
        }

        void release() {
            int i = this.depth;
            if (i > 0) {
                this.depth = i - 1;
            }
        }
    }

    private DispatchFrame(ThreadPool threadPool) {
        this.closed = true;
        this.owner = threadPool;
    }

    public static void validate(Class<?> cls) throws ReflectiveOperationException {
        ConcurrentHashMap<Class<?>, Accessor> concurrentHashMap = CACHE;
        if (concurrentHashMap.containsKey(cls)) {
            return;
        }
        concurrentHashMap.putIfAbsent(cls, new Accessor(cls));
    }

    private static Accessor accessorFor(Class<?> cls) throws ReflectiveOperationException {
        ConcurrentHashMap<Class<?>, Accessor> concurrentHashMap = CACHE;
        Accessor accessor = concurrentHashMap.get(cls);
        if (accessor != null) {
            return accessor;
        }
        Accessor accessor2 = new Accessor(cls);
        Accessor accessorPutIfAbsent = concurrentHashMap.putIfAbsent(cls, accessor2);
        return accessorPutIfAbsent != null ? accessorPutIfAbsent : accessor2;
    }

    public static DispatchFrame open(Object obj) throws Exception {
        Accessor accessorAccessorFor = accessorFor(obj.getClass());
        DispatchFrame dispatchFrameAcquire = POOL.get().acquire();
        try {
            dispatchFrameAcquire.bind(obj, accessorAccessorFor);
        } catch (IllegalAccessException | RuntimeException error) {
            dispatchFrameAcquire.target = null;
            dispatchFrameAcquire.accessor = null;
            dispatchFrameAcquire.owner.release();
            throw error;
        }
        try {
            int i = accessorAccessorFor.lightContrastColor.getInt(obj);
            accessorAccessorFor.darkIntensity.setFloat(obj, 0.0f);
            accessorAccessorFor.iconTint.setInt(obj, -1);
            accessorAccessorFor.lightSingleTone.setInt(obj, -1);
            accessorAccessorFor.darkSingleTone.setInt(obj, -1);
            accessorAccessorFor.contrastTint.setInt(obj, i);
            accessorAccessorFor.useTint.setBoolean(obj, true);
            return dispatchFrameAcquire;
        } catch (ReflectiveOperationException | RuntimeException e) {
            try {
                dispatchFrameAcquire.close();
            } catch (Exception e2) {
                e.addSuppressed(e2);
            }
            throw e;
        }
    }

    private void bind(Object obj, Accessor accessor) throws IllegalAccessException {
        this.target = obj;
        this.accessor = accessor;
        this.savedDarkIntensity = accessor.darkIntensity.getFloat(obj);
        this.savedIconTint = accessor.iconTint.getInt(obj);
        this.savedLightSingle = accessor.lightSingleTone.getInt(obj);
        this.savedDarkSingle = accessor.darkSingleTone.getInt(obj);
        this.savedContrastTint = accessor.contrastTint.getInt(obj);
        this.savedUseTint = accessor.useTint.getBoolean(obj);
        this.closed = false;
    }

    @Override // java.lang.AutoCloseable
    public void close() throws ReflectiveOperationException {
        if (this.closed) {
            return;
        }
        this.closed = true;
        Object obj = this.target;
        Accessor accessor = this.accessor;
        IllegalAccessException illegalAccessExceptionChain = null;
        this.target = null;
        this.accessor = null;
        try {
            try {
                accessor.darkIntensity.setFloat(obj, this.savedDarkIntensity);
            } catch (IllegalAccessException e) {
                illegalAccessExceptionChain = chain(null, e);
            }
            try {
                accessor.iconTint.setInt(obj, this.savedIconTint);
            } catch (IllegalAccessException e2) {
                illegalAccessExceptionChain = chain(illegalAccessExceptionChain, e2);
            }
            try {
                accessor.lightSingleTone.setInt(obj, this.savedLightSingle);
            } catch (IllegalAccessException e3) {
                illegalAccessExceptionChain = chain(illegalAccessExceptionChain, e3);
            }
            try {
                accessor.darkSingleTone.setInt(obj, this.savedDarkSingle);
            } catch (IllegalAccessException e4) {
                illegalAccessExceptionChain = chain(illegalAccessExceptionChain, e4);
            }
            try {
                accessor.contrastTint.setInt(obj, this.savedContrastTint);
            } catch (IllegalAccessException e5) {
                illegalAccessExceptionChain = chain(illegalAccessExceptionChain, e5);
            }
            try {
                accessor.useTint.setBoolean(obj, this.savedUseTint);
            } catch (IllegalAccessException e6) {
                illegalAccessExceptionChain = chain(illegalAccessExceptionChain, e6);
            }
            if (illegalAccessExceptionChain != null) {
                throw illegalAccessExceptionChain;
            }
        } finally {
            this.owner.release();
        }
    }

    private static IllegalAccessException chain(IllegalAccessException illegalAccessException, IllegalAccessException illegalAccessException2) {
        if (illegalAccessException == null) {
            return illegalAccessException2;
        }
        illegalAccessException.addSuppressed(illegalAccessException2);
        return illegalAccessException;
    }
}

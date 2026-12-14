package local.glint;

import android.graphics.Bitmap;

final class FingerprintIcon {
    static void install(LockscreenModule module,ClassLoader loader) throws ReflectiveOperationException {
        Class<?> animation = loader.loadClass("com.miui.keyguard.biometrics.fod.MiuiGxzwFrameAnimation");
        var context = LockscreenModule.field(animation, "mContext");
        var ids = new java.util.concurrent.atomic.AtomicReference<int[]>();
        module.protect(animation.getDeclaredMethod("decodeBitmap",Object.class,boolean.class), chain -> {
            Object result = chain.proceed();
            if (!(chain.getArg(0) instanceof Integer id) || id == 0) return result;
            int[] icons = ids.get();
            if (icons == null) {
                var resources = ((android.content.Context)context.get(chain.getThisObject())).getResources();
                icons = new int[]{
                    resources.getIdentifier("finger_circle_image_normal","drawable",LockscreenModule.SYSTEM_UI),
                    resources.getIdentifier("finger_circle_image_light","drawable",LockscreenModule.SYSTEM_UI),
                    resources.getIdentifier("finger_circle_image_aod","drawable",LockscreenModule.SYSTEM_UI)
                };
                ids.set(icons);
                module.info("指纹资源 " + java.util.Arrays.toString(icons));
            }
            if ((id == icons[0] || id == icons[1] || id == icons[2])
                    && result instanceof Bitmap image && !image.isRecycled()) {
                FeatureMeter.hit(FeatureMeter.FINGER); if (image.isMutable() && image.hasAlpha()) {
                    image.eraseColor(0);
                } else {
                    Bitmap blank = Bitmap.createBitmap(image.getWidth(),image.getHeight(),Bitmap.Config.ARGB_8888);
                    blank.setDensity(image.getDensity());
                    return blank;
                }
            }
            return result;
        });
    }
}

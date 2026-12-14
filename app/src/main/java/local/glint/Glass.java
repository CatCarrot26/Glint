package local.glint;

import android.app.Application;
import android.app.WallpaperColors;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import static local.glint.LockscreenModule.field;

final class Glass {
    private static final String[] CORE = {"status_bar_rect","clock_style_rect","bottom_icon_rect",
        "clock_palette_region","status_bar_rect_landscape","clock_style_rect_landscape","bottom_icon_rect_landscape"};
    private static final String[] EXTRA = {"magazine_script_rect","magazine_script_rect_landscape","oversize_capsule_rect"};
    private volatile WeakReference<Object> owner = new WeakReference<>(null);

    static Map<?,?> adjust(Map<?,?> map) {
        HashMap<Object,Object> copy = null;
        for (String[] keys : REGIONS) {
            for (String key : keys) {
                if (!(map.get(key) instanceof Integer value) || value==1 || (keys==EXTRA && value<0)) continue;
                if (copy==null) copy=new HashMap<>(map);
                copy.put(key,1);
            }
        }
        return copy==null ? map : copy;
    }
    private static final String[][] REGIONS = {CORE,EXTRA};

    @SuppressWarnings("unchecked")
    void install(LockscreenModule module,ClassLoader loader) throws ReflectiveOperationException {
        var manager = loader.loadClass("com.android.keyguard.wallpaper.MiuiKeyguardWallPaperManager");
        var callback = field(manager,"wallpaperCallback").getType();
        var wallpaper = loader.loadClass("com.miui.miwallpaper.MiuiWallpaperManager");
        var depths = field(manager,"mPartDeepMap");
        var status = field(manager,"mStatusBarIsDeep");
        var clock = field(manager,"mClockStyleIsDeep");
        var bottom = field(manager,"mBottomIconIsDeep");
        var light = optional(manager,"mIsLightLockWallpaper");
        var bottomState = optional(manager,"mBottomIconRectDeepState");
        var script = optional(manager,"mMagazineScriptIsDeep");
        var update = manager.getDeclaredMethod("updateColorAndDeep",boolean.class);
        update.setAccessible(true);
        module.protect(update,chain -> {
            FeatureMeter.hit(FeatureMeter.GLASS); Object current=chain.getThisObject();
            if (owner.get()!=current) owner=new WeakReference<>(current);
            if (depths.get(current) instanceof Map<?,?> map) {
                var adjusted=adjust(map);
                if (adjusted!=map) ((Map<Object,Object>)map).putAll(adjusted);
            }
            Object result=chain.proceed();
            status.setBoolean(current,true);
            clock.setBoolean(current,true);
            bottom.setBoolean(current,true);
            if (bottomState!=null) bottomState.setInt(current,1);
            if (light!=null) light.setBoolean(current,false);
            if (script!=null && depths.get(current) instanceof Map<?,?> map
                    && map.get("magazine_script_rect") instanceof Integer value && value>=0)
                script.setBoolean(current,true);
            return result;
        });
        module.protect(wallpaper.getDeclaredMethod("getMiuiLockPartWallpaperIsDeep",int.class,Map.class),chain -> {
            Object result=chain.proceed();
            return (int)chain.getArg(0)==2 && result instanceof Map<?,?> map ? adjust(map) : result;
        });
        module.protect(callback.getDeclaredMethod("onPartColorComputeComplete",int.class,Map.class,Map.class),chain -> {
            if ((int)chain.getArg(0)==2 && chain.getArg(2) instanceof Map<?,?> map) {
                var adjusted=adjust(map);
                if (adjusted!=map) return chain.proceed(new Object[]{2,chain.getArg(1),adjusted});
            }
            return chain.proceed();
        });
        if (light!=null) module.attempt("壁纸明暗",()->{
            for (Field outer:callback.getDeclaredFields()) {
                if (outer.getType()!=manager) continue;
                outer.setAccessible(true);
                module.protect(callback.getDeclaredMethod("onWallpaperChanged",WallpaperColors.class,String.class,int.class),chain->{
                    Object result=chain.proceed();
                    Object instance=outer.get(chain.getThisObject());
                    if (instance!=null && ((int)chain.getArg(2)&2)!=0) light.setBoolean(instance,false);
                    return result;
                });
                break;
            }
        });
        module.attempt("时钟配色",()->{
            var colors=field(manager,"mColorMap");
            var palette=loader.loadClass("com.miui.clock.allInOne.AllInOneColor");
            var style=loader.loadClass("com.miui.clock.module.ClockStyleInfo");
            module.protect(palette.getDeclaredMethod("processingClockPalette",style,int.class,boolean.class,Map.class),chain->{
                Object source=chain.getArg(3);
                Object current=owner.get();
                if (source==null && current!=null && colors.get(current) instanceof Map<?,?> map
                        && map.get("clock_style_rect") instanceof Map<?,?> region) source=region;
                if (Boolean.FALSE.equals(chain.getArg(2)) && source==chain.getArg(3)) return chain.proceed();
                return chain.proceed(new Object[]{chain.getArg(0),chain.getArg(1),false,source});
            });
        });
        module.attempt("锁屏模板监听",()->{
            Handler main=new Handler(Looper.getMainLooper());
            Runnable sync=()->{
                Object current=owner.get();
                if (current==null) return;
                try { update.invoke(current,false); }
                catch (ReflectiveOperationException | RuntimeException e) { module.warn("模板刷新失败",e); }
            };
            module.protect(Application.class.getDeclaredMethod("attach",Context.class),chain->{
                Object result=chain.proceed();
                Context context=(Context)chain.getArg(0);
                if (LockscreenModule.SYSTEM_UI.equals(context.getPackageName())) {
                    var uri=android.provider.Settings.Secure.getUriFor("constant_template_editor_info");
                    context.getContentResolver().registerContentObserver(uri,false,new ContentObserver(main){
                        @Override public void onChange(boolean self) {
                            main.removeCallbacks(sync);
                            main.postDelayed(sync,150);
                        }
                    });
                }
                return result;
            });
        });
    }

    private static Field optional(Class<?> type,String name) {
        try { return field(type,name); }
        catch (NoSuchFieldException ignored) { return null; }
    }
}

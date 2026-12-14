package local.glint;

import android.app.Notification;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import static local.glint.LockscreenModule.field;

final class Delivery {
    private final SharedPreferences prefs;
    private final CenterIcon icons;
    private final Relay queue=new Relay();
    private final Halo halo=new Halo();
    private final Map<String,BadgeSource.Value> numbers=Collections.synchronizedMap(new LinkedHashMap<>(){
        protected boolean removeEldestEntry(Map.Entry<String,BadgeSource.Value> e){return size()>128;}
    });
    private record Item(String pkg,long time,Drawable.ConstantState image,int count){}
    private Map<String,Item> items=new LinkedHashMap<>();
    private final Set<String> candidates=new LinkedHashSet<>();
    private WeakReference<View> owner=new WeakReference<>(null);
    private Field view,host,last,attached,key,pkg,post,fg,drawable,clone,listener,end,started,drawer;
    private Method schedule,dozing,selected,save,suppressed,stop;
    private Class<?> blue;
    private String launching;
    private boolean ready,held;
    private LockscreenModule log;
    private static final String ROOT="com.miui.aod.";
    Delivery(SharedPreferences p,CenterIcon icons){prefs=p;this.icons=icons;}

    void install(LockscreenModule mod,ClassLoader l)throws ReflectiveOperationException{
        log=mod;
        Class<?> a=l.loadClass(ROOT+"AODView"),h=l.loadClass(ROOT+"DozeHost"),
            v=l.loadClass(ROOT+"widget.NotificationAnimationView"),u=l.loadClass(ROOT+"Utils"),
            ctrl=l.loadClass(ROOT+"notification.NotificationController"),
            data=l.loadClass(ctrl.getName()+"$NotificationData"),observer=l.loadClass(a.getName()+"$3");
        blue=l.loadClass(ROOT+"widget.notification.BlueWaveDrawer");
        view=field(a,"mAnimationView");host=field(a,"mHost");last=field(a,"mLastNotificationAnimTime");
        attached=field(a,"mNotificationChangeListener");listener=field(a,"mAnimationListener");
        end=field(a,"mAnimateInvisible");started=field(a,"mAodStartTime");
        key=field(data,"mKey");pkg=field(data,"mPackageName");post=field(data,"mPostTime");
        fg=field(data,"mIsForegroundService");clone=field(data,"mIsXSpace");drawable=field(data,"mIconDrawable");
        drawer=field(v,"mDrawer");
        schedule=a.getDeclaredMethod("scheduleNotificationAnimation");schedule.setAccessible(true);
        stop=v.getDeclaredMethod("stopAnimation");dozing=h.getDeclaredMethod("isDozing");
        selected=l.loadClass(ROOT+"widget.notification.NotificationStyleManager").getDeclaredMethod("getSelectedStyleName",android.content.Context.class);
        save=u.getDeclaredMethod("isPowerSaveMode",android.content.Context.class);
        suppressed=u.getDeclaredMethod("isAmbientDisplaySuppressed",android.content.Context.class);
        Field outer=Arrays.stream(observer.getDeclaredFields()).filter(f->f.getType()==a).findFirst().orElseThrow();
        outer.setAccessible(true);
        Method onEnd=l.loadClass(a.getName()+"$6").getDeclaredMethod("onAnimationEnd");
        Method update=observer.getDeclaredMethod("onUpdate",List.class,boolean.class);
        Method fill=ctrl.getDeclaredMethod("fillNotificationData",data,StatusBarNotification.class,boolean.class,boolean.class,boolean.class);
        mod.protect(fill,c->{
            Object r=c.proceed();
            StatusBarNotification sb=(StatusBarNotification)c.getArg(1);
            Notification n=sb.getNotification();
            numbers.put(sb.getKey(),BadgeSource.read(n));
            return r;
        });
        mod.protect(update,c->{
            Object r=c.proceed();
            View root=(View)outer.get(c.getThisObject());
            if(ready&&root!=null&&attached.get(root)==c.getThisObject()&&Looper.myLooper()==Looper.getMainLooper()){
                refresh(root,(List<?>)c.getArg(0),(boolean)c.getArg(1));
            }
            return r;
        });
        mod.protect(a.getDeclaredMethod("onDetachedFromWindow"),c->{
            if(owner.get()==c.getThisObject())reset();return c.proceed();
        });
        mod.protect(h.getDeclaredMethod("stopDozing"),c->{
            if(owner.get()!=null&&host.get(owner.get())==c.getThisObject())reset();return c.proceed();
        });
        mod.protect(a.getDeclaredMethod("stopNotificationAnim"),c->{
            if(owner.get()==c.getThisObject())reset();return c.proceed();
        });
        mod.protect(onEnd,c->{
            View root=owner.get();
            if(!ready||root==null||queue.active==null||listener.get(root)!=c.getThisObject())return c.proceed();
            queue.active=null;
            if(!allowed(root)||items.isEmpty()||queue.waiting.isEmpty()&&"off".equals(prefs.getString("ring","white")))return c.proceed();
            held=true;
            if(root.post(advance))return null;
            held=false;return c.proceed();
        });
        mod.protect(schedule,c->{
            View root=(View)c.getThisObject();
            if(!ready||owner.get()!=root)return c.proceed();
            if(!enabled(root)){candidates.clear();queue.clear();halo.stop();return c.proceed();}
            long now=SystemClock.elapsedRealtime();
            if(now-started.getLong(root)<800||!allowed(root)){
                candidates.clear();return c.proceed();
            }
            String mode=Timing.night(prefs);
            if("off".equals(mode)){candidates.clear();queue.waiting.clear();halo.stop();return null;}
            for(String id:candidates)if(items.containsKey(id))queue.offer(id,now);
            candidates.clear();
            if(queue.active!=null||launching!=null)return null;
            if("ring".equals(mode)&&halo.live()){queue.waiting.clear();return null;}
            if(queue.next()==null)return items.isEmpty()?c.proceed():null;
            // Keep the ROM's own start, eligibility and power checks. Replace only the global timestamp.
            launching=queue.next();
            long saved=last.getLong(root);last.setLong(root,0);
            try{return c.proceed();}
            finally{
                if(last.getLong(root)==0){last.setLong(root,saved);launching=null;queue.waiting.clear();release();}
                else root.post(failedStart);
            }
        });
        mod.protect(stop,c->{
            boolean cancel=ready&&queue.active!=null&&owner.get()!=null&&view.get(owner.get())==c.getThisObject();
            Object r=c.proceed();
            if(cancel){queue.active=null;queue.waiting.clear();release();}
            return r;
        });
        ready=true;
        mod.info("通知接力接口就绪");
    }

    private boolean enabled(View root)throws ReflectiveOperationException{
        return prefs.getBoolean(Settings.PULSE,true)&&"blue_wave".equals(selected.invoke(null,root.getContext()));
    }
    private boolean allowed(View root)throws ReflectiveOperationException{
        Object h=host.get(root);
        return root.isAttachedToWindow()&&h!=null&&(boolean)dozing.invoke(h)&&enabled(root)
                &&!(boolean)save.invoke(null,root.getContext())&&!(boolean)suppressed.invoke(null,root.getContext());
    }
    private void refresh(View root,List<?> list,boolean animate)throws ReflectiveOperationException{
        if(root!=owner.get()){reset();owner=new WeakReference<>(root);}
        var next=new LinkedHashMap<String,Item>();
        BadgeTally tally=new BadgeTally();
        if(list!=null)for(Object entry:list){
            if(entry==null||fg.getBoolean(entry))continue;
            String name=(String)pkg.get(entry),k=(String)key.get(entry);
            if(name==null)continue;
            String user=clone.getBoolean(entry)?"999":"0";
            if(k!=null&&k.indexOf('|')>0)user=k.substring(0,k.indexOf('|'));
            String id=user+"|"+name;
            BadgeSource.Value value=numbers.get(k);
            tally.add(id,k,value==null?1:value.number(),value!=null&&value.summary());
            int n=tally.count(id);
            long time=post.getLong(entry);
            Item prior=next.get(id);
            if(prior!=null&&prior.time>=time)continue;
            Drawable.ConstantState img=drawable.get(entry) instanceof Drawable d?d.getConstantState():null;
            next.put(id,new Item(name,time,img,n));
        }
        next.replaceAll((id,it)->new Item(it.pkg,it.time,it.image,tally.count(id)));
        if(animate)next.entrySet().stream().sorted(Comparator.comparingLong(e->e.getValue().time)).forEach(e->{
            Item old=items.get(e.getKey());
            if(old==null||old.time!=e.getValue().time||old.count!=e.getValue().count)candidates.add(e.getKey());
        });
        items=next;candidates.retainAll(items.keySet());queue.waiting.retainAll(items.keySet());
        if(items.isEmpty())halo.stop();
        if(queue.active!=null){
            View target=(View)view.get(root);
            if(!items.containsKey(queue.active)){
                queue.active=null;
                if(target!=null)stop.invoke(target);
                held=true;root.post(advance);
            }else if(target!=null)sync(target,false);
        }
    }
    boolean begin(Object root,View target)throws ReflectiveOperationException{
        if(!ready||root!=owner.get()||launching==null||!blue.isInstance(drawer.get(target)))return false;
        String id=launching;launching=null;held=false;halo.stop();
        if(!items.containsKey(id)){stop.invoke(target);held=true;((View)root).post(advance);return true;}
        queue.started(id,SystemClock.elapsedRealtime(),Timing.duration(prefs),Timing.value(prefs,"extra",4,0,60)*1000L);
        sync(target,true);
        FeatureMeter.hit(FeatureMeter.RELAY); log.info("接力开播，待播 "+queue.waiting.size());
        return true;
    }
    private void sync(View target,boolean initial){
        List<Drawable.ConstantState> images=new ArrayList<>();
        int[] counts=new int[12];

        for(String id:items.keySet()){
            Item it=items.get(id);if(it.image==null)continue;
            if(id.equals(queue.active)){images.add(0,it.image);System.arraycopy(counts,0,counts,1,images.size()-1);counts[0]=it.count;}
            else if(images.size()<11){counts[images.size()]=it.count;images.add(it.image);}
        }
        icons.cluster(target,images,counts,initial);
    }
    private final Runnable failedStart=()->{
        if(launching!=null){launching=null;queue.waiting.clear();release();}
    };
    private final Runnable advance=this::advance;
    private void advance(){
        View root=owner.get();
        if(!held||root==null||launching!=null)return;
        try{
            if(!allowed(root)||items.isEmpty()||"off".equals(Timing.night(prefs))){queue.waiting.clear();release();return;}
            if(queue.next()!=null){schedule.invoke(root);if(launching==null)release();return;}
            halo.start(root,prefs,icons.currentAccent());
            log.info(halo.live()?"呼吸灯已接管":"呼吸灯未取得显示窗口");
            if(!halo.live())release();
        }catch(Exception e){release();log.warn("接力结束",e);}
    };
    private void release(){
        if(!held)return;
        held=false;
        View v=owner.get();
        try{if(v!=null)((Runnable)end.get(v)).run();}catch(Exception e){log.warn("通知宿主已结束",e);}
    }
    private void reset(){
        View v=owner.get();if(v!=null){v.removeCallbacks(advance);v.removeCallbacks(failedStart);}
        halo.stop();release();queue.clear();candidates.clear();items.clear();owner.clear();launching=null;
    }
    { halo.ended=this::release; }
}

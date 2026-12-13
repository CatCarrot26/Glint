package local.glint;

import android.app.Notification;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

// Same number sources as HyperOS ExpandedNotification.getMessageCount(), independent of desktop settings.
final class BadgeSource {
    private static final Field extra;
    private static final Method count;
    static {
        Field f=null; Method m=null;
        try{
            f=Notification.class.getField("extraNotification");
            m=f.getType().getMethod("getMessageCount");
        }catch(ReflectiveOperationException|RuntimeException ignored){}
        extra=f;count=m;
    }
    record Value(int number,boolean summary){}
    static Value read(Notification n){
        int value=n.number;
        try {
            if(value<=0&&n.extras!=null)value=n.extras.getInt("miui.messageCount",0);
            if(value<=0&&count!=null&&extra!=null){
                Object obj=extra.get(n);
                if(obj!=null&&count.invoke(obj) instanceof Integer x)value=x;
            }
        }catch(ReflectiveOperationException|RuntimeException ignored){}
        return new Value(Math.max(1,value),(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0);
    }
}

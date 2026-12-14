package local.glint;
import android.content.SharedPreferences;
import java.util.Calendar;

final class Timing {
    static int value(SharedPreferences p,String key,int def,int lo,int hi){
        return Math.max(lo,Math.min(hi,p.getInt(key,def)));
    }
    static long duration(SharedPreferences p){return Night.duration(value(p,"period",80,30,90)*100L,night(p));}
    static String night(SharedPreferences p){
        String mode=p.getString("night","normal");
        if("normal".equals(mode))return mode;
        Calendar c=Calendar.getInstance();
        int h=c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);
        int a=p.getInt("from",1380),b=p.getInt("to",420);
        return Night.active(h,a,b)?mode:"normal";
    }
}

package local.glint;

final class PowerMath {
    static boolean usb(boolean cable,boolean configured,boolean adb){
        return cable && configured && adb;
    }
    static boolean due(long dt,boolean screen,boolean changed){
        return dt>=(changed?10000:screen?60000:180000);
    }
    // Charge counter is in microamp-hours, voltage in millivolts. Positive means use.
    static double watts(long dt,long before,long after,int mv,int lastMv){
        if(dt<30000||before<=0||after<=0||before<=after||mv<=0||lastMv<=0)return Double.NaN;
        double w=(before-after)*.0036*((mv+lastMv)/2.0)/dt;
        return w<=60?w:Double.NaN;
    }
}

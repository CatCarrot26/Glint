package local.glint;
final class Night {
    static boolean active(int h,int a,int b){return a<=b?h>=a&&h<b:h>=a||h<b;}
    static long duration(long ms,String mode){return "dim".equals(mode)?Math.min(ms,4000):ms;}
    static long limit(long ms,boolean low){return low?Math.min(ms,30000):ms;}
    static long period(long base,long breath,boolean low){return low?Math.max(base,breath+4000):base;}
}

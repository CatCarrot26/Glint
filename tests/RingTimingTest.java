package local.glint;

public class RingTimingTest {
    public static void main(String[] args) {
        for (int ms=1000;ms<=8000;ms+=100) for(boolean dim:new boolean[]{false,true}) {
            int old=0, prev=0;
            for(int t=50;t<=ms;t+=50) {
                int a=RingTiming.alpha(t,ms,dim);
                if(a!=prev)old++;
                prev=a;
            }
            int count=0;
            boolean peak=false;
            long t=0;
            while(t<ms){
                int a=RingTiming.alpha(t,ms,dim);
                if(t==ms*2/5){peak=true;assert a==(dim?65:235);}
                long d=RingTiming.delay(t,ms,ms,dim,a);
                assert d>=65 && t+d<=ms;
                t+=d;
                int b=RingTiming.alpha(t,ms,dim);
                assert t<=ms*2/5 ? b>=a : b<=a;
                if(a!=b)count++;
            }
            assert peak && t==ms && RingTiming.alpha(t,ms,dim)==0 && count<old;
            for(int i=0;i<ms;i++) {
                long d=RingTiming.delay(i,ms,ms,dim,RingTiming.alpha(i,ms,dim));
                assert d>0 && i+d<=ms;
            }
            for(int gap=500;gap<=60000;gap+=500){
                assert RingTiming.delay(ms,ms,ms+gap,dim,0)==gap;
                assert RingTiming.alpha(ms+gap-1,ms,dim)==0;
            }
            if(ms==4000) System.out.println("dim="+dim+" old="+old+" new="+count);
        }
    }
}

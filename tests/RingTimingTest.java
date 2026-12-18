package local.glint;

public class RingTimingTest {
    public static void main(String[] args) {
        for(int i=0;i<=255;i++){
            double a=i/255.0;
            assert RingTiming.brighten(a,1)==a;
            double b=RingTiming.brighten(a,1.6),c=RingTiming.brighten(a,2.2);
            assert a<=b && b<=c && c<=1;
            if(i==0||i==255)assert a==c;
        }
        assert RingTiming.syncedAlpha(0,8000,4000,false)==0;
        assert RingTiming.syncedAlpha(.2,8000,4000,false)==235;
        assert RingTiming.syncedAlpha(.7,8000,4000,true)==65;
        assert RingTiming.syncedAlpha(.4,3000,8000,false)==235;
        assert RingTiming.syncedAlpha(1,7100,4000,false)==0;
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

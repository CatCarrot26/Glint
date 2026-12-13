package local.glint;
public class DawnTest {
 public static void main(String[] args){
  double x=-1,y=0;
  for(int i=0;i<=8000;i++){
   double p=i/8000d,a=Dawn.light(p),b=Dawn.travel(p);
   assert b>x && a>=0 && a<=1 && (i<=4000?a>=y:a<=y);
   assert Math.abs(Dawn.light(1-p)-a)<1e-9;
   if(i>=2000&&i<=6000)assert a>=.89;
   x=b;y=a;
  }
  assert Dawn.travel(.5)==.5&&Dawn.light(.5)==1;
  System.out.println("DawnTest OK");
 }
}

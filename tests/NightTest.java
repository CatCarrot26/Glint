package local.glint;
public class NightTest {
 public static void main(String[] args){
 for(int t=0;t<1440;t++){
 assert Night.active(t,1380,420)==(t>=1380||t<420);
 assert Night.active(t,300,360)==(t>=300&&t<360);
 assert !Night.active(t,420,420);
 }
 assert Night.duration(8000,"normal")==8000 && Night.duration(8000,"dim")==4000;
 assert Night.duration(3000,"dim")==3000;
 assert Night.limit(Long.MAX_VALUE,true)==30000 && Night.limit(5000,true)==5000;
 assert Night.period(4000,4000,true)==8000&&Night.period(14000,4000,true)==14000;
 }
}

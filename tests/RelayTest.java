package local.glint;
public class RelayTest {
 public static void main(String[] args){
  for(long t:new long[]{3000,4800,8000,9000})for(long extra:new long[]{0,4000,60000}){
   Relay r=new Relay();
   r.offer("0|a",0);r.started(r.next(),0,t,extra);
   for(int i=0;i<500;i++){r.offer("0|a",1);r.offer("0|b",2);}
   r.offer("999|a",3);
   assert r.waiting.size()==2&&r.next().equals("0|b");
   r.active=null;r.started(r.next(),t,t,extra);
   r.offer("0|a",t+extra-1);assert !r.waiting.contains("0|a");
   r.offer("0|a",t+extra);assert r.waiting.contains("0|a");
   assert r.next().equals("999|a");
   r.clear();assert r.next()==null&&r.until.isEmpty()&&r.active==null;
  }
  System.out.println("RelayTest OK");
 }
}

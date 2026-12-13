package local.glint;
public class BadgeTest {
 public static void main(String[] args) {
  BadgeTally t=new BadgeTally();
  t.add("a","1",11,false);t.add("a","1",11,false);
  assert t.count("a")==11;
  t.add("a","2",12,true);t.add("a","3",0,false);
  assert t.count("a")==12;
  t.add("b","4",0,false);t.add("b","5",0,false);assert t.count("b")==2;
  t.add("b","6",Integer.MAX_VALUE,false);assert t.count("b")==100;
  assert new BadgeTally().count("b")==0;
  System.out.println("BadgeTest OK");
 }
}

package local.glint;
public class PowerMathTest {
 public static void main(String[] args){
    for(int i=0;i<8;i++)assert PowerMath.usb((i&1)>0,(i&2)>0,(i&4)>0)==(i==7);
    assert !PowerMath.due(59999,true,false)&&PowerMath.due(60000,true,false);
    assert !PowerMath.due(179999,false,false)&&PowerMath.due(180000,false,false);
    assert !PowerMath.due(9999,false,true)&&PowerMath.due(10000,true,true);
    assert Math.abs(PowerMath.watts(3600000,3000000,2000000,3800,4200)-4)<1e-6;
    assert Double.isNaN(PowerMath.watts(2000,3000000,2000000,3800,4200));
    assert Double.isNaN(PowerMath.watts(90000,100,200,3800,4200));
    assert Double.isNaN(PowerMath.watts(90000,100,-1,3800,4200));
 }
}

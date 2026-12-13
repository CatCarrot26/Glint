package local.glint;

public class AwakePolicyTest {
    public static void main(String[] args) {
        for (int mask=0; mask<256; mask++) {
            boolean usb=(mask&1)!=0, cable=(mask&2)!=0, ready=(mask&4)!=0, adb=(mask&8)!=0;
            boolean wifi=(mask&16)!=0, debug=(mask&32)!=0, connected=(mask&64)!=0, bound=(mask&128)!=0;
            boolean a=AwakePolicy.wired(usb,cable,ready,adb);
            boolean b=AwakePolicy.wireless(wifi,debug,connected);
            assert a == ((mask&15)==15);
            assert b == ((mask&112)==112);
            boolean fg=AwakePolicy.foreground(usb||wifi,a||b,bound);
            if (a||b) assert fg;
            else if (bound) assert !fg;
            else assert fg==(usb||wifi);
        }
        System.out.println("256 awake policy combinations passed");
    }
}

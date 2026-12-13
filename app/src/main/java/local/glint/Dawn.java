package local.glint;

/** One monotonic sweep per notification, driven by the same normalized clock as the light. */
final class Dawn {
    static double smooth(double t){return t*t*(3-2*t);}
    static double travel(double p){return .55*p+.45*smooth(p);}
    static double light(double p){
        if(p<=0||p>=1)return 0;
        if(p<.25)return .89*smooth(p/.25);
        if(p>.75)return .89*smooth((1-p)/.25);
        double s=Math.sin(Math.PI*(p-.25)/.5);
        return .89+.11*s*s;
    }
}

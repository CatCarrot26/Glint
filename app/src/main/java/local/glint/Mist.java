package local.glint;

/** Height offsets for the upper mist only. The horizon follows Dawn.travel. */
final class Mist {
    static float lift(float x, float d, String style) {
        if ("aurora_wave_haze".equals(style))
            return (float)(32*Math.sin(.078*x-3*d)+11*Math.cos(.151*x-d));
        double shore = 27*Math.sin(.106*x-3*d)+13*Math.cos(.23*x-d);
        return (float)("aurora_wave_silk".equals(style)
            ? 1.28*shore+9*Math.sin(.049*x-3*d) : shore);
    }
}

package local.glint;

/** Sample the original cosine envelope. Times are relative to the current cycle. */
final class RingTiming {
    // Raise midtones without clipping peaks or lifting black.
    static double brighten(double a,double gain){
        return gain==1 ? a : a*gain/(1+a*(gain-1));
    }

    // Fit whole breaths so the standalone overlay starts at black.
    static int syncedAlpha(double progress, long totalMs, long breathMs, boolean dim) {
        long cycles = Math.max(1, Math.round((double) totalMs / breathMs));
        double phase = progress * cycles;
        return alpha(Math.round((phase - Math.floor(phase)) * breathMs), breathMs, dim);
    }

    static int alpha(long t, long breath, boolean dim) {
        if (t >= breath) return 0;
        double p = (double)t / breath;
        double f = p < .4 ? (1 - Math.cos(Math.PI*p/.4))/2
                          : (1 + Math.cos(Math.PI*(p-.4)/.6))/2;
        return (int)(f * (dim ? 65 : 235));
    }

    static long delay(long t, long breath, long period, boolean dim, int shown) {
        if (t >= breath) return period - t;
        long peak = breath * 2 / 5;
        long start = t < peak ? 0 : peak;
        long span = (t < peak ? peak : breath) - start;
        // Keep short cycles smoother. Always visit peak and black, including before a gap.
        long step = Math.min(100, Math.max(65, breath / 30));
        long slots = Math.max(1, span / step);
        for (long i = (t - start) * slots / span + 1; i < slots; i++) {
            long at = start + i * span / slots;
            if (at > t && Math.abs(alpha(at, breath, dim) - shown) >= (dim ? 3 : 6))
                return at - t;
        }
        return start + span - t;
    }
}

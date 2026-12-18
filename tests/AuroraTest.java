package local.glint;

public class AuroraTest {
    public static void main(String[] args) {
        var ids = new java.util.HashSet<String>();
        for (int i = 0; i < Settings.CAT_NAMES.length; i++) {
            assert Settings.CAT_LIGHT_IDS[i].length == Settings.CAT_LIGHT_NAMES[i].length;
            for (String id : Settings.CAT_LIGHT_IDS[i]) {
                assert ids.add(id);
                assert Settings.normalizeLight(id).equals(id);
                assert Settings.categoryOf(id) == i;
            }
        }
        assert ids.size() == 33;
        assert ids.contains(Settings.FP_RING) && ids.contains(Settings.CAMERA_RING);
        assert Settings.usesCutout(Settings.CAMERA_RING) && !Settings.usesCutout(Settings.FP_RING);
        for (int step = -100; step <= 100; step++) {
            float d = step / 100f;
            for (int x = -216; x <= 216; x += 3) {
                double original = 27*Math.sin(.106*x-3*d)+13*Math.cos(.23*x-d);
                assert Math.abs(Mist.lift(x,d,"aurora_wave_mist")-original) < .00001;
                assert Math.abs(Mist.lift(x,d,"aurora_wave_silk")) <= 60.21;
                assert Math.abs(Mist.lift(x,d,"aurora_wave_haze")) <= 43;
            }
        }
        assert ids.stream().filter(id -> id.startsWith("aurora_")).count() == 11;
        for (String key : new String[]{"shore","morning","lake","merge","bay","mist","silk","haze","wave_mist","wave_silk","wave_haze"}) {
            assert ids.contains("aurora_" + key);
        }
    }
}

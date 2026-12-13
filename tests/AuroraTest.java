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
        assert ids.stream().filter(id -> id.startsWith("aurora_")).count() == 5;
        for (String key : new String[]{"shore","morning","lake","merge","bay"}) {
            assert ids.contains("aurora_" + key);
        }
    }
}

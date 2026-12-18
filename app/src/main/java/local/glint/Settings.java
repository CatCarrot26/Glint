package local.glint;

final class Settings {
    static final String GROUP = "glint";

    static final String STATUS = "status";
    static final String GLASS = "glass";
    static final String HISTORY = "history";
    static final String HIDE_ICON = "fingerprint";
    static final String STACK_SINK = "stack";
    static final String ICON = "center_icon";
    static final String PULSE = "pulse";

    static final String LIGHT_STYLE = "light_style";
    static final String COLOR_MODE = "color_mode";
    static final String ICON_STYLE = "icon_style";
    static final String ICON_POS = "icon_pos";
    static final String MULTI_ICON = "multi_icon";
    static final String AOD_BOOST = "aod_boost";
    static final String CAM_Y_OFFSET = "cam_y_offset";
    static final String CAM_R_OFFSET = "cam_r_offset";

    // === Ripple Family (6) ===
    static final String LIGHT_POND = "pond";
    static final String LIGHT_DUAL_DROP = "dual_drop";
    static final String LIGHT_SILK_ELLIPSE = "silk_ellipse";
    static final String LIGHT_ACOUSTIC_MIST = "acoustic_mist";
    static final String LIGHT_TOP_DROP = "top_drop";
    static final String LIGHT_SPRING_WAVE = "spring_wave";

    // === Soft Glow Family (2) ===
    static final String LIGHT_EDGE_WHITE = "edge_white";
    static final String LIGHT_PERIMETER = "perimeter";

    // === Lunar & Cutout Halo Family (8) ===
    static final String LIGHT_HORIZON = "horizon";
    static final String LIGHT_ZENITH_MOON = "zenith_moon";
    static final String LIGHT_TIGHT_HALO = "tight_halo";
    static final String LIGHT_HALO_RIPPLE = "halo_ripple";
    static final String LIGHT_LUNAR_VEIL = "lunar_veil";
    static final String LIGHT_CUTOUT_TWINS = "cutout_twins";
    static final String LIGHT_STAR_MOON_DUO = "star_moon_duo";
    static final String LIGHT_ZENITH_STAR = "zenith_star";

    static final String CAMERA_RING = "camera_ring";
    static final String FP_RING = "fingerprint_ring";
    static final String[] CAT_NAMES = { "涟漪 (6)", "柔光 (2)", "月晕 (8)", "精选 (15)", "圆环 (2)" };

    static final String[][] CAT_LIGHT_IDS = {
        { LIGHT_POND, LIGHT_DUAL_DROP, LIGHT_SILK_ELLIPSE, LIGHT_ACOUSTIC_MIST, LIGHT_TOP_DROP, LIGHT_SPRING_WAVE },
        { LIGHT_EDGE_WHITE, LIGHT_PERIMETER },
        { LIGHT_HORIZON, LIGHT_ZENITH_MOON, LIGHT_TIGHT_HALO, LIGHT_HALO_RIPPLE,
          LIGHT_LUNAR_VEIL, LIGHT_CUTOUT_TWINS, LIGHT_STAR_MOON_DUO, LIGHT_ZENITH_STAR }, {"dawn","comet","eclipse","crescent","aurora_shore","aurora_morning","aurora_lake","aurora_merge","aurora_bay",
          "aurora_mist","aurora_silk","aurora_haze","aurora_wave_mist","aurora_wave_silk","aurora_wave_haze"},
        { CAMERA_RING, FP_RING }
    };

    static final String[][] CAT_LIGHT_NAMES = {
        { "静水三环", "雨落双涟", "纵屏丝绸波", "柔雾声波晕", "顶孔坠滴波", "月泉涌波" },
        { "左右柔光", "R角流光" },
        { "底部月晕", "顶部月晕", "顶孔星环", "星环微涟", "月华倾瀑", "挖孔双涟", "星月同辉", "天光星环" }, {"极昼地平线","彗星绕行","日食钻戒","月牙掠影","极光掠岸","晨光初照","静湖倒映","双侧归光","月湾托光",
          "掠岸薄雾","掠岸柔纱","掠岸漫光","起伏薄雾","起伏柔纱","起伏漫光"},
        { "仅前摄圆环", "仅指纹圆环" }
    };

    static String normalizeLight(String lightId) {
        if (lightId != null) {
            for (String[] group : CAT_LIGHT_IDS) {
                for (String id : group) {
                    if (id.equals(lightId)) return id;
                }
            }
        }
        return LIGHT_POND;
    }

    static int categoryOf(String lightId) {
        for (int c = 0; c < CAT_LIGHT_IDS.length; c++) {
            for (String id : CAT_LIGHT_IDS[c]) {
                if (id.equals(lightId)) return c;
            }
        }
        return 0;
    }

    static boolean usesCutout(String lightId) {
        return CAMERA_RING.equals(lightId) || LIGHT_TIGHT_HALO.equals(lightId)
                || LIGHT_TOP_DROP.equals(lightId)
                || LIGHT_HALO_RIPPLE.equals(lightId)
                || LIGHT_LUNAR_VEIL.equals(lightId)
                || LIGHT_CUTOUT_TWINS.equals(lightId)
                || LIGHT_STAR_MOON_DUO.equals(lightId)
                || LIGHT_ZENITH_STAR.equals(lightId);
    }

    // Color modes
    static final String COLOR_WHITE = "white";
    static final String COLOR_TINTED = "tinted";
    static final String COLOR_VIVID = "vivid";

    static final String[] COLOR_IDS = { COLOR_WHITE, COLOR_TINTED, "pastel", COLOR_VIVID };
    static final String[] COLOR_NAMES = { "纯白", "微彩渗色", "浅彩", "全彩跟随" };

    // Icon presentation styles
    static final String ICON_CRYSTAL = "crystal";
    static final String ICON_CHROMA = "chroma_breathe";
    static final String ICON_MONO = "monochrome";
    static final String ICON_FADE = "fade";

    static final String[] ICON_IDS = { ICON_CRYSTAL, ICON_CHROMA, ICON_MONO, ICON_FADE,"mark","rim","planet" };
    static final String[] ICON_NAMES = { "轻浮晶体晕", "素白→显色", "纯白剪影", "原版淡入","星印","月缘","星球" };

    // Icon vertical positions
    static final String POS_GOLDEN = "golden";
    static final String POS_CENTER = "center";
    static final String POS_CUTOUT = "cutout";

    static final String[] POS_IDS = { POS_GOLDEN, POS_CENTER, POS_CUTOUT,"20","33","62","75" };
    static final String[] POS_NAMES = { "中上 39%", "正中 50%", "顶孔下方","20%","33%","62%","75%" };
}

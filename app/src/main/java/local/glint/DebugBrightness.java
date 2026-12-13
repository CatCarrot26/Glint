package local.glint;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

final class DebugBrightness {
    private static final String ENABLED = "low_debug_brightness";
    private static final String ORIGINAL_LEVEL = "original_level";
    private static final String ORIGINAL_MODE = "original_mode";
    private static final String APPLIED_LEVEL = "applied_level";
    private static final String BRIGHTNESS = Settings.System.SCREEN_BRIGHTNESS;
    private static final String MODE = Settings.System.SCREEN_BRIGHTNESS_MODE;
    private static final int MANUAL = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL;
    private static final int MINIMUM_ON_BRIGHTNESS = 1;
    private static final int UNKNOWN = -1;

    private final Context context;
    private final ContentResolver resolver;
    private final SharedPreferences snapshot;
    private boolean applied;

    DebugBrightness(Context context) {
        this.context = context;
        resolver = context.getContentResolver();
        snapshot = context.getSharedPreferences("debug_brightness_restore", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("screen_awake", Context.MODE_PRIVATE)
                .getBoolean(ENABLED, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("screen_awake", Context.MODE_PRIVATE)
                .edit().putBoolean(ENABLED, enabled).apply();
    }

    boolean update(boolean requested) {
        if (!Settings.System.canWrite(context)) {
            applied = false;
            return false;
        }
        try {
            if (!requested) {
                applied = false;
                restore();
                return false;
            }
            if (applied) {
                return true;
            }
            if (!restore()) {
                return false;
            }

            int originalLevel = read(BRIGHTNESS);
            int originalMode = read(MODE);
            if (originalLevel < 0 || originalMode < 0) {
                return false;
            }
            int target = originalMode == MANUAL ? Math.min(originalLevel, MINIMUM_ON_BRIGHTNESS) : MINIMUM_ON_BRIGHTNESS;
            // Persist the snapshot before writing settings so a restarted service can recover.
            if (!snapshot.edit().putInt(ORIGINAL_LEVEL, originalLevel)
                    .putInt(ORIGINAL_MODE, originalMode).putInt(APPLIED_LEVEL, target).commit()) {
                return false;
            }
            applied = write(MODE, MANUAL) && write(BRIGHTNESS, target);
            if (!applied) {
                restore();
            }
        } catch (SecurityException exception) {
            applied = false;
            Log.w("ScreenAwake", "Brightness setting permission changed", exception);
        }
        return applied;
    }

    private boolean restore() {
        if (!snapshot.contains(APPLIED_LEVEL)) {
            return true;
        }
        int target = snapshot.getInt(APPLIED_LEVEL, UNKNOWN);
        int level = read(BRIGHTNESS);
        int mode = read(MODE);
        if (level == UNKNOWN || mode == UNKNOWN) {
            return false;
        }
        // Keep brightness and mode changes made manually while the session was active.
        if (level == target && !write(BRIGHTNESS, snapshot.getInt(ORIGINAL_LEVEL, level))) {
            return false;
        }
        if (mode == MANUAL && !write(MODE, snapshot.getInt(ORIGINAL_MODE, mode))) {
            return false;
        }
        return snapshot.edit().clear().commit();
    }

    private int read(String setting) {
        return Settings.System.getInt(resolver, setting, UNKNOWN);
    }

    private boolean write(String setting, int value) {
        return read(setting) == value || (Settings.System.putInt(resolver, setting, value)
                && read(setting) == value);
    }
}

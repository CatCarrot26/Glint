package local.glint;

/* loaded from: classes.dex */
public final class SceneState {
    private volatile boolean launcherForeground;
    private volatile boolean locked;

    public void setTop(String str, String str2) {
        this.launcherForeground = "com.miui.home".equals(str) && "com.miui.home.launcher.Launcher".equals(str2);
    }

    public void setLocked(boolean z) {
        this.locked = z;
    }

    public boolean forceDesktop(int i) {
        return i == 0 && !this.locked && this.launcherForeground;
    }
}

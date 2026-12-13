package local.glint;

import android.app.NotificationManager;
import android.content.*;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class WirelessDebugListener extends NotificationListenerService {
    private static final int ADB_WIFI_NOTIFICATION = 62;
    private static WirelessDebugListener listener;
    private static boolean watching, active;

    static boolean authorized(Context context) {
        return context.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(context,WirelessDebugListener.class));
    }

    static void releaseIdle() {
        WirelessDebugListener current = listener;
        if (current == null) return;
        watching = active = false;
        listener = null;
        try { current.requestUnbind(); }
        catch (SecurityException ignored) { /* already disconnected */ }
    }

    static void ensureBound(Context context) {
        if (bound() || !UsbAwakeService.wirelessEnabled(context) || !authorized(context)) return;
        try { requestRebind(new ComponentName(context,WirelessDebugListener.class)); }
        catch (SecurityException ignored) { /* permission was revoked */ }
    }

    static boolean bound() { return listener != null; }
    static boolean connected() { return watching && active; }

    static void observe(boolean enabled) {
        watching = enabled && bound();
        if (!watching) {
            active = false;
            return;
        }
        // Also catches connections made before the listener bound or the setting callback arrived.
        try {
            StatusBarNotification[] notifications = listener.getActiveNotifications();
            if (notifications == null) return;
            for (StatusBarNotification n : notifications) {
                if (matches(n)) { active = true; return; }
            }
            active = false;
        } catch (SecurityException revoked) {
            active = false;
        }
    }

    @Override public void onListenerConnected() {
        listener = this;
        AwakeMonitor.sync(this);
        sendBroadcast(new Intent(UsbAwakeService.STATUS_CHANGED).setPackage(getPackageName()));
    }

    @Override public void onNotificationPosted(StatusBarNotification n) {
        if (watching && listener == this && !active && matches(n)) {
            active = true;
            AwakeMonitor.wirelessChanged(true);
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) {
        if (watching && listener == this && active && matches(n)) {
            active = false;
            AwakeMonitor.wirelessChanged(false);
        }
    }

    private void disconnected() {
        if (listener != this) return;
        listener = null;
        watching = active = false;
        AwakeMonitor.sync(this);
        sendBroadcast(new Intent(UsbAwakeService.STATUS_CHANGED).setPackage(getPackageName()));
        ensureBound(this);
    }

    @Override public void onListenerDisconnected() { disconnected(); }
    @Override public void onDestroy() { disconnected(); super.onDestroy(); }

    private static boolean matches(StatusBarNotification n) {
        return n != null && n.getId()==ADB_WIFI_NOTIFICATION && "android".equals(n.getPackageName());
    }
}

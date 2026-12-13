package local.glint;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class WirelessDebugListener extends NotificationListenerService {
    private static final int ADB_WIFI_NOTIFICATION = 62;
    static boolean connected;

    static boolean authorized(Context context) {
        return Build.VERSION.SDK_INT >= 30 && ((NotificationManager) context.getSystemService(NotificationManager.class)).isNotificationListenerAccessGranted(new ComponentName(context, (Class<?>) WirelessDebugListener.class));
    }

    @Override
    public void onListenerConnected() {
        StatusBarNotification[] activeNotifications = getActiveNotifications();
        if (activeNotifications != null) {
            for (StatusBarNotification statusBarNotification : activeNotifications) {
                if (isWirelessDebug(statusBarNotification)) {
                    update(true);
                    return;
                }
            }
        }
        update(false);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification statusBarNotification) {
        if (isWirelessDebug(statusBarNotification)) {
            update(true);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification statusBarNotification) {
        if (isWirelessDebug(statusBarNotification)) {
            update(false);
        }
    }

    @Override
    public void onListenerDisconnected() {
        update(false);
    }

    private boolean isWirelessDebug(StatusBarNotification statusBarNotification) {
        return statusBarNotification.getId() == ADB_WIFI_NOTIFICATION && "android".equals(statusBarNotification.getPackageName());
    }

    private void update(boolean z) {
        connected = z;
        UsbAwakeService.onWirelessChanged();
    }
}

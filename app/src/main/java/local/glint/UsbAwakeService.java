package local.glint;

import android.app.*;
import android.content.*;
import android.os.IBinder;

/** Foreground protection during a session, or when no system binding can listen for USB. */
public final class UsbAwakeService extends Service {
    private static final String CHANNEL = "usb_debugging";
    private static final int NOTIFICATION_ID = 1;
    static final String STATUS_CHANGED = "local.glint.USB_STATUS_CHANGED";
    static boolean keepingScreenOn, lowBrightnessActive;
    private static UsbAwakeService running;
    private static boolean starting;
    private boolean stopping;

    static boolean wirelessEnabled(Context context) {
        return context.getSharedPreferences("screen_awake", 0).getBoolean("wireless_debugging", false);
    }

    static void setWirelessEnabled(Context context, boolean value) {
        context.getSharedPreferences("screen_awake", 0).edit().putBoolean("wireless_debugging", value).apply();
    }

    static boolean hasEnabledMode(Context context) {
        return enabled(context) || wirelessEnabled(context);
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("screen_awake", 0).getBoolean(CHANNEL, false);
    }

    static void setEnabled(Context context, boolean value) {
        context.getSharedPreferences("screen_awake", 0).edit().putBoolean(CHANNEL, value).apply();
    }


    static void protect(Context context, boolean need, boolean changed) {
        if (!need) {
            Watchdog.cancel(context);
            if (running != null && !running.stopping) {
                running.stopping = true;
                running.stopSelf();
            }
            return;
        }
        if (running != null && !running.stopping) {
            Watchdog.cancel(context);
            if (changed) running.getSystemService(NotificationManager.class)
                    .notify(NOTIFICATION_ID, running.notification());
        } else if (!starting) {
            try {
                starting = true;
                context.startForegroundService(new Intent(context, UsbAwakeService.class));
            } catch (IllegalStateException | SecurityException denied) {
                starting = false;
                Watchdog.retry(context);
            }
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        running = this;
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "调试常亮", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION_ID, notification());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        starting = false;
        stopping = false;
        AwakeMonitor.sync(this);
        return stopping ? START_NOT_STICKY : START_STICKY;
    }

    private Notification notification() {
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_manage).setContentTitle("调试常亮").setContentText(keepingScreenOn ? (lowBrightnessActive ? "调试已连接 · 低亮度常亮" : "已连接电脑，保持亮屏") : "等待 USB 或无线调试连接").setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, (Class<?>) SettingsActivity.class), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).build();
    }


    @Override public void onDestroy() {
        if (running == this) running = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (!stopping && hasEnabledMode(this)) Watchdog.retry(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    public static final class BootReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
                Watchdog.cancel(context); // also removes the periodic job from 1.7.0
                AwakeMonitor.recover(context);
            }
        }
    }
}

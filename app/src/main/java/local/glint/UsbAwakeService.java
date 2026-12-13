package local.glint;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;

public final class UsbAwakeService extends Service {
    private static final String CHANNEL = "usb_debugging";
    private static final int NOTIFICATION_ID = 1;
    static final String STATUS_CHANGED = "local.glint.USB_STATUS_CHANGED";
    private static final String ADB_WIFI_ENABLED = "adb_wifi_enabled";
    private static final String USB_STATE = "android.hardware.usb.action.USB_STATE";
    static boolean keepingScreenOn;
    static boolean lowBrightnessActive;
    private static UsbAwakeService running;
    static boolean wiredActive;
    static boolean wirelessActive;
    private View keepScreenView;
    private DebugBrightness debugBrightness;
    private final ContentObserver wirelessSetting = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            refreshKeepScreenWindow();
        }
    };
    private boolean usbDebugging;
    private boolean usbStateInitialized;
    private boolean wiredPower;
    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() { // from class: local.glint.UsbAwakeService.1
        @Override
        public void onReceive(Context context, Intent intent) {
            UsbAwakeService.this.updateUsbState(intent);
        }
    };
    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() { // from class: local.glint.UsbAwakeService.2
        @Override
        public void onReceive(Context context, Intent intent) {
            int intExtra = intent.getIntExtra("plugged", 0);
            UsbAwakeService.this.wiredPower = (intExtra & 3) != 0;
            if (!UsbAwakeService.this.wiredPower) {
                UsbAwakeService.this.usbDebugging = false;
            }
            UsbAwakeService.this.refreshKeepScreenWindow();
        }
    };

    static boolean isRunning() { return running != null; }

    static void onWirelessChanged() {
        if (running != null) {
            running.refreshKeepScreenWindow();
        }
    }

    static boolean wirelessEnabled(Context context) {
        return Build.VERSION.SDK_INT >= 30 && context.getSharedPreferences("screen_awake", 0).getBoolean("wireless_debugging", false);
    }

    static void setWirelessEnabled(Context context, boolean z) {
        context.getSharedPreferences("screen_awake", 0).edit().putBoolean("wireless_debugging", z).apply();
    }

    static boolean hasEnabledMode(Context context) {
        return enabled(context) || wirelessEnabled(context);
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("screen_awake", 0).getBoolean(CHANNEL, false);
    }

    static void setEnabled(Context context, boolean z) {
        context.getSharedPreferences("screen_awake", 0).edit().putBoolean(CHANNEL, z).apply();
    }

    @Override
    public void onCreate() {
        Intent intentRegisterReceiver;
        Intent intentRegisterReceiver2;
        super.onCreate();
        running = this;
        debugBrightness = new DebugBrightness(this);
        try {
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(ADB_WIFI_ENABLED), false, wirelessSetting);
        } catch (SecurityException denied) {
            // USB can still operate when the ROM blocks wireless setting observers.
        }
        ((NotificationManager) getSystemService(NotificationManager.class)).createNotificationChannel(new NotificationChannel(CHANNEL, "调试常亮", 2));
        startForeground(NOTIFICATION_ID, notification());
        IntentFilter intentFilter = new IntentFilter("android.intent.action.BATTERY_CHANGED");
        if (Build.VERSION.SDK_INT >= 33) {
            intentRegisterReceiver = registerReceiver(this.powerReceiver, intentFilter, 2);
        } else {
            intentRegisterReceiver = registerReceiver(this.powerReceiver, intentFilter);
        }
        if (intentRegisterReceiver != null) {
            this.powerReceiver.onReceive(this, intentRegisterReceiver);
        }
        IntentFilter intentFilter2 = new IntentFilter(USB_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            intentRegisterReceiver2 = registerReceiver(this.usbReceiver, intentFilter2, 2);
        } else {
            intentRegisterReceiver2 = registerReceiver(this.usbReceiver, intentFilter2);
        }
        updateUsbState(intentRegisterReceiver2);
    }

    @Override
    public int onStartCommand(Intent intent, int i, int i2) {
        if (!hasEnabledMode(this)) {
            Watchdog.cancel(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        Watchdog.schedule(this);
        refreshKeepScreenWindow();
        return START_STICKY;
    }

    private void updateUsbState(Intent intent) {
        usbStateInitialized = true;
        usbDebugging = intent != null && intent.getBooleanExtra("connected", false)
                && intent.getBooleanExtra("configured", false)
                && intent.getBooleanExtra("adb", false);
        refreshKeepScreenWindow();
    }

    private boolean wifiDebugOn() {
        try {
            return Settings.Global.getInt(getContentResolver(), ADB_WIFI_ENABLED, 0) == 1;
        } catch (SecurityException denied) {
            return false;
        }
    }

    private void refreshKeepScreenWindow() {
        if (!usbStateInitialized) {
            return;
        }
        boolean wired = enabled(this) && usbDebugging && wiredPower;
        boolean wireless = wirelessEnabled(this) && WirelessDebugListener.authorized(this)
                && WirelessDebugListener.connected
                && wifiDebugOn();
        boolean keepScreen = (wired || wireless) && Settings.canDrawOverlays(this);
        if (keepScreen && keepScreenView == null) {
            WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams(
                    1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            layoutParams.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            View view = new View(this);
            try {
                ((WindowManager) getSystemService(WindowManager.class)).addView(view, layoutParams);
                keepScreenView = view;
            } catch (WindowManager.BadTokenException | SecurityException ignored) {
                // The overlay permission can change while the service is running.
            }
        } else if (!keepScreen) {
            removeKeepScreenView();
        }

        boolean screenOn = keepScreenView != null;
        boolean wiredNow = screenOn && wired;
        boolean wirelessNow = screenOn && wireless;
        boolean dimmed = debugBrightness.update(screenOn && DebugBrightness.enabled(this));
        if (screenOn == keepingScreenOn && wiredNow == wiredActive
                && wirelessNow == wirelessActive && dimmed == lowBrightnessActive) {
            return;
        }
        wiredActive = wiredNow;
        wirelessActive = wirelessNow;
        keepingScreenOn = screenOn;
        lowBrightnessActive = dimmed;
        ((NotificationManager) getSystemService(NotificationManager.class)).notify(NOTIFICATION_ID, notification());
        sendBroadcast(new Intent(STATUS_CHANGED).setPackage(getPackageName()));
    }

    private void removeKeepScreenView() {
        if (this.keepScreenView == null) {
            return;
        }
        ((WindowManager) getSystemService(WindowManager.class)).removeViewImmediate(this.keepScreenView);
        this.keepScreenView = null;
    }

    private Notification notification() {
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_manage).setContentTitle("调试常亮").setContentText(keepingScreenOn ? (lowBrightnessActive ? "调试已连接 · 低亮度常亮" : "已连接电脑，保持亮屏") : "等待 USB 或无线调试连接").setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, (Class<?>) SettingsActivity.class), 67108864)).setOngoing(true).build();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(this.usbReceiver);
        unregisterReceiver(this.powerReceiver);
        getContentResolver().unregisterContentObserver(wirelessSetting);
        debugBrightness.update(false);
        running = null;
        lowBrightnessActive = false;
        keepingScreenOn = false;
        wiredActive = false;
        wirelessActive = false;
        sendBroadcast(new Intent(STATUS_CHANGED).setPackage(getPackageName()));
        removeKeepScreenView();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static final class BootReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (!("android.intent.action.BOOT_COMPLETED".equals(action) || "android.intent.action.MY_PACKAGE_REPLACED".equals(action)) || !UsbAwakeService.hasEnabledMode(context)) {
                return;
            }
            Watchdog.schedule(context);
            try {
                context.startForegroundService(new Intent(context, (Class<?>) UsbAwakeService.class));
            } catch (IllegalStateException e) {
            } catch (SecurityException e2) {
            }
        }
    }
}

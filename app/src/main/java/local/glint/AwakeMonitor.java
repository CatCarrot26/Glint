package local.glint;

import android.content.*;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.*;

import static local.glint.UsbAwakeService.*;

/** Main-thread state shared by the system-bound listener and the foreground service.
 * Keep the same window and brightness snapshot across ownership and transport changes. */
final class AwakeMonitor {
    private static final String USB = "android.hardware.usb.action.USB_STATE";
    private static final String WIFI = "adb_wifi_enabled";
    private static AwakeMonitor instance;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final DebugBrightness brightness;
    private boolean usbRegistered, wifiRegistered, wifiOn, wired, wireless;
    private int attempts;
    private View window;
    private final Runnable retry = this::refresh;

    private AwakeMonitor(Context app) {
        this.app = app;
        brightness = new DebugBrightness(app);
    }

    static void recover(Context context) {
        if (hasEnabledMode(context)) {
            sync(context);
            WirelessDebugListener.ensureBound(context);
        } else {
            Watchdog.cancel(context);
        }
    }

    static void sync(Context context) {
        if (!hasEnabledMode(context)) WirelessDebugListener.releaseIdle();
        if (instance == null) {
            if (!hasEnabledMode(context)) {
                UsbAwakeService.protect(context, false, false);
                return;
            }
            instance = new AwakeMonitor(context.getApplicationContext());
        }
        instance.configure();
    }

    private final BroadcastReceiver usb = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_POWER_DISCONNECTED.equals(intent.getAction())) {
                wired = false;
            } else {
                readUsb(intent);
            }
            refresh();
        }
    };

    private void readUsb(Intent intent) {
        wired = intent != null && AwakePolicy.wired(usbRegistered,
                intent.getBooleanExtra("connected",false),intent.getBooleanExtra("configured",false),
                intent.getBooleanExtra("adb",false));
    }

    private final ContentObserver wifi = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) { checkWifi(); refresh(); }
    };

    private void checkWifi() {
        try {
            wifiOn = wirelessEnabled(app) && Settings.Global.getInt(app.getContentResolver(),WIFI,0)==1;
        } catch (SecurityException denied) {
            wifiOn = false;
        }
        WirelessDebugListener.observe(wifiOn);
        wireless = WirelessDebugListener.connected();
    }

    static void wirelessChanged(boolean connected) {
        if (instance == null || instance.wireless == connected) return;
        instance.wireless = connected;
        instance.refresh();
    }

    private void configure() {
        boolean wantUsb = enabled(app);
        if (wantUsb && !usbRegistered) {
            IntentFilter filter = new IntentFilter(USB);
            filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
            Intent sticky = app.registerReceiver(usb,filter,Context.RECEIVER_EXPORTED);
            usbRegistered = true;
            readUsb(sticky);
        } else if (!wantUsb && usbRegistered) {
            app.unregisterReceiver(usb);
            usbRegistered = wired = false;
        }
        if (wirelessEnabled(app) && !wifiRegistered) {
            try {
                app.getContentResolver().registerContentObserver(Settings.Global.getUriFor(WIFI),false,wifi);
                wifiRegistered = true;
            } catch (SecurityException denied) {
                android.util.Log.w("Glint","Wireless debugging observer unavailable",denied);
            }
        } else if (!wirelessEnabled(app) && wifiRegistered) {
            app.getContentResolver().unregisterContentObserver(wifi);
            wifiRegistered = false;
        }
        checkWifi();
        refresh();
        if (!hasEnabledMode(app)) instance = null;
    }

    private void attach() {
        try {
            Display display = app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if (display == null) return;
            Context context = app.createWindowContext(display,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
            View view = new View(context);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(1,1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            context.getSystemService(WindowManager.class).addView(view,params);
            window = view;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException denied) {
            android.util.Log.w("Glint","Cannot attach keep-screen window",denied);
        }
    }

    private void refresh() {
        boolean active = wired || AwakePolicy.wireless(wirelessEnabled(app),wifiOn,wireless);
        boolean want = active && Settings.canDrawOverlays(app);
        main.removeCallbacks(retry);
        if (want && window == null) {
            attach();
            if (window == null && attempts < 4) main.postDelayed(retry, 300L << attempts++);
        } else if (!want && window != null) {
            try {
                window.getContext().getSystemService(WindowManager.class).removeViewImmediate(window);
            } catch (IllegalArgumentException detached) {
                // The system already removed the window.
            }
            window = null;
        }
        if (!want || window != null) attempts = 0;
        boolean on = window != null;
        boolean dim = brightness.update(on && DebugBrightness.enabled(app));
        boolean changed = keepingScreenOn != on || lowBrightnessActive != dim;
        keepingScreenOn = on;
        lowBrightnessActive = dim;
        if (changed) app.sendBroadcast(new Intent(STATUS_CHANGED).setPackage(app.getPackageName()));
        protect(app,AwakePolicy.foreground(hasEnabledMode(app),active,WirelessDebugListener.bound()),changed);
    }
}

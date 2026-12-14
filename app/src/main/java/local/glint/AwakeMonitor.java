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
    private static final String USB = PowerLog.USB;
    private static final String WIFI = "adb_wifi_enabled";
    private static AwakeMonitor instance;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final DebugBrightness brightness;
    private boolean usbRegistered, wifiRegistered, wakeRegistered, wifiOn, wired, wireless;
    private int attempts;
    private boolean monitoring;
    private View window;
    private final Runnable retry = this::refresh;

    /** True when the switch is on and USB debugging is live but the window cannot be created. */
    static boolean overlayMissing;

    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            // The only moment a lost window matters. No timer, no polling.
            refresh();
        }
    };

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
        PowerLog.sync(context);
        if (!enabled(context) && !wirelessEnabled(context)) WirelessDebugListener.releaseIdle();
        if (instance == null) {
            if (!hasEnabledMode(context)) {
                UsbAwakeService.protect(context, false, false);
                return;
            }
            instance = new AwakeMonitor(context.getApplicationContext());
        }
        instance.configure();
    }

    private final Runnable settle = this::refresh;
    static void recheck(){ if(instance!=null)instance.refresh(); }

    private final BroadcastReceiver usb = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if(instance!=AwakeMonitor.this)return;
            refresh();
            // USB configuration can finish after the power broadcast. One non-waking recheck.
            main.removeCallbacks(settle);
            main.postDelayed(settle,1500);
        }
    };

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
        boolean wantUsb = enabled(app) || PowerLog.enabled(app);
        if (wantUsb && !usbRegistered) {
            IntentFilter filter = new IntentFilter(USB);
            filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
            filter.addAction(Intent.ACTION_POWER_CONNECTED);
            app.registerReceiver(usb,filter,Context.RECEIVER_EXPORTED);
            usbRegistered = true;

        } else if (!wantUsb && usbRegistered) {
            app.unregisterReceiver(usb);
            main.removeCallbacks(settle);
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
        if (!wakeRegistered) {
            IntentFilter wakeFilter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            wakeFilter.addAction(Intent.ACTION_USER_PRESENT);
            app.registerReceiver(wake,wakeFilter,Context.RECEIVER_EXPORTED);
            wakeRegistered = true;
        }
        refresh();
        if (!hasEnabledMode(app)) {
            if (wakeRegistered) {
                app.unregisterReceiver(wake);
                wakeRegistered = false;
            }
            instance = null;
        }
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
        if(instance!=this)return;
        boolean connected=usbRegistered && PowerLog.connected(app.registerReceiver(null,new IntentFilter(USB)));
        wired=enabled(app)&&connected;
        // addView posts its first traversal. Do not create a second window before it attaches.
        if(window!=null && !window.isAttachedToWindow() && window.getParent()==null)window=null;
        boolean active = wired || AwakePolicy.wireless(wirelessEnabled(app),wifiOn,wireless);
        boolean canOverlay = Settings.canDrawOverlays(app);
        boolean want = active && canOverlay;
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
        overlayMissing = active && !canOverlay;
        boolean dim = brightness.update(on && DebugBrightness.enabled(app));
        boolean enabledLog=PowerLog.enabled(app);
        boolean changed = keepingScreenOn != on || lowBrightnessActive != dim || monitoring!=enabledLog;
        monitoring=enabledLog;
        keepingScreenOn = on;
        lowBrightnessActive = dim;
        if(PowerLog.instance!=null)PowerLog.instance.reconcile(connected);
        if (changed) app.sendBroadcast(new Intent(STATUS_CHANGED).setPackage(app.getPackageName()));
        protect(app,monitoring || AwakePolicy.foreground(hasEnabledMode(app),active,WirelessDebugListener.bound()),changed);
    }
}

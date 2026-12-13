package local.glint;

final class AwakePolicy {
    static boolean wired(boolean usb, boolean connected, boolean configured, boolean adb) {
        return usb && connected && configured && adb;
    }

    static boolean wireless(boolean wifi, boolean debugging, boolean connected) {
        return wifi && debugging && connected;
    }

    // An unbound app cannot rely on receiving the next USB broadcast.
    static boolean foreground(boolean enabled, boolean active, boolean bound) {
        return enabled && (active || !bound);
    }
}

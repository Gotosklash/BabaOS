package tv.babaos.home;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

/**
 * Turns the separate AirPlay Receiver app (github.com/jqssun/android-airplay-server, GPL-3.0) on and off and
 * passes on its settings. BabaOS contains none of its code. The receiver only listens to apps that hold
 * Android's DUMP permission, which stick.sh gives to BabaOS.
 */
final class AirPlay {
    static final String APP = "io.github.jqssun.airplay";
    static final String[] NAMES = {"BabaOS", "Living Room", "Bedroom", "Family Room", "TV"};
    static final String[] SIZES = {"Automatic", "1080p", "720p"};
    private static final String[] SENT = {"auto", "1920x1080", "1280x720"};
    private AirPlay() { }

    static boolean here(Context c) {
        try { return c.getPackageManager().getApplicationInfo(APP, 0).enabled; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }
    static boolean allowed(Context c) { return c.checkSelfPermission(android.Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED; }

    /** Sends every choice, then starts or stops the receiver. Values that did not change have no effect there. */
    static void apply(Context c, Store s) {
        if (!here(c) || !allowed(c)) return;
        set(c, "boot_auto_start", String.valueOf(s.air));
        set(c, "auto_start", String.valueOf(s.air));
        // It has no off command. Port 1 is never allowed for an app, so the receiver fails to restart and shuts down completely.
        if (!s.air) { set(c, "server_port", "1"); return; }
        set(c, "server_name", NAMES[s.airName]);
        set(c, "require_pin", String.valueOf(s.airPin));
        set(c, "resolution", SENT[s.airSize]);
        set(c, "max_fps", s.airSlow ? "30" : "60");
        set(c, "server_port", "7000");
        keep(c);
    }
    /** Starts the receiver if it is not running. Android may have closed it to free memory. */
    static void keep(Context c) {
        if (here(c)) c.sendBroadcast(new Intent("android.intent.action.QUICKBOOT_POWERON").setClassName(APP, APP + ".BootReceiver").addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES));
    }
    private static void set(Context c, String key, String value) {
        c.sendBroadcast(new Intent(APP + ".SET_SETTING").setClassName(APP, APP + ".SettingsReceiver").addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            .putExtra("key", key).putExtra("value", value));
    }
}

package tv.babaos.home;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.FrameMetrics;
import android.view.Window;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** BabaOS: the home screen, Settings and wallpaper preview in one window. */
public class MainActivity extends Activity {
    static final int PICK = 1;
    private static final class Scene { Backdrop back; Lens lens = new Lens(); }

    Store store;
    final Handler ui = new Handler(Looper.getMainLooper());
    // One background worker. Drawing glass and loading apps never touches the main thread.
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> new Thread(r, "babaos-draw"));
    // Apps load beside it, so tiles never wait for a picture.
    final ExecutorService shelf = Executors.newSingleThreadExecutor(r -> new Thread(r, "babaos-apps"));
    private FrameLayout root;
    private Fader wall;
    Home home;
    private Season season;
    private Sleep asleep;
    Setup setup;
    private View view;
    private TextView toast;
    private Menu menu;
    private boolean started, safe, loaded;
    private Intro intro;
    private boolean fresh;
    private String played = "no";
    private volatile String wanted = "", drawn = "";
    private volatile String shownScene = "";
    private int cacheSize;
    private final Map<String, Scene> scenes = new LinkedHashMap<>(8, .75f, true);
    private List<Tile> all = new ArrayList<>();
    private int pickedWeather;
    private boolean received;

    // ---- Start and crash protection

    private SharedPreferences health() { return getSharedPreferences("health", MODE_PRIVATE); }
    private final Runnable healthy = this::startedWell;
    /** TVs often cut the stick's power. Without the second step Android may bring the old count back after that. */
    private void startedWell() {
        if (shelf.isShutdown()) return;
        shelf.execute(() -> {
            if (health().getInt("starts", 0) == 0) return;
            health().edit().putInt("starts", 0).commit();
            try {
                java.io.FileDescriptor d = android.system.Os.open(getDataDir() + "/shared_prefs", android.system.OsConstants.O_RDONLY, 0);
                android.system.Os.fsync(d);
                android.system.Os.close(d);
            } catch (android.system.ErrnoException e) { /* Android saves it a little later */ }
        });
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Three starts in a row that never stayed up: show plain controls that need nothing else to work.
        int starts = health().getInt("starts", 0);
        if (starts >= 3) { safeScreen(); return; }
        // One failed start is allowed: a power cut can lose the note that the last start went well.
        fresh = starts <= 1;
        health().edit().putInt("starts", starts + 1).commit();
        build();
    }

    private void build() {
        safe = false;
        Ui.k = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) / 1920f;
        store = new Store(this);
        Ui.calm = store.calm;
        quickSleep = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && new java.io.File(getFilesDir(), "quick-sleep").exists();
        ActivityManager am = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mem);
        cacheSize = am.isLowRamDevice() || mem.totalMem < 1600L << 20 ? 2 : 4;
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff000000);
        wall = new Fader(this, true);
        root.addView(wall, -1, -1);
        season = new Season(this);
        root.addView(season, -1, -1);
        home = new Home(this, season);
        root.addView(home, -1, -1);
        setup = new Setup(this);
        setup.setVisibility(View.INVISIBLE);
        root.addView(setup, -1, -1);
        toast = Ui.text(this, "", 29, 500, Ui.INK);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(0xfff4f5f7);
        d.setCornerRadius(Ui.px(40));
        toast.setBackground(d);
        toast.setPadding(Ui.px(40), Ui.px(22), Ui.px(40), Ui.px(22));
        toast.setAlpha(0);
        toast.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL);
        p.topMargin = Ui.px(60);
        root.addView(toast, p);
        // Only right after power-on. Coming back to BabaOS later is instant. Skipped after two failed starts.
        // (Android's own start counter goes up only after the home screen has opened, so it cannot be used.)
        if (fresh && android.os.SystemClock.elapsedRealtime() < 180000) {
            fresh = false;
            home.setAlpha(0);
            intro = new Intro(this, () -> {
                if (!Ui.calm) { home.setScaleX(1.04f); home.setScaleY(1.04f); }
                home.animate().alpha(1).scaleX(1).scaleY(1).setStartDelay(Ui.ms(160)).setDuration(Ui.ms(600)).setInterpolator(Ui.EASE).withEndAction(() -> home.animate().setStartDelay(0));
            });
            root.addView(intro, -1, -1);
        }
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        view = home;
        season.show(store.weatherShow());
        facts();
        scene(0);
        if (started) begin();
    }

    void introGone(Intro i) {
        root.removeView(i);
        played = i.born + "-" + android.os.SystemClock.uptimeMillis();
        intro = null;
        weather();
    }
    private void introReady() { if (intro != null && loaded && !shownScene.isEmpty()) intro.ready(); }

    /** Plain Android controls for when BabaOS keeps failing. */
    private void safeScreen() {
        safe = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xff0b0d12);
        TextView t = new TextView(this);
        t.setText("BabaOS stopped several times.\nTry again, or turn your original home app back on.");
        t.setTextSize(22);
        t.setTextColor(-1);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, 48);
        box.addView(t);
        Button again = add(box, "Try BabaOS again", () -> { health().edit().putInt("starts", 1).commit(); build(); });
        add(box, "Reset BabaOS settings", () -> { getSharedPreferences("choices", MODE_PRIVATE).edit().clear().commit(); health().edit().putInt("starts", 1).commit(); build(); });
        if (originalHome() != null) add(box, "Original home app", this::openOriginal);
        add(box, "Android settings", () -> start(new Intent(Settings.ACTION_SETTINGS)));
        setContentView(box);
        again.requestFocus();
    }
    private Button add(LinearLayout box, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        box.addView(b, new LinearLayout.LayoutParams(640, -2));
        return b;
    }

    // ---- Life cycle

    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (String.valueOf(i.getAction()).startsWith("android.intent.action.PACKAGE")) { ui.removeCallbacks(reload); ui.postDelayed(reload, 400); }
            else tick.run();
        }
    };
    private final Runnable reload = this::loadApps;
    /** Runs at each new minute. Uses its own timer, because some TVs stop sending Android's minute signal. (Lesson from CleanYourTV.) */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ui.removeCallbacks(this);
            if (!started || safe) return;
            if (store.rotate()) setup.refresh();
            if (asleep == null) { facts(); scene(0); season.show(store.weatherShow()); }
            ui.postDelayed(this, 60000 - System.currentTimeMillis() % 60000 + 40);
        }
    };

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (!safe) begin();
    }
    private void begin() {
        if (!received) {
            received = true;
            IntentFilter p = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            p.addAction(Intent.ACTION_PACKAGE_REMOVED);
            p.addAction(Intent.ACTION_PACKAGE_CHANGED);
            p.addDataScheme("package");
            registerReceiver(changes, p);
            IntentFilter t = new IntentFilter(Intent.ACTION_TIME_CHANGED);
            t.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            t.addAction(Intent.ACTION_LOCALE_CHANGED);
            registerReceiver(changes, t);
        }
        tick.run();
        busy();
        weather();
        loadApps();
        setup.refresh();
        ui.postDelayed(healthy, 6000);
        ui.removeCallbacks(keepAir);
        ui.postDelayed(keepAir, 5000);
    }
    @Override protected void onStop() {
        super.onStop();
        started = false;
        ui.removeCallbacks(tick);
        if (!safe) { ui.removeCallbacks(sleep); wake(); weather(); }
        ui.removeCallbacks(ahead);
        ui.removeCallbacks(keepAir);
        if (!safe) setup.stopPreparing();
        ui.removeCallbacks(healthy);
        // Leaving for another app is not a crash, however soon it happens.
        if (!safe) healthy.run();
    }
    @Override protected void onDestroy() {
        if (received) unregisterReceiver(changes);
        ui.removeCallbacksAndMessages(null);
        work.shutdownNow();
        shelf.shutdownNow();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (safe) return;
        // The Home button always lands on the first app. Coming back from Baba TV keeps your place.
        if (i.hasCategory(Intent.CATEGORY_HOME)) {
            busy();
            wake();
            if (menu != null) menu.dismiss();
            boolean seen = hasWindowFocus();
            if (view != home) showHome();
            if (seen) home.top();
        }
    }
    /** Another app needs memory: drop everything that can be drawn again. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (started || safe || level < ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) return;
        work.execute(() -> scenes.keySet().removeIf(k -> !k.equals(wanted)));
    }

    // ---- Sound. An ordinary app may change the media volume, but not the surround format.

    private android.media.AudioManager audio;
    private android.media.AudioManager audio() { return audio != null ? audio : (audio = getSystemService(android.media.AudioManager.class)); }
    private static final int MEDIA = android.media.AudioManager.STREAM_MUSIC;
    /** 0 to 1. */
    float volume() { return audio().getStreamVolume(MEDIA) / (float) Math.max(1, audio().getStreamMaxVolume(MEDIA)); }
    boolean muted() { return audio().isStreamMute(MEDIA); }
    boolean fixedVolume() { return audio().isVolumeFixed(); }
    void volume(int step) { sound(step > 0 ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER); }
    void mute(boolean on) { sound(on ? android.media.AudioManager.ADJUST_MUTE : android.media.AudioManager.ADJUST_UNMUTE); }
    private void sound(int how) {
        try { audio().adjustStreamVolume(MEDIA, how, 0); } catch (SecurityException e) { toast("Volume can’t be changed on this device"); }
    }

    // ---- Time, background and glass

    String time() {
        Calendar n = Calendar.getInstance();
        int h = n.get(Calendar.HOUR_OF_DAY);
        return (store.h24 ? String.format(Locale.US, "%02d", h) : String.valueOf(h % 12 == 0 ? 12 : h % 12)) + String.format(Locale.US, ":%02d", n.get(Calendar.MINUTE));
    }
    private void facts() { pickedWeather = home.facts(store, time()); setup.minute(); }

    /** After any choice changed. */
    void changed() {
        store.save();
        season.show(store.weatherShow());
        facts();
        scene(0);
    }

    private final Runnable sceneJob = () -> draw(store.wall, home.current(), true);
    void scene(long delay) {
        ui.removeCallbacks(sceneJob);
        ui.postDelayed(sceneJob, delay);
    }

    private String key(String id, Tile t) {
        String k = id;
        if (id.equals("glow")) { int[] c = colours(t); k += Integer.toHexString(c[0]) + "." + Integer.toHexString(c[1]) + "." + Integer.toHexString(c[2]); }
        if (id.equals("own")) k += Backdrop.own(this).lastModified();
        return k + (store.sharp ? "!" : "");
    }
    private static int[] colours(Tile t) { return t == null || t.glow == null ? new int[]{0x2f9fa8, 0x4b3bb0, 0x0f3f8f} : t.glow; }

    /** Makes whatever is missing for this background on the worker, then fades it in. */
    private void draw(String id, Tile t, boolean show) {
        String k = key(id, t), time = time(), mark = k + "|" + time + store.font + store.solid + pickedWeather;
        if (show) {
            if (mark.equals(shownScene) && k.equals(wanted)) return;
            wanted = k;
        }
        int[] c = colours(t);
        int w = pickedWeather;
        boolean sharp = store.sharp;
        work.execute(() -> {
            if (show && !k.equals(wanted)) return;
            Scene s = scenes.get(k);
            // The first picture is what everyone waits for, so it gets full speed. Later ones stay out of the way.
            Process.setThreadPriority(shownScene.isEmpty() ? Process.THREAD_PRIORITY_DISPLAY : Process.THREAD_PRIORITY_BACKGROUND);
            long t0 = System.nanoTime();
            try {
                if (s == null) {
                    Scene n = new Scene();
                    n.back = id.equals("glow") ? Backdrop.glow(c, sharp) : Backdrop.photo(this, id, sharp, show ? b -> ui.post(() -> { if (k.equals(wanted)) wall.show(b, Ui.ms(420)); }) : null);
                    s = n;
                    if (show) ui.post(() -> { if (k.equals(wanted)) { wall.show(n.back.wall, Ui.ms(420)); setup.frost(n.back.frostPic); } });
                }
                s.lens.bake(this, s.back, store, time, w);
            } catch (java.io.IOException | OutOfMemoryError e) {
                scenes.clear();
                if (id.equals("own")) ui.post(() -> { store.wall = "lake"; changed(); toast("Couldn’t open this photo"); });
                return;
            }
            long took = (System.nanoTime() - t0) / 1000000;
            if (took > 3) drawn = drawn + took + ";";
            scenes.put(k, s);
            java.util.Iterator<String> old = scenes.keySet().iterator();
            while (scenes.size() > cacheSize && old.hasNext()) if (!old.next().equals(wanted)) old.remove();
            Scene ready = s;
            Lens l = new Lens();
            l.clock = s.lens.clock; l.weather = s.lens.weather; l.tools = s.lens.tools; l.dock = s.lens.dock;
            if (show) ui.post(() -> {
                if (!k.equals(wanted)) return;
                shownScene = mark;
                wall.show(ready.back.wall, Ui.ms(420));
                home.glass(l, Ui.ms(420));
                introReady();
                setup.frost(ready.back.frostPic);
                ui.removeCallbacks(ahead);
                ui.postDelayed(ahead, 700);
            });
        });
    }
    /** While nothing moves, prepares the glow of the main apps, so switching between them is instant. */
    private final Runnable ahead = () -> {
        if (!started || !store.wall.equals("glow")) return;
        for (int i = 0; i < Math.min(cacheSize, home.tiles.size()); i++) draw("glow", home.tiles.get(i), false);
    };

    // ---- Apps

    void loadApps() {
        List<String> order = new ArrayList<>(store.order);
        List<Tile> old = all;
        shelf.execute(() -> {
            List<Tile> t = Tile.load(this, order, old);
            ui.post(() -> {
                boolean same = loaded && t.size() == all.size();
                for (int i = 0; same && i < t.size(); i++) same = t.get(i).face == all.get(i).face && t.get(i).key.equals(all.get(i).key);
                all = t;
                if (same) return;
                loaded = true;
                home.show(all, store.hidden);
                setup.refresh();
                scene(0);
                introReady();
            });
        });
    }
    List<Tile> apps() { return all; }

    /** Applies a new order or visibility straight away, without loading anything. */
    void arrange(List<Tile> next) {
        all = next;
        store.order.clear();
        for (Tile t : next) store.order.add(t.key);
        store.save();
        home.show(all, store.hidden);
        scene(0);
    }

    void open(Tile t) {
        Intent i = t.open;
        if (!start(i)) toast(t.here ? "Couldn’t open " + t.name : "No app store is available to install " + t.name);
    }

    // ---- AirPlay

    void airplay() { shelf.execute(() -> AirPlay.apply(this, store)); }
    private boolean sentAir;
    /** Soon after Home appears, and only while the remote rests. */
    private final Runnable keepAir = new Runnable() {
        @Override public void run() {
            ui.removeCallbacks(this);
            if (!idle()) { ui.postDelayed(this, 1500); return; }
            if (!sentAir) { sentAir = true; airplay(); } else if (store.air) shelf.execute(() -> AirPlay.keep(MainActivity.this));
        }
    };
    boolean start(Intent i) {
        try { startActivity(i); return true; }
        catch (ActivityNotFoundException | SecurityException e) { return false; }
    }
    /** Opens the first of the device's own screens that exists. */
    void device(String... actions) {
        for (String a : actions) if (start(new Intent(a))) return;
        if (!start(new Intent(Settings.ACTION_SETTINGS))) toast("This setting isn’t available on this device");
    }

    void menu(Tile t) {
        if (menu != null) menu.dismiss();
        menu = new Menu(this, t);
        menu.setOnDismissListener(d -> { menu = null; setup.refresh(); });
        menu.show();
    }

    void pill(int n) {
        if (n == 0) {
            // The device's own search, with the microphone if it has one.
            if (!start(new Intent("android.search.action.GLOBAL_SEARCH")) && !start(new Intent(Intent.ACTION_ASSIST)) && !start(new Intent(Intent.ACTION_SEARCH_LONG_PRESS)))
                toast("Search isn’t available on this device");
        } else { go(setup); setup.open(n == 1 ? 0 : -1); }
    }

    // ---- The original home app

    boolean isHome() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && getPackageName().equals(r.activityInfo.packageName);
    }
    /**
     * The home app the device came with, even while it is turned off. Setup screens also register as
     * home apps, but only one of their screens is off, not the whole app.
     */
    private String originalHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (int flags : new int[]{0, PackageManager.MATCH_DISABLED_COMPONENTS}) for (ResolveInfo r : getPackageManager().queryIntentActivities(i, flags)) {
            String p = r.activityInfo.packageName;
            if (p.equals(getPackageName()) || p.equals("tv.horizon.home") || r.priority < 0 || !r.activityInfo.enabled) continue;
            if (flags == 0 || !r.activityInfo.applicationInfo.enabled) return p;
        }
        return null;
    }
    /** Android's own page for that app, where it can be turned back on with the remote. */
    void openOriginal() {
        String p = originalHome();
        if (p == null || !start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p)))) toast("No other Home app found");
    }

    // ---- Seasons and the sleep screen

    /** The animation runs only while someone can see it. */
    private void weather() {
        boolean run = started && view == home && intro == null && asleep == null;
        season.run(run);
        if (run == watching) return;
        watching = run;
        if (run) getWindow().addOnFrameMetricsAvailableListener(frames, ui); else getWindow().removeOnFrameMetricsAvailableListener(frames);
    }
    private boolean watching;
    private final Window.OnFrameMetricsAvailableListener frames = (w, m, dropped) -> season.frame(m.getMetric(FrameMetrics.TOTAL_DURATION), System.nanoTime());

    /** The button shows the next one straight away. "Automatic" is chosen in Settings. */
    private void nextSeason() {
        int n = (season.kind() + 1) % Season.NAMES.length;
        store.season = n + 1;
        changed();
        setup.refresh();
        toast(store.calm && n > 0 ? "Animations are off. Reduce motion is turned on." : n == 0 ? "Home animation off" : Season.NAMES[n]);
    }

    private final Runnable sleep = this::fallAsleep;
    /** Something was pressed: the wait for the sleep screen starts again. */
    void busy() {
        ui.removeCallbacks(sleep);
        if (safe || !started || store.sleep == 0) return;
        ui.postDelayed(sleep, quickSleep ? 3000 : Sleep.MINUTES[store.sleep] * 60000L);
    }
    private boolean quickSleep; // tests in the debug build
    private void fallAsleep() {
        if (asleep != null || intro != null) return;
        if (menu != null) menu.dismiss();
        asleep = new Sleep(this, store);
        asleep.setAlpha(0);
        root.addView(asleep, -1, -1);
        asleep.animate().alpha(1).setDuration(Ui.ms(1400)).withEndAction(() -> weather());
    }
    private void wake() {
        Sleep s = asleep;
        if (s == null) return;
        asleep = null;
        tick.run();
        weather();
        s.animate().alpha(0).setDuration(Ui.ms(260)).withEndAction(() -> root.removeView(s));
    }

    // ---- Moving between screens

    void go(View to) {
        if (view == to) return;
        View from = view;
        view = to;
        weather();
        to.animate().cancel();
        from.animate().cancel();
        to.setVisibility(View.VISIBLE);
        if (to == setup) { // opaque, so home can wait underneath
            to.setAlpha(0);
            to.animate().alpha(1).setDuration(Ui.ms(200)).withEndAction(() -> { if (view == setup) from.setVisibility(View.INVISIBLE); });
        } else {
            to.setAlpha(1);
            from.animate().alpha(0).setDuration(Ui.ms(200)).withEndAction(() -> { if (view != from) from.setVisibility(View.INVISIBLE); });
        }
    }
    void showHome() {
        go(home);
        home.focusHere();
        scene(0);
    }

    /** Shows a wallpaper full screen before it is chosen. */
    void preview(String id, Runnable ready) {
        Tile t = home.current();
        String k = key(id, t);
        int[] c = colours(t);
        boolean sharp = store.sharp;
        shownScene = "";
        wanted = k;
        work.execute(() -> {
            Scene s = scenes.get(k);
            Backdrop b;
            try { b = s != null ? s.back : id.equals("glow") ? Backdrop.glow(c, sharp) : Backdrop.photo(this, id, sharp, null); }
            catch (java.io.IOException | OutOfMemoryError e) { ui.post(() -> toast("Couldn’t open this photo")); return; }
            ui.post(() -> { if (k.equals(wanted)) { wall.show(b.wall, Ui.ms(300)); ready.run(); } });
        });
    }

    void toast(String s) {
        toast.setText(s);
        toast.animate().cancel();
        toast.setTranslationY(-20 * Ui.k);
        toast.animate().alpha(1).translationY(0).setStartDelay(0).setDuration(Ui.ms(200)).withEndAction(() -> toast.animate().alpha(0).setStartDelay(2800).setDuration(Ui.ms(200)));
    }

    void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        // Many TVs ship an empty placeholder instead of a file browser.
        if (r == null || r.activityInfo.packageName.endsWith("frameworkpackagestubs")) { toast("No photo app is available"); return; }
        try { startActivityForResult(i, PICK); } catch (ActivityNotFoundException e) { toast("No photo app is available"); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null || safe) return;
        Uri u = data.getData();
        work.execute(() -> {
            java.io.File tmp = new java.io.File(getFilesDir(), "own.tmp");
            boolean ok = false;
            try (java.io.InputStream in = getContentResolver().openInputStream(u); java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] b = new byte[65536];
                long total = 0;
                for (int n; in != null && (n = in.read(b)) > 0 && total < 60L << 20; total += n) out.write(b, 0, n);
                ok = total > 0;
            } catch (java.io.IOException | SecurityException e) { /* reported below */ }
            ok = ok && tmp.renameTo(Backdrop.own(this));
            boolean good = ok;
            ui.post(() -> { if (good) setup.preview("own"); else toast("Couldn’t open this photo"); });
        });
    }

    /** One line of state for testing: adb shell dumpsys activity tv.babaos.home */
    @Override public void dump(String prefix, java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        if (safe) { out.println("BABA safe"); return; }
        View f = menu != null && menu.getWindow() != null ? menu.getWindow().getDecorView().findFocus() : root.findFocus();
        CharSequence d = f == null ? "none" : f instanceof TextView ? ((TextView) f).getText() : f.getContentDescription();
        StringBuilder names = new StringBuilder();
        for (Tile t : home.tiles) names.append(t.name).append(';');
        out.println("BABA view=" + (intro != null ? "intro" : menu != null ? "menu" : view == home ? "home" : setup.state()) + "|focus=" + d + "|wall=" + store.wall + "|scene=" + shownScene + "|wanted=" + wanted + "|intro=" + played + "|starts=" + health().getInt("starts", 0) + "|drawms=" + drawn + "|season=" + season.state() + "|asleep=" + (asleep != null) + "|home=" + isHome() + "|apps=" + names);
    }

    // ---- Remote control

    private long lastKey;
    private int woke;
    /** True when Home is on screen and nothing is fading. */
    boolean atHome() { return view == home && menu == null; }
    /** True when no key was pressed for a moment, so a little work cannot disturb an animation. */
    boolean idle() { return android.os.SystemClock.uptimeMillis() - lastKey > 700 && intro == null; }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        lastKey = android.os.SystemClock.uptimeMillis();
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (safe) return k == KeyEvent.KEYCODE_BACK || super.dispatchKeyEvent(e);
        busy();
        // The first press only wakes the screen.
        if (asleep != null) { if (down) { woke = k; wake(); } return true; }
        if (woke == k) { if (!down) woke = 0; return true; }
        woke = 0;
        // The PatchWall button.
        if (k == KeyEvent.KEYCODE_BUTTON_5) { if (down && e.getRepeatCount() == 0 && view == home && intro == null) nextSeason(); return true; }
        // Nothing can be chosen before it can be seen. Volume and power keys still work.
        if (intro != null && (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_SEARCH || k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_CENTER)) return true;
        if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
            if (!down && !e.isCanceled()) back();
            return true;
        }
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE) ui.postDelayed(setup::loudness, 200);
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0, dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx != 0 || dy != 0) {
            if (down) { if (view == home) home.move(dx, dy, e.getRepeatCount() > 0); else setup.move(dx, dy); }
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU && view == home) {
            if (!down && home.at >= 0 && home.current() != null) menu(home.current());
            return true;
        }
        if (k == KeyEvent.KEYCODE_SEARCH) { if (!down) pill(0); return true; }
        return super.dispatchKeyEvent(e);
    }

    private void back() {
        if (view != home) { if (!setup.back()) showHome(); return; }
        // A home screen has nowhere to go back to. As an ordinary app it steps aside.
        if (home.at != 0) home.top(); else if (!isHome()) moveTaskToBack(true);
    }
}

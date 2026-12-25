package tv.babaos.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import android.view.Gravity;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Settings: categories on the left, options on the right. Also the full-screen wallpaper preview. */
final class Setup extends FrameLayout {
    private static final int NET = 0, WALL = 1, AV = 2, APPS = 3, REMOTE = 4, TIME = 5, ACCESS = 6, SYSTEM = 7, ORDER = 8, MIRROR = 9, SEASON = 10;
    private static int parent(int page) { return page == ORDER ? APPS : page == SEASON ? WALL : page >= MIRROR ? AV : page; }
    private static final String[] NAMES = {"Network", "Wallpaper", "Display & Sound", "Apps", "Remotes & Bluetooth", "Time & Weather", "Accessibility", "System"};
    private static final int[] ICONS = {R.drawable.ic_wifi, R.drawable.ic_photo, R.drawable.ic_screen, R.drawable.ic_apps, R.drawable.ic_remote, R.drawable.ic_time, R.drawable.ic_person, R.drawable.ic_system};

    private final MainActivity host;
    private final Fader frost;
    private final FrameLayout main, look;
    private final View[] cats = new View[NAMES.length];
    /** Every page is built once, ahead of time and while the remote is idle. Changing category only shows another one. */
    private static final class Page { ScrollView scroll; LinearLayout pane; final List<View> items = new ArrayList<>(); boolean stale = true; }
    private final Page[] pages = new Page[SEASON + 1];
    // The page on screen, or the one being built.
    private ScrollView scroll;
    private LinearLayout pane;
    private List<View> items;
    private final List<View> clocks = new ArrayList<>();
    private TextView online;
    private View level, silent;
    private final View set;
    private final TextView lookName;
    private final Map<String, Bitmap> small = new HashMap<>();
    /** Cards whose picture is still being loaded. */
    private final Map<String, List<Fader.Pic>> waiting = new HashMap<>();
    private int cat = WALL, shown = -1;
    private String trying;
    /** Set while a page is rebuilt. Android moves the selection to the first category then, which must not count as a choice. */
    private boolean quiet;

    Setup(MainActivity host) {
        super(host);
        this.host = host;
        frost = new Fader(host, true);
        addView(frost, -1, -1);
        main = new FrameLayout(host);
        main.setClipChildren(false);
        addView(main, -1, -1);
        Ui.at(main, Ui.text(host, "Settings", 60, 700, Ui.WHITE), 124, 76, 0, 0);
        for (int i = 0; i < NAMES.length; i++) {
            int n = i;
            LinearLayout l = new LinearLayout(host);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(Ui.px(28), 0, Ui.px(28), 0);
            l.addView(Ui.icon(host, ICONS[i], Ui.WHITE, Ui.INK), new LinearLayout.LayoutParams(Ui.px(36), Ui.px(36)));
            TextView t = label(host, NAMES[i], 32, Ui.WHITE, Ui.INK);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = Ui.px(26);
            l.addView(t, p);
            l.setBackground(glass(44, 0, 0x26ffffff));
            l.setFocusable(true);
            l.setContentDescription(NAMES[i]);
            l.setOnClickListener(v -> enter());
            l.setOnFocusChangeListener((v, has) -> { if (has && !quiet && (cat != n || shown != n)) { cat = n; host.ui.removeCallbacks(build); if (pages[n].stale) host.ui.postDelayed(build, 60); else build(); mark(); } });
            cats[i] = Ui.at(main, l, 96, 178 + 96 * i, 540, 88);
        }
        for (int i = 0; i < pages.length; i++) {
            ScrollView v = new ScrollView(host) {
                /** Keeps the selected row clear of both edges, and shows the title again at the first one. */
                @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
                    if (getChildCount() == 0) return 0;
                    int y = getScrollY(), h = getHeight(), gap = Ui.px(64), to = y;
                    if (r.top < Ui.px(220)) to = 0;
                    else if (r.bottom + gap > y + h) to = r.bottom + gap - h;
                    else if (r.top - gap < y) to = r.top - gap;
                    int end = getChildAt(0).getHeight() + getPaddingTop() + getPaddingBottom() - h;
                    return Math.max(0, Math.min(to, end)) - y;
                }
            };
            v.setVerticalScrollBarEnabled(false);
            v.setOverScrollMode(OVER_SCROLL_NEVER);
            v.setClipToPadding(false);
            v.setClipChildren(false);
            v.setPadding(Ui.px(24), Ui.px(72), Ui.px(24), Ui.px(72));
            v.setFocusable(false);
            LinearLayout l = new LinearLayout(host);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setClipChildren(false);
            l.setClipToPadding(false);
            v.addView(l, -1, -2);
            // Invisible, not gone: Android still measures it, so showing it needs no layout.
            v.setVisibility(INVISIBLE);
            Ui.at(main, v, 716, 0, 1132, 1080);
            pages[i] = new Page();
            pages[i].scroll = v;
            pages[i].pane = l;
        }
        use(pages[cat]);

        look = new FrameLayout(host);
        look.setVisibility(GONE);
        View shade = new View(host);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xbf06080e, 0x0006080e}));
        Ui.at(look, shade, 0, 670, 1920, 410);
        lookName = Ui.text(host, "", 56, 700, Ui.WHITE);
        Ui.at(look, lookName, 96, 924, 0, 0);
        set = plain(host, "Set wallpaper", 84);
        set.setOnClickListener(v -> { host.store.wall = trying; host.store.slot = 0; if (host.store.auto > 0) host.store.auto = 0; host.changed(); endPreview(); host.toast("Wallpaper updated"); });
        Ui.at(look, set, 1240, 916, 320, 84);
        View cancel = plain(host, "Cancel", 84);
        cancel.setOnClickListener(v -> back());
        Ui.at(look, cancel, 1590, 916, 234, 84);
        for (View v : new View[]{set, cancel}) {
            TextView t = (TextView) v;
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, 0, 0, 0);
            t.setBackground(glass(42, 0x9e0c0f16, 0x9e0c0f16));
        }
        addView(look, -1, -1);
    }

    // ---- Building blocks

    private static GradientDrawable shape(float r, int color, boolean rim) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(Ui.px(r));
        if (rim) d.setStroke(Math.max(1, Math.round(1.5f * Ui.k)), 0x30ffffff);
        return d;
    }
    private static StateListDrawable glass(float r, int normal, int selected) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, shape(r, 0xf4ffffff, false));
        d.addState(new int[]{android.R.attr.state_selected}, shape(r, selected, true));
        d.addState(new int[]{}, shape(r, normal, normal != 0));
        return d;
    }
    private static TextView label(MainActivity c, String s, float size, int normal, int focused) {
        TextView t = Ui.text(c, s, size, 400, normal);
        t.setTextColor(Ui.focus(normal, focused));
        t.setDuplicateParentStateEnabled(true);
        return t;
    }
    /** A row with only words. */
    static View plain(MainActivity c, String s, float h) {
        TextView t = Ui.text(c, s, 31, 500, Ui.WHITE);
        t.setTextColor(Ui.focus(Ui.WHITE, Ui.INK));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Ui.px(30), 0, Ui.px(30), 0);
        t.setBackground(glass(34, 0, 0));
        t.setFocusable(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.px(h)));
        return t;
    }

    private static final class Switch extends View {
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Switch(MainActivity c, boolean on) { super(c); this.on = on; setDuplicateParentStateEnabled(true); }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        @Override protected void onDraw(Canvas g) {
            boolean f = false;
            for (int s : getDrawableState()) f |= s == android.R.attr.state_focused;
            float h = getHeight(), r = h / 2;
            p.setColor(on ? f ? 0xff2f6fe4 : 0xff4c8dff : f ? 0xff9aa0ab : 0x3bffffff);
            g.drawRoundRect(0, 0, getWidth(), h, r, r, p);
            p.setColor(-1);
            g.drawCircle(on ? getWidth() - r : r, r, r - 5 * Ui.k, p);
        }
    }

    private static final String VOLUME = "volume";
    /** The volume bar. It reads the real level each time it is drawn. */
    private static final class Level extends View {
        private final MainActivity host;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Level(MainActivity c) {
            super(c);
            host = c;
            p.setTypeface(Ui.font(c, 400));
            p.setTextSize(29 * Ui.k);
            p.setTextAlign(Paint.Align.RIGHT);
            setDuplicateParentStateEnabled(true);
        }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        @Override protected void onDraw(Canvas g) {
            boolean f = false, off = host.muted();
            for (int s : getDrawableState()) f |= s == android.R.attr.state_focused;
            float v = host.volume(), w = getWidth() - 110 * Ui.k, y = getHeight() / 2f, r = 6 * Ui.k;
            p.setColor(f ? 0x3310131a : 0x3bffffff);
            g.drawRoundRect(0, y - r, w, y + r, r, r, p);
            p.setColor(off ? 0xff9aa0ab : f ? 0xff2f6fe4 : 0xff4c8dff);
            if (v > 0) g.drawRoundRect(0, y - r, Math.max(2 * r, w * v), y + r, r, r, p);
            p.setColor(f ? 0xb810131a : 0xd0ffffff);
            g.drawText(Math.round(v * 100) + "%", getWidth(), y + 10 * Ui.k, p);
        }
    }

    private static final int OUT = R.drawable.ic_out, NEXT = R.drawable.ic_next;

    /** end: a switch (Boolean), words (String) or an icon (Integer). */
    private void row(String name, String sub, Object end, Runnable tap) {
        LinearLayout l = new LinearLayout(host);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(Ui.px(34), Ui.px(14), Ui.px(34), Ui.px(14));
        l.setMinimumHeight(Ui.px(96));
        boolean sharp = host.store.sharp;
        l.setBackground(glass(34, sharp ? 0xff262a33 : 0x1fffffff, 0));
        LinearLayout words = new LinearLayout(host);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setDuplicateParentStateEnabled(true);
        words.addView(label(host, name, 32, Ui.WHITE, Ui.INK));
        if (!sub.isEmpty()) {
            TextView s = label(host, sub, 25, sharp ? Ui.WHITE : 0xc9ffffff, 0xb810131a);
            s.setPadding(0, Ui.px(5), 0, 0);
            words.addView(s);
        }
        l.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        String say = name + (sub.isEmpty() ? "" : ", " + sub);
        if (end instanceof Boolean) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.px(76), Ui.px(44));
            p.leftMargin = Ui.px(24);
            l.addView(new Switch(host, (Boolean) end), p);
            say += (Boolean) end ? ", on" : ", off";
        } else if (end instanceof String) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = Ui.px(24);
            l.addView(label(host, (String) end, 29, sharp ? Ui.WHITE : 0xd0ffffff, 0xb810131a), p);
            say += ", " + end;
        } else if (end instanceof View) l.addView((View) end, new LinearLayout.LayoutParams(Ui.px(440), Ui.px(44)));
        else l.addView(Ui.icon(host, (Integer) end, 0xbfffffff, 0xbf10131a), new LinearLayout.LayoutParams(Ui.px(30), Ui.px(30)));
        l.setContentDescription(say);
        l.setFocusable(true);
        l.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = Ui.px(10);
        pane.addView(l, p);
        items.add(l);
    }

    private TextView info(String name, String value) {
        LinearLayout l = new LinearLayout(host);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(Ui.px(32), 0, Ui.px(34), 0);
        l.addView(Ui.text(host, name, 32, 400, Ui.WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        TextView t = Ui.text(host, value, 29, 400, host.store.sharp ? Ui.WHITE : 0xd0ffffff);
        l.addView(t);
        pane.addView(l, new LinearLayout.LayoutParams(-1, Ui.px(84)));
        return t;
    }

    /** A picture card. Its frame shows while selected and its tick marks the current choice. */
    private View card(GridLayout into, String name, View art, float h, boolean current, Runnable tap) {
        FrameLayout f = new FrameLayout(host);
        f.setClipChildren(false);
        Ui.at(f, art, 8, 8, 340, h);
        View frame = new View(host);
        GradientDrawable on = new GradientDrawable();
        on.setCornerRadius(Ui.px(23));
        on.setStroke(Ui.px(4), -1);
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, on);
        frame.setBackground(d);
        frame.setDuplicateParentStateEnabled(true);
        Ui.at(f, frame, 0, 0, 356, h + 16);
        TextView t = Ui.text(host, name, 26, 400, host.store.sharp ? Ui.WHITE : 0xd0ffffff);
        Ui.at(f, t, 12, h + 20, 0, 0);
        if (current) {
            FrameLayout tick = new FrameLayout(host);
            tick.setBackground(shape(21, -1, false));
            android.widget.ImageView i = new android.widget.ImageView(host);
            i.setImageResource(R.drawable.ic_tick);
            i.setColorFilter(Ui.INK);
            tick.addView(i, new LayoutParams(Ui.px(26), Ui.px(26), Gravity.CENTER));
            Ui.at(f, tick, 294, 20, 42, 42);
        }
        f.setFocusable(true);
        f.setContentDescription(name + (current ? ", selected" : ""));
        f.setOnClickListener(v -> tap.run());
        f.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.04f : 1).scaleY(has ? 1.04f : 1).setDuration(Ui.ms(160)).setInterpolator(Ui.EASE));
        GridLayout.LayoutParams p = new GridLayout.LayoutParams();
        p.width = Ui.px(356);
        p.height = Ui.px(h + 60);
        p.rightMargin = Ui.px(6);
        p.bottomMargin = Ui.px(14);
        into.addView(f, p);
        items.add(f);
        return f;
    }

    private GridLayout cards() {
        GridLayout g = new GridLayout(host);
        g.setColumnCount(3);
        g.setClipChildren(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = -Ui.px(8);
        p.bottomMargin = Ui.px(16);
        pane.addView(g, p);
        return g;
    }

    /** Rounded thumbnail, loaded on a worker the first time and then kept. */
    private void thumb(String id, Fader.Pic into) {
        String k = id.equals("own") ? id + Backdrop.own(host).lastModified() : id;
        Bitmap b = small.get(k);
        if (b != null) { into.set(b); return; }
        List<Fader.Pic> l = waiting.get(k);
        if (l != null) { l.add(into); return; }
        waiting.put(k, l = new ArrayList<>());
        l.add(into);
        host.shelf.execute(() -> {
            Bitmap made = makeThumb(id);
            host.ui.post(() -> { small.put(k, made); for (Fader.Pic p : waiting.remove(k)) p.set(made); });
        });
    }
    private Bitmap makeThumb(String id) {
        int w = Ui.px(340), h = Ui.px(191);
        Bitmap art;
        if (id.equals("glow")) {
            art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas g = new Canvas(art);
            Paint p = new Paint(Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xff2f9fa8, 0xff4b3bb0, 0xff0a1030}, null, Shader.TileMode.CLAMP));
            g.drawPaint(p);
        } else try { art = id.equals("own") ? Backdrop.cover(host, id, w, h) : fit(android.graphics.BitmapFactory.decodeStream(host.getAssets().open("walls/" + id + "-small.jpg")), w, h); }
        catch (java.io.IOException e) { art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawRoundRect(0, 0, w, h, Ui.px(16), Ui.px(16), p);
        return Ui.gpu(out);
    }
    private static Bitmap fit(Bitmap b, int w, int h) { return Bitmap.createScaledBitmap(b, w, h, true); }

    // ---- The pages

    private final Runnable build = this::build;
    /** Shows the page for the current category. It is only built here if it was not ready yet. */
    private void build() {
        host.ui.removeCallbacks(build);
        quiet = true;
        Page p = pages[cat];
        if (p.stale) make(cat);
        if (shown != cat) {
            if (shown >= 0) pages[shown].scroll.setVisibility(INVISIBLE);
            p.scroll.scrollTo(0, 0);
            p.scroll.setVisibility(VISIBLE);
            shown = cat;
        }
        use(p);
        quiet = false;
        if (cat == NET) { String c = connection(); if (!c.contentEquals(online.getText())) online.setText(c); }
        if (cat == TIME) minute();
        if (cat == AV) loudness();
        mark();
    }
    /** The volume may also have changed from the remote or another app. */
    void loudness() {
        if (level == null) return;
        ((ViewGroup) level).getChildAt(1).invalidate();
        level.setContentDescription("Volume, " + Math.round(host.volume() * 100) + " percent");
        if (shown == AV && getVisibility() == VISIBLE && !silent.getTag().equals(host.muted())) refresh();
    }
    private void use(Page p) { scroll = p.scroll; pane = p.pane; items = p.items; }
    /** The small clocks draw the time themselves. */
    void minute() { for (View v : clocks) v.invalidate(); }

    /** Builds one waiting page at a time, and never while the remote is in use. */
    private final Runnable prepare = this::prepare;
    private void prepare() {
        host.ui.removeCallbacks(prepare);
        if (!host.idle()) { host.ui.postDelayed(prepare, 500); return; }
        for (int i = 0; i < pages.length; i++) if (pages[i].stale) {
            make(i);
            draw(i);
            host.ui.postDelayed(prepare, 120);
            return;
        }
    }
    /**
     * Draws a finished page once while Home is showing, too faint to see (1 of 255 steps). The graphics
     * chip then has its shapes, letters and pictures ready, so the first real look has no slow frame.
     */
    private void draw(int i) {
        if (getVisibility() == VISIBLE || !host.atHome()) return;
        View v = pages[i].scroll;
        postOnAnimationDelayed(() -> {
            if (!host.atHome() || !host.idle()) return;
            animate().cancel();
            setAlpha(.0045f);
            v.setVisibility(VISIBLE);
            setVisibility(VISIBLE);
            postOnAnimationDelayed(() -> {
                if (i != shown) v.setVisibility(INVISIBLE);
                if (host.atHome()) setVisibility(INVISIBLE);
            }, 40);
        }, 16);
    }
    private void prepareSoon() { host.ui.removeCallbacks(prepare); host.ui.postDelayed(prepare, 900); }
    void stopPreparing() { host.ui.removeCallbacks(prepare); }

    private void make(int page) {
        Store s = host.store;
        use(pages[page]);
        pages[page].stale = false;
        pane.removeAllViews();
        items.clear();
        if (page == TIME) clocks.clear();
        TextView h = Ui.text(host, page == ORDER ? "Home screen apps" : page == MIRROR ? "Screen mirroring" : page == SEASON ? "Home animation" : NAMES[page], 40, 600, Ui.WHITE);
        h.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, Ui.px(72));
        hp.leftMargin = Ui.px(32);
        hp.bottomMargin = Ui.px(26);
        pane.addView(h, hp);
        switch (page) {
            case NET:
                online = info("Connection", connection());
                row("Wi-Fi networks", "Connect to a wireless network", OUT, () -> host.device(Settings.ACTION_WIFI_SETTINGS));
                row("Advanced network settings", "", OUT, () -> host.device(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_WIFI_SETTINGS));
                break;
            case WALL: {
                GridLayout g = cards();
                List<String[]> walls = new ArrayList<>(java.util.Arrays.asList(Backdrop.WALLS));
                if (Backdrop.own(host).exists()) walls.add(new String[]{"own", "My photo"});
                for (String[] w : walls) {
                    Fader.Pic p = new Fader.Pic(host);
                    thumb(w[0], p);
                    card(g, w[1], p, 191, w[0].equals(s.wall), () -> preview(w[0])).setTag(w[0]);
                }
                row("Home animation", "Seasonal effects for the Home screen", s.season == 0 ? "Automatic" : Season.NAMES[s.season - 1], () -> sub(SEASON));
                row("Change automatically", "Rotate through the wallpapers", Store.AUTO[s.auto], () -> { s.auto = (s.auto + 1) % 3; s.slot = 0; s.rotate(); host.changed(); refresh(); });
                row("Use my own photo", "", NEXT, host::pickPhoto);
                break;
            }
            case SEASON: {
                String[] sub = {"", "Falling leaves that settle on the dock", "Snowfall that builds up on the dock", "Soft, warm sunlight", "Light rain that splashes on the dock"};
                row("Automatic", "Matches the season. Currently " + Season.NAMES[Season.now()].toLowerCase(java.util.Locale.US), s.season == 0 ? R.drawable.ic_tick : "", () -> season(0));
                for (int i = 1; i <= Season.NAMES.length; i++) {
                    int n = i % Season.NAMES.length;
                    row(Season.NAMES[n], sub[n], s.season == n + 1 ? R.drawable.ic_tick : "", () -> season(n + 1));
                }
                if (s.calm) note("Animations are off because Reduce motion is turned on in Accessibility.");
                break;
            }
            case AV:
                row("Screen", "Resolution, refresh rate and HDR", OUT, () -> host.device("com.android.tv.settings.DISPLAY_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SOUND_SETTINGS));
                if (!host.fixedVolume()) {
                    row("Volume", "Press left or right to adjust", new Level(host), () -> { });
                    level = items.get(items.size() - 1);
                    level.setTag(VOLUME);
                    row("Mute", "", host.muted(), () -> { host.mute(!host.muted()); refresh(); });
                    silent = items.get(items.size() - 1);
                    silent.setTag(host.muted());
                }
                row("AirPlay", !AirPlay.here(host) ? "AirPlay Receiver is not installed" : AirPlay.allowed(host) ? "Stream from your iPhone, iPad or Mac" : "Permission required", s.air && AirPlay.here(host), () -> {
                    if (!AirPlay.here(host)) { host.toast("AirPlay Receiver is not installed"); return; }
                    s.air = !s.air;
                    air();
                });
                row("Screen mirroring", "Name, PIN and video quality", NEXT, () -> sub(MIRROR));
                row("Sleep screen", "Show a clock on a black screen when idle", s.sleep == 0 ? "Off" : Sleep.MINUTES[s.sleep] + " minutes", () -> { s.sleep = (s.sleep + 1) % Sleep.MINUTES.length; host.changed(); refresh(); });
                row("Navigation sounds", "", s.sounds, () -> { s.sounds = !s.sounds; host.changed(); refresh(); });
                break;
            case MIRROR:
                row("Name", "How this TV appears on your devices", AirPlay.NAMES[s.airName], () -> { s.airName = (s.airName + 1) % AirPlay.NAMES.length; air(); });
                row("Require PIN", "Show a code on this TV when a device connects", s.airPin, () -> { s.airPin = !s.airPin; air(); });
                row("Resolution", "A lower resolution can help on slow Wi-Fi", AirPlay.SIZES[s.airSize], () -> { s.airSize = (s.airSize + 1) % AirPlay.SIZES.length; air(); });
                row("Frame rate", "Higher frame rates look smoother", s.airSlow ? "Up to 30 fps" : "Up to 60 fps", () -> { s.airSlow = !s.airSlow; air(); });
                note("To connect, open Control Center on your iPhone or iPad, tap Screen Mirroring and select " + AirPlay.NAMES[s.airName] + ". Protected video, such as in the Apple TV app, can’t be mirrored.");
                break;
            case APPS: {
                row("Home screen apps", "Choose which apps appear and in what order", NEXT, () -> sub(ORDER));
                row("Baba TV channels", "Add or remove a playlist", NEXT, () -> { for (Tile t : host.apps()) if (t.key.equals(Tile.LIVE)) host.open(t); });
                row("Manage installed apps", "View storage and permissions, or uninstall apps", OUT, () -> host.device(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS));
                break;
            }
            case ORDER: {
                int n = 0;
                for (Tile t : host.apps()) {
                    boolean hidden = s.hidden.contains(t.key);
                    row(t.name, t.here ? "" : "Not installed", hidden ? "Hidden" : ++n <= 4 ? "Dock" : "More apps", () -> host.menu(t));
                }
                break;
            }
            case REMOTE:
                row("Pair a new device", "Remotes, headphones, speakers and game controllers", OUT, () -> host.device("com.google.android.intent.action.CONNECT_INPUT", Settings.ACTION_BLUETOOTH_SETTINGS));
                row("Connected devices", "", OUT, () -> host.device(Settings.ACTION_BLUETOOTH_SETTINGS, "com.google.android.intent.action.CONNECT_INPUT"));
                break;
            case TIME: {
                GridLayout g = cards();
                for (int i = 0; i < 3; i++) {
                    int n = i;
                    View v = new View(host) {
                        @Override protected void onDraw(Canvas c) {
                            c.scale(Ui.k, Ui.k);
                            Digits.draw(host, c, host.time(), 170, n == 0 ? 24 : 41, n == 0 ? 102 : 68, n, -1);
                        }
                    };
                    clocks.add(v);
                    v.setBackground(shape(16, s.sharp ? 0xff262a33 : 0x1fffffff, false));
                    card(g, Digits.NAMES[i], v, 150, i == s.font, () -> { s.font = n; host.changed(); refresh(); });
                }
                row("24-hour clock", "", s.h24, () -> { s.h24 = !s.h24; host.changed(); refresh(); });
                row("Clock style", "", s.solid ? "Solid" : "Glass", () -> { s.solid = !s.solid; host.changed(); refresh(); });
                row("Date and time zone", "", OUT, () -> host.device(Settings.ACTION_DATE_SETTINGS));
                row("Show weather", "Displays sample data until a weather service is added", s.weather, () -> { s.weather = !s.weather; host.changed(); refresh(); });
                row("Temperature", "", s.fahr ? "Fahrenheit" : "Celsius", () -> { s.fahr = !s.fahr; host.changed(); refresh(); });
                break;
            }
            case ACCESS:
                row("Reduce motion", "Turn off interface animations", s.calm, () -> { s.calm = !s.calm; host.changed(); refresh(); });
                row("High contrast", "Make text easier to read", s.sharp, () -> { s.sharp = !s.sharp; host.changed(); refresh(); });
                row("Captions", "", OUT, () -> host.device(Settings.ACTION_CAPTIONING_SETTINGS, Settings.ACTION_ACCESSIBILITY_SETTINGS));
                row("Screen reader and more", "", OUT, () -> host.device(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                break;
            default:
                info("BabaOS", "Version 0.1");
                row("Storage", "", OUT, () -> host.device(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
                row("Software update", "Check for system updates", OUT, () -> host.device("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS));
                row("All device settings", "", OUT, () -> host.device(Settings.ACTION_SETTINGS));
                row("Restore original Home screen", "Open the settings needed to switch back", OUT, host::openOriginal);
        }
        if (shown >= 0) use(pages[shown]);
    }
    private void sub(int page) { from = items.indexOf(findFocus()); cat = page; build(); focus(0); }
    /** From a page inside a category back to the row that opened it. */
    private boolean up() {
        if (cat == parent(cat)) return false;
        cat = parent(cat);
        build();
        focus(Math.max(0, from));
        return true;
    }
    private int from;
    private void season(int n) { host.store.season = n; host.changed(); refresh(); }
    private void air() { host.changed(); host.airplay(); refresh(); }

    private void note(String s) {
        TextView t = Ui.text(host, s, 26, 400, host.store.sharp ? Ui.WHITE : 0xc9ffffff);
        t.setSingleLine(false);
        t.setLineSpacing(Ui.px(8), 1);
        t.setPadding(Ui.px(34), Ui.px(10), Ui.px(34), Ui.px(20));
        pane.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    private void mark() { for (int i = 0; i < cats.length; i++) cats[i].setSelected(i == parent(cat)); }

    private String connection() {
        ConnectivityManager m = host.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = m.getNetworkCapabilities(m.getActiveNetwork());
        if (n == null) return "Not connected";
        String s = n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "Wired" : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : "Connected";
        return n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? s : s + ", no internet";
    }

    // ---- Moving around

    void frost(Bitmap b) { frost.show(b, getVisibility() == VISIBLE ? Ui.ms(420) : 0); }

    /** which: a category, or -1 for the one that was open last. */
    void open(int which) {
        if (which >= 0) cat = which; else cat = parent(cat);
        build();
        cats[cat].requestFocus();
        endLook();
    }
    /** Rebuilds the open page and keeps the selection where it is. */
    void refresh() {
        for (Page p : pages) p.stale = true;
        prepareSoon();
        if (getVisibility() != VISIBLE || shown < 0) return;
        int f = -1;
        for (int i = 0; i < items.size(); i++) if (items.get(i).isFocused()) f = i;
        int y = scroll.getScrollY();
        build();
        if (f >= 0) { focus(f); scroll.scrollTo(0, y); }
    }
    private void focus(int i) { if (!items.isEmpty()) items.get(Math.max(0, Math.min(i, items.size() - 1))).requestFocus(); }

    private void enter() {
        if (shown != cat) build();
        int f = 0;
        if (cat == TIME) f = host.store.font;
        if (cat == WALL) for (int i = 0; i < items.size(); i++) if (host.store.wall.equals(items.get(i).getTag())) f = i;
        focus(f);
    }

    void move(int dx, int dy) {
        View a = findFocus(), to = null;
        if (a == null) { if (look.getVisibility() == VISIBLE) set.requestFocus(); else cats[parent(cat)].requestFocus(); return; }
        if (look.getVisibility() == VISIBLE) { to = dx == 0 ? null : a.focusSearch(dx > 0 ? FOCUS_RIGHT : FOCUS_LEFT); if (to != null && to.getParent() != look) to = null; }
        else {
            int c = -1, i = items.indexOf(a);
            for (int j = 0; j < cats.length; j++) if (cats[j] == a) c = j;
            if (c >= 0) {
                if (dx > 0) { sound(dx, dy); enter(); return; }
                if (dy != 0 && c + dy >= 0 && c + dy < cats.length) to = cats[c + dy];
            } else if (i >= 0 && dx != 0 && a.getTag() == VOLUME) {
                host.volume(dx);
                sound(dx, dy);
                loudness();
            } else if (i >= 0) to = next(i, dx, dy);
        }
        if (to != null) { sound(dx, dy); to.requestFocus(); }
    }
    /** Cards sit three to a row above the plain rows. */
    private View next(int i, int dx, int dy) {
        int n = 0;
        while (n < items.size() && items.get(n).getParent() instanceof GridLayout) n++;
        if (dx < 0 && (i >= n || i % 3 == 0)) { if (up()) return null; return cats[cat]; }
        if (dx != 0) return i < n && i % 3 < 2 && i + 1 < n ? items.get(i + 1 * dx) : dx < 0 && i < n ? items.get(i - 1) : null;
        int to;
        if (i < n) to = dy < 0 ? i - 3 : i + 3 < n ? i + 3 : i / 3 < (n - 1) / 3 ? n - 1 : n;
        else to = i + dy < n && dy < 0 ? n > 0 ? (n - 1) / 3 * 3 : -1 : i + dy;
        return to >= 0 && to < items.size() ? items.get(to) : null;
    }
    private void sound(int dx, int dy) { if (host.store.sounds) playSoundEffect(dx < 0 ? SoundEffectConstants.NAVIGATION_LEFT : dx > 0 ? SoundEffectConstants.NAVIGATION_RIGHT : dy < 0 ? SoundEffectConstants.NAVIGATION_UP : SoundEffectConstants.NAVIGATION_DOWN); }

    String state() { return look.getVisibility() == VISIBLE ? "preview" : "settings" + cat; }

    /** Returns false when Settings itself should close. */
    boolean back() {
        if (look.getVisibility() == VISIBLE) { endPreview(); host.scene(0); return true; }
        if (up()) return true;
        if (items.contains(findFocus())) { cats[cat].requestFocus(); return true; }
        return false;
    }

    void preview(String id) {
        trying = id;
        String name = "My photo";
        for (String[] w : Backdrop.WALLS) if (w[0].equals(id)) name = w[1];
        lookName.setText(name);
        host.preview(id, () -> {
            look.setVisibility(VISIBLE);
            set.requestFocus();
            main.setVisibility(INVISIBLE);
            frost.animate().alpha(0).setDuration(Ui.ms(250));
        });
    }
    private void endLook() {
        look.setVisibility(GONE);
        main.setVisibility(VISIBLE);
        frost.animate().cancel();
        frost.setAlpha(1);
    }
    private void endPreview() {
        main.setVisibility(VISIBLE);
        pages[WALL].stale = true;
        build();
        cats[cat].requestFocus();
        for (int i = 0; i < items.size(); i++) if (trying != null && trying.equals(items.get(i).getTag())) focus(i);
        endLook();
    }
}

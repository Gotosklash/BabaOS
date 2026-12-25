package tv.babaos.home;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The home screen. Everything is laid out once. After that only position, size and opacity change. */
final class Home extends FrameLayout {
    private final MainActivity host;
    private final FrameLayout page, grid;
    private final Fader clock, weather, tools, dock;
    private final TextView date, title, hint, label;
    private final View clockWords;
    private final LinearLayout facts;
    private final TextView[] fact = new TextView[3];
    private final FrameLayout[] pill = new FrameLayout[3];
    private final TextView[] pillName = new TextView[3];
    private final Fader.Pic ring;
    private final List<View> cells = new ArrayList<>();
    List<Tile> tiles = new ArrayList<>();
    /** The selected tile, or -1 to -3 for Search, Wi-Fi and Settings. */
    int at = 0, lastPill = 2, lastTile = 0;
    private int row;
    private boolean ringOn, quick;

    private final Season season;

    Home(MainActivity host, Season season) {
        super(host);
        this.host = host;
        this.season = season;
        setClipChildren(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); // until the apps are there, or Search would be picked first
        page = new FrameLayout(host);
        page.setClipChildren(false);
        addView(page, new LayoutParams(-1, Ui.px(4000)));
        clock = new Fader(host, false);
        weather = new Fader(host, false);
        tools = new Fader(host, false);
        dock = new Fader(host, false);
        page.addView(clock, new LayoutParams(0, 0));
        page.addView(weather, new LayoutParams(0, 0));
        Ui.at(page, tools, 1508, 24, 352, 154);
        Ui.at(page, dock, 60, 612, 1800, 356);
        Ui.at(page, season.pile, 96, 582, 1728, 130);
        Ui.at(page, season.glint, 150, 638, 220, 12);
        date = Ui.text(host, "", 36, 600, Ui.WHITE);
        date.setGravity(Gravity.CENTER);
        shadow(date, 12);
        Ui.at(page, date, 460, 50, 1000, 46);
        clockWords = new View(host);
        Ui.at(page, clockWords, 700, 100, 520, 180);
        facts = new LinearLayout(host);
        facts.setGravity(Gravity.CENTER_VERTICAL);
        facts.setPadding(Ui.px(26), 0, Ui.px(32), 0);
        ImageView cloud = Ui.icon(host, R.drawable.ic_cloud, Ui.WHITE, Ui.WHITE);
        facts.addView(cloud, new LinearLayout.LayoutParams(Ui.px(40), Ui.px(40)));
        for (int i = 0; i < 3; i++) {
            fact[i] = Ui.text(host, "", 29, i == 0 ? 600 : 500, i == 0 ? Ui.WHITE : 0xdeffffff);
            shadow(fact[i], 8);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = Ui.px(i == 0 ? 14 : 18);
            facts.addView(fact[i], p);
        }
        page.addView(facts, new LayoutParams(0, 0));
        String[] names = {"Search", "Wi-Fi", "Settings"};
        int[] icons = {R.drawable.ic_search, R.drawable.ic_wifi, R.drawable.ic_gear};
        for (int i = 0; i < 3; i++) {
            int n = i;
            FrameLayout f = pill[i] = new FrameLayout(host);
            GradientDrawable on = new GradientDrawable();
            on.setColor(0xf0ffffff);
            on.setCornerRadius(Ui.px(40));
            StateListDrawable d = new StateListDrawable();
            d.addState(new int[]{android.R.attr.state_focused}, on);
            f.setBackground(d);
            f.addView(Ui.icon(host, icons[i], Ui.WHITE, Ui.INK), new LayoutParams(Ui.px(36), Ui.px(36), Gravity.CENTER));
            f.setContentDescription(names[i]);
            f.setFocusable(true);
            f.setOnClickListener(v -> host.pill(n));
            f.setOnFocusChangeListener((v, has) -> {
                v.animate().scaleX(has ? 1.1f : 1).scaleY(has ? 1.1f : 1).setDuration(Ui.ms(160)).setInterpolator(Ui.EASE);
                pillName[n].animate().alpha(has ? 1 : 0).setDuration(Ui.ms(160));
                if (has) { at = -1 - n; lastPill = n; focused(); }
            });
            Ui.at(page, f, 1544 + 100 * i, 54, 80, 80);
            TextView t = pillName[i] = Ui.text(host, names[i], 25, 600, Ui.WHITE);
            t.setGravity(Gravity.CENTER);
            t.setAlpha(0);
            shadow(t, 8);
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            Ui.at(page, t, 1494 + 100 * i, 150, 180, 34);
        }
        title = Ui.text(host, "", 64, 700, Ui.WHITE);
        title.setLetterSpacing(-.022f);
        title.setSingleLine();
        shadow(title, 18);
        Ui.at(page, title, 112, 540, 0, 80);
        hint = Ui.text(host, "Not installed. Press OK to download.", 27, 500, 0xdeffffff);
        shadow(hint, 8);
        hint.setAlpha(0);
        Ui.at(page, hint, 112, 578, 0, 40);
        grid = new FrameLayout(host);
        grid.setClipChildren(false);
        page.addView(grid, new LayoutParams(-1, -1));
        ring = new Fader.Pic(host);
        ring.set(ringPicture());
        ring.setAlpha(0);
        Ui.at(page, ring, 0, 0, 562, 386);
        label = Ui.text(host, "", 28, 500, Ui.WHITE);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine();
        label.setAlpha(0);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        shadow(label, 8);
        Ui.at(page, label, 0, 0, 420, 40);
        Ui.at(page, season.drop, 0, 582, 1920, 560);
    }

    private static void shadow(TextView t, float r) { t.setShadowLayer(r * Ui.k, 0, Ui.k, 0x66000000); }

    static float x(int i) { return 128 + (i % 4) * 424.6f; }
    static float y(int i) { return i < 4 ? 673 : 972 + (i / 4 - 1) * 292; }

    /** The highlight that travels between tiles: glass rim, soft light and shadow in one picture. */
    private static Bitmap ringPicture() {
        float k = Ui.k, pad = 70 * k, w = 422 * k, h = 246 * k, r = 38 * k;
        Bitmap b = Bitmap.createBitmap(Ui.px(562), Ui.px(386), Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x57000000);
        p.setMaskFilter(new BlurMaskFilter(22 * k, BlurMaskFilter.Blur.NORMAL));
        g.drawRoundRect(pad, pad + 18 * k, pad + w, pad + h + 18 * k, r, r, p);
        p.setColor(0x33ffffff);
        p.setMaskFilter(new BlurMaskFilter(15 * k, BlurMaskFilter.Blur.NORMAL));
        g.drawRoundRect(pad, pad, pad + w, pad + h, r, r, p);
        p.setMaskFilter(null);
        p.setColor(-1);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        g.drawRoundRect(pad, pad, pad + w, pad + h, r, r, p);
        p.setXfermode(null);
        p.setShader(new LinearGradient(pad, pad, pad + w * .55f, pad + h, 0x40ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
        float in = 8.5f * k;
        g.drawRoundRect(pad + in, pad + in, pad + w - in, pad + h - in, 27 * k, 27 * k, p);
        SweepGradient s = new SweepGradient(pad + w / 2, pad + h / 2, new int[]{0xa8ffffff, -1, 0x9effffff, -1, 0xa8ffffff}, new float[]{0, .1f, .45f, .6f, 1});
        p.setShader(s);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * k);
        g.drawRoundRect(pad + 2.5f * k, pad + 2.5f * k, pad + w - 2.5f * k, pad + h - 2.5f * k, r - 2.5f * k, r - 2.5f * k, p);
        return Ui.gpu(b);
    }

    /** Date, weather words and the position of the glass. Returns the width of the weather capsule. */
    int facts(Store s, String time) {
        date.setText(DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), new Date()));
        clockWords.setContentDescription(time);
        // Sample weather until a weather service is connected.
        fact[0].setText(degrees(6, s));
        fact[1].setText("Partly Cloudy");
        fact[2].setText("H:" + degrees(8, s) + "\u2002L:" + degrees(1, s));
        facts.setVisibility(s.weather ? VISIBLE : GONE);
        facts.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.makeMeasureSpec(Ui.px(68), MeasureSpec.EXACTLY));
        int w = s.weather ? Math.round(facts.getMeasuredWidth() / Ui.k / 2) * 2 : 0, top = Lens.weatherTop(s.font);
        place(facts, 960 - w / 2f, top, w, 68);
        place(weather, 960 - w / 2f - 36, top - 30, w + 72, 142);
        place(clock, 500, Lens.CLOCK_Y[s.font] - 34, 920, Lens.CLOCK_H[s.font] + 66);
        return w;
    }
    private static String degrees(int c, Store s) { return Math.round(s.fahr ? c * 9 / 5f + 32 : c) + "°"; }
    private static void place(View v, float x, float y, float w, float h) {
        LayoutParams p = (LayoutParams) v.getLayoutParams();
        int l = Ui.px(x), t = Ui.px(y), pw = Ui.px(w), ph = Ui.px(h);
        if (p.leftMargin == l && p.topMargin == t && p.width == pw && p.height == ph) return;
        p.leftMargin = l; p.topMargin = t; p.width = pw; p.height = ph;
        v.setLayoutParams(p);
    }

    void glass(Lens l, long ms) {
        clock.show(l.clock, ms);
        weather.show(l.weather, ms);
        tools.show(l.tools, ms);
        dock.show(l.dock, ms);
    }

    void show(List<Tile> next, List<String> hidden) {
        String keep = at >= 0 && at < tiles.size() ? tiles.get(at).key : null;
        boolean first = tiles.isEmpty(), had = hasFocus();
        List<Tile> shown = new ArrayList<>();
        for (Tile t : next) if (!hidden.contains(t.key)) shown.add(t);
        tiles = shown;
        // Removing the selected tile would make Android select Search instead.
        int was = at, tile = lastTile;
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        grid.removeAllViews();
        cells.clear();
        for (int i = 0; i < tiles.size(); i++) {
            int n = i;
            Tile t = tiles.get(i);
            Fader.Pic v = new Fader.Pic(host);
            v.set(t.face);
            v.setContentDescription(t.here ? t.name : t.name + ", not installed");
            v.setFocusable(true);
            v.setOnClickListener(c -> host.open(t));
            v.setOnLongClickListener(c -> { host.menu(t); return true; });
            v.setOnFocusChangeListener((c, has) -> {
                c.animate().scaleX(has ? 1.04f : 1).scaleY(has ? 1.04f : 1).setDuration(Ui.ms(200)).setInterpolator(Ui.EASE);
                if (has) { at = lastTile = n; focused(); }
            });
            Ui.at(grid, v, x(i), y(i), Tile.W, Tile.H);
            cells.add(v);
        }
        at = was;
        lastTile = Math.min(tile, Math.max(0, tiles.size() - 1));
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if (at >= 0) {
            at = Math.min(at, Math.max(0, tiles.size() - 1));
            for (int i = 0; i < tiles.size(); i++) if (tiles.get(i).key.equals(keep)) at = i;
        }
        if (first) { grid.setAlpha(0); grid.animate().alpha(1).setDuration(Ui.ms(250)); }
        if (had || first || findFocus() == null && isShown()) focusHere();
    }

    void focusHere() {
        View v = at < 0 ? pill[-1 - at] : at < cells.size() ? cells.get(at) : pill[2];
        if (!v.requestFocus()) return;
        focused();
    }

    /** Moves the highlight, the name, the page and the glow to the selected item. */
    private void focused() {
        boolean tile = at >= 0 && at < tiles.size();
        int r = tile ? at / 4 : 0;
        if (tile) {
            Tile t = tiles.get(at);
            if (at < 4) season.nudge(x(at) + Tile.W / 2f);
            float tx = (x(at) - 86) * Ui.k, ty = (y(at) - 83) * Ui.k;
            if (!ringOn) { ring.animate().cancel(); ring.setTranslationX(tx); ring.setTranslationY(ty); }
            ring.animate().translationX(tx).translationY(ty).alpha(1).setDuration(Ui.ms(quick ? 130 : 280)).setInterpolator(quick ? Ui.EASE : Ui.SPRING);
            title.setText(t.name);
            hint.animate().alpha(t.here || r > 0 ? 0 : 1).setDuration(Ui.ms(160));
            title.setTranslationY(t.here ? 0 : -34 * Ui.k);
            label.animate().cancel();
            if (r > 0) {
                label.setText(t.here ? t.name : t.name + " (not installed)");
                label.setTranslationX((x(at) - 15) * Ui.k);
                label.setTranslationY((y(at) + 238) * Ui.k);
                label.setAlpha(0);
                label.animate().alpha(1).setDuration(Ui.ms(200));
            } else label.setAlpha(0);
        } else {
            ring.animate().alpha(0).setDuration(Ui.ms(160)).setInterpolator(Ui.EASE);
            label.animate().alpha(0).setDuration(Ui.ms(120));
        }
        ringOn = tile;
        if (r != row) {
            boolean down = r > 0;
            page.animate().translationY(r == 0 ? 0 : -(590 + (r - 1) * 292) * Ui.k).setDuration(Ui.ms(340)).setInterpolator(Ui.EASE);
            if (down != row > 0) for (View v : new View[]{date, clock, weather, facts, tools, title, pill[0], pill[1], pill[2]}) v.animate().alpha(down ? 0 : 1).setDuration(Ui.ms(200));
            row = r;
        }
        host.scene(quick ? 260 : 110);
    }

    /** Arrow keys. Returns nothing: at an edge the highlight simply stays. */
    void move(int dx, int dy, boolean repeat) {
        int to = at, n = tiles.size();
        quick = repeat;
        if (at < 0) {
            if (dx != 0) to = Math.max(-3, Math.min(-1, at - dx));
            else if (dy > 0 && n > 0) to = Math.min(lastTile < 4 ? lastTile : 0, n - 1);
        } else if (dx != 0) {
            if (dx < 0 ? at % 4 > 0 : at % 4 < 3 && at + 1 < n) to = at + dx;
        } else if (dy < 0) to = at < 4 ? -1 - lastPill : at - 4;
        else if (at + 4 < n) to = at + 4;
        else if (at / 4 < (n - 1) / 4) to = n - 1;
        if (to != at) {
            if (host.store.sounds) playSoundEffect(dx < 0 ? SoundEffectConstants.NAVIGATION_LEFT : dx > 0 ? SoundEffectConstants.NAVIGATION_RIGHT : dy < 0 ? SoundEffectConstants.NAVIGATION_UP : SoundEffectConstants.NAVIGATION_DOWN);
            at = to;
            focusHere();
        }
        quick = false;
    }

    void top() { at = lastTile = 0; focusHere(); }

    /** The colours for the glow: the selected app, or the last one while a round button is selected. */
    Tile current() { return tiles.isEmpty() ? null : tiles.get(Math.min(at >= 0 ? at : lastTile, tiles.size() - 1)); }
}

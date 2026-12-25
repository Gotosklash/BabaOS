package tv.babaos.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One app on the home screen, with its picture already drawn. */
final class Tile {
    static final String LIVE = "live", YOUTUBE = "com.google.android.youtube.tv", STORE = "com.android.vending";
    /** Shown first until you choose your own order. The two services show even before they are installed. */
    private static final String[] FIRST = {"com.netflix.ninja", "com.amazon.amazonvideo.livingroom", YOUTUBE, LIVE};
    static final int W = 390, H = 220;

    final String key;
    String name;
    Intent open;
    boolean here;
    int[] glow;
    Bitmap face;
    private ResolveInfo from;

    private Tile(String key, String name) { this.key = key; this.name = name; }

    /** Lists the installed apps in the chosen order and reuses pictures that were already drawn. */
    static List<Tile> load(Context c, List<String> order, List<Tile> old) {
        PackageManager pm = c.getPackageManager();
        List<Tile> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String p = r.activityInfo.packageName;
                // The device's settings and the AirPlay receiver are used from BabaOS Settings, so they need no tile.
                if (p.equals(c.getPackageName()) || p.equals("com.android.tv.settings") || p.equals(AirPlay.APP) || !seen.add(p)) continue;
                Tile t = new Tile(p, String.valueOf(r.loadLabel(pm)).trim());
                t.here = true;
                t.from = r;
                t.open = new Intent(Intent.ACTION_MAIN).addCategory(cat).setComponent(new ComponentName(p, r.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                found.add(t);
            }
        found.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        Tile live = new Tile(LIVE, "Baba TV");
        live.here = true;
        live.open = new Intent(c, LiveActivity.class);
        found.add(live);
        for (int i = 0; i < 2; i++) if (seen.add(FIRST[i])) {
            Tile t = new Tile(FIRST[i], i == 0 ? "Netflix" : "Prime Video");
            t.open = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + FIRST[i])).setPackage(STORE);
            found.add(t);
        }
        List<Tile> out = new ArrayList<>();
        List<String> want = new ArrayList<>(order);
        for (String k : FIRST) if (!want.contains(k)) want.add(k);
        for (String k : want) for (Tile t : found) if (t.key.equals(k)) { out.add(t); found.remove(t); break; }
        out.addAll(found);
        for (Tile t : out) {
            for (Tile o : old) if (o.key.equals(t.key) && o.here == t.here && o.name.equals(t.name)) { t.face = o.face; t.glow = o.glow; }
            if (t.face == null) t.paint(c);
        }
        return out;
    }

    private static int[] glowOf(String key) {
        switch (key) { // the colours from the approved design
            case "com.netflix.ninja": return new int[]{0xa3202b, 0x5b1f6b, 0x3a0f1c};
            case "com.amazon.amazonvideo.livingroom": return new int[]{0x2f9fa8, 0x4b3bb0, 0x0f3f8f};
            case YOUTUBE: return new int[]{0xb8472f, 0xa02a5c, 0x4a1420};
            case LIVE: return new int[]{0x27a37f, 0x1f6fa8, 0x0b4a4a};
            default: return null;
        }
    }

    private void paint(Context c) {
        int w = Ui.px(W), h = Ui.px(H);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        g.save();
        Path clip = new Path();
        clip.addRoundRect(0, 0, w, h, 26 * Ui.k, 26 * Ui.k, Path.Direction.CW);
        Bitmap art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas a = new Canvas(art);
        glow = glowOf(key);
        Drawable banner = from == null ? null : banner(c);
        if (banner != null) {
            int bw = Math.max(1, banner.getIntrinsicWidth()), bh = Math.max(1, banner.getIntrinsicHeight());
            float z = bw == 1 || bh == 1 ? 0 : Math.max(w / (float) bw, h / (float) bh);
            int dw = z == 0 ? w : Math.round(bw * z), dh = z == 0 ? h : Math.round(bh * z);
            banner.setBounds((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2);
            banner.draw(a);
            if (glow == null) glow = colours(art);
        } else if (from != null) {
            Drawable icon = from.loadIcon(c.getPackageManager());
            icon.setBounds(0, 0, w, h);
            icon.draw(a);
            if (glow == null) glow = colours(art);
            fill(a, w, h, mix(glow[0], 0x10131a, .35f), mix(glow[2], 0x10131a, .2f));
            int s = Ui.px(96);
            icon.setBounds((w - s) / 2, Ui.px(30), (w + s) / 2, Ui.px(30) + s);
            icon.draw(a);
            word(a, c, name, w / 2f, 178 * Ui.k, 31, 600, -1, w);
        } else if (key.equals(LIVE)) {
            fill(a, w, h, 0x17a589, 0x0c6b74);
            Drawable d = c.getDrawable(R.drawable.ic_play);
            int s = Ui.px(60), x = Ui.px(84), y = (h - s) / 2;
            d.setBounds(x, y, x + s, y + s);
            d.draw(a);
            word(a, c, name, w / 2f + 42 * Ui.k, h / 2f + 16 * Ui.k, 44, 600, -1, w);
        } else { // not installed yet: just the name, drawn here
            boolean n = name.equals("Netflix");
            if (n) a.drawColor(0xfffbfbfb); else fill(a, w, h, 0x58a6ff, 0x2f7df0);
            word(a, c, n ? "NETFLIX" : "prime video", w / 2f, h / 2f + (n ? 22 : 14) * Ui.k, n ? 62 : 50, n ? 700 : 600, n ? 0xffd81f26 : -1, w);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(new android.graphics.BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        g.drawPath(clip, p);
        // Light along the edge, strongest at the top left.
        p.setShader(new LinearGradient(0, 0, w, h, new int[]{0x8cffffff, 0x1effffff, 0x40ffffff}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * Ui.k);
        g.drawRoundRect(Ui.k, Ui.k, w - Ui.k, h - Ui.k, 25 * Ui.k, 25 * Ui.k, p);
        g.restore();
        art.recycle();
        face = Ui.gpu(b);
    }

    private static void fill(Canvas a, int w, int h, int from, int to) {
        Paint p = new Paint(Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h, from | 0xff000000, to | 0xff000000, Shader.TileMode.CLAMP));
        a.drawRect(0, 0, w, h, p);
    }

    private static void word(Canvas a, Context c, String s, float x, float y, float size, int weight, int color, int w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Ui.font(c, weight));
        p.setTextSize(size * Ui.k);
        p.setLetterSpacing(-.015f);
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        float room = w * .86f;
        while (p.measureText(s) > room && p.getTextSize() > 24 * Ui.k) p.setTextSize(p.getTextSize() - Ui.k);
        if (p.measureText(s) > room) {
            int n = s.length();
            while (n > 1 && p.measureText(s.substring(0, n) + "…") > room) n--;
            s = s.substring(0, n).trim() + "…";
        }
        a.drawText(s, x, y, p);
    }

    /** The app's own wide picture, at the sharpest size it has. Square ones look blurred, so they don't count. (From CleanYourTV.) */
    private Drawable banner(Context c) {
        PackageManager pm = c.getPackageManager();
        int id = from.activityInfo.banner != 0 ? from.activityInfo.banner : from.activityInfo.applicationInfo.banner;
        Drawable d = null;
        try {
            if (id != 0) d = pm.getResourcesForApplication(from.activityInfo.applicationInfo).getDrawableForDensity(id, 480, null);
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) { /* below */ }
        if (d == null) d = from.activityInfo.loadBanner(pm);
        if (d == null) return null;
        int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
        return w <= 0 || h <= 0 || w >= h * 1.4f ? d : null;
    }

    /** Finds the two strongest colours in a picture for the glow behind it. */
    private static int[] colours(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 32, 18, true);
        float[] sum = new float[12], hsv = new float[3];
        for (int y = 0; y < 18; y++) for (int x = 0; x < 32; x++) {
            int p = s.getPixel(x, y);
            if (Color.alpha(p) < 128) continue;
            Color.colorToHSV(p, hsv);
            sum[(int) (hsv[0] / 30) % 12] += hsv[1] * hsv[1] * hsv[2];
        }
        int a = 0;
        for (int i = 1; i < 12; i++) if (sum[i] > sum[a]) a = i;
        if (sum[a] < 6) return new int[]{0x4c5a78, 0x4a4a86, 0x1a2030}; // grey pictures get a calm blue
        int z = -1;
        for (int i = 0; i < 12; i++) if (i != a && sum[i] > sum[a] * .3f && (z < 0 || sum[i] > sum[z])) z = i;
        float h1 = a * 30 + 15, h2 = z < 0 ? (h1 + 40) % 360 : z * 30 + 15;
        return new int[]{Color.HSVToColor(new float[]{h1, .74f, .66f}) & 0xffffff, Color.HSVToColor(new float[]{h2, .66f, .60f}) & 0xffffff, Color.HSVToColor(new float[]{h1, .76f, .32f}) & 0xffffff};
    }

    private static int mix(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s < 24; s += 8) r |= Math.round((a >> s & 255) * (1 - t) + (b >> s & 255) * t) << s;
        return r;
    }
}

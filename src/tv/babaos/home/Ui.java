package tv.babaos.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Small helpers. Everything is designed on a 1920 x 1080 grid and scaled to the real screen. */
final class Ui {
    static final int WHITE = 0xffffffff, INK = 0xff10131a;
    static final PathInterpolator EASE = new PathInterpolator(.2f, .8f, .2f, 1f), SPRING = new PathInterpolator(.22f, 1.15f, .36f, 1f);
    static float k = 1;
    /** Reduce motion: every animation finishes at once. */
    static boolean calm;
    private static final Typeface[] fonts = new Typeface[10];

    static int px(float v) { return Math.round(v * k); }
    static long ms(int d) { return calm ? 0 : d; }

    static Typeface font(Context c, int weight) {
        int i = weight / 100;
        if (fonts[i] == null) {
            try { fonts[i] = new Typeface.Builder(c.getAssets(), "Inter.ttf").setFontVariationSettings("'wght' " + weight + ",'opsz' 30").build(); }
            catch (RuntimeException e) { /* the device font below */ }
            if (fonts[i] == null) fonts[i] = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        }
        return fonts[i];
    }

    static TextView text(Context c, String s, float size, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * k);
        t.setTypeface(font(c, weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLetterSpacing(-.012f);
        return t;
    }

    /** Places a view at a design position. A size of 0 means as large as its content. */
    static <T extends View> T at(FrameLayout parent, T v, float x, float y, float w, float h) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : px(w), h == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : px(h));
        p.leftMargin = px(x);
        p.topMargin = px(y);
        parent.addView(v, p);
        return v;
    }

    static ColorStateList focus(int normal, int focused) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{focused, normal});
    }

    static ImageView icon(Context c, int id, int color, int focused) {
        ImageView v = new ImageView(c);
        v.setImageResource(id);
        v.setImageTintList(focus(color, focused));
        v.setDuplicateParentStateEnabled(true);
        return v;
    }

    /** One copy in graphics memory. The first draw then has nothing left to upload. (Idea from CleanYourTV.) */
    static Bitmap gpu(Bitmap b) {
        Bitmap g = b.copy(Bitmap.Config.HARDWARE, false);
        if (g == null) return b;
        b.recycle();
        return g;
    }
}

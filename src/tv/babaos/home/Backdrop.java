package tv.babaos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** A background ready to show, plus smaller copies the glass is made from. Made off the main thread. */
final class Backdrop {
    static final int W = 960, H = 540;
    static final String[][] WALLS = {{"glow", "Ambient Glow"}, {"lake", "Still Lake"}, {"dunes", "Golden Dunes"}, {"alpine", "Alpine Morning"}, {"aurora", "Northern Lights"}, {"silk", "Silk"},
        {"afterglow", "Afterglow"}, {"ion", "Ion"}, {"orbit", "Orbit"}, {"toronto", "Toronto Nights"}, {"sirocco", "Sirocco"}, {"evergreen", "Evergreen"}};
    Bitmap wall, frostPic, front;
    int[] clear, frost;

    static File own(Context c) { return new File(c.getFilesDir(), "own.jpg"); }

    private static InputStream open(Context c, String id) throws IOException {
        return id.equals("own") ? new FileInputStream(own(c)) : c.getAssets().open("walls/" + id + ".jpg");
    }

    /** Fills w x h with the picture, never decoding more of it than needed. */
    static Bitmap cover(Context c, String id, int w, int h) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(c, id)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException("Not a picture");
        int s = 1;
        while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        // Photos in other colour spaces would be converted again on every frame. (Lesson from CleanYourTV.)
        o.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB);
        Bitmap b;
        try (InputStream in = open(c, id)) { b = BitmapFactory.decodeStream(in, null, o); }
        if (b == null) throw new IOException("Not a picture");
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float z = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        int cw = Math.round(w / z), ch = Math.round(h / z), x = (b.getWidth() - cw) / 2, y = (b.getHeight() - ch) / 2;
        new Canvas(out).drawBitmap(b, new Rect(x, y, x + cw, y + ch), new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        b.recycle();
        return out;
    }

    private static void shade(Bitmap b, boolean sharp) {
        Canvas g = new Canvas(b);
        Paint p = new Paint(Paint.DITHER_FLAG);
        if (sharp) { g.drawColor(0x9e000000); return; }
        p.setShader(new LinearGradient(0, 0, 0, b.getHeight(), new int[]{0x8006080e, 0x1f06080e, 0x0006080e, 0xb806080e}, new float[]{0, .34f, .52f, 1}, Shader.TileMode.CLAMP));
        g.drawPaint(p);
    }

    /** early: receives the full picture before the slower work for the glass starts. */
    static Backdrop photo(Context c, String id, boolean sharp, java.util.function.Consumer<Bitmap> early) throws IOException {
        Backdrop d = new Backdrop();
        Bitmap big = cover(c, id, 1920, 1080);
        shade(big, sharp);
        Bitmap small = Bitmap.createScaledBitmap(big, W, H, true);
        d.wall = Ui.gpu(big);
        if (early != null) early.accept(d.wall);
        d.clear = pixels(small);
        d.frost = Glass.soften(d.clear.clone(), W, H, 9);
        Glass.soften(d.clear, W, H, 1);
        small.recycle();
        if (id.equals("lake") && !sharp) try (InputStream in = c.getAssets().open("walls/lake-front.png")) { d.front = BitmapFactory.decodeStream(in); }
        d.finish();
        return d;
    }

    /** The coloured glow behind an app. Three soft lights on near black. */
    static Backdrop glow(int[] c, boolean sharp) {
        Backdrop d = new Backdrop();
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        g.drawColor(0xff04060b);
        light(g, .75f, .85f, .04f, .52f, c[2]);
        light(g, .52f, .30f, .74f, .27f, c[1]);
        light(g, .62f, .26f, .22f, .09f, c[0]);
        shade(b, sharp);
        d.clear = d.frost = pixels(b);
        b.recycle();
        d.wall = grain(d.clear);
        d.finish();
        return d;
    }

    private static void light(Canvas g, float rx, float ry, float x, float y, int color) {
        g.save();
        g.translate(x * W, y * H);
        g.scale(rx * W, ry * H);
        Paint p = new Paint(Paint.DITHER_FLAG);
        p.setShader(new RadialGradient(0, 0, 1, color | 0xff000000, color & 0xffffff, Shader.TileMode.CLAMP));
        g.drawCircle(0, 0, 1, p);
        g.restore();
    }

    private static int[] pixels(Bitmap b) {
        int[] a = new int[W * H];
        b.getPixels(a, 0, W, 0, 0, W, H);
        return a;
    }

    /** A touch of noise, or large dark gradients show stripes on a TV. */
    private static Bitmap grain(int[] a) {
        int[] o = new int[a.length];
        int s = 20261224;
        for (int i = 0; i < a.length; i++) {
            s ^= s << 13; s ^= s >>> 17; s ^= s << 5;
            int n = (s & 3) - 1, p = a[i];
            if (n > 1) n = 0;
            o[i] = 0xff000000 | one((p >> 16 & 255) + n) << 16 | one((p >> 8 & 255) + n) << 8 | one((p & 255) + n);
        }
        return Ui.gpu(Bitmap.createBitmap(o, W, H, Bitmap.Config.ARGB_8888));
    }
    private static int one(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }

    /** The frosted, darkened picture behind Settings. */
    private void finish() {
        int w = 160, h = 90;
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(frost, W, H, Bitmap.Config.ARGB_8888), w, h, true);
        int[] a = new int[w * h];
        b.getPixels(a, 0, w, 0, 0, w, h);
        Glass.soften(a, w, h, 7);
        for (int i = 0; i < a.length; i++) {
            int p = a[i];
            a[i] = 0xff000000 | ((p >> 16 & 255) * 123 + 8 * 133 >> 8) << 16 | ((p >> 8 & 255) * 123 + 10 * 133 >> 8) << 8 | ((p & 255) * 123 + 16 * 133 >> 8);
        }
        Bitmap up = Bitmap.createScaledBitmap(Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888), W, H, true);
        int[] big = pixels(up);
        frostPic = grain(big);
    }
}

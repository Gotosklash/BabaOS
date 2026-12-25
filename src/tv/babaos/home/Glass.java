package tv.babaos.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * Liquid Glass, drawn once and then reused as a plain picture. Each shape becomes a small height map.
 * Its slope bends the background behind it and catches the light. Nothing here runs while you move around.
 */
final class Glass {
    interface Shape { void draw(Canvas c, Paint p); }
    static final class Look {
        final float bend, tint, dim, shade, shine; final int bevel;
        Look(int bevel, float bend, float tint, float dim, float shade, float shine) { this.bevel = bevel; this.bend = bend; this.tint = tint; this.dim = dim; this.shade = shade; this.shine = shine; }
    }

    /** Two box blurs over packed colours. */
    static int[] soften(int[] a, int w, int h, int rad) {
        int n = 2 * rad + 1, half = n / 2;
        int[] b = new int[a.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) line(a, b, y * w, 1, w, rad, n, half);
            for (int x = 0; x < w; x++) line(b, a, x, w, h, rad, n, half);
        }
        return a;
    }
    private static void line(int[] in, int[] out, int at, int step, int len, int rad, int n, int half) {
        int r = 0, g = 0, b = 0, last = len - 1;
        for (int i = -rad; i <= rad; i++) { int p = in[at + step * (i < 0 ? 0 : Math.min(i, last))]; r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
        for (int i = 0; i < len; i++) {
            out[at + step * i] = 0xff000000 | (r + half) / n << 16 | (g + half) / n << 8 | (b + half) / n;
            int p = in[at + step * Math.min(i + rad + 1, last)], q = in[at + step * Math.max(i - rad, 0)];
            r += (p >> 16 & 255) - (q >> 16 & 255); g += (p >> 8 & 255) - (q >> 8 & 255); b += (p & 255) - (q & 255);
        }
    }

    private static float[] soften(float[] src, int w, int h, int rad) {
        float[] a = src.clone(), b = new float[a.length];
        float n = 1f / (2 * rad + 1);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) line(a, b, y * w, 1, w, rad, n);
            for (int x = 0; x < w; x++) line(b, a, x, w, h, rad, n);
        }
        return a;
    }
    private static void line(float[] in, float[] out, int at, int step, int len, int rad, float n) {
        float s = 0;
        int last = len - 1;
        for (int i = -rad; i <= rad; i++) s += in[at + step * (i < 0 ? 0 : Math.min(i, last))];
        for (int i = 0; i < len; i++) {
            out[at + step * i] = s * n;
            s += in[at + step * Math.min(i + rad + 1, last)] - in[at + step * Math.max(i - rad, 0)];
        }
    }

    /** X, Y, W, H: the area on the 1920 x 1080 page. src: the background at half size. */
    static Bitmap bake(int[] src, int X, int Y, int W, int H, Look o, Shape shape) {
        Bitmap mask = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(mask);
        c.translate(-X, -Y);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(-1);
        shape.draw(c, paint);
        int n = W * H, sw = Backdrop.W, sh = Backdrop.H;
        int[] q = new int[n];
        mask.getPixels(q, 0, W, 0, 0, W, H);
        float[] m = new float[n];
        for (int i = 0; i < n; i++) m[i] = (q[i] >>> 24) / 255f;
        float[] hi = soften(m, W, H, o.bevel), ed = soften(m, W, H, 1), drop = soften(m, W, H, 16);
        float slope = o.bevel * 1.7f, dim = o.dim * (1 - Math.min(.75f, o.tint * .5f));
        float[] rgb = new float[3];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x;
            float a = m[i], s = drop[Math.max(0, y - 8) * W + x] * o.shade;
            if (x == 0 || y == 0 || x == W - 1 || y == H - 1) { q[i] = 0; continue; }
            if (a < .004f) { q[i] = (int) (s * 255) << 24; continue; }
            float gx = (hi[i + 1] - hi[i - 1]) * slope, gy = (hi[i + W] - hi[i - W]) * slope, l2 = gx * gx + gy * gy, l = l2 < 1e-6f ? 0 : (float) Math.sqrt(l2);
            float ux = l > .001f ? gx / l : 0, uy = l > .001f ? gy / l : 0, k = l * l * o.bend, px = (x + X) * .5f, py = (y + Y) * .5f;
            float f = ux * .55f + uy * .835f, rim = Math.min(1, Math.max(0, 1 - ed[i]) * 2.1f);
            float lit = o.shine * rim * (.10f + f * f * (f > 0 ? .92f : .50f)) + (f > 0 ? Math.min(1, l) * f * .16f : 0), v = 255 * (o.tint + lit);
            if (k < .02f) { pick(src, sw, sh, px, py, rgb, 7); }
            else { pick(src, sw, sh, px - ux * k * .94f, py - uy * k * .94f, rgb, 1); pick(src, sw, sh, px - ux * k, py - uy * k, rgb, 2); pick(src, sw, sh, px - ux * k * 1.08f, py - uy * k * 1.08f, rgb, 4); }
            float al = a + s * (1 - a), z = a / al;
            q[i] = (int) (al * 255 + .5f) << 24 | one((rgb[0] * dim + v) * z) << 16 | one((rgb[1] * dim + v) * z) << 8 | one((rgb[2] * dim + v) * z);
        }
        mask.setPixels(q, 0, W, 0, 0, W, H);
        return mask;
    }
    private static int one(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }

    private static void pick(int[] p, int w, int h, float x, float y, float[] out, int which) {
        x = x < 0 ? 0 : x > w - 1.01f ? w - 1.01f : x;
        y = y < 0 ? 0 : y > h - 1.01f ? h - 1.01f : y;
        int ix = (int) x, iy = (int) y, j = iy * w + ix, a = p[j], b = p[j + 1], c = p[j + w], d = p[j + w + 1];
        float fx = x - ix, fy = y - iy, wa = (1 - fx) * (1 - fy), wb = fx * (1 - fy), wc = (1 - fx) * fy, wd = fx * fy;
        if ((which & 1) != 0) out[0] = (a >> 16 & 255) * wa + (b >> 16 & 255) * wb + (c >> 16 & 255) * wc + (d >> 16 & 255) * wd;
        if ((which & 2) != 0) out[1] = (a >> 8 & 255) * wa + (b >> 8 & 255) * wb + (c >> 8 & 255) * wc + (d >> 8 & 255) * wd;
        if ((which & 4) != 0) out[2] = (a & 255) * wa + (b & 255) * wb + (c & 255) * wc + (d & 255) * wd;
    }

    /** Darkens glass over bright areas, so white text on it always stays readable. */
    static float calm(int[] src, int x, int y, int w, int h) {
        float top = 1;
        for (int j = y / 2; j < (y + h) / 2; j += 2) for (int i = x / 2; i < (x + w) / 2; i += 2) {
            int p = src[j * Backdrop.W + i];
            top = Math.max(top, .21f * (p >> 16 & 255) + .72f * (p >> 8 & 255) + .07f * (p & 255));
        }
        return Math.max(.3f, Math.min(.9f, 74 / top));
    }
}

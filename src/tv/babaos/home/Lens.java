package tv.babaos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

/** All the glass on the home screen for one background. */
final class Lens {
    static final int[] CLOCK_H = {272, 151, 158}, CLOCK_Y = {113, 119, 114};
    Bitmap clock, weather, tools, dock;
    String clockMark = "", weatherMark = "";

    /** Only redraws the parts that changed. At a new minute that is just the clock. */
    void bake(Context c, Backdrop b, Store s, String time, int weatherWidth) {
        int f = s.font, h = CLOCK_H[f], y = CLOCK_Y[f];
        String mark = time + f + s.solid;
        if (!mark.equals(clockMark)) {
            boolean plain = s.solid || s.sharp;
            Bitmap k = Glass.bake(b.clear, 500, y - 34, 920, h + 66, plain ? new Glass.Look(4, 0, .93f, .2f, .22f, 1) : new Glass.Look(7, 30, .32f, 1.22f, .30f, 1.45f),
                (g, p) -> Digits.draw(c, g, time, 958, y, h, f, -1));
            if (b.front != null) { // the mountain stands in front of the clock
                Paint cut = new Paint();
                cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
                new Canvas(k).drawBitmap(b.front, -500, -(y - 34), cut);
            }
            clock = Ui.gpu(k);
            clockMark = mark;
        }
        mark = weatherWidth + "/" + f;
        if (!mark.equals(weatherMark)) {
            int x = 960 - weatherWidth / 2, top = weatherTop(f);
            weather = weatherWidth == 0 ? null : pill(b, s, x, top, weatherWidth, 68, new int[]{x}, weatherWidth, 11, 34, .12f, Glass.calm(b.frost, x, top, weatherWidth, 68), .22f, 34);
            weatherMark = mark;
        }
        if (tools == null) tools = pill(b, s, 1544, 54, 280, 80, new int[]{1544, 1644, 1744}, 80, 13, 38, .12f, Glass.calm(b.frost, 1544, 54, 280, 80), .22f, 40);
        if (dock == null) dock = pill(b, s, 96, 642, 1728, 282, new int[]{96}, 1728, 15, 46, .09f, .80f, .26f, 56);
    }

    static int weatherTop(int font) { return font == 0 ? 408 : 304; }

    private static Bitmap pill(Backdrop b, Store s, int x, int y, int w, int h, int[] at, int each, int bevel, float bend, float tint, float dim, float shade, float r) {
        Glass.Shape shape = (g, p) -> { for (int i : at) g.drawRoundRect(i, y, i + each, y + h, r, r, p); };
        if (!s.sharp) return Ui.gpu(Glass.bake(b.frost, x - 36, y - 30, w + 72, h + 74, new Glass.Look(bevel, bend, tint, dim, shade, 1), shape));
        Bitmap k = Bitmap.createBitmap(w + 72, h + 74, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(k);
        g.translate(36 - x, 30 - y);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xff000000);
        shape.draw(g, p);
        return Ui.gpu(k);
    }
}

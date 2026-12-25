package tv.babaos.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** The three clock faces. Tall and Serif are outlines from Roboto Condensed and Noto Serif, Modern is Inter. */
final class Digits {
    static final String[] NAMES = {"Tall", "Modern", "Serif"};
    private static final String ORDER = "0123456789:";
    private static Path[][] shape;
    private static float[][] wide;
    private static float[] cap;

    private static synchronized void load(Context c) {
        if (shape != null) return;
        Path[][] s = new Path[2][10];
        float[][] w = new float[2][11];
        float[] h = new float[2];
        try (InputStream in = c.getAssets().open("digits.json")) {
            byte[] b = new byte[in.available()];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            JSONObject all = new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
            for (int i = 0; i < 2; i++) {
                JSONObject f = all.getJSONObject(i == 0 ? "tall" : "serif");
                h[i] = (float) f.getDouble("cap");
                for (int d = 0; d < 11; d++) {
                    JSONArray g = f.getJSONArray(ORDER.substring(d, d + 1));
                    w[i][d] = (float) g.getDouble(0);
                    if (d < 10) s[i][d] = parse(g.getString(1));
                }
            }
        } catch (Exception e) { throw new IllegalStateException("Clock shapes are missing", e); }
        wide = w; cap = h; shape = s;
    }

    private static Path parse(String d) {
        Path p = new Path();
        float[] v = new float[4];
        int i = 0, n = d.length();
        while (i < n) {
            char op = d.charAt(i++);
            if (op == 'Z') { p.close(); continue; }
            int need = op == 'Q' ? 4 : 2;
            for (int j = 0; j < need; j++) {
                while (d.charAt(i) == ' ') i++;
                int a = i;
                while (i < n && "-.0123456789".indexOf(d.charAt(i)) >= 0) i++;
                v[j] = Float.parseFloat(d.substring(a, i));
            }
            if (op == 'M') p.moveTo(v[0], v[1]); else if (op == 'L') p.lineTo(v[0], v[1]); else p.quadTo(v[0], v[1], v[2], v[3]);
        }
        return p;
    }

    /** Draws the time centred on cx, h tall from the top line down. */
    static void draw(Context c, Canvas k, String t, float cx, float top, float h, int kind, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        if (kind == 1) {
            float size = h / .727f;
            p.setTypeface(Ui.font(c, 600));
            p.setTextSize(size);
            p.setLetterSpacing(-.02f);
            p.setTextAlign(Paint.Align.CENTER);
            k.drawText(t, cx, top + h, p);
            return;
        }
        load(c);
        int f = kind == 0 ? 0 : 1;
        boolean tall = kind == 0;
        float sy = h / cap[f], sx = tall ? sy / 1.55f : sy * .98f, gap = tall ? h * .036f : -h * .012f, fat = tall ? h * .0165f : 0, dot = tall ? .062f * h : .088f * h, w = -gap;
        for (int i = 0; i < t.length(); i++) w += width(t.charAt(i), f, sx) + gap;
        float x = cx - w / 2;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            float a = width(ch, f, sx);
            if (ch == ':') {
                for (float y : tall ? new float[]{.30f, .80f} : new float[]{.33f, .88f}) {
                    float ry = tall ? dot * 1.12f : dot, my = top + h * y;
                    k.drawOval(x + a / 2 - dot, my - ry, x + a / 2 + dot, my + ry, p);
                }
            } else for (float d = -fat; d <= fat + .01f; d += Math.max(.5f, fat / 5)) {
                k.save();
                k.translate(x + d, top + h);
                k.scale(sx, sy);
                k.drawPath(shape[f][ch - '0'], p);
                k.restore();
                if (fat == 0) break;
            }
            x += a + gap;
        }
    }

    private static float width(char ch, int f, float sx) { return wide[f][ORDER.indexOf(ch)] * sx * (ch == ':' && f == 0 ? 1.12f : 1); }
}

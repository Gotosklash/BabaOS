package tv.babaos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;
import java.util.Calendar;
import java.util.Random;

/**
 * Leaves, snow, sun or rain behind the home screen. Snow and leaves gather on the dock, up to a limit, and slide off.
 * Everything that moves is a small picture made once. Nothing is created while it runs, and it only runs while Home is showing.
 */
final class Season extends View {
    static final int OFF = 0, LEAVES = 1, SNOW = 2, SUN = 3, RAIN = 4;
    static final String[] NAMES = {"Off", "Autumn leaves", "Snow", "Sunshine", "Rain"};
    /** For the northern half of the world. */
    static int now() {
        int m = Calendar.getInstance().get(Calendar.MONTH);
        return m == Calendar.DECEMBER || m <= Calendar.FEBRUARY ? SNOW : m <= Calendar.MAY ? RAIN : m <= Calendar.AUGUST ? SUN : LEAVES;
    }

    // The dock on the design grid, see Lens.
    private static final float LEFT = 96, RIGHT = 1824, TOP = 642, ROUND = 56, STEP = 12;
    private static final int COLS = (int) ((RIGHT - LEFT) / STEP);
    private static final float LIMIT = 25;

    /** On the dock's edge: gathered snow or resting leaves. Redrawn a few times a second at most and kept as a picture. */
    final View pile;
    /** In front of the dock: what slides off, splashes and powder. Hidden while there is nothing to show. */
    final View drop;
    /** A light that runs along the dock's edge in the sun. Only its position changes. */
    final Fader.Pic glint;

    private final Random dice = new Random();
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), snow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final RectF box = new RectF();
    private int kind, next = -1;
    private boolean on, dirty;
    private long last;
    private float clock, since, wind, gust, calmFor;

    // Falling things: place, speed, size, phase, look. A stride of one array per value keeps this free of objects.
    private static final int MAX = 130;
    private final float[] x = new float[MAX], y = new float[MAX], v = new float[MAX], s = new float[MAX], ph = new float[MAX], turn = new float[MAX];
    private final int[] look = new int[MAX];
    private final boolean[] near = new boolean[MAX];
    private int count;

    // What lies on the dock.
    private final float[] h = new float[COLS], cut = new float[COLS], soft = new float[COLS];
    private static final int REST = 9;
    private final float[] rx = new float[REST], rr = new float[REST], rs = new float[REST], rt = new float[REST];
    private final int[] rl = new int[REST];

    // One slab of snow at a time, plus grains, splashes or leaves in front of the dock.
    private int slabFrom, slabTo = -1;
    private float slabY, slabV, slabAge;
    private final Path slab = new Path(), heap = new Path();
    private static final int BITS = 64;
    private final float[] bx = new float[BITS], by = new float[BITS], bvx = new float[BITS], bvy = new float[BITS], bs = new float[BITS], bt = new float[BITS], ba = new float[BITS];
    private final int[] bl = new int[BITS];
    private int bit;
    private final float[] far = new float[70 * 4], close = new float[45 * 4];

    // Pictures.
    private Bitmap flake, sun, rays;
    private Bitmap[] leaf;

    Season(Context c) {
        super(c);
        pile = new View(c) { @Override protected void onDraw(Canvas g) { drawPile(g); } };
        pile.setLayerType(LAYER_TYPE_HARDWARE, null);
        drop = new View(c) {
            @Override protected void onDraw(Canvas g) { drawDrop(g); }
            @Override public boolean hasOverlappingRendering() { return false; }
        };
        drop.setVisibility(INVISIBLE);
        glint = new Fader.Pic(c);
        glint.setAlpha(0);
        for (View w : new View[]{this, pile, drop, glint}) w.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override public boolean hasOverlappingRendering() { return false; }

    String state() { float a = 0; for (float f : h) a = Math.max(a, f); int r = 0; for (float f : rt) if (f > 0) r++; return NAMES[kind] + "," + (on ? "running" : "still") + ",high " + Math.round(a) + ",resting " + r + ",drains " + drains; }
    int kind() { return next >= 0 ? next : kind; }

    void show(int k) {
        if (k == kind()) return;
        next = k;
        for (View w : new View[]{pile, drop}) w.animate().alpha(0).setDuration(Ui.ms(260));
        glint.animate().cancel();
        glint.setAlpha(0);
        animate().alpha(0).setDuration(Ui.ms(260)).withEndAction(() -> {
            if (next < 0) return;
            kind = next;
            next = -1;
            begin();
            for (View w : new View[]{this, pile, drop}) w.animate().alpha(1).setDuration(Ui.ms(500));
            wake();
        });
    }
    /** Runs only while Home can be seen. */
    void run(boolean yes) {
        if (on == yes) return;
        on = yes;
        last = 0;
        if (yes) wake();
    }
    /**
     * After one slow moment Android keeps an extra frame waiting for as long as something moves, which here is always. Every
     * press would then show up later. When frames take long several times in a row, the animation skips one refresh.
     */
    private volatile int rest;
    private int slow, drains;
    private long lastRest;
    void frame(long took, long now) {
        slow = took > 15_000_000 ? slow + 1 : 0;
        if (slow < 5 || now - lastRest < 400_000_000L) return;
        slow = 0;
        lastRest = now;
        drains++;
        rest = 1;
    }
    private boolean posted;
    private void wake() {
        invalidate();
        if (posted || !on || kind == OFF || Ui.calm) return;
        posted = true;
        Choreographer.getInstance().postFrameCallback(tick);
    }
    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            posted = false;
            if (!on || kind == OFF || Ui.calm) { if (Ui.calm) { clear(); invalidate(); } return; }
            float dt = last == 0 ? .016f : Math.min(.05f, (t - last) / 1e9f);
            last = t;
            if (rest > 0) rest--; // nothing is drawn, so waiting frames can catch up
            else { step(dt); invalidate(); }
            posted = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private float any(float a, float b) { return a + dice.nextFloat() * (b - a); }

    private void clear() {
        count = 0;
        java.util.Arrays.fill(h, 0);
        java.util.Arrays.fill(rt, 0);
        java.util.Arrays.fill(bt, 0);
        slabTo = -1;
        drop.setVisibility(INVISIBLE);
        pile.invalidate();
    }

    private void begin() {
        clear();
        // Only the pictures for this season stay in memory.
        flake = sun = rays = null;
        leaf = null;
        clock = since = wind = 0;
        gust = any(6, 14);
        calmFor = 3;
        if (kind == SNOW) {
            flake = dot(32, .25f);
            count = 105;
            for (int i = 0; i < COLS; i++) h[i] = room(i) * (4 + 2.5f * (float) Math.sin(i * .21f) + 1.5f * (float) Math.sin(i * .57f + 1));
        } else if (kind == LEAVES) {
            leaf = new Bitmap[8];
            int[] c = {0xd9772b, 0xb8431f, 0xe0a63a, 0x8f3320};
            for (int i = 0; i < 8; i++) leaf[i] = leaf(c[i % 4], i / 4);
            count = 26;
            for (int i = 0; i < 4; i++) rest(any(LEFT + 90, RIGHT - 90), any(.75f, 1), dice.nextInt(8), any(5, 16));
        } else if (kind == SUN) {
            flake = dot(32, .1f);
            sun = glow();
            rays = rays();
            glint.set(glintPicture());
            count = 34;
        } else if (kind == RAIN) {
            flake = dot(16, .5f);
            count = 115;
        }
        for (int i = 0; i < count; i++) { born(i); y[i] = any(-40, 1080); if (near[i] && y[i] > TOP) y[i] -= TOP; }
        dirty = true;
    }

    private void born(int i) {
        ph[i] = any(0, 6.28f);
        x[i] = any(-60, 1980);
        y[i] = any(-90, -20);
        if (kind == SNOW) {
            near[i] = i % 5 < 3;
            s[i] = near[i] ? any(7, 13) : any(3.5f, 7);
            v[i] = 38 + s[i] * 7.5f;
        } else if (kind == LEAVES) {
            near[i] = i % 2 == 0;
            s[i] = near[i] ? any(.75f, 1.05f) : any(.4f, .65f);
            v[i] = 60 + s[i] * 75;
            look[i] = dice.nextInt(8);
            turn[i] = any(-50, 50);
        } else if (kind == SUN) {
            y[i] = any(100, 1100);
            s[i] = any(4, 11);
            v[i] = any(6, 20);
            turn[i] = any(4, 9); // how long it glimmers
        } else {
            near[i] = i >= 70;
            v[i] = near[i] ? any(1500, 1800) : any(1050, 1250);
            y[i] = any(-500, -50);
            x[i] = any(-40, 2120);
        }
    }

    // ---- Moving

    private static float edge(float at) {
        float d = Math.min(at - LEFT, RIGHT - at);
        if (d >= ROUND) return TOP;
        d = ROUND - Math.max(0, d);
        return TOP + ROUND - (float) Math.sqrt(Math.max(0, ROUND * ROUND - d * d));
    }
    /** Less snow holds on the round corners. */
    private static float room(int c) { float d = Math.min(c, COLS - 1 - c) * STEP; return d < 14 ? 0 : Math.min(1, (d - 14) / 70); }
    private static float middle(int c) { return LEFT + (c + .5f) * STEP; }

    private void step(float dt) {
        clock += dt;
        since += dt;
        gust -= dt;
        if (gust < 0) { gust = any(12, 24); wind = any(.7f, 1.3f) * (dice.nextBoolean() ? 1 : -1); if (kind == LEAVES) sweep(); }
        wind *= 1 - .35f * dt;
        if (kind == SNOW) snow(dt);
        else if (kind == LEAVES) leaves(dt);
        else if (kind == SUN) shine(dt);
        else rain(dt);
        bits(dt);
        if (dirty && since > .18f) { dirty = false; since = 0; pile.invalidate(); }
    }

    private void snow(float dt) {
        for (int i = 0; i < count; i++) {
            y[i] += v[i] * dt;
            x[i] += (float) (Math.sin(clock * .8f + ph[i]) * 14 + wind * s[i] * 6) * dt;
            if (near[i]) {
                int c = (int) ((x[i] - LEFT) / STEP);
                if (c >= 0 && c < COLS && room(c) > 0 && y[i] >= edge(x[i]) - h[c] - 2 && y[i] < TOP + 60) {
                    float w = s[i] * .34f;
                    for (int j = -3; j <= 3; j++) if (c + j >= 0 && c + j < COLS) h[c + j] += w * room(c + j) * (4 - Math.abs(j)) / 4f * .55f;
                    dirty = true;
                    born(i);
                    continue;
                }
            }
            if (y[i] > 1100) born(i);
        }
        // Steep places settle.
        for (int c = 1; c < COLS; c++) {
            float d = h[c] - h[c - 1];
            if (Math.abs(d) > 2.6f) { float q = d * .5f * Math.min(1, dt * 5); h[c] -= q; h[c - 1] += q; dirty = true; }
        }
        calmFor -= dt;
        if (slabTo < 0 && calmFor < 0) {
            float run = 0;
            int best = -1;
            float most = LIMIT;
            for (int c = 0; c < COLS; c++) {
                run += h[c] - (c >= 9 ? h[c - 9] : 0);
                if (c >= 9 && run / 9 > most) { most = run / 9; best = c - 4; }
            }
            if (best >= 0) slide(best, 9 + dice.nextInt(10));
        }
        if (slabTo >= 0) {
            slabAge += dt;
            // It gives way slowly, then falls.
            slabV += (slabAge < .45f ? 26 : 1150) * dt;
            slabY += slabV * dt;
            if (slabY > 420) slabTo = -1;
        }
    }

    private void slide(int at, int half) {
        slabFrom = Math.max(1, at - half);
        slabTo = Math.min(COLS - 2, at + half);
        slabY = slabV = slabAge = 0;
        calmFor = any(2.5f, 6);
        for (int c = slabFrom; c <= slabTo; c++) {
            float in = Math.min(1, Math.min(c - slabFrom + .4f, slabTo - c + .4f) / 4f);
            cut[c] = h[c] * .86f * in;
            h[c] -= cut[c];
        }
        slab.rewind();
        slab.moveTo(middle(slabFrom), 0);
        for (int c = slabFrom; c <= slabTo; c++) slab.lineTo(middle(c), -cut[c]);
        for (int c = slabTo; c >= slabFrom; c--) slab.lineTo(middle(c), Math.min(7, cut[c] * .4f) * (float) (.6 + .4 * Math.sin(c * 1.9)));
        slab.close();
        for (int i = 0; i < 26; i++) {
            int c = slabFrom + dice.nextInt(slabTo - slabFrom + 1);
            bit(middle(c), TOP - any(0, cut[c]), any(-26, 26), any(10, 60), any(4, 11), any(.9f, 1.5f), -any(.1f, .5f), 0);
        }
        pile.invalidate();
        dirty = false;
    }

    private void leaves(float dt) {
        for (int i = 0; i < count; i++) {
            float sway = (float) Math.sin(clock * 1.25f + ph[i]);
            y[i] += v[i] * (.72f + .45f * Math.abs((float) Math.cos(clock * 1.25f + ph[i]))) * dt;
            x[i] += (sway * 62 + wind * 190) * s[i] * dt;
            if (near[i] && y[i] > TOP - 12 && y[i] < TOP + 10 && x[i] > LEFT + 70 && x[i] < RIGHT - 70) {
                if (dice.nextInt(3) > 0 && rest(x[i], s[i], look[i], any(9, 20))) { born(i); continue; }
                near[i] = false; // no room: it drifts on behind the dock
            }
            if (y[i] > 1130 || x[i] < -140 || x[i] > 2060) { born(i); if (Math.abs(wind) > .3f) x[i] = wind > 0 ? any(-120, 1500) : any(420, 2040); }
        }
        for (int i = 0; i < REST; i++) if (rt[i] > 0 && (rt[i] -= dt) <= 0) off(i, any(-20, 20));
    }
    private boolean rest(float at, float size, int which, float time) {
        int free = -1;
        for (int i = 0; i < REST; i++) if (rt[i] <= 0) free = i; else if (Math.abs(rx[i] - at) < 46) return false;
        if (free < 0) return false;
        rx[free] = at; rs[free] = size; rl[free] = which; rt[free] = time; rr[free] = any(-24, 24);
        pile.invalidate();
        return true;
    }
    private void off(int i, float push) {
        rt[i] = 0;
        bit(rx[i], TOP - 8, push, any(12, 30), rs[i], 3, 0, 1 + rl[i]);
        pile.invalidate();
    }
    /** A gust takes most of the resting leaves with it. */
    private void sweep() { for (int i = 0; i < REST; i++) if (rt[i] > 0 && dice.nextInt(3) > 0) rt[i] = any(.05f, 1.2f); }

    private void shine(float dt) {
        for (int i = 0; i < count; i++) {
            y[i] -= v[i] * dt;
            x[i] += (float) Math.sin(clock * .5f + ph[i]) * 9 * dt;
            if (y[i] < -20) { born(i); y[i] = 1100; }
        }
        calmFor -= dt;
        if (calmFor < 0) {
            calmFor = any(8, 14);
            glint.setTranslationX(0);
            glint.setAlpha(0);
            glint.animate().alpha(.9f).setDuration(500).withEndAction(() -> glint.animate().alpha(0).setStartDelay(900).setDuration(700).withEndAction(() -> glint.animate().setStartDelay(0)));
            android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(glint, TRANSLATION_X, 0, 1290 * Ui.k);
            a.setDuration(2100);
            a.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            a.start();
        }
    }

    private void rain(float dt) {
        for (int i = 0; i < count; i++) {
            float dy = v[i] * dt;
            y[i] += dy;
            x[i] -= dy * .1f;
            if (near[i] && x[i] > LEFT + 20 && x[i] < RIGHT - 20 && y[i] >= TOP) {
                if (y[i] < TOP + 90) for (int j = 0; j < 2; j++) bit(x[i], TOP - 2, any(-70, 70), any(-150, -70), any(2.5f, 4.5f), .3f, 0, 0);
                born(i);
            } else if (y[i] > 1120) born(i);
        }
    }

    /** The highlight moved: a little powder falls below the chosen app. */
    void nudge(float at) {
        if (!on || Ui.calm || kind != SNOW) return;
        for (int i = 0; i < 7; i++) {
            float q = at + any(-150, 150);
            int c = (int) ((q - LEFT) / STEP);
            if (c < 0 || c >= COLS || h[c] < 3) continue;
            h[c] *= .9f;
            bit(q, TOP - h[c] * .5f, any(-14, 14), any(5, 30), any(3, 7), any(.5f, .9f), 0, 0);
        }
        dirty = true;
    }

    /** which: 0 for a white dot, otherwise a leaf. */
    private void bit(float px, float py, float vx, float vy, float size, float time, float delay, int which) {
        int i = bit = (bit + 1) % BITS;
        bx[i] = px; by[i] = py; bvx[i] = vx; bvy[i] = vy; bs[i] = size; bt[i] = time - delay; ba[i] = time; bl[i] = which;
        if (drop.getVisibility() != VISIBLE) drop.setVisibility(VISIBLE);
    }
    private void bits(float dt) {
        if (drop.getVisibility() != VISIBLE) return;
        boolean busy = slabTo >= 0;
        for (int i = 0; i < BITS; i++) {
            if (bt[i] <= 0) continue;
            busy = true;
            bt[i] -= dt;
            if (bt[i] > ba[i]) continue; // still waiting to let go
            bvy[i] += (bl[i] > 0 ? 70 : kind == RAIN ? 900 : 420) * dt;
            bx[i] += (bvx[i] + wind * 40 + (bl[i] > 0 ? (float) Math.sin(clock * 2 + i) * 40 : 0)) * dt;
            by[i] += bvy[i] * dt;
        }
        if (busy) drop.invalidate(); else drop.setVisibility(INVISIBLE);
    }

    // ---- Drawing

    private void put(Canvas g, Bitmap b, float cx, float cy, float w, float alpha) {
        p.setAlpha(Math.round(255 * Math.max(0, Math.min(1, alpha))));
        float r = w / 2;
        box.set(cx - r, cy - r, cx + r, cy + r);
        g.drawBitmap(b, null, box, p);
    }
    private void putLeaf(Canvas g, int which, float cx, float cy, float size, float angle, float flip, float flat, float alpha) {
        Bitmap b = leaf[which];
        float z = size * 72 / b.getWidth();
        m.setTranslate(-b.getWidth() / 2f, -b.getHeight() / 2f);
        m.postScale(z * flip, z);
        m.postRotate(angle);
        m.postScale(1, flat);
        m.postTranslate(cx, cy);
        p.setAlpha(Math.round(255 * Math.max(0, Math.min(1, alpha))));
        g.drawBitmap(b, m, p);
    }

    @Override protected void onDraw(Canvas g) {
        if (count == 0) return;
        g.scale(Ui.k, Ui.k);
        if (kind == SNOW) for (int i = 0; i < count; i++) put(g, flake, x[i], y[i], s[i] * 1.7f, near[i] ? .92f : .5f);
        else if (kind == LEAVES) for (int i = 0; i < count; i++) {
            float a = clock * 1.25f + ph[i], f = (float) Math.cos(a * .9f + 1);
            putLeaf(g, look[i], x[i], y[i], s[i], (float) Math.sin(a) * 38 + turn[i] + clock * turn[i] * .5f, Math.abs(f) < .18f ? .18f : f, 1, near[i] ? 1 : .62f);
        } else if (kind == SUN) {
            float breath = .5f + .5f * (float) Math.sin(clock * .45f);
            put(g, sun, 150, 40, 1500, .62f + .16f * breath);
            for (int i = 0; i < 2; i++) {
                g.save();
                g.rotate((float) Math.sin(clock * (i == 0 ? .11f : .083f) + i * 2) * 5 + i * 9, 110, -40);
                put(g, rays, 110, -40, 2700, (i == 0 ? .34f : .22f) + .12f * (float) Math.sin(clock * (.31f + i * .12f) + i));
                g.restore();
            }
            for (int i = 0; i < count; i++) {
                float t = .5f + .5f * (float) Math.sin(clock * 6.28f / turn[i] + ph[i]);
                put(g, flake, x[i], y[i], s[i] * 1.6f, t * t * .7f);
            }
        } else {
            int a = 0, b = 0;
            for (int i = 0; i < count; i++) {
                float len = near[i] ? 46 : 28;
                float[] to = near[i] ? close : far;
                int n = near[i] ? b : a;
                to[n] = x[i]; to[n + 1] = y[i]; to[n + 2] = x[i] + len * .1f; to[n + 3] = y[i] - len;
                if (near[i]) b += 4; else a += 4;
            }
            line.setColor(0x4fc6d8ee);
            line.setStrokeWidth(1.6f);
            g.drawLines(far, 0, a, line);
            line.setColor(0x86d8e6f7);
            line.setStrokeWidth(2.4f);
            g.drawLines(close, 0, b, line);
        }
    }

    /** This view starts 60 above the dock's edge and at its left end. */
    private void drawPile(Canvas g) {
        g.scale(Ui.k, Ui.k);
        g.translate(-LEFT, -(TOP - 60));
        if (kind == LEAVES && leaf != null) { for (int i = 0; i < REST; i++) if (rt[i] > 0) putLeaf(g, rl[i], rx[i], TOP - 7, rs[i], rr[i], 1, .5f, 1); return; }
        if (kind != SNOW) return;
        for (int c = 0; c < COLS; c++) { // a soft outline
            float a = 0;
            int n = 0;
            for (int j = -2; j <= 2; j++) if (c + j >= 0 && c + j < COLS) { a += h[c + j]; n++; }
            soft[c] = room(c) == 0 ? 0 : a / n;
        }
        int from = 1, to = COLS - 2;
        heap.rewind();
        heap.moveTo(middle(from), edge(middle(from)) + 1);
        for (int c = from; c < to; c++) {
            float ax = middle(c), ay = edge(ax) - soft[c], cx = middle(c + 1), cy = edge(cx) - soft[c + 1];
            heap.quadTo(ax, ay, (ax + cx) / 2, (ay + cy) / 2);
        }
        for (int c = to; c >= from; c--) heap.lineTo(middle(c), edge(middle(c)) + Math.min(6, soft[c] * .35f) * (float) (.65 + .35 * Math.sin(c * 1.3)));
        heap.close();
        if (snow.getShader() == null) snow.setShader(new LinearGradient(0, TOP - 34, 0, TOP + 8, new int[]{0xffffffff, 0xfff1f6fd, 0xffc3d3e8}, new float[]{0, .6f, 1}, Shader.TileMode.CLAMP));
        g.drawPath(heap, snow);
    }

    /** This view covers the page from 60 above the dock's edge down. */
    private void drawDrop(Canvas g) {
        g.scale(Ui.k, Ui.k);
        g.translate(0, -(TOP - 60));
        if (slabTo >= 0) {
            g.save();
            g.translate(0, TOP + slabY);
            snow.setAlpha(Math.round(255 * Math.max(0, Math.min(1, 1.25f - slabY / 330))));
            Shader was = snow.getShader();
            snow.setShader(null);
            snow.setColor(snow.getAlpha() << 24 | 0xf1f6fd);
            g.drawPath(slab, snow);
            snow.setColor(-1);
            snow.setShader(was);
            g.restore();
        }
        for (int i = 0; i < BITS; i++) {
            if (bt[i] <= 0 || bt[i] > ba[i]) continue;
            float left = bt[i] / ba[i];
            if (bl[i] > 0) { if (leaf != null) putLeaf(g, bl[i] - 1, bx[i], by[i], bs[i], (float) Math.sin(clock * 2 + i) * 30 + i * 40, .55f + .45f * (float) Math.cos(clock * 2.2f + i), 1, left * 2.2f); }
            else if (flake != null) put(g, flake, bx[i], by[i], bs[i] * 1.7f, left * 1.6f);
        }
    }

    // ---- Pictures, made when a season starts

    private static Bitmap dot(int size, float hard) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new RadialGradient(size / 2f, size / 2f, size / 2f, new int[]{-1, 0xf2ffffff, 0x00ffffff}, new float[]{0, .3f + hard * .4f, 1}, Shader.TileMode.CLAMP));
        new Canvas(b).drawCircle(size / 2f, size / 2f, size / 2f, q);
        return Ui.gpu(b);
    }
    private static Bitmap glow() {
        Bitmap b = Bitmap.createBitmap(375, 375, Bitmap.Config.ARGB_8888);
        Paint q = new Paint(Paint.DITHER_FLAG);
        q.setShader(new RadialGradient(187, 187, 187, new int[]{0xfffff3cf, 0xb8ffd27a, 0x52ff9f43, 0x00ff8a2b}, new float[]{0, .16f, .46f, 1}, Shader.TileMode.CLAMP));
        new Canvas(b).drawPaint(q);
        return Ui.gpu(b);
    }
    private static Bitmap rays() {
        int n = 640;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new RadialGradient(n / 2f, n / 2f, n / 2f, new int[]{0xc8ffe2a3, 0x60ffd089, 0x00ffc070}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        q.setMaskFilter(new BlurMaskFilter(7, BlurMaskFilter.Blur.NORMAL));
        float[] at = {4, 17, 27, 41, 55, 66, 81}, wide = {2.6f, 1.3f, 3.4f, 1.8f, 3.1f, 1.4f, 2.4f};
        for (int i = 0; i < at.length; i++) {
            Path t = new Path();
            double a = Math.toRadians(at[i] - wide[i]), z = Math.toRadians(at[i] + wide[i]);
            t.moveTo(n / 2f, n / 2f);
            t.lineTo(n / 2f + (float) Math.cos(a) * n / 2, n / 2f + (float) Math.sin(a) * n / 2);
            t.lineTo(n / 2f + (float) Math.cos(z) * n / 2, n / 2f + (float) Math.sin(z) * n / 2);
            t.close();
            g.drawPath(t, q);
        }
        return Ui.gpu(b);
    }
    private static Bitmap glintPicture() {
        Bitmap b = Bitmap.createBitmap(220, 12, Bitmap.Config.ARGB_8888);
        Paint q = new Paint(Paint.DITHER_FLAG);
        q.setShader(new RadialGradient(0, 0, 1, new int[]{0xfffff6dd, 0x90ffd98f, 0x00ffc870}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
        Canvas g = new Canvas(b);
        g.translate(110, 6);
        g.scale(110, 6);
        g.drawCircle(0, 0, 1, q);
        return Ui.gpu(b);
    }
    private static Bitmap leaf(int c, int shape) {
        int n = 96;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        Path t = new Path();
        if (shape == 0) { // maple: half of its outline, mirrored
            float[][] o = {{48, 8}, {54, 22}, {61, 18}, {60, 34}, {74, 26}, {72, 35}, {88, 40}, {77, 48}, {80, 55}, {63, 58}, {65, 66}, {51, 63}};
            t.moveTo(o[0][0], o[0][1]);
            for (int i = 1; i < o.length; i++) t.lineTo(o[i][0], o[i][1]);
            for (int i = o.length - 1; i > 0; i--) t.lineTo(96 - o[i][0], o[i][1]);
        } else { // a pointed oval
            t.moveTo(48, 8);
            t.cubicTo(76, 26, 74, 56, 48, 74);
            t.cubicTo(22, 56, 20, 26, 48, 8);
        }
        t.close();
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setPathEffect(new android.graphics.CornerPathEffect(4));
        q.setShader(new LinearGradient(20, 8, 76, 74, light(c, 1.22f), light(c, .72f), Shader.TileMode.CLAMP));
        g.drawPath(t, q);
        q.setPathEffect(null);
        q.setShader(null);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeWidth(2.6f);
        q.setColor(light(c, .5f));
        g.drawLine(48, 20, 48, 88, q);
        q.setStrokeWidth(1.5f);
        for (int i = 0; i < 3; i++) { float at = 34 + i * 12; g.drawLine(48, at + 8, 62 - i, at - 2, q); g.drawLine(48, at + 8, 34 + i, at - 2, q); }
        return Ui.gpu(b);
    }
    private static int light(int c, float f) {
        int r = 0xff;
        for (int i = 16; i >= 0; i -= 8) r = r << 8 | Math.min(255, Math.round((c >> i & 255) * f));
        return r;
    }
}

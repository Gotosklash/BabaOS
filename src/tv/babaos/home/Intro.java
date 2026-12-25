package tv.babaos.home;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * The loading animation, once after each power-on. It covers the time the home screen needs to get ready
 * and leaves as soon as it is. Only position, size and opacity move.
 */
final class Intro extends FrameLayout {
    /** Long enough to be seen as an animation, short enough not to be a wait. */
    private static final int LEAST = 1700, MOST = 9000;

    /** A soft light, drawn once into its own layer. */
    private static final class Glow extends View {
        private final Paint p = new Paint(Paint.DITHER_FLAG);
        private final int color;
        Glow(MainActivity c, int color) { super(c); this.color = color; setLayerType(LAYER_TYPE_HARDWARE, null); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            p.setShader(new RadialGradient(w / 2f, h / 2f, w / 2f, new int[]{0xb0000000 | color, 0x48000000 | color, color}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) { c.drawPaint(p); }
    }

    private final MainActivity host;
    private final Runnable done;
    private final View[] glows;
    private final TextView word;
    private final FrameLayout line;
    private ObjectAnimator run;
    long born;
    private boolean ready, leaving;

    Intro(MainActivity host, Runnable done) {
        super(host);
        this.host = host;
        this.done = done;
        setBackgroundColor(0xff05060a);
        glows = new View[]{
            Ui.at(this, new Glow(host, 0x4b3bb0), 260, -60, 1100, 1100),
            Ui.at(this, new Glow(host, 0x2f9fa8), 700, 140, 1000, 1000)};
        word = Ui.text(host, "BabaOS", 150, 600, Ui.WHITE);
        word.setLetterSpacing(-.03f);
        word.setGravity(Gravity.CENTER);
        LayoutParams p = new LayoutParams(-2, -2, Gravity.CENTER);
        p.bottomMargin = Ui.px(30);
        addView(word, p);
        line = new FrameLayout(host);
        GradientDrawable track = new GradientDrawable();
        track.setColor(0x26ffffff);
        track.setCornerRadius(Ui.px(3));
        line.setBackground(track);
        line.setClipToOutline(true);
        View spark = new View(host);
        GradientDrawable light = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x00ffffff, 0xffffffff, 0x00ffffff});
        spark.setBackground(light);
        Ui.at(line, spark, 0, 0, 170, 6);
        p = new LayoutParams(Ui.px(300), Ui.px(6), Gravity.CENTER);
        p.topMargin = Ui.px(170);
        addView(line, p);
        run = ObjectAnimator.ofFloat(spark, TRANSLATION_X, -Ui.px(170), Ui.px(300));
        run.setDuration(1150);
        run.setInterpolator(new AccelerateDecelerateInterpolator());
        run.setRepeatCount(ValueAnimator.INFINITE);
        for (View g : glows) g.setAlpha(0);
        word.setAlpha(0);
        line.setAlpha(0);
        host.ui.postDelayed(late, MOST);
    }

    private final Runnable late = this::leave;

    /** Starts with the first frame, so none of it is lost while the app is still being set up. */
    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (born != 0) return;
        born = android.os.SystemClock.uptimeMillis();
        host.ui.post(this::arrive);
    }
    private void arrive() {
        if (!Ui.calm) {
            word.setScaleX(.9f);
            word.setScaleY(.9f);
            word.setTranslationY(Ui.px(26));
            for (int i = 0; i < glows.length; i++) { glows[i].setScaleX(.75f); glows[i].setScaleY(.75f); }
            run.start();
        }
        word.animate().alpha(1).scaleX(1).scaleY(1).translationY(0).setDuration(Ui.ms(900)).setInterpolator(Ui.EASE);
        for (int i = 0; i < glows.length; i++) glows[i].animate().alpha(1).scaleX(1.12f).scaleY(1.12f).translationX(Ui.px(i == 0 ? -90 : 90)).setStartDelay(Ui.ms(150)).setDuration(Ui.ms(2600)).setInterpolator(Ui.EASE);
        line.animate().alpha(1).setStartDelay(Ui.ms(500)).setDuration(Ui.ms(500));
        if (ready) ready();
    }

    /** The home screen is complete underneath. */
    void ready() {
        ready = true;
        if (born == 0 || leaving) return;
        host.ui.removeCallbacks(late);
        host.ui.postDelayed(late, Math.max(0, born + (Ui.calm ? 600 : LEAST) - android.os.SystemClock.uptimeMillis()));
    }

    private void leave() {
        if (leaving) return;
        leaving = true;
        host.ui.removeCallbacks(late);
        done.run();
        line.animate().cancel();
        line.animate().alpha(0).setStartDelay(0).setDuration(Ui.ms(180));
        word.animate().alpha(0).scaleX(1.08f).scaleY(1.08f).setDuration(Ui.ms(380)).setInterpolator(Ui.EASE);
        animate().alpha(0).setStartDelay(Ui.ms(120)).setDuration(Ui.ms(520)).withEndAction(() -> {
            run.cancel();
            host.introGone(this);
        });
    }
}

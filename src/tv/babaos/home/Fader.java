package tv.babaos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

/** Shows one picture and fades to the next. Only opacity changes, so the graphics chip does all the work. */
final class Fader extends FrameLayout {
    static final class Pic extends View {
        private Bitmap b;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect r = new Rect();
        Pic(Context c) { super(c); }
        void set(Bitmap n) { b = n; invalidate(); }
        @Override public boolean hasOverlappingRendering() { return false; }
        @Override protected void onDraw(Canvas c) {
            if (b == null) return;
            r.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(b, null, r, p);
        }
    }

    private final boolean opaque;
    private Pic front, back;
    private Bitmap shown, next;
    private boolean busy;

    /** opaque: the old picture stays put underneath, so the screen never dips to black. */
    Fader(Context c, boolean opaque) {
        super(c);
        this.opaque = opaque;
        front = new Pic(c);
        back = new Pic(c);
        addView(back, -1, -1);
        addView(front, -1, -1);
        setClipChildren(false);
    }

    void show(Bitmap b, long ms) {
        if (busy) { next = b; return; }
        if (b == shown) return;
        boolean first = shown == null;
        shown = b;
        Pic in = back, out = front;
        front = in;
        back = out;
        in.set(b);
        in.setZ(1);
        out.setZ(0);
        if (ms == 0 || first && opaque) { in.setAlpha(1); out.setAlpha(0); out.set(null); return; }
        busy = true;
        in.setAlpha(0);
        in.animate().alpha(1).setDuration(ms).withEndAction(() -> {
            out.setAlpha(0);
            out.set(null);
            busy = false;
            Bitmap n = next;
            next = null;
            if (n != null) show(n, ms);
        });
        if (!opaque) out.animate().alpha(0).setDuration(ms);
    }
}

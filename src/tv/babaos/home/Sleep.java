package tv.babaos.home;

import android.content.Context;
import android.graphics.Canvas;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The sleep screen: black, with the time and date. They move a little every minute, so nothing burns into the TV. */
final class Sleep extends FrameLayout {
    static final int[] MINUTES = {0, 2, 5, 10};
    private static final int SOFT = 0xffaeb4c0;
    private final FrameLayout words;
    private final View face;
    private final TextView date;
    private final Store store;
    private int turn;

    Sleep(Context c, Store s) {
        super(c);
        store = s;
        setBackgroundColor(0xff000000);
        words = new FrameLayout(c);
        face = new View(c) {
            @Override protected void onDraw(Canvas g) {
                g.scale(Ui.k, Ui.k);
                Digits.draw(c, g, time(), 450, 10, 200, store.font, SOFT);
            }
        };
        Ui.at(words, face, 0, 0, 900, 230);
        date = Ui.text(c, "", 36, 500, SOFT);
        date.setGravity(Gravity.CENTER);
        Ui.at(words, date, 0, 246, 900, 50);
        Ui.at(this, words, 510, 390, 900, 300);
    }

    private String time() {
        Calendar n = Calendar.getInstance();
        int h = n.get(Calendar.HOUR_OF_DAY);
        return (store.h24 ? String.format(Locale.US, "%02d", h) : String.valueOf(h % 12 == 0 ? 12 : h % 12)) + String.format(Locale.US, ":%02d", n.get(Calendar.MINUTE));
    }

    private final Runnable minute = new Runnable() {
        @Override public void run() {
            removeCallbacks(this);
            words.animate().alpha(0).setDuration(turn == 0 ? 0 : Ui.ms(500)).withEndAction(() -> { place(); words.animate().alpha(1).setDuration(Ui.ms(900)); });
            postDelayed(this, 60000 - System.currentTimeMillis() % 60000 + 40);
        }
    };
    private void place() {
        date.setText(DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), new Date()));
        setContentDescription(time() + ", " + date.getText());
        words.setTranslationX((float) Math.sin(turn * 2.4) * 260 * Ui.k);
        words.setTranslationY((float) Math.sin(turn * 1.7) * 170 * Ui.k);
        turn++;
        face.invalidate();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); words.setAlpha(0); minute.run(); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(minute); words.animate().cancel(); super.onDetachedFromWindow(); }
}

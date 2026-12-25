package tv.babaos.home;

import android.service.dreams.DreamService;

/** The same sleep screen as Android's screensaver, so it can also appear while another app sits idle. */
public class SleepService extends DreamService {
    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);
        android.util.DisplayMetrics d = getResources().getDisplayMetrics();
        Ui.k = Math.max(d.widthPixels, d.heightPixels) / 1920f;
        setContentView(new Sleep(this, new Store(this)));
    }
}

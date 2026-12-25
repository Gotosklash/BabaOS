package tv.babaos.home;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Options for one app: hold OK on the home screen, or press OK on it in Settings. */
final class Menu extends Dialog {
    private final MainActivity host;
    private final Tile tile;
    private final LinearLayout box;

    Menu(MainActivity host, Tile tile) {
        super(host, android.R.style.Theme_Material_NoActionBar);
        this.host = host;
        this.tile = tile;
        FrameLayout f = new FrameLayout(host);
        box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.px(40), Ui.px(40), Ui.px(40), Ui.px(30));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(0xf21b1f29);
        d.setCornerRadius(Ui.px(56));
        d.setStroke(Ui.px(2), 0x40ffffff);
        box.setBackground(d);
        f.addView(box, new FrameLayout.LayoutParams(Ui.px(640), -2, Gravity.CENTER_VERTICAL | Gravity.RIGHT));
        ((FrameLayout.LayoutParams) box.getLayoutParams()).rightMargin = Ui.px(96);
        setContentView(f);
        getWindow().setLayout(-1, -1);
        getWindow().setBackgroundDrawable(new ColorDrawable(0));
        getWindow().setWindowAnimations(0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        getWindow().setDimAmount(.35f);
        fill(0);
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) { host.busy(); return super.dispatchKeyEvent(e); }

    private int place() {
        List<Tile> all = host.apps();
        for (int i = 0; i < all.size(); i++) if (all.get(i).key.equals(tile.key)) return i;
        return -1;
    }

    private void fill(int focus) {
        box.removeAllViews();
        TextView t = Ui.text(host, tile.name, 40, 700, Ui.WHITE);
        t.setPadding(Ui.px(30), 0, Ui.px(30), Ui.px(24));
        box.addView(t);
        boolean hidden = host.store.hidden.contains(tile.key);
        List<View> rows = new ArrayList<>();
        if (!hidden) {
            rows.add(row("Move earlier", () -> shift(-1)));
            rows.add(row("Move later", () -> shift(1)));
            rows.add(row("Move to the front", () -> shift(-1000)));
        }
        rows.add(row(hidden ? "Show on Home screen" : "Hide from Home screen", () -> {
            if (!host.store.hidden.remove(tile.key)) host.store.hidden.add(tile.key);
            host.arrange(new ArrayList<>(host.apps()));
            fill(0);
        }));
        if (tile.here && !tile.key.equals(Tile.LIVE)) rows.add(row("App info", () -> {
            dismiss();
            host.start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + tile.key)));
        }));
        rows.add(row("Done", this::dismiss));
        for (View v : rows) box.addView(v);
        rows.get(Math.min(focus, rows.size() - 1)).requestFocus();
    }

    /** Moves past hidden apps too, so every press visibly changes something. */
    private void shift(int by) {
        List<Tile> all = new ArrayList<>(host.apps());
        int i = place();
        if (i < 0) return;
        Tile me = all.remove(i);
        int to = i;
        if (by < -1) to = 0;
        else do to += by; while (to >= 0 && to < all.size() + 1 && host.store.hidden.contains(host.apps().get(to).key));
        if (to < 0 || to > all.size()) return;
        all.add(to, me);
        host.arrange(all);
    }

    private View row(String s, Runnable r) {
        View v = Setup.plain(host, s, 72);
        v.setOnClickListener(c -> r.run());
        return v;
    }
}

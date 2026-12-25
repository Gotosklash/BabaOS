package tv.babaos.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Everything you can choose in Settings, saved on the device only. */
final class Store {
    static final String[] AUTO = {"Off", "Every day", "Every hour"};
    final SharedPreferences p;
    String wall;
    int auto, font;
    long slot;
    /** season: 0 follows the date, otherwise one more than the number in Season. sleep: a place in Sleep.MINUTES. */
    int airName, airSize, season, sleep;
    boolean air, airPin, airSlow;
    boolean solid, h24, fahr, calm, sharp, sounds, weather;
    List<String> order, hidden;

    Store(Context c) {
        p = c.getSharedPreferences("choices", Context.MODE_PRIVATE);
        wall = p.getString("wall", "lake");
        auto = p.getInt("auto", 0);
        font = Math.max(0, Math.min(2, p.getInt("font", 0)));
        slot = p.getLong("slot", 0);
        season = Math.max(0, Math.min(Season.NAMES.length, p.getInt("season", 0)));
        sleep = Math.max(0, Math.min(Sleep.MINUTES.length - 1, p.getInt("sleep", 2)));
        air = p.getBoolean("air", true);
        airName = Math.max(0, Math.min(AirPlay.NAMES.length - 1, p.getInt("airName", 0)));
        airSize = Math.max(0, Math.min(AirPlay.SIZES.length - 1, p.getInt("airSize", 0)));
        airPin = p.getBoolean("airPin", false);
        airSlow = p.getBoolean("airSlow", false);
        solid = p.getBoolean("solid", false);
        h24 = p.getBoolean("h24", DateFormat.is24HourFormat(c));
        fahr = p.getBoolean("fahr", false);
        calm = p.getBoolean("calm", false);
        sharp = p.getBoolean("sharp", false);
        sounds = p.getBoolean("sounds", true);
        weather = p.getBoolean("weather", true);
        order = list(p.getString("order", ""));
        hidden = list(p.getString("hidden", ""));
    }
    private static List<String> list(String s) { return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(","))); }

    int weatherShow() { return season == 0 ? Season.now() : season - 1; }

    void save() {
        Ui.calm = calm;
        p.edit().putString("wall", wall).putInt("auto", auto).putInt("font", font).putLong("slot", slot).putBoolean("solid", solid)
            .putBoolean("air", air).putInt("airName", airName).putInt("airSize", airSize).putBoolean("airPin", airPin).putBoolean("airSlow", airSlow).putInt("season", season).putInt("sleep", sleep)
            .putBoolean("h24", h24).putBoolean("fahr", fahr).putBoolean("calm", calm).putBoolean("sharp", sharp).putBoolean("sounds", sounds).putBoolean("weather", weather)
            .putString("order", String.join(",", order)).putString("hidden", String.join(",", hidden)).apply();
    }

    /** Moves to the next picture when the day or hour changes. Returns whether it did. */
    boolean rotate() {
        if (auto == 0) return false;
        java.util.Calendar n = java.util.Calendar.getInstance();
        long now = n.get(java.util.Calendar.YEAR) * 1000L + n.get(java.util.Calendar.DAY_OF_YEAR);
        if (auto == 2) now = now * 24 + n.get(java.util.Calendar.HOUR_OF_DAY);
        if (now == slot) return false;
        boolean first = slot == 0;
        slot = now;
        if (!first) {
            int i = 0;
            for (int j = 0; j < Backdrop.WALLS.length; j++) if (Backdrop.WALLS[j][0].equals(wall)) i = j;
            wall = Backdrop.WALLS[(i + 1) % Backdrop.WALLS.length][0];
        }
        save();
        return !first;
    }
}

package app.myteslaspeed.android;

import android.content.Context;
import android.content.SharedPreferences;

/** 「上車自動啟動」的設定：選了哪一台車的藍牙、要不要自動啟動。 */
final class CarSettings {
    private CarSettings() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("car", Context.MODE_PRIVATE);
    }

    static String address(Context c) { return prefs(c).getString("address", ""); }
    static String name(Context c) { return prefs(c).getString("name", ""); }
    static boolean autoStart(Context c) { return prefs(c).getBoolean("auto", false); }
    /** 連上車子藍牙時自動播放 MyMusic。 */
    static boolean autoPlay(Context c) { return prefs(c).getBoolean("music", false); }
    static void setAutoPlay(Context c, boolean on) { prefs(c).edit().putBoolean("music", on).apply(); }

    static void setCar(Context c, String address, String name) {
        prefs(c).edit().putString("address", address).putString("name", name).apply();
    }

    static void setAutoStart(Context c, boolean on) { prefs(c).edit().putBoolean("auto", on).apply(); }

    static boolean isCar(Context c, String address) {
        String saved = address(c);
        return address != null && !saved.isEmpty() && saved.equalsIgnoreCase(address);
    }
}

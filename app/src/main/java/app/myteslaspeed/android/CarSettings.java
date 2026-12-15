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

    /** 最近一次連車的經過，顯示在設定頁，方便查「為什麼沒自動開始」。 */
    static void log(Context c, String what) {
        String when = new java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.TAIWAN).format(new java.util.Date());
        prefs(c).edit().putString("last_event", when + "　" + what).apply();
    }

    static String lastEvent(Context c) { return prefs(c).getString("last_event", ""); }

    static void setCar(Context c, String address, String name) {
        prefs(c).edit().putString("address", address).putString("name", name).apply();
    }

    static void setAutoStart(Context c, boolean on) { prefs(c).edit().putBoolean("auto", on).apply(); }

    static boolean isCar(Context c, String address) {
        String saved = address(c);
        return address != null && !saved.isEmpty() && saved.equalsIgnoreCase(address);
    }
}

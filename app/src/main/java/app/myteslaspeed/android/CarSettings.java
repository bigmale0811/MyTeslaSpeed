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

    /** 最近幾次連車的經過（新的在上面），顯示在設定頁，方便查「為什麼沒自動開始」。 */
    static synchronized void log(Context c, String what) {
        String when = new java.text.SimpleDateFormat("M/d HH:mm:ss", java.util.Locale.TAIWAN).format(new java.util.Date());
        String old = prefs(c).getString("last_event", "");
        StringBuilder b = new StringBuilder(when).append("　").append(what);
        String[] lines = old.isEmpty() ? new String[0] : old.split("\n");
        for (int i = 0; i < lines.length && i < 7; i++) b.append('\n').append(lines[i]);
        prefs(c).edit().putString("last_event", b.toString()).commit();
    }

    static String lastEvent(Context c) { return prefs(c).getString("last_event", ""); }

    /** 這次連上車子的時間；0 代表目前沒連著（或已經斷線）。 */
    static long connectedAt(Context c) { return prefs(c).getLong("connected_at", 0); }

    static void setConnectedAt(Context c, long when) { prefs(c).edit().putLong("connected_at", when).commit(); }

    /** 同一次連車，系統可能從好幾個管道通知；1 分鐘內重複的就不再處理。 */
    static boolean firstNotice(Context c, boolean connected) {
        String key = connected ? "seen_on" : "seen_off";
        long now = System.currentTimeMillis();
        long last = prefs(c).getLong(key, 0);
        if (now - last < 60_000 && now >= last) return false;
        prefs(c).edit().putLong(key, now).remove(connected ? "seen_off" : "seen_on").apply();
        return true;
    }

    /** 在車上手動按了停止：這次連車就不要因為打開 App 又自己開始。 */
    static void setStoppedInCar(Context c, boolean on) { prefs(c).edit().putBoolean("stopped_in_car", on).apply(); }

    static boolean stoppedInCar(Context c) { return prefs(c).getBoolean("stopped_in_car", false); }

    static void setCar(Context c, String address, String name) {
        prefs(c).edit().putString("address", address).putString("name", name).apply();
    }

    static void setAutoStart(Context c, boolean on) { prefs(c).edit().putBoolean("auto", on).apply(); }

    static boolean isCar(Context c, String address) {
        String saved = address(c);
        return address != null && !saved.isEmpty() && saved.equalsIgnoreCase(address);
    }
}

package app.myteslaspeed.android;

import android.content.Context;
import android.content.SharedPreferences;

/** 提醒方式的設定。 */
final class AlertSettings {
    private AlertSettings() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("alerts", Context.MODE_PRIVATE);
    }

    /** true：測速預告用短嗶聲；false：語音。 */
    static boolean beep(Context c) { return prefs(c).getBoolean("beep", false); }
    /** true：只在車速接近或超過速限時才預告。 */
    static boolean quiet(Context c) { return prefs(c).getBoolean("quiet", false); }
    /** true：播報時讓音樂暫時變小聲。 */
    static boolean duck(Context c) { return prefs(c).getBoolean("duck", true); }

    /** true：提醒中離開 App 時縮成子母畫面小視窗。 */
    static boolean pip(Context c) { return prefs(c).getBoolean("pip", true); }
    static void setPip(Context c, boolean v) { prefs(c).edit().putBoolean("pip", v).apply(); }

    /** true：提醒中聽喚醒詞「你好小特」。 */
    static boolean wake(Context c) { return prefs(c).getBoolean("wake", false); }
    static void setWake(Context c, boolean v) { prefs(c).edit().putBoolean("wake", v).apply(); }

    static void setBeep(Context c, boolean v) { prefs(c).edit().putBoolean("beep", v).apply(); }
    static void setQuiet(Context c, boolean v) { prefs(c).edit().putBoolean("quiet", v).apply(); }
    static void setDuck(Context c, boolean v) { prefs(c).edit().putBoolean("duck", v).apply(); }
}

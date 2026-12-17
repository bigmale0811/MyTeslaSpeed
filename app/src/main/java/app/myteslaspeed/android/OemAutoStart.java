package app.myteslaspeed.android;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;

import java.util.Locale;

/**
 * 小米、OPPO、vivo、華碩等手機另有「自動啟動」開關，沒打開的話 App 沒開時收不到「連上車子藍牙」的通知。
 * 這裡試著直接打開各家的設定頁；Android 沒有統一的入口，打不開就交給呼叫端改開 App 資訊頁。
 */
final class OemAutoStart {
    private OemAutoStart() {}

    private static String brand() {
        return (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
    }

    static String hint() {
        String b = brand();
        if (b.contains("xiaomi") || b.contains("redmi") || b.contains("poco"))
            return "小米手機要在這裡把 MyTeslaSpeed 的「自動啟動」打開，App 沒開時才收得到連上車子的通知。"
                    + "也建議在多工畫面把 App 往下拉鎖住";
        return "小米、OPPO、vivo、華碩等手機另有「自動啟動」或「背景執行」開關，要打開，App 沒開時才收得到連上車子的通知";
    }

    /** 打開這支手機的自動啟動設定頁；打不開回傳 false。 */
    static boolean open(Activity a) {
        String[][] pages = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"},
                {"com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"},
                {"com.asus.mobilemanager", "com.asus.mobilemanager.entry.FunctionActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
        };
        for (String[] p : pages) {
            Intent i = new Intent().setComponent(new ComponentName(p[0], p[1]));
            try {
                // Android 11 起查不到別家 App 的頁面，直接開，開不了會丟例外。
                a.startActivity(i);
                return true;
            } catch (RuntimeException ignored) {
                // 這支手機沒有這個頁面或不准開，試下一個。
            }
        }
        return false;
    }
}

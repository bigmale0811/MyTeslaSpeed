package app.myteslaspeed.android;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 檢查「在背景自己啟動測速提醒」需要的條件。
 * Android 12 以上，App 在背景時不能隨便啟動前景服務；使用者把 App 設成「不限制耗電」是官方列出的例外。
 * 定位類的前景服務要從背景啟動，還需要「一律允許」的位置權限。
 */
final class AutoStart {
    private AutoStart() {}

    static boolean hasFineLocation(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean hasBackgroundLocation(Context c) {
        if (Build.VERSION.SDK_INT < 29) return hasFineLocation(c);
        return c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean hasBluetooth(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean batteryUnrestricted(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** 還缺哪些設定（空的代表都好了）。 */
    static List<String> missing(Context c) {
        List<String> m = new ArrayList<>();
        if (CarSettings.address(c).isEmpty()) m.add("還沒選車子的藍牙");
        if (!hasBluetooth(c)) m.add("藍牙權限（附近的裝置）");
        if (!hasFineLocation(c)) m.add("精確位置權限");
        else if (!hasBackgroundLocation(c)) m.add("位置權限要選「一律允許」");
        if (!batteryUnrestricted(c)) m.add("電池用量要設成「不限制」");
        return m;
    }
}

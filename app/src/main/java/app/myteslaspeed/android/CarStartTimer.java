package app.myteslaspeed.android;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * 連上車子藍牙後先等 1 分鐘，確認還連著才開始測速提醒。
 *
 * 用系統鬧鐘（AlarmManager）計時：App 沒開、手機螢幕關著也會準時叫醒這裡。
 * 精準鬧鐘響起時，Android 也會暫時准許 App 從背景開始前景服務。
 */
public class CarStartTimer extends BroadcastReceiver {
    /** 連上車子後等多久才開始。 */
    static final long DELAY_MS = 60_000L;
    private static final String ACTION_FIRE = "app.myteslaspeed.CAR_START_TIMER";

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, CarStartTimer.class).setAction(ACTION_FIRE);
        return PendingIntent.getBroadcast(c, 10, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** 連上車子：記下時間，1 分鐘後再來確認。 */
    static void schedule(Context c) {
        Context app = c.getApplicationContext();
        CarSettings.setConnectedAt(app, System.currentTimeMillis());
        AlarmManager am = app.getSystemService(AlarmManager.class);
        if (am == null) return;
        long at = SystemClock.elapsedRealtime() + DELAY_MS;
        PendingIntent pi = pending(app);
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        }
    }

    /** 斷線：取消還沒到的計時。回傳 true 代表剛好在 1 分鐘內斷掉。 */
    static boolean cancel(Context c) {
        Context app = c.getApplicationContext();
        long since = CarSettings.connectedAt(app);
        CarSettings.setConnectedAt(app, 0);
        AlarmManager am = app.getSystemService(AlarmManager.class);
        if (am != null) am.cancel(pending(app));
        return since > 0 && System.currentTimeMillis() - since < DELAY_MS;
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!ACTION_FIRE.equals(intent.getAction())) return;
        Context app = context.getApplicationContext();
        long since = CarSettings.connectedAt(app);
        if (since == 0) return; // 已經斷線，計時被取消
        if (!CarSettings.autoStart(app)) return;
        if (AppState.running) {
            CarSettings.log(app, "連上車子滿 1 分鐘，提醒本來就在執行");
            return;
        }
        if (CarSettings.stoppedInCar(app)) {
            CarSettings.log(app, "連上車子滿 1 分鐘，但這次在車上手動停止過，不自動開始");
            return;
        }
        // 再問一次系統車子是不是還連著；問不到時相信「沒收到斷線通知」就算還連著。
        PendingResult result = goAsync();
        boolean[] done = {false};
        java.util.function.Consumer<Boolean> go = yes -> {
            synchronized (done) {
                if (done[0]) return;
                done[0] = true;
            }
            try {
                if (CarSettings.connectedAt(app) == 0) return;
                if (yes == null) CarSettings.log(app, "滿 1 分鐘，系統沒回答藍牙狀態，依藍牙連線開始");
                else if (!yes) CarSettings.log(app, "滿 1 分鐘，音樂／通話藍牙沒連著，依藍牙連線開始");
                CarBluetoothReceiver.startAfterWait(app);
            } catch (RuntimeException e) {
                CarSettings.log(app, "滿 1 分鐘，開始時出錯：" + e.getClass().getSimpleName());
            } finally {
                result.finish();
            }
        };
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> go.accept(null), 5_000L);
        CarCheck.isCarConnected(app, yes -> go.accept(yes));
    }
}

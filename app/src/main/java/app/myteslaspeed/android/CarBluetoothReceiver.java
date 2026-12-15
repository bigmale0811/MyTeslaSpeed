package app.myteslaspeed.android;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 手機連上／斷開藍牙裝置時，系統會通知這裡（就算 App 沒開也會）。
 * 如果是使用者選的那台車：連上就開始測速提醒，斷開就準備停止。
 */
public class CarBluetoothReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!CarSettings.autoStart(context)) return;
        BluetoothDevice device = device(intent);
        if (device == null || !CarSettings.isCar(context, device.getAddress())) return;

        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            if (AppState.running) {
                // 短暫斷線又連回來：取消倒數停止。
                tryStartService(context, SpeedCamService.ACTION_CAR_BACK);
                return;
            }
            if (AutoStart.missing(context).isEmpty()) {
                try {
                    SpeedCamService.startFromCar(context);
                    Notifications.cancelTapToStart(context);
                    return;
                } catch (RuntimeException e) {
                    // Android 不准背景啟動時（例如設定被改掉），改用通知請使用者點一下。
                }
            }
            Notifications.showTapToStart(context);
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            Notifications.cancelTapToStart(context);
            if (AppState.running) tryStartService(context, SpeedCamService.ACTION_CAR_LEFT);
        }
    }

    private static void tryStartService(Context context, String action) {
        try {
            context.startService(new Intent(context, SpeedCamService.class).setAction(action));
        } catch (RuntimeException ignored) {
            // 服務已經不在前景時，系統可能不准；這時本來就沒在提醒，不用處理。
        }
    }

    @SuppressWarnings("deprecation")
    private static BluetoothDevice device(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }
}

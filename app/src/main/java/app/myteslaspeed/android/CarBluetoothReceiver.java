package app.myteslaspeed.android;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 手機連上／斷開藍牙裝置時，系統會通知這裡（就算 App 沒開也會）。
 * 如果是使用者選的那台車：連上時先自動播放音樂，並開始 1 分鐘計時（CarStartTimer），
 * 滿 1 分鐘還連著才開始測速提醒；1 分鐘內斷線就取消。斷開就準備停止。
 * 除了「藍牙連線」通知，也聽「通話」和「音樂」藍牙接好的通知，有些手機只送其中一種。
 */
public class CarBluetoothReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        boolean connected, disconnected;
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) { connected = true; disconnected = false; }
        else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) { connected = false; disconnected = true; }
        else {
            // 音樂或通話藍牙只拿來補「連上」；離開車子一律看藍牙連線真的斷了才算。
            connected = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED;
            disconnected = false;
        }
        if (!connected && !disconnected) return;
        boolean autoStart = CarSettings.autoStart(context);
        boolean autoPlay = CarSettings.autoPlay(context);
        if (!autoStart && !autoPlay) return;
        BluetoothDevice device = device(intent);
        if (device == null) return;
        if (!CarSettings.isCar(context, device.getAddress())) {
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action))
                CarSettings.log(context, "連上別的藍牙裝置（" + name(device) + "），不是選的車");
            return;
        }
        if (!CarSettings.firstNotice(context, connected)) return;

        if (connected) {
            CarSettings.setStoppedInCar(context, false);
            if (autoPlay) {
                // 等藍牙音訊接好再播，最多約 9 秒，期間讓系統保留這個接收器。
                PendingResult pending = goAsync();
                MusicLink.get(context).autoPlay(pending::finish);
            }
            if (autoStart) carConnected(context);
        } else {
            CarSettings.setStoppedInCar(context, false);
            boolean early = CarStartTimer.cancel(context);
            if (autoPlay) MusicLink.get(context).carLeft();
            if (!autoStart) return;
            if (early && !AppState.running) CarSettings.log(context, "連上車子不到 1 分鐘就斷線，這次不開始");
            else CarSettings.log(context, "車子藍牙斷線");
            Notifications.cancelTapToStart(context);
            if (AppState.running) tryStartService(context, SpeedCamService.ACTION_CAR_LEFT);
        }
    }

    private static void carConnected(Context context) {
        if (AppState.running) {
            // 短暫斷線又連回來：取消倒數停止。
            CarSettings.setConnectedAt(context, System.currentTimeMillis());
            CarSettings.log(context, "連上車子，提醒本來就在執行");
            tryStartService(context, SpeedCamService.ACTION_CAR_BACK);
            return;
        }
        CarStartTimer.schedule(context);
        CarSettings.log(context, "連上車子，1 分鐘後還連著就開始提醒");
    }

    /** 連上車子滿 1 分鐘（由 CarStartTimer 叫）：在背景開始提醒，不准的話改跳通知。 */
    static void startAfterWait(Context context) {
        if (AppState.running) return;
        java.util.List<String> missing = AutoStart.missing(context);
        if (missing.isEmpty()) {
            try {
                SpeedCamService.startFromCar(context);
                Notifications.cancelTapToStart(context);
                CarSettings.log(context, "連上車子滿 1 分鐘，已自動開始提醒");
                return;
            } catch (RuntimeException e) {
                // Android 不准背景啟動時（例如設定被改掉），改用通知請使用者點一下。
                CarSettings.log(context, "滿 1 分鐘，但 Android 不准在背景開始：" + e.getClass().getSimpleName() + "，改跳通知");
            }
        } else CarSettings.log(context, "滿 1 分鐘，但還缺設定：" + String.join("、", missing) + "，改跳通知");
        Notifications.showTapToStart(context);
    }

    private static void tryStartService(Context context, String action) {
        try {
            context.startService(new Intent(context, SpeedCamService.class).setAction(action));
        } catch (RuntimeException ignored) {
            // 服務已經不在前景時，系統可能不准；這時本來就沒在提醒，不用處理。
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private static String name(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null || n.isEmpty() ? d.getAddress() : n;
        } catch (SecurityException e) {
            return d.getAddress();
        }
    }

    @SuppressWarnings("deprecation")
    private static BluetoothDevice device(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }
}

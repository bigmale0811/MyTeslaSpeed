package app.myteslaspeed.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

/** 主畫面：開始／停止提醒、上車自動啟動設定、更新測速資料、測試語音。 */
public class MainActivity extends Activity implements AppState.Listener {
    static final String EXTRA_START = "start";
    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_SETUP = 2;

    private TextView speed, next, data, spoken, carStatus;
    private Button toggle, autoToggle, setup, beepToggle, quietToggle, duckToggle;
    private Speaker testSpeaker;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad * 2, pad, pad);

        TextView title = text("MyTeslaSpeed", 26);
        speed = text("-- km/h", 48);
        speed.setGravity(Gravity.CENTER);
        next = text("", 18);
        data = text("", 14);
        spoken = text("", 14);

        toggle = button("開始提醒", v -> {
            if (AppState.running) SpeedCamService.stop(this);
            else if (ensurePermissions()) SpeedCamService.start(this);
        });
        Button update = button("立即更新測速資料", v -> updateData());
        Button test = button("測試提醒聲音（可先播音樂試降音量）", v -> {
            if (testSpeaker == null) testSpeaker = new Speaker(this);
            testSpeaker.setDuck(AlertSettings.duck(this));
            String line = "前方 300 公尺，測速照相，速限 60";
            if (AlertSettings.beep(this)) testSpeaker.beep(false, line); else testSpeaker.speak(line);
            render();
        });
        Button battery = button("設定：不要限制背景耗電", v -> requestBatteryUnrestricted());

        Button trips = button("行程紀錄", v -> startActivity(new Intent(this, TripsActivity.class)));

        TextView alertTitle = text("提醒方式", 20);
        beepToggle = button("", v -> { AlertSettings.setBeep(this, !AlertSettings.beep(this)); render(); });
        quietToggle = button("", v -> { AlertSettings.setQuiet(this, !AlertSettings.quiet(this)); render(); });
        duckToggle = button("", v -> { AlertSettings.setDuck(this, !AlertSettings.duck(this)); render(); });

        TextView carTitle = text("上車自動啟動", 20);
        carStatus = text("", 14);
        Button pickCar = button("選擇車子的藍牙", v -> pickCar());
        autoToggle = button("", v -> {
            boolean on = !CarSettings.autoStart(this);
            CarSettings.setAutoStart(this, on);
            if (on && !AutoStart.missing(this).isEmpty()) setupNext();
            render();
        });
        setup = button("", v -> setupNext());

        root.addView(title);
        root.addView(speed);
        root.addView(next);
        root.addView(toggle);
        root.addView(trips);
        root.addView(update);
        root.addView(alertTitle);
        root.addView(beepToggle);
        root.addView(quietToggle);
        root.addView(duckToggle);
        root.addView(test);
        root.addView(battery);
        root.addView(carTitle);
        root.addView(carStatus);
        root.addView(pickCar);
        root.addView(autoToggle);
        root.addView(setup);
        root.addView(data);
        root.addView(spoken);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        handleStartExtra(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleStartExtra(intent);
    }

    /** 從「已連上車子，點一下開始」的通知打開時，直接開始提醒。 */
    private void handleStartExtra(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_START, false)) return;
        intent.removeExtra(EXTRA_START);
        Notifications.cancelTapToStart(this);
        if (!AppState.running && ensurePermissions()) SpeedCamService.start(this);
    }

    @Override protected void onResume() {
        super.onResume();
        AppState.setListener(this);
        if (AppState.cameraCount < 0) preloadCount();
        render();
    }

    @Override protected void onPause() {
        AppState.setListener(null);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (testSpeaker != null) testSpeaker.shutdown();
        super.onDestroy();
    }

    @Override public void onStateChanged() { runOnUiThread(this::render); }

    private void render() {
        toggle.setText(AppState.running ? "停止提醒" : "開始提醒");
        speed.setText(AppState.running && AppState.speedKmh >= 0 ? AppState.speedKmh + " km/h" : "-- km/h");
        String sec = AppState.sectionText;
        next.setText(AppState.running
                ? (AppState.nextCamera.isEmpty() ? "前方沒有測速點" : "前方：" + AppState.nextCamera)
                  + (sec == null || sec.isEmpty() ? "" : "\n" + sec)
                : "按「開始提醒」後，螢幕關掉也會持續提醒");
        beepToggle.setText(AlertSettings.beep(this) ? "提醒聲音：短嗶聲（按一下改成語音）" : "提醒聲音：語音（按一下改成短嗶聲）");
        quietToggle.setText(AlertSettings.quiet(this) ? "播報時機：車速接近速限才報（按一下改成每支都報）"
                : "播報時機：每支測速都報（按一下改成接近速限才報）");
        duckToggle.setText(AlertSettings.duck(this) ? "播報時音樂：自動變小聲（按一下改成不變）"
                : "播報時音樂：不變小聲（按一下改成自動變小聲）");
        StringBuilder d = new StringBuilder();
        if (AppState.cameraCount >= 0) d.append("測速點 ").append(AppState.cameraCount).append(" 筆");
        if (AppState.dataUpdatedAt > 0)
            d.append("，更新於 ").append(DateFormat.format("yyyy/MM/dd HH:mm", AppState.dataUpdatedAt));
        String msg = AppState.dataMessage;
        if (msg != null && !msg.isEmpty()) d.append("\n").append(msg);
        d.append("\n資料來源：內政部警政署「測速執法設置點」開放資料");
        data.setText(d);
        String last = AppState.lastSpoken;
        spoken.setText(last == null || last.isEmpty() ? "" : "最近播報：" + last);

        boolean auto = CarSettings.autoStart(this);
        String car = CarSettings.name(this);
        List<String> missing = AutoStart.missing(this);
        StringBuilder c = new StringBuilder();
        c.append("車子：").append(CarSettings.address(this).isEmpty() ? "還沒選" : (car.isEmpty() ? CarSettings.address(this) : car));
        c.append("\n").append(auto ? "已開啟：手機連上車子藍牙就開始提醒，斷線 1 分鐘後停止" : "目前關閉");
        if (!missing.isEmpty()) c.append("\n還缺：").append(String.join("、", missing));
        else c.append("\n設定都完成了");
        carStatus.setText(c);
        autoToggle.setText(auto ? "關閉上車自動啟動" : "開啟上車自動啟動");
        setup.setText(missing.isEmpty() ? "設定都完成了" : "下一步設定（還缺 " + missing.size() + " 項）");
        setup.setEnabled(!missing.isEmpty());
    }

    /** 一次處理一個還缺的設定，按一次走一步。 */
    private void setupNext() {
        if (CarSettings.address(this).isEmpty()) { pickCar(); return; }
        if (!AutoStart.hasBluetooth(this)) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_SETUP);
            return;
        }
        if (!AutoStart.hasFineLocation(this)) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_SETUP);
            return;
        }
        if (!AutoStart.hasBackgroundLocation(this)) {
            Toast.makeText(this, "位置權限請選「一律允許」", Toast.LENGTH_LONG).show();
            if (Build.VERSION.SDK_INT >= 29)
                requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_SETUP);
            return;
        }
        if (!AutoStart.batteryUnrestricted(this)) { requestBatteryUnrestricted(); return; }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_SETUP);
    }

    @SuppressLint("BatteryLife")
    private void requestBatteryUnrestricted() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private void openAppSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }

    /** 列出已配對的藍牙裝置，讓使用者選自己的車。 */
    @SuppressLint("MissingPermission")
    private void pickCar() {
        if (!AutoStart.hasBluetooth(this)) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_SETUP);
            return;
        }
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null) {
            Toast.makeText(this, "這支手機沒有藍牙", Toast.LENGTH_LONG).show();
            return;
        }
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            Toast.makeText(this, "找不到已配對的裝置。請先在手機藍牙設定和車子配對，或先打開藍牙", Toast.LENGTH_LONG).show();
            return;
        }
        List<BluetoothDevice> devices = new ArrayList<>(bonded);
        String[] labels = new String[devices.size()];
        for (int i = 0; i < labels.length; i++) {
            String n = devices.get(i).getName();
            labels[i] = (n == null || n.isEmpty() ? "（沒有名稱）" : n) + "\n" + devices.get(i).getAddress();
        }
        new AlertDialog.Builder(this)
                .setTitle("選你的車子（車上藍牙的名稱）")
                .setItems(labels, (d, which) -> {
                    BluetoothDevice dev = devices.get(which);
                    String n = dev.getName();
                    CarSettings.setCar(this, dev.getAddress(), n == null ? "" : n);
                    CarSettings.setAutoStart(this, true);
                    render();
                    if (!AutoStart.missing(this).isEmpty()) setupNext();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void preloadCount() {
        CameraRepository repo = new CameraRepository(this);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                AppState.cameraCount = repo.loadCached().size();
                AppState.dataUpdatedAt = repo.updatedAt();
            } catch (Exception e) {
                AppState.dataMessage = e.getMessage();
            }
            AppState.changed();
        });
    }

    private void updateData() {
        Toast.makeText(this, "下載中…", Toast.LENGTH_SHORT).show();
        CameraRepository repo = new CameraRepository(this);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                AppState.cameraCount = repo.download().size();
                AppState.dataUpdatedAt = repo.updatedAt();
                AppState.dataMessage = "已更新測速資料" + (AppState.running ? "，重新開始提醒後套用" : "");
            } catch (Exception e) {
                AppState.dataMessage = e.getMessage();
            }
            AppState.changed();
        });
    }

    private boolean ensurePermissions() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (need.isEmpty()) return true;
        requestPermissions(need.toArray(new String[0]), REQ_PERMISSIONS);
        return false;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_SETUP) {
            boolean denied = false;
            for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) denied = true;
            if (denied || results.length == 0) {
                // 被拒絕或系統不再跳出詢問時，直接開 App 設定頁讓使用者自己改。
                Toast.makeText(this, "請在設定裡開啟：" + String.join("、", AutoStart.missing(this)), Toast.LENGTH_LONG).show();
                openAppSettings();
            } else setupNext();
            render();
            return;
        }
        if (code != REQ_PERMISSIONS) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            SpeedCamService.start(this);
        else Toast.makeText(this, "需要「精確位置」權限才能提醒測速", Toast.LENGTH_LONG).show();
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    private Button button(String s, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

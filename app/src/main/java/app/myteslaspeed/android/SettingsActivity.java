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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

/** 設定頁：提醒方式、上車自動啟動、測速資料、耗電。 */
public class SettingsActivity extends Activity implements AppState.Listener, AppUpdater.Listener {
    private static final int REQ_SETUP = 2;

    private static final int REQ_MIC = 4;
    private Ui.Row wake, wakeModel;
    private Ui.Row oemAuto;
    private Ui.Row beep, quiet, duck, pip, test, auto, car, setup, autoPlay, musicApp, data, battery, version, install;
    private Speaker testSpeaker;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad * 2);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "‹ 返回", 17, Ui.MUTED, false);
        back.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        back.setOnClickListener(v -> finish());
        header.addView(back);
        root.addView(header);
        TextView title = Ui.text(this, "設定", 30, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        root.addView(title);

        beep = new Ui.Row(this, "用短嗶聲取代語音", true, v -> { AlertSettings.setBeep(this, !AlertSettings.beep(this)); render(); });
        beep.setSubtitle("預告響兩聲，超速響三聲較高音；區間測速仍用語音");
        quiet = new Ui.Row(this, "車速接近速限才報", true, v -> { AlertSettings.setQuiet(this, !AlertSettings.quiet(this)); render(); });
        quiet.setSubtitle("車速低於速限 5 以上時不預告，比較不吵");
        duck = new Ui.Row(this, "播報時音樂變小聲", true, v -> { AlertSettings.setDuck(this, !AlertSettings.duck(this)); render(); });
        pip = new Ui.Row(this, "離開 App 時縮成小視窗", true, v -> { AlertSettings.setPip(this, !AlertSettings.pip(this)); render(); });
        pip.setSubtitle("提醒中按 Home 或切到地圖、MyMusic 時，車速和前方測速浮在小視窗；拖到螢幕邊可以暫時收起");
        test = new Ui.Row(this, "試聽提醒聲音", false, v -> testSound());
        test.setSubtitle("可以先用音樂 App 播歌，聽音樂有沒有變小聲");
        root.addView(Ui.sectionTitle(this, "提醒方式"));
        root.addView(Ui.group(this, beep.view, quiet.view, duck.view, pip.view, test.view));

        auto = new Ui.Row(this, "連上車子藍牙自動開始", true, v -> {
            boolean on = !CarSettings.autoStart(this);
            CarSettings.setAutoStart(this, on);
            if (on && !AutoStart.missing(this).isEmpty()) setupNext();
            render();
        });
        car = new Ui.Row(this, "車子的藍牙", false, v -> pickCar());
        setup = new Ui.Row(this, "完成設定", false, v -> setupNext());
        oemAuto = new Ui.Row(this, "手機的「自動啟動」管理", false, v -> openOemAutoStart());
        oemAuto.setSubtitle(OemAutoStart.hint());
        root.addView(Ui.sectionTitle(this, "上車自動啟動"));
        root.addView(Ui.group(this, auto.view, car.view, setup.view, oemAuto.view));

        autoPlay = new Ui.Row(this, "連上車子藍牙自動播放 MyMusic", true, v -> {
            boolean on = !CarSettings.autoPlay(this);
            CarSettings.setAutoPlay(this, on);
            if (on && CarSettings.address(this).isEmpty()) pickCar();
            else if (on && !AutoStart.hasBluetooth(this))
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_SETUP);
            render();
        });
        musicApp = new Ui.Row(this, "MyMusic", false, v -> {
            Intent open = getPackageManager().getLaunchIntentForPackage(MusicLink.MUSIC_PACKAGE);
            if (open != null) startActivity(open);
        });
        root.addView(Ui.sectionTitle(this, "音樂"));
        root.addView(Ui.group(this, autoPlay.view, musicApp.view));

        wake = new Ui.Row(this, "說「" + WakeWord.PHRASE + "」就能聲控（試用）", true, v -> toggleWake());
        wakeModel = new Ui.Row(this, "離線語音模型", false, v -> {
            if (!VoskModel.ready(this) && VoskModel.progress < 0) VoskModel.download(this);
        });
        root.addView(Ui.sectionTitle(this, "喚醒詞"));
        root.addView(Ui.group(this, wake.view, wakeModel.view));

        data = new Ui.Row(this, "立即更新測速資料", false, v -> updateData());
        battery = new Ui.Row(this, "不限制背景耗電", false, v -> requestBatteryUnrestricted());
        root.addView(Ui.sectionTitle(this, "資料與電池"));
        root.addView(Ui.group(this, data.view, battery.view));

        version = new Ui.Row(this, "檢查更新", false, v -> AppUpdater.checkNow(this));
        install = new Ui.Row(this, "下載並更新", false, v -> AppUpdater.downloadAndInstall(this));
        root.addView(Ui.sectionTitle(this, "版本"));
        root.addView(Ui.group(this, version.view));
        root.addView(Ui.group(this, install.view), Ui.fullWidth(this, 10));

        TextView note = Ui.text(this,
                "耗電：只有「提醒中」才會用 GPS。開了上車自動啟動，App 平常不會在背景跑，"
                        + "只是等手機通知「連上車子藍牙」，幾乎不耗電；下車斷線 1 分鐘後自動停止。"
                        + "自己按「開始提醒」的話，會一直跑到你按停止。\n\n"
                        + "測速資料：內政部警政署「測速執法設置點」開放資料，每 24 小時自動更新。資料僅供參考，以現場標示為準。",
                13, Ui.MUTED, false);
        note.setLineSpacing(0, 1.3f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 20), Ui.dp(this, 4), 0);
        root.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        Ui.setup(this, scroll);
    }

    @Override protected void onStart() {
        super.onStart();
        AppState.screenStarted();
    }

    @Override protected void onStop() {
        AppState.screenStopped();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        VoskModel.setOnChange(() -> runOnUiThread(() -> {
            if (VoskModel.progress < 0 && VoskModel.ready(this)) SpeedCamService.refreshMic(this);
            render();
        }));
        AppState.setListener(this);
        AppUpdater.setListener(this);
        AppUpdater.resumeInstallIfAllowed(this);
        render();
    }

    @Override protected void onPause() {
        VoskModel.setOnChange(null);
        AppState.clearListener(this);
        AppUpdater.setListener(null);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (testSpeaker != null) testSpeaker.shutdown();
        super.onDestroy();
    }

    @Override public void onStateChanged() { runOnUiThread(this::render); }

    @Override public void onUpdateChanged() { runOnUiThread(this::render); }

    private void render() {
        AppUpdater.Release r = AppUpdater.available;
        String st = AppUpdater.status == null ? "" : AppUpdater.status;
        version.setSubtitle("目前版本 " + AppUpdater.installedName(this) + (st.isEmpty() ? "" : "　" + st));
        ((android.view.View) install.view.getParent()).setVisibility(r == null ? android.view.View.GONE : android.view.View.VISIBLE);
        if (r != null) {
            int p = AppUpdater.progress;
            install.title.setText(p >= 0 ? "下載中 " + p + "%" : "下載並更新到 " + r.versionName);
            install.title.setTextColor(Ui.BLUE);
            install.setSubtitle(r.notes);
        }
        beep.setChecked(AlertSettings.beep(this));
        quiet.setChecked(AlertSettings.quiet(this));
        duck.setChecked(AlertSettings.duck(this));
        pip.setChecked(AlertSettings.pip(this));
        renderWake();

        auto.setChecked(CarSettings.autoStart(this));
        auto.setSubtitle("連上滿 1 分鐘還連著就開始提醒，斷線 1 分鐘後停止");
        autoPlay.setChecked(CarSettings.autoPlay(this));
        autoPlay.setSubtitle(CarSettings.address(this).isEmpty() ? "要先在上面選好車子的藍牙"
                : "接著播上次的歌，沒有的話播我的最愛；藍牙短暫斷線又連回不會重播");
        MusicLink link = MusicLink.get(this);
        musicApp.setSubtitle(!link.installed() ? "沒有安裝，開車畫面的按鍵會控制正在播放的 App"
                : "需要 0.9.6 以上才能連動和語音點歌，點這裡打開");
        String addr = CarSettings.address(this), name = CarSettings.name(this);
        car.setSubtitle(addr.isEmpty() ? "還沒選，點這裡從已配對的裝置選" : (name.isEmpty() ? addr : name));
        List<String> missing = AutoStart.missing(this);
        if (missing.isEmpty()) {
            setup.title.setText("設定都完成了");
            setup.title.setTextColor(Ui.GREEN);
            setup.setSubtitle("");
        } else {
            setup.title.setText("下一步設定（還缺 " + missing.size() + " 項）");
            setup.title.setTextColor(Ui.AMBER);
            setup.setSubtitle(String.join("、", missing));
        }
        String last = CarSettings.lastEvent(this);
        String lastLine = "最近的連車紀錄：" + (last.isEmpty() ? "還沒收到連上車子藍牙的通知" : "\n" + last);
        setup.setSubtitle(setup.subtitle.getText().length() == 0 ? lastLine : setup.subtitle.getText() + "\n" + lastLine);

        StringBuilder d = new StringBuilder();
        if (AppState.cameraCount >= 0) d.append("目前 ").append(AppState.cameraCount).append(" 筆");
        if (AppState.dataUpdatedAt > 0)
            d.append("，更新於 ").append(DateFormat.format("yyyy/MM/dd HH:mm", AppState.dataUpdatedAt));
        String msg = AppState.dataMessage;
        if (msg != null && !msg.isEmpty()) d.append(d.length() > 0 ? "\n" : "").append(msg);
        data.setSubtitle(d);
        battery.setSubtitle(AutoStart.batteryUnrestricted(this) ? "已設定為不限制" : "建議設定，避免開車途中被系統關掉");
    }

    private void testSound() {
        if (testSpeaker == null) testSpeaker = new Speaker(this);
        testSpeaker.setDuck(AlertSettings.duck(this));
        String line = "前方 300 公尺，測速照相，速限 60";
        if (AlertSettings.beep(this)) testSpeaker.beep(false, line); else testSpeaker.speak(line);
    }

    private void updateData() {
        Toast.makeText(this, "下載中…", Toast.LENGTH_SHORT).show();
        CameraRepository repo = new CameraRepository(this);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                AppState.cameraCount = repo.download().size();
                AppState.dataUpdatedAt = repo.updatedAt();
                AppState.dataMessage = "已更新" + (AppState.running ? "，重新開始提醒後套用" : "");
            } catch (Exception e) {
                AppState.dataMessage = e.getMessage();
            }
            AppState.changed();
        });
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

    private void toggleWake() {
        boolean on = !AlertSettings.wake(this);
        if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        setWake(on);
    }

    private void setWake(boolean on) {
        AlertSettings.setWake(this, on);
        if (on && !VoskModel.ready(this)) VoskModel.download(this);
        SpeedCamService.refreshMic(this);
        render();
    }

    private void renderWake() {
        boolean on = AlertSettings.wake(this);
        wake.setChecked(on);
        String sub;
        if (!on) sub = "提醒中一直用手機麥克風聽這一句，聽到嗶一聲再說指令；不用網路，但會多耗一些電";
        else if (!VoskModel.ready(this)) sub = "要先下載下面的離線語音模型";
        else if (!AppState.running) sub = "開始提醒後就會聽";
        else if (!AppState.micReady) sub = "連上車子自動開始時 Android 不准背景用麥克風，打開一次 App 就會開始聽";
        else if (WakeWord.listening()) sub = "正在聽「" + WakeWord.PHRASE + "」";
        else sub = AppState.wakeMessage.isEmpty() ? "準備中…" : AppState.wakeMessage;
        wake.setSubtitle(sub);
        String model;
        if (VoskModel.progress >= 0) model = "下載中 " + VoskModel.progress + "%";
        else if (VoskModel.ready(this)) model = "已下載，存在手機裡";
        else model = (VoskModel.message.isEmpty() ? "" : VoskModel.message + "\n")
                + "按一下下載，約 " + VoskModel.APPROX_MB + " MB，建議用 Wi-Fi";
        wakeModel.setSubtitle(model);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_MIC) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) setWake(true);
            else Toast.makeText(this, "需要麥克風權限才能用喚醒詞", Toast.LENGTH_LONG).show();
            return;
        }
        if (code != REQ_SETUP) return;
        boolean denied = results.length == 0;
        for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) denied = true;
        if (denied) {
            // 被拒絕或系統不再跳出詢問時，直接開 App 設定頁讓使用者自己改。
            Toast.makeText(this, "請在設定裡開啟：" + String.join("、", AutoStart.missing(this)), Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } else setupNext();
        render();
    }

    private void openOemAutoStart() {
        if (OemAutoStart.open(this)) return;
        Toast.makeText(this, "找不到自動啟動的設定頁，請在 App 資訊裡找「自動啟動」或「背景執行」", Toast.LENGTH_LONG).show();
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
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
                .setItems(labels, (dlg, which) -> {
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
}

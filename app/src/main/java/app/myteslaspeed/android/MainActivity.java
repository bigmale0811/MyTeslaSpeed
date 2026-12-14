package app.myteslaspeed.android;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import java.util.concurrent.Executors;

/** 主畫面：開始／停止提醒、更新測速資料、測試語音。 */
public class MainActivity extends Activity implements AppState.Listener {
    private static final int REQ_PERMISSIONS = 1;

    private TextView speed, next, data, spoken;
    private Button toggle;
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
        Button test = button("測試語音（可先播音樂試降音量）", v -> {
            if (testSpeaker == null) testSpeaker = new Speaker(this);
            testSpeaker.speak("前方 300 公尺，測速照相，速限 60");
        });
        Button battery = button("設定：不要限制背景耗電", v ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));

        root.addView(title);
        root.addView(speed);
        root.addView(next);
        root.addView(toggle);
        root.addView(update);
        root.addView(test);
        root.addView(battery);
        root.addView(data);
        root.addView(spoken);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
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
        next.setText(AppState.running
                ? (AppState.nextCamera.isEmpty() ? "前方沒有測速點" : "前方：" + AppState.nextCamera)
                : "按「開始提醒」後，螢幕關掉也會持續提醒");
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

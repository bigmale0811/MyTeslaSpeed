package app.myteslaspeed.android;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.myteslaspeed.core.AlertEngine;
import app.myteslaspeed.core.Camera;
import app.myteslaspeed.core.CameraIndex;

/** 前景服務：持續用 GPS 定位，比對前方測速點並語音提醒。螢幕關掉也會繼續。 */
public class SpeedCamService extends Service implements LocationListener {
    static final String ACTION_STOP = "app.myteslaspeed.STOP";
    private static final String CHANNEL = "speedcam";
    private static final int NOTIFICATION_ID = 1;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LocationManager locations;
    private Speaker speaker;
    private CameraRepository repository;
    private volatile AlertEngine engine;
    private Location previous;
    private String notificationText = "";

    static void start(Context context) {
        Intent i = new Intent(context, SpeedCamService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i); else context.startService(i);
    }

    static void stop(Context context) {
        context.startService(new Intent(context, SpeedCamService.class).setAction(ACTION_STOP));
    }

    @Override public void onCreate() {
        super.onCreate();
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        speaker = new Speaker(this);
        repository = new CameraRepository(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "測速提醒", NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startInForeground("準備中…");
        if (!AppState.running) {
            AppState.running = true;
            loadCameras();
            startLocation();
            AppState.changed();
        }
        // 被系統關掉時不自動重啟：背景重啟定位服務在新版 Android 會被擋。
        return START_NOT_STICKY;
    }

    private void startInForeground(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(NOTIFICATION_ID, n);
    }

    private Notification buildNotification(String text) {
        notificationText = text;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, SpeedCamService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("測速提醒執行中")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "停止", stop).build())
                .build();
    }

    private void updateNotification(String text) {
        if (text.equals(notificationText)) return;
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification(text));
    }

    private void loadCameras() {
        io.execute(() -> {
            List<Camera> cams = null;
            try {
                cams = repository.loadCached();
                setCameras(cams, "已載入測速資料");
            } catch (Exception e) {
                AppState.dataMessage = e.getMessage();
            }
            if (cams == null || repository.isStale()) {
                try {
                    setCameras(repository.download(), "已更新測速資料");
                } catch (Exception e) {
                    AppState.dataMessage = (cams == null ? "" : "沿用舊資料。") + e.getMessage();
                }
            }
            AppState.changed();
        });
    }

    private void setCameras(List<Camera> cams, String message) {
        engine = new AlertEngine(new CameraIndex(cams));
        AppState.cameraCount = cams.size();
        AppState.dataUpdatedAt = repository.updatedAt();
        AppState.dataMessage = message;
        main.post(() -> updateNotification("測速點 " + cams.size() + " 筆"));
    }

    private void startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            AppState.dataMessage = "沒有定位權限";
            stopSelf();
            return;
        }
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
    }

    @Override public void onLocationChanged(Location loc) {
        double speed = loc.hasSpeed() ? loc.getSpeed() : Double.NaN;
        double heading = loc.hasBearing() ? loc.getBearing() : Double.NaN;
        // 部分手機不給速度或方向時，用前後兩點自己算。
        if (previous != null && (Double.isNaN(speed) || Double.isNaN(heading))) {
            double dt = (loc.getTime() - previous.getTime()) / 1000.0;
            if (dt > 0 && dt < 10) {
                if (Double.isNaN(speed)) speed = previous.distanceTo(loc) / dt;
                if (Double.isNaN(heading) && previous.distanceTo(loc) > 5) heading = (previous.bearingTo(loc) + 360) % 360;
            }
        }
        previous = loc;
        if (Double.isNaN(speed)) speed = 0;
        AppState.speedKmh = (int) Math.round(speed * 3.6);

        AlertEngine e = engine;
        if (e != null) {
            AlertEngine.Alert alert = e.update(loc.getLatitude(), loc.getLongitude(), speed, heading);
            if (alert != null) speaker.speak(alert.speech());
            AlertEngine.Status s = e.status();
            AppState.nextCamera = s.next == null ? "" :
                    s.next.address + "（" + s.distanceMeters + " 公尺，速限 " + s.next.limit + "）";
        }
        AppState.changed();
    }

    // 舊版 Android 需要這幾個方法
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}

    @Override public void onDestroy() {
        locations.removeUpdates(this);
        speaker.shutdown();
        io.shutdownNow();
        AppState.running = false;
        AppState.speedKmh = -1;
        AppState.nextCamera = "";
        AppState.changed();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}

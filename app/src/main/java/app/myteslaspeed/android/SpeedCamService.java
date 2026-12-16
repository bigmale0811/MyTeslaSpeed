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
import app.myteslaspeed.core.SectionTracker;
import app.myteslaspeed.core.Trip;

/** 前景服務：持續用 GPS 定位，比對前方測速點並語音提醒。螢幕關掉也會繼續。 */
public class SpeedCamService extends Service implements LocationListener {
    static final String ACTION_STOP = "app.myteslaspeed.STOP";
    static final String ACTION_FROM_CAR = "app.myteslaspeed.FROM_CAR";
    static final String ACTION_CAR_LEFT = "app.myteslaspeed.CAR_LEFT";
    static final String ACTION_CAR_BACK = "app.myteslaspeed.CAR_BACK";
    /** 畫面在前景時請服務拿麥克風（喚醒詞要用）；喚醒詞關掉時放掉。 */
    static final String ACTION_MIC = "app.myteslaspeed.MIC";

    static void refreshMic(Context context) {
        if (!AppState.running) return;
        try {
            context.startService(new Intent(context, SpeedCamService.class).setAction(ACTION_MIC));
        } catch (RuntimeException ignored) {}
    }
    /** 藍牙斷線後等多久才停止，避免途中短暫斷線就把提醒關掉。 */
    private static final long CAR_LEFT_GRACE_MS = 60_000L;
    private static final String CHANNEL = "speedcam";
    private static final int NOTIFICATION_ID = 1;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LocationManager locations;
    private Speaker speaker;
    private CameraRepository repository;
    private volatile AlertEngine engine;
    private Location previous;
    private final SectionTracker section = new SectionTracker();
    private Trip trip;
    private String notificationText = "";
    private final Runnable stopAfterCarLeft = () -> { MusicLink.resetAutoPlay(); stopSelf(); };
    private boolean carLeftPending;

    static void start(Context context) {
        Intent i = new Intent(context, SpeedCamService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i); else context.startService(i);
    }

    /** 連上車子藍牙時由背景啟動；會先唸一句讓駕駛知道已經開始。 */
    static void startFromCar(Context context) {
        Intent i = new Intent(context, SpeedCamService.class).setAction(ACTION_FROM_CAR);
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
        if (ACTION_MIC.equals(action)) {
            if (!AppState.running) { stopSelf(startId); return START_NOT_STICKY; }
            if (!WakeWord.canRun(this)) {
                WakeWord.stop();
                return START_NOT_STICKY;
            }
            if (!AppState.micReady) {
                try { startInForeground(statusText()); } catch (RuntimeException ignored) {}
            }
            if (AppState.micReady) WakeWord.start(this, speaker);
            AppState.changed();
            return START_NOT_STICKY;
        }
        if (ACTION_CAR_LEFT.equals(action) || ACTION_CAR_BACK.equals(action)) {
            // 只對正在執行的服務有意義；沒在執行就直接結束。
            if (!AppState.running) { stopSelf(startId); return START_NOT_STICKY; }
            if (ACTION_CAR_LEFT.equals(action)) {
                carLeftPending = true;
                main.removeCallbacks(stopAfterCarLeft);
                main.postDelayed(stopAfterCarLeft, CAR_LEFT_GRACE_MS);
                updateNotification("已離開車子，1 分鐘後自動停止");
            } else cancelCarLeft();
            return START_NOT_STICKY;
        }
        cancelCarLeft();
        try {
            startInForeground("準備中…");
        } catch (RuntimeException e) {
            // 權限被收回等情況：Android 不准啟動定位服務，改請使用者點通知。
            if (ACTION_FROM_CAR.equals(action)) {
                Notifications.showTapToStart(this);
                CarSettings.log(this, "連上車子，但 Android 不准開始定位：" + e.getClass().getSimpleName());
            }
            AppState.dataMessage = "無法在背景啟動：" + e.getMessage();
            AppState.changed();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!AppState.running) {
            AppState.running = true;
            trip = new Trip(System.currentTimeMillis());
            loadCameras();
            startLocation();
            if (ACTION_FROM_CAR.equals(action)) speaker.speak("已連上車子，開始測速提醒");
            if (AppState.micReady) WakeWord.start(this, speaker);
            AppState.changed();
        }
        // 被系統關掉時不自動重啟：背景重啟定位服務在新版 Android 會被擋。
        return START_NOT_STICKY;
    }

    private void startInForeground(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT < 29) { startForeground(NOTIFICATION_ID, n); return; }
        // 麥克風只有畫面在前景時 Android 才准拿；從背景（連上車子）開始時先只用定位。
        boolean mic = Build.VERSION.SDK_INT >= 30 && AppState.uiVisible && WakeWord.canRun(this);
        if (mic) {
            try {
                startForeground(NOTIFICATION_ID, n,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                AppState.micReady = true;
                return;
            } catch (RuntimeException e) {
                AppState.wakeMessage = "Android 不准用麥克風：" + e.getClass().getSimpleName();
            }
        }
        startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        AppState.micReady = false;
    }

    private String statusText() {
        if (carLeftPending) return "已離開車子，1 分鐘後自動停止";
        return AppState.cameraCount >= 0 ? "測速點 " + AppState.cameraCount + " 筆" : "準備中…";
    }

    private void cancelCarLeft() {
        if (!carLeftPending) return;
        carLeftPending = false;
        main.removeCallbacks(stopAfterCarLeft);
        updateNotification(AppState.cameraCount >= 0 ? "測速點 " + AppState.cameraCount + " 筆" : "準備中…");
    }

    private Notification buildNotification(String text) {
        notificationText = text;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, SpeedCamService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_speed)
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
        main.post(() -> { if (!carLeftPending) updateNotification("測速點 " + cams.size() + " 筆"); });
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

        long now = loc.getTime();
        double lat = loc.getLatitude(), lon = loc.getLongitude();
        if (trip != null) trip.addFix(now, lat, lon, speed, loc.hasAccuracy() ? loc.getAccuracy() : 0f);
        speaker.setDuck(AlertSettings.duck(this));

        AlertEngine e = engine;
        if (e != null) {
            e.setQuiet(AlertSettings.quiet(this));
            AlertEngine.Alert alert = e.update(lat, lon, speed, heading, now);
            if (alert != null) {
                if (AlertSettings.beep(this)) speaker.beep(alert.kind == AlertEngine.Kind.OVERSPEED, alert.speech());
                else speaker.speak(alert.speech());
            }
            SectionTracker.Event ev = section.onFix(now, lat, lon);
            if (ev != null) speaker.speakNext(ev.speech);
            for (AlertEngine.Pass p : e.pollPasses()) {
                if (trip != null) trip.addPass(p);
                ev = section.onPass(p.camera, now, lat, lon);
                if (ev != null) speaker.speakNext(ev.speech);
            }
            collectSection();
            AlertEngine.Status s = e.status();
            AppState.nextDistance = s.next == null ? -1 : s.distanceMeters;
            AppState.nextLimit = s.next == null ? 0 : s.next.limit;
            AppState.nextSection = s.next != null && s.next.section;
            AppState.nextAddress = s.next == null ? "" : s.next.address;
        }
        publishSection(now);
        AppState.changed();
    }

    private void collectSection() {
        SectionTracker.Result r = section.pollResult();
        if (r != null && trip != null && r.meters >= 300) trip.addSection(r);
    }

    private void publishSection(long now) {
        AppState.sectionActive = section.active();
        if (!section.active()) return;
        AppState.sectionAvg = section.averageKmh(now);
        AppState.sectionLimit = section.camera().limit;
        AppState.sectionTraveled = section.traveledMeters();
        AppState.sectionLength = section.lengthMeters();
    }

    private void saveTrip() {
        Trip t = trip;
        trip = null;
        if (t == null) return;
        section.stop(System.currentTimeMillis());
        SectionTracker.Result r = section.pollResult();
        if (r != null && r.meters >= 300) t.addSection(r);
        if (!t.worthSaving()) return;
        try {
            new TripStore(this).save(t);
        } catch (Exception ex) {
            AppState.dataMessage = "行程紀錄存檔失敗：" + ex.getMessage();
        }
    }

    // 舊版 Android 需要這幾個方法
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}

    @Override public void onDestroy() {
        WakeWord.stop();
        AppState.micReady = false;
        main.removeCallbacks(stopAfterCarLeft);
        locations.removeUpdates(this);
        saveTrip();
        speaker.shutdown();
        io.shutdownNow();
        AppState.running = false;
        AppState.speedKmh = -1;
        AppState.nextDistance = -1;
        AppState.nextLimit = 0;
        AppState.nextAddress = "";
        AppState.sectionActive = false;
        AppState.changed();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}

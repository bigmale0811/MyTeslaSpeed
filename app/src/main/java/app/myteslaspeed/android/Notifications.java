package app.myteslaspeed.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** 「已連上車子，點一下開始提醒」的通知：手機不准 App 自己在背景啟動時的備案。 */
final class Notifications {
    private Notifications() {}

    private static final String CHANNEL = "car";
    private static final int TAP_TO_START_ID = 2;

    static void showTapToStart(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "上車提醒", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class)
                .putExtra(MainActivity.EXTRA_START, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 2, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("已連上車子")
                .setContentText("點一下開始測速提醒（設定還沒完成，手機不讓 App 自己啟動）")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(TAP_TO_START_ID, n);
        } catch (SecurityException ignored) {
            // 沒有通知權限就無法提醒。
        }
    }

    static void cancelTapToStart(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(TAP_TO_START_ID);
    }
}

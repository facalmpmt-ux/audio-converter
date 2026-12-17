package com.apinan.audioconverter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class ConvertService extends Service {
    private static final String CH = "convert";
    private PowerManager.WakeLock wl;

    @Override
    public IBinder onBind(Intent i) { return null; }

    private void channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CH, "การแปลงไฟล์เสียง", NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
    }

    private Notification build(String text, boolean ongoing) {
        Intent li = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = PendingIntent.getActivity(this, 0, li,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new NotificationCompat.Builder(this, CH)
                .setSmallIcon(ongoing ? android.R.drawable.stat_notify_sync : android.R.drawable.stat_sys_download_done)
                .setContentTitle("แปลงไฟล์เสียง")
                .setContentText(text)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true)
                .setAutoCancel(!ongoing)
                .setContentIntent(pi)
                .build();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String act = i == null ? "start" : i.getAction();
        String text = i == null ? null : i.getStringExtra("text");
        if (text == null || text.isEmpty()) text = "กำลังแปลงไฟล์เสียง";
        channel();
        if ("finish".equals(act)) {
            stopForeground(true);
            if (wl != null && wl.isHeld()) wl.release();
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(2, build(text, false));
            stopSelf();
            return START_NOT_STICKY;
        }
        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "audioconverter:convert");
            wl.acquire(6L * 60 * 60 * 1000);
        }
        Notification n = build(text, true);
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(1, n);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (wl != null && wl.isHeld()) wl.release();
        super.onDestroy();
    }
}

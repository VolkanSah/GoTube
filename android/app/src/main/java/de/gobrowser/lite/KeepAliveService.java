package de.gobrowser.lite;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Haelt den lokalen Go-Tube-Server (127.0.0.1:8080) im Hintergrund am Leben,
 * WAEHREND ein Video im Oculus Browser oder in DeoVR/VLC abgespielt wird.
 *
 * Wichtige Sicherheitsregeln:
 *  - KEIN Autostart (kein BOOT_COMPLETED), KEINE Wakelocks, KEIN Systemproxy.
 *  - START_NOT_STICKY: Android startet diesen Dienst niemals von selbst neu.
 *  - Ein Klick auf "Beenden" (in der App, im Browser oder in der Benachrichtigung)
 *    stoppt Dienst und Server sofort restlos.
 */
public final class KeepAliveService extends Service {

    static final String ACTION_STOP = "de.gobrowser.lite.STOP";
    private static final String CHANNEL_ID = "gotube_server";
    private static final int NOTIF_ID = 1080;
    private static volatile boolean active;

    public static boolean isActive() {
        return active;
    }

    public static void start(Context ctx) {
        try {
            Intent i = new Intent(ctx, KeepAliveService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable t) {
            ProxyLog.e("KeepAlive start", t);
        }
    }

    public static void stop(Context ctx) {
        active = false;
        try {
            ctx.stopService(new Intent(ctx, KeepAliveService.class));
        } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            active = false;
            Runnable q = ProxyServer.onQuit;
            if (q != null) q.run();
            else ProxyBoot.stop();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        active = true;
        startForeground(NOTIF_ID, buildNotification());
        new Thread(() -> {
            try { ProxyBoot.ensureProxy(getApplicationContext()); }
            catch (Throwable t) { ProxyLog.e("KeepAlive proxy", t); }
        }, "GoTube-KeepAlive").start();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        active = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

        Intent openIntent = new Intent(this, TubeActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 1, openIntent, piFlags);

        Intent stopIntent = new Intent(this, KeepAliveService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, piFlags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "Go Tube VR-Stream", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Hält den lokalen Stream für den Oculus VR-Browser aktiv");
                nm.createNotificationChannel(ch);
            }
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        }

        return b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Go Tube aktiv (VR-Modus)")
                .setContentText("127.0.0.1:" + ProxyServer.PORT + " · Tippen zum Öffnen")
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Beenden", stopPi)
                .build();
    }
}

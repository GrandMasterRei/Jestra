package com.example.jestra.service;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.jestra.R;
import com.example.jestra.ui.MainActivity;

public class NotificationHelper {

    // Yeni kanal kimliği: Android'in eski sesli kanal önbelleğini sıfırlar
    private static final String CHANNEL_ID = "jestra_silent_log_channel_v2";
    private static final String REMINDER_CHANNEL_ID = "jestra_reminder_channel_v1";

    private static final int NOTIF_ID_DEFAULT = 301;
    private static final int NOTIF_ID_WATER = 302;
    private static final int NOTIF_ID_MEAL = 303;
    private static final int NOTIF_ID_UNDO = 304;
    private static final int NOTIF_ID_REMINDER = 401;

    public static void sendLogNotification(Context context, String title, String message) {
        sendLogNotification(context, null, title, message);
    }

    public static void sendLogNotification(Context context, String category, String title, String message) {
        if (context == null) {
            return;
        }

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_log_name),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setSound(null, null);
        channel.enableVibration(false);

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }

        if (!hasNotificationPermission(context)) {
            return;
        }

        int notifId = getNotificationIdForCategory(category);
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, notifId, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat.from(context)
                .notify(notifId, builder.build());
    }

    public static void sendReminderNotification(Context context, String title, String message) {
        if (context == null) {
            return;
        }

        NotificationChannel channel = new NotificationChannel(
                REMINDER_CHANNEL_ID,
                context.getString(R.string.notif_channel_reminder_name),
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.enableVibration(true);

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }

        if (!hasNotificationPermission(context)) {
            return;
        }

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, NOTIF_ID_REMINDER, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat.from(context)
                .notify(NOTIF_ID_REMINDER, builder.build());
    }

    private static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private static int getNotificationIdForCategory(String category) {
        if (category == null) {
            return NOTIF_ID_DEFAULT;
        }
        switch (category.toUpperCase(java.util.Locale.ROOT)) {
            case "WATER":
                return NOTIF_ID_WATER;
            case "MEAL":
            case "FOOD":
                return NOTIF_ID_MEAL;
            case "UNDO":
                return NOTIF_ID_UNDO;
            case "REMINDER":
                return NOTIF_ID_REMINDER;
            default:
                return NOTIF_ID_DEFAULT;
        }
    }
}
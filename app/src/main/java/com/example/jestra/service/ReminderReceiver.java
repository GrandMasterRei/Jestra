package com.example.jestra.service;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.example.jestra.R;
import com.example.jestra.data.SessionManager;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Calendar;

/**
 * Günlük su ve öğün hatırlatmasını AlarmManager ile zamanlayan ve
 * tetiklendiğinde kullanıcının seçili dilinde bildirim gösteren BroadcastReceiver.
 */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String PREFS_NAME = "jestra_reminder_prefs";
    private static final String KEY_REMINDER_ENABLED = "daily_reminder_enabled";
    private static final int ALARM_REQUEST_CODE = 4001;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || !isReminderEnabled(context)) {
            return;
        }
        // Oturum kapalıysa hatırlatma bildirimi gönderme
        if (!new SessionManager(context).isLoggedIn()) {
            return;
        }
        Context localized = JestraWidgetProvider.getLocalizedContext(context);
        NotificationHelper.sendReminderNotification(
                localized,
                localized.getString(R.string.reminder_notif_title),
                localized.getString(R.string.reminder_notif_body)
        );
    }

    /** Hatırlatıcının açık olup olmadığını SharedPreferences üzerinden döner. */
    public static boolean isReminderEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_REMINDER_ENABLED, false);
    }

    /** Hatırlatıcı tercihini kalıcı olarak kaydeder. */
    public static void setReminderEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply();
    }

    /**
     * Günlük hatırlatmayı yerel saatle 10:00 civarına kurar.
     * Bugünün 10:00 saati geçtiyse bir sonraki günden başlatır.
     */
    public static void scheduleReminder(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }

        PendingIntent pendingIntent = createAlarmPendingIntent(context);
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 10);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        // Geçmiş saate kurulursa anında tetiklenmemesi için yarına ertele
        if (calendar.getTimeInMillis() <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1);
        }

        // Pil dostu olduğu ve ek izin gerektirmediği için esnek günlük tekrar kullanılır
        alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                calendar.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY,
                pendingIntent
        );
    }

    /** Planlanmış günlük hatırlatma alarmını iptal eder. */
    public static void cancelReminder(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        alarmManager.cancel(createAlarmPendingIntent(context));
    }

    private static PendingIntent createAlarmPendingIntent(Context context) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        return PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }
}
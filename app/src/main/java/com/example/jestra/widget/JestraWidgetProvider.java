package com.example.jestra.widget;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.LocaleList;
import android.view.View;
import android.widget.RemoteViews;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealPlan;
import com.example.jestra.data.QuickTrigger;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.service.NotificationHelper;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.ui.LoginActivity;
import com.example.jestra.ui.MainActivity;
import com.example.jestra.ui.TemplatesActivity;
import com.example.jestra.ui.WidgetQuickAddActivity;

import java.util.List;
import java.util.Locale;

/**
 * Ana ekran widget'ı üzerinden günlük kalori/protein/su durumunu gösteren,
 * tek dokunuşla su veya sıradaki öğün kaydı ekleyen ve son işlemi geri alan AppWidget sağlayıcısı.
 */
public class JestraWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_ADD_WATER = "com.example.jestra.widget.ACTION_ADD_WATER";
    public static final String ACTION_LOG_MEAL = "com.example.jestra.widget.ACTION_LOG_MEAL";
    public static final String ACTION_UNDO_LAST = "com.example.jestra.widget.ACTION_UNDO_LAST";
    public static final String ACTION_OPEN_BARCODE = "com.example.jestra.widget.ACTION_OPEN_BARCODE";

    private static final String PREF_WIDGET = "jestra_widget_state";
    private static final String KEY_SHOW_UNDO = "show_undo";
    private static final String KEY_SAVED_LANG = "saved_app_lang";

    public static void setUndoVisible(Context context, boolean visible) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_SHOW_UNDO, visible).apply();
    }

    private static boolean isUndoVisible(Context context) {
        return context.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE)
                .getBoolean(KEY_SHOW_UNDO, false);
    }

    public static void saveSelectedLanguage(Context context, String langTag) {
        context.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE)
                .edit().putString(KEY_SAVED_LANG, langTag == null ? "" : langTag).apply();
    }

    public static String getSavedLanguageTag(Context context) {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        if (!locales.isEmpty() && locales.get(0) != null) {
            return locales.get(0).toLanguageTag();
        }
        return context.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE)
                .getString(KEY_SAVED_LANG, "");
    }

    @SuppressLint("AppBundleLocaleChanges")
    public static Context getLocalizedContext(Context base) {
        String tag = getSavedLanguageTag(base);
        Locale targetLocale;
        if (tag != null && !tag.isEmpty()) {
            targetLocale = Locale.forLanguageTag(tag);
        } else {
            targetLocale = Resources.getSystem().getConfiguration().getLocales().get(0);
            if (targetLocale == null) {
                targetLocale = Locale.getDefault();
            }
        }
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(targetLocale);
        config.setLocales(new LocaleList(targetLocale));
        return base.createConfigurationContext(config);
    }

    // mealName boş olan bir öğün kullanılamaz kabul edilir
    private static MealPlan usableNextMeal(MealPlan meal) {
        if (meal == null || meal.mealName == null || meal.mealName.trim().isEmpty()) {
            return null;
        }
        return meal;
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        final PendingResult pendingResult = goAsync();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                updateWidgetsInternal(context, appWidgetManager, appWidgetIds);
            } catch (Exception ignored) {
            } finally {
                pendingResult.finish();
            }
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent != null ? intent.getAction() : null;
        if (!ACTION_ADD_WATER.equals(action)
                && !ACTION_LOG_MEAL.equals(action)
                && !ACTION_UNDO_LAST.equals(action)) {
            return;
        }

        final PendingResult pendingResult = goAsync();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                SessionManager session = new SessionManager(context);
                int userId = session.getUserId();
                if (userId == -1) return;

                Context locContext = getLocalizedContext(context);
                AppDatabase db = AppDatabase.getDatabase(context);
                User user = db.appDao().getUserById(userId);
                if (user == null) return;

                String today = AppDatabase.getTodayDateString();
                int calGoal = Math.max(1, user.dailyCalorieGoal);
                int waterGoal = Math.max(1, user.dailyWaterGoalMl);

                if (ACTION_ADD_WATER.equals(action)) {
                    int waterMl = 200;
                    String waterTitle = locContext.getString(R.string.widget_water_default_title);

                    List<QuickTrigger> triggers = db.appDao().getQuickTriggersSync(userId);
                    if (triggers != null) {
                        for (QuickTrigger t : triggers) {
                            if (t != null && "WATER".equals(t.category) && t.waterMl > 0) {
                                waterMl = t.waterMl;
                                break;
                            }
                        }
                    }

                    int prevWater = 0;
                    List<DailyLog> existingLogs = db.appDao().getDailyLogsSync(userId, today);
                    if (existingLogs != null) {
                        for (DailyLog item : existingLogs) {
                            if (item != null) prevWater += item.waterMl;
                        }
                    }

                    DailyLog log = new DailyLog(userId, -1, waterTitle + " (+" + waterMl + " ml)",
                            "WATER", 0, 0.0, waterMl, System.currentTimeMillis(), today);
                    db.appDao().insertLog(log);

                    setUndoVisible(context, true);
                    boolean reachedWaterGoal = prevWater < waterGoal && (prevWater + waterMl) >= waterGoal;
                    SoundHelper.playCategorySound(context, reachedWaterGoal ? "GOAL_REACHED" : "WATER");
                    NotificationHelper.sendLogNotification(context, "WATER",
                            locContext.getString(R.string.widget_notif_water_title),
                            locContext.getString(R.string.widget_notif_water_msg, waterMl));

                } else if (ACTION_LOG_MEAL.equals(action)) {
                    AppDatabase.autoSkipExpiredMealsSync(context, db.appDao(), userId);
                    List<MealPlan> meals = db.appDao().getMealPlansSync(userId);
                    List<DailyLog> logs = db.appDao().getDailyLogsSync(userId, today);
                    MealPlan nextMeal = usableNextMeal(
                            AppDatabase.resolveSmartNextMeal(meals, logs, "TICK"));

                    if (nextMeal != null) {
                        int prevCal = 0;
                        if (logs != null) {
                            for (DailyLog item : logs) {
                                if (item != null) prevCal += item.calories;
                            }
                        }

                        String localizedMeal = AppDatabase.localizeMealName(locContext, nextMeal.mealName);
                        DailyLog log = new DailyLog(userId, nextMeal.id, localizedMeal,
                                "MEAL", nextMeal.totalCalories, nextMeal.totalProtein, 0,
                                System.currentTimeMillis(), today);
                        db.appDao().insertLog(log);

                        setUndoVisible(context, true);
                        boolean reachedCalGoal = prevCal < calGoal && (prevCal + nextMeal.totalCalories) >= calGoal;
                        SoundHelper.playCategorySound(context, reachedCalGoal ? "GOAL_REACHED" : "MEAL");
                        NotificationHelper.sendLogNotification(context, "MEAL", localizedMeal,
                                String.format(Locale.US, "%d kcal \u2022 %dg Protein",
                                        nextMeal.totalCalories, Math.round(nextMeal.totalProtein)));
                    } else {
                        SoundHelper.playUnrecognizedHint(context);
                    }

                } else if (ACTION_UNDO_LAST.equals(action)) {
                    List<DailyLog> logs = db.appDao().getDailyLogsSync(userId, today);
                    if (logs != null && !logs.isEmpty()) {
                        DailyLog latest = null;
                        for (DailyLog item : logs) {
                            if (item == null || "SKIPPED_MEAL".equals(item.category)) continue;
                            if (latest == null
                                    || item.timestamp > latest.timestamp
                                    || (item.timestamp == latest.timestamp && item.id > latest.id)) {
                                latest = item;
                            }
                        }
                        if (latest != null) {
                            db.appDao().deleteLogById(latest.id);
                            SoundHelper.playUnrecognizedHint(context);
                            NotificationHelper.sendLogNotification(context, "UNDO",
                                    locContext.getString(R.string.widget_notif_undo_title),
                                    locContext.getString(R.string.widget_notif_undo_msg,
                                            safeText(latest.title)));

                            int remainingUserLogs = 0;
                            for (DailyLog item : logs) {
                                if (item != null && item.id != latest.id && !"SKIPPED_MEAL".equals(item.category)) {
                                    remainingUserLogs++;
                                }
                            }
                            if (remainingUserLogs == 0) {
                                setUndoVisible(context, false);
                            }
                        } else {
                            setUndoVisible(context, false);
                        }
                    } else {
                        setUndoVisible(context, false);
                    }
                }

                AppWidgetManager manager = AppWidgetManager.getInstance(context);
                int[] ids = manager.getAppWidgetIds(new ComponentName(context, JestraWidgetProvider.class));
                updateWidgetsInternal(context, manager, ids);
            } catch (Exception ignored) {
            } finally {
                pendingResult.finish();
            }
        });
    }

    public static void refreshAllWidgets(Context context) {
        if (context == null) return;
        final Context appContext = context.getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppWidgetManager manager = AppWidgetManager.getInstance(appContext);
                int[] ids = manager.getAppWidgetIds(new ComponentName(appContext, JestraWidgetProvider.class));
                if (ids != null && ids.length > 0) {
                    updateWidgetsInternal(appContext, manager, ids);
                }
            } catch (Exception ignored) {
            }
        });
    }

    private static void updateWidgetsInternal(Context baseContext, AppWidgetManager manager, int[] appWidgetIds) {
        if (appWidgetIds == null || appWidgetIds.length == 0) return;

        Context locContext = getLocalizedContext(baseContext);
        SessionManager session = new SessionManager(baseContext);
        int userId = session.getUserId();

        User user = null;
        if (userId != -1) {
            user = AppDatabase.getDatabase(baseContext).appDao().getUserById(userId);
        }

        boolean isAuthenticated = (userId != -1 && user != null);

        if (!isAuthenticated) {
            for (int widgetId : appWidgetIds) {
                RemoteViews views = new RemoteViews(baseContext.getPackageName(), R.layout.widget_jestra);

                views.setViewVisibility(R.id.btnWidgetLogin, View.VISIBLE);
                views.setTextViewText(R.id.btnWidgetLogin, locContext.getString(R.string.login_button));

                views.setViewVisibility(R.id.tvWidgetNextMeal, View.GONE);
                views.setViewVisibility(R.id.btnWidgetBarcode, View.GONE);
                views.setViewVisibility(R.id.btnWidgetUndo, View.GONE);

                views.setViewVisibility(R.id.layoutWidgetLoggedInBody, View.GONE);
                views.setViewVisibility(R.id.layoutWidgetLoggedOutBody, View.VISIBLE);
                views.setTextViewText(R.id.tvWidgetLoggedOutMsg,
                        locContext.getString(R.string.widget_logged_out_msg));

                Intent loginIntent = new Intent(baseContext, LoginActivity.class);
                loginIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent loginPending = PendingIntent.getActivity(
                        baseContext, 20, loginIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

                views.setOnClickPendingIntent(R.id.widgetRoot, loginPending);
                views.setOnClickPendingIntent(R.id.btnWidgetLogin, loginPending);
                views.setOnClickPendingIntent(R.id.layoutWidgetLoggedOutBody, loginPending);

                manager.updateAppWidget(widgetId, views);
            }
            return;
        }

        AppDatabase db = AppDatabase.getDatabase(baseContext);
        String today = AppDatabase.getTodayDateString();

        // Saati geçen öğünleri otomatik Atlandı yap ve sıradaki öğüne geç
        AppDatabase.autoSkipExpiredMealsSync(baseContext, db.appDao(), userId);

        int calGoal = Math.max(1, user.dailyCalorieGoal);
        int protGoal = Math.max(1, user.dailyProteinGoal);
        int waterGoal = Math.max(1, user.dailyWaterGoalMl);

        int totalCal = 0;
        double totalProt = 0.0;
        int totalWater = 0;
        boolean hasUserActionLog = false;
        List<DailyLog> logs = db.appDao().getDailyLogsSync(userId, today);
        if (logs != null) {
            for (DailyLog log : logs) {
                if (log == null) continue;
                totalCal += log.calories;
                totalProt += log.protein;
                totalWater += log.waterMl;
                if (!"SKIPPED_MEAL".equals(log.category)) {
                    hasUserActionLog = true;
                }
            }
        }

        List<MealPlan> meals = db.appDao().getMealPlansSync(userId);
        boolean hasAnyPlannedMeal = false;
        if (meals != null) {
            for (MealPlan m : meals) {
                if (m != null && m.totalCalories > 0) {
                    hasAnyPlannedMeal = true;
                    break;
                }
            }
        }

        MealPlan nextMeal = usableNextMeal(AppDatabase.resolveSmartNextMeal(meals, logs, "TICK"));
        String nextMealLabel;
        int chipTextColor;
        boolean opensTemplates = false;

        if (!hasAnyPlannedMeal) {
            nextMealLabel = locContext.getString(R.string.widget_plan_meals_chip);
            chipTextColor = Color.parseColor("#94A3B8");
            opensTemplates = true;
        } else if (nextMeal != null) {
            String localizedMeal = AppDatabase.localizeMealName(locContext, nextMeal.mealName);
            nextMealLabel = "▸ " + safeText(localizedMeal) + " • " + nextMeal.totalCalories + " kcal";
            chipTextColor = Color.parseColor("#38BDF8");
        } else {
            nextMealLabel = locContext.getString(R.string.widget_meals_done_chip);
            chipTextColor = Color.parseColor("#2DD4BF");
        }

        int waterPercent = Math.min(100, Math.round((totalWater * 100f) / waterGoal));
        boolean showUndo = isUndoVisible(baseContext) && hasUserActionLog;

        for (int widgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(baseContext.getPackageName(), R.layout.widget_jestra);

            views.setViewVisibility(R.id.btnWidgetLogin, View.GONE);
            views.setViewVisibility(R.id.layoutWidgetLoggedOutBody, View.GONE);
            views.setViewVisibility(R.id.layoutWidgetLoggedInBody, View.VISIBLE);

            views.setViewVisibility(R.id.tvWidgetNextMeal, View.VISIBLE);
            views.setTextViewText(R.id.tvWidgetNextMeal, nextMealLabel);
            views.setTextColor(R.id.tvWidgetNextMeal, chipTextColor);
            views.setViewVisibility(R.id.btnWidgetUndo, showUndo ? View.VISIBLE : View.GONE);
            views.setViewVisibility(R.id.btnWidgetBarcode, View.VISIBLE);

            views.setTextViewText(R.id.tvWidgetCalHeader,
                    locContext.getString(R.string.widget_cal_header));
            views.setTextViewText(R.id.tvWidgetWaterHeader,
                    locContext.getString(R.string.widget_water_header));

            views.setTextViewText(R.id.tvWidgetCalorieMain, String.valueOf(totalCal));
            String calGoalText = totalCal > calGoal
                    ? "/ " + calGoal + " (+" + (totalCal - calGoal) + ")"
                    : "/ " + calGoal + " kcal";
            views.setTextViewText(R.id.tvWidgetCalorieGoal, calGoalText);
            views.setProgressBar(R.id.pbWidgetCalorie, calGoal, Math.min(totalCal, calGoal), false);

            views.setTextViewText(R.id.tvWidgetProteinSub,
                    locContext.getString(R.string.widget_protein_format, Math.round(totalProt), protGoal));

            views.setProgressBar(R.id.pbWidgetWaterDroplet, 100, waterPercent, false);
            views.setTextViewText(R.id.tvWidgetWaterMain, totalWater + " ml");
            views.setTextViewText(R.id.tvWidgetWaterGoal, "/ " + waterGoal + " ml");

            Intent openAppIntent = new Intent(baseContext, MainActivity.class);
            openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openAppPending = PendingIntent.getActivity(
                    baseContext, 10, openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widgetRoot, openAppPending);

            Intent foodCardIntent = new Intent(baseContext, WidgetQuickAddActivity.class);
            foodCardIntent.putExtra(WidgetQuickAddActivity.EXTRA_MODE, WidgetQuickAddActivity.MODE_FOOD);
            foodCardIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent foodCardPending = PendingIntent.getActivity(
                    baseContext, 14, foodCardIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.cardWidgetCalories, foodCardPending);

            Intent waterCardIntent = new Intent(baseContext, WidgetQuickAddActivity.class);
            waterCardIntent.putExtra(WidgetQuickAddActivity.EXTRA_MODE, WidgetQuickAddActivity.MODE_WATER);
            waterCardIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent waterCardPending = PendingIntent.getActivity(
                    baseContext, 16, waterCardIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.cardWidgetWater, waterCardPending);

            views.setOnClickPendingIntent(R.id.btnWidgetWaterQuickDrop,
                    buildActionPendingIntent(baseContext, ACTION_ADD_WATER, 11));

            Intent barcodeIntent = new Intent(baseContext, WidgetQuickAddActivity.class);
            barcodeIntent.setAction(ACTION_OPEN_BARCODE);
            barcodeIntent.putExtra(WidgetQuickAddActivity.EXTRA_MODE, WidgetQuickAddActivity.MODE_FOOD);
            barcodeIntent.putExtra(WidgetQuickAddActivity.EXTRA_OPEN_BARCODE, true);
            barcodeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent barcodePending = PendingIntent.getActivity(
                    baseContext, 17, barcodeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.btnWidgetBarcode, barcodePending);

            if (opensTemplates) {
                Intent templatesIntent = new Intent(baseContext, TemplatesActivity.class);
                templatesIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent templatesPending = PendingIntent.getActivity(
                        baseContext, 15, templatesIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.tvWidgetNextMeal, templatesPending);
            } else {
                views.setOnClickPendingIntent(R.id.tvWidgetNextMeal,
                        buildActionPendingIntent(baseContext, ACTION_LOG_MEAL, 12));
            }

            views.setOnClickPendingIntent(R.id.btnWidgetUndo,
                    buildActionPendingIntent(baseContext, ACTION_UNDO_LAST, 13));

            manager.updateAppWidget(widgetId, views);
        }
    }

    private static PendingIntent buildActionPendingIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, JestraWidgetProvider.class)
                .setAction(action);
        return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
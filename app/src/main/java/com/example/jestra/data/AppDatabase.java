package com.example.jestra.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.example.jestra.R;
import com.example.jestra.network.GlobalFoodRepository;
import com.example.jestra.widget.JestraWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(
        entities = {
                User.class,
                QuickTrigger.class,
                MealPlan.class,
                MealItem.class,
                DailyLog.class
        },
        // User tablosuna "gender" eklendiği için sürüm artırıldı.
        // Room, şema değişip sürüm AYNI kalırsa fallbackToDestructiveMigration'a bile
        // düşmeden "Room cannot verify the data integrity" ile çöker.
        // Sürüm artınca eski veritabanı yıkıcı geçişle sıfırdan kurulur.
        // Şemayı tekrar değiştirdiğinde bu sayıyı yine +1 yap.
        version = 2,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    public abstract AppDao appDao();

    private static volatile AppDatabase INSTANCE;

    public static final ExecutorService databaseWriteExecutor =
            Executors.newFixedThreadPool(4);

    private static final String PREF_SKIP_GUARD = "jestra_meal_skip_guard";
    private static final String PREF_RESTORED_PREFIX = "restored_";

    /**
     * Atlandı / Düzelt işlemlerinin birden fazla thread'den aynı anda çalışıp
     * çift kayıt oluşturmasını engelleyen kilit.
     */
    private static final Object MEAL_STATE_LOCK = new Object();

    public static AppDatabase getDatabase(final Context context) {
        AppDatabase result = INSTANCE;
        if (result == null) {
            synchronized (AppDatabase.class) {
                result = INSTANCE;
                if (result == null) {
                    Context appCtx = context.getApplicationContext();
                    result = Room.databaseBuilder(
                                    appCtx,
                                    AppDatabase.class,
                                    "jestra_database"
                            )
                            .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                            .fallbackToDestructiveMigration()
                            .build();
                    INSTANCE = result;

                    // Önbellek ısıtma, veritabanı nesnesi hazır olduktan sonra başlatılır.
                    GlobalFoodRepository.warmUpCacheIndexAsync(appCtx);
                }
            }
        }
        return result;
    }

    private static String formatDate(Date date) {
        // SimpleDateFormat thread-safe değildir; her çağrıda yeni örnek güvenlidir.
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date);
    }

    public static String getTodayDateString() {
        return formatDate(new Date());
    }

    /**
     * Kullanıcı "Düzelt" ile bir öğünü geri aldığında, o gün tekrar otomatik
     * Atlandı olmasın diye işaretler.
     * SIRA ÖNEMLİ: önce bu metodu çağır, SONRA SKIPPED_MEAL kaydını sil.
     * Tersi olursa arada autoSkip çalışıp kaydı yeniden ekleyebilir.
     */
    public static void markMealManuallyRestored(Context context, int mealPlanId) {
        if (context == null || mealPlanId <= 0) return;

        synchronized (MEAL_STATE_LOCK) {
            String key = PREF_RESTORED_PREFIX + getTodayDateString();
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREF_SKIP_GUARD, Context.MODE_PRIVATE);

            Set<String> set = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
            set.add(String.valueOf(mealPlanId));

            SharedPreferences.Editor editor = prefs.edit();
            // Önceki günlerin anahtarlarını temizle (sonsuza kadar birikmesin).
            for (String k : prefs.getAll().keySet()) {
                if (k.startsWith(PREF_RESTORED_PREFIX) && !k.equals(key)) {
                    editor.remove(k);
                }
            }
            editor.putStringSet(key, set).apply();
        }
    }

    private static boolean isMealManuallyRestoredToday(Context context, int mealPlanId) {
        if (context == null || mealPlanId <= 0) return false;
        String key = PREF_RESTORED_PREFIX + getTodayDateString();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_SKIP_GUARD, Context.MODE_PRIVATE);
        Set<String> set = prefs.getStringSet(key, null);
        return set != null && set.contains(String.valueOf(mealPlanId));
    }

    @SuppressWarnings("deprecation")
    private static boolean isTurkishUi(Context localizedContext) {
        if (localizedContext == null) {
            return Locale.getDefault().getLanguage().startsWith("tr");
        }
        String lang;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            lang = localizedContext.getResources().getConfiguration()
                    .getLocales().get(0).getLanguage();
        } else {
            lang = localizedContext.getResources().getConfiguration().locale.getLanguage();
        }
        return lang.startsWith("tr");
    }

    /**
     * Saat penceresi (endHour) geçmiş ve bugün henüz tamamlanmamış öğünleri
     * otomatik olarak SKIPPED_MEAL (Atlandı) kaydeder ve sırayı sonraki öğüne devreder.
     *
     * ÖNEMLİ: Room ana thread'de çalışmaz. Bu metodu mutlaka
     * databaseWriteExecutor içinden (veya başka bir arka plan thread'inden) çağır.
     *
     * @return en az bir yeni "Atlandı" kaydı eklendiyse true (widget yenilemek için)
     */
    public static boolean autoSkipExpiredMealsSync(Context context, AppDao dao, int userId) {
        if (userId == -1 || dao == null) return false;

        synchronized (MEAL_STATE_LOCK) {
            // Tarih ve saat aynı andan türetilir (gece yarısı sınırında tutarsızlık olmasın).
            Calendar now = Calendar.getInstance();
            String today = formatDate(now.getTime());
            int currentHour = now.get(Calendar.HOUR_OF_DAY);

            List<MealPlan> meals = dao.getMealPlansSync(userId);
            if (meals == null || meals.isEmpty()) return false;

            List<DailyLog> todayLogs = dao.getDailyLogsSync(userId, today);

            Set<Integer> handledIds = new HashSet<>();
            if (todayLogs != null) {
                for (DailyLog log : todayLogs) {
                    if (("MEAL".equals(log.category) || "SKIPPED_MEAL".equals(log.category))
                            && log.mealPlanId > 0) {
                        handledIds.add(log.mealPlanId);
                    }
                }
            }

            Context loc = context != null
                    ? JestraWidgetProvider.getLocalizedContext(context) : null;
            boolean isTr = isTurkishUi(loc);
            String suffix = isTr ? " (Atlandı)" : " (Skipped)";

            boolean changed = false;

            for (MealPlan meal : meals) {
                if (meal.totalCalories <= 0) continue;
                if (handledIds.contains(meal.id)) continue;
                if (isMealManuallyRestoredToday(context, meal.id)) continue;

                if (currentHour > meal.endHour) {
                    String localizedName = loc != null
                            ? localizeMealName(loc, meal.mealName) : meal.mealName;

                    DailyLog skipped = new DailyLog(
                            userId,
                            meal.id,
                            localizedName + suffix,
                            "SKIPPED_MEAL",
                            0,
                            0.0,
                            0.0,
                            0.0,
                            0,
                            System.currentTimeMillis(),
                            today
                    );
                    dao.insertLog(skipped);
                    handledIds.add(meal.id);
                    changed = true;
                }
            }

            return changed;
        }
    }

    /**
     * Otomatik Atlandı olan bir öğünü "Düzelt" ile Tamamlandı (MEAL) durumuna çevirir.
     * (Önceki sürümle uyumluluk için duruyor; kullanmıyorsan silebilirsin.)
     * Bu metot da arka plan thread'inden çağrılmalı.
     */
    public static void recoverSkippedMealAsCompletedSync(AppDao dao, int userId, MealPlan meal) {
        if (userId == -1 || meal == null || dao == null) return;

        synchronized (MEAL_STATE_LOCK) {
            String today = getTodayDateString();
            boolean alreadyCompleted = false;

            List<DailyLog> todayLogs = dao.getDailyLogsSync(userId, today);
            if (todayLogs != null) {
                for (DailyLog log : todayLogs) {
                    if (log.mealPlanId != meal.id) continue;

                    if ("SKIPPED_MEAL".equals(log.category)) {
                        dao.deleteLogById(log.id);
                    } else if ("MEAL".equals(log.category)) {
                        alreadyCompleted = true;
                    }
                }
            }

            // Zaten tamamlanmış kayıt varsa kalorileri ikinci kez ekleme.
            if (alreadyCompleted) return;

            DailyLog completed = new DailyLog(
                    userId,
                    meal.id,
                    meal.mealName,
                    "MEAL",
                    meal.totalCalories,
                    meal.totalProtein,
                    0.0,
                    0.0,
                    0,
                    System.currentTimeMillis(),
                    today
            );
            dao.insertLog(completed);
        }
    }

    public static String localizeMealName(Context context, String rawName) {
        if (rawName == null) return "";
        String lower = rawName.trim().toLowerCase(Locale.US);
        if ("kahvaltı".equals(lower) || "kahvalti".equals(lower) || "breakfast".equals(lower)) {
            return context.getString(R.string.default_meal_breakfast);
        }
        if ("öğle yemeği".equals(lower) || "ogle yemegi".equals(lower) || "öğle".equals(lower) || "lunch".equals(lower)) {
            return context.getString(R.string.default_meal_lunch);
        }
        if ("akşam yemeği".equals(lower) || "aksam yemegi".equals(lower) || "akşam".equals(lower) || "dinner".equals(lower)) {
            return context.getString(R.string.default_meal_dinner);
        }
        if ("ara öğün".equals(lower) || "ara ogun".equals(lower) || "snack".equals(lower)) {
            return context.getString(R.string.default_meal_snack);
        }
        return rawName;
    }

    public static void syncDefaultNamesForUser(Context baseContext, AppDao dao, int userId) {
        if (userId == -1) return;
        Context loc = JestraWidgetProvider.getLocalizedContext(baseContext);

        List<MealPlan> meals = dao.getMealPlansSync(userId);
        if (meals != null) {
            for (MealPlan m : meals) {
                String localized = localizeMealName(loc, m.mealName);
                if (!localized.equals(m.mealName)) {
                    m.mealName = localized;
                    dao.updateMealPlan(m);
                }
            }
        }

        List<QuickTrigger> triggers = dao.getQuickTriggersSync(userId);
        if (triggers != null) {
            String localizedWaterTitle = loc.getString(R.string.widget_water_default_title);
            for (QuickTrigger t : triggers) {
                if ("WATER".equals(t.category) && !localizedWaterTitle.equals(t.title)) {
                    t.title = localizedWaterTitle;
                    dao.updateQuickTrigger(t);
                }
            }
        }
    }

    public static void seedDefaultUserData(AppDao dao, int userId) {
        dao.insertQuickTrigger(new QuickTrigger(userId, "WATER", "Su", "CIRCLE", 200));
        dao.insertQuickTrigger(new QuickTrigger(userId, "ROUTINE", "Günlük Rutin", "SWIPE_RIGHT", 0));
        dao.insertMealPlan(new MealPlan(userId, "Kahvaltı", "TICK", 7, 11, 1));
        dao.insertMealPlan(new MealPlan(userId, "Öğle Yemeği", "TICK", 12, 16, 2));
        dao.insertMealPlan(new MealPlan(userId, "Akşam Yemeği", "TICK", 17, 22, 3));
    }

    public static MealPlan resolveSmartNextMeal(
            List<MealPlan> allMeals,
            List<DailyLog> todayLogs,
            String drawnGesture
    ) {
        Set<Integer> handledMealIds = new HashSet<>();

        if (todayLogs != null) {
            for (DailyLog log : todayLogs) {
                if (("MEAL".equals(log.category) || "SKIPPED_MEAL".equals(log.category))
                        && log.mealPlanId > 0) {
                    handledMealIds.add(log.mealPlanId);
                }
            }
        }

        int currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        MealPlan fallbackMeal = null;

        for (MealPlan meal : allMeals) {
            boolean gestureMatches = drawnGesture.equals(meal.gestureType)
                    || ("TICK".equals(drawnGesture) && "TRIANGLE".equals(meal.gestureType));

            if (!gestureMatches) continue;
            if (meal.totalCalories <= 0) continue;
            if (handledMealIds.contains(meal.id)) continue;

            if (fallbackMeal == null) {
                fallbackMeal = meal;
            }
            if (currentHour <= meal.endHour) {
                return meal;
            }
        }

        return fallbackMeal;
    }
}

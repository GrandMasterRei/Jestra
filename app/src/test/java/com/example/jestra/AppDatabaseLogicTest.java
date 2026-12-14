package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.data.AppDao;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealPlan;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppDatabaseLogicTest {

    private Context context;
    private AppDatabase db;
    private AppDao dao;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("jestra_meal_skip_guard", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        dao = db.appDao();
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
        context.getSharedPreferences("jestra_meal_skip_guard", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
    }

    private MealPlan createMeal(int id, int userId, String name, String gesture,
                                int startHour, int endHour, int order, int calories) {
        MealPlan m = new MealPlan(userId, name, gesture, startHour, endHour, order);
        m.id = id;
        m.totalCalories = calories;
        m.totalProtein = 30.0;
        return m;
    }

    @Test
    public void resolveSmartNextMeal_selectsActiveWindowMealAndSupportsLegacyTriangleGesture() {
        // endHour = -1 her saatte geçmiş pencereyi, endHour = 24 her saatte aktif pencereyi temsil eder
        MealPlan expiredBreakfast = createMeal(1, 1, "Kahvaltı", "TICK", 7, -1, 1, 450);
        MealPlan emptyLunch = createMeal(2, 1, "Öğle Yemeği", "TICK", 12, 24, 2, 0);
        MealPlan activeDinner = createMeal(3, 1, "Akşam Yemeği", "TRIANGLE", 17, 24, 3, 700);

        List<MealPlan> meals = Arrays.asList(expiredBreakfast, emptyLunch, activeDinner);

        MealPlan resolved = AppDatabase.resolveSmartNextMeal(meals, Collections.emptyList(), "TICK");
        assertNotNull(resolved);
        assertEquals(3, resolved.id);
        assertEquals("Akşam Yemeği", resolved.mealName);
    }

    @Test
    public void resolveSmartNextMeal_fallsBackToFirstUnhandledExpiredMealWhenNoneInWindow() {
        MealPlan breakfast = createMeal(1, 1, "Kahvaltı", "TICK", 7, -1, 1, 450);
        MealPlan lunch = createMeal(2, 1, "Öğle Yemeği", "TICK", 12, -1, 2, 650);
        MealPlan dinner = createMeal(3, 1, "Akşam Yemeği", "TICK", 17, -1, 3, 750);

        List<MealPlan> meals = Arrays.asList(breakfast, lunch, dinner);
        List<DailyLog> logs = Collections.singletonList(
                new DailyLog(1, 1, "Kahvaltı", "MEAL", 450, 25.0, 0,
                        System.currentTimeMillis(), AppDatabase.getTodayDateString())
        );

        MealPlan fallback = AppDatabase.resolveSmartNextMeal(meals, logs, "TICK");
        assertNotNull(fallback);
        assertEquals(2, fallback.id);
    }

    @Test
    public void resolveSmartNextMeal_excludesCompletedAndSkippedMealsAndHandlesInvalidInputs() {
        MealPlan breakfast = createMeal(1, 1, "Kahvaltı", "TICK", 7, 24, 1, 450);
        MealPlan lunch = createMeal(2, 1, "Öğle Yemeği", "TICK", 12, 24, 2, 650);
        List<MealPlan> meals = Arrays.asList(breakfast, lunch);

        String today = AppDatabase.getTodayDateString();
        List<DailyLog> logs = Arrays.asList(
                new DailyLog(1, 1, "Kahvaltı", "MEAL", 450, 25.0, 0, System.currentTimeMillis(), today),
                new DailyLog(1, 2, "Öğle Yemeği (Atlandı)", "SKIPPED_MEAL", 0, 0.0, 0, System.currentTimeMillis(), today)
        );

        assertNull(AppDatabase.resolveSmartNextMeal(meals, logs, "TICK"));
        assertNull(AppDatabase.resolveSmartNextMeal(meals, Collections.emptyList(), "CIRCLE"));
        assertNull(AppDatabase.resolveSmartNextMeal(null, logs, "TICK"));
        assertNull(AppDatabase.resolveSmartNextMeal(new ArrayList<>(), logs, "TICK"));
        assertNull(AppDatabase.resolveSmartNextMeal(meals, logs, null));
    }

    @Test
    public void autoSkipExpiredMealsSync_insertsSkippedLogOnlyOnceForExpiredMeals() {
        int userId = 1;
        String today = AppDatabase.getTodayDateString();

        MealPlan expiredMeal = new MealPlan(userId, "Kahvaltı", "TICK", 7, -1, 1);
        expiredMeal.totalCalories = 480;
        long expiredId = dao.insertMealPlan(expiredMeal);

        MealPlan activeMeal = new MealPlan(userId, "Akşam Yemeği", "TICK", 17, 24, 2);
        activeMeal.totalCalories = 720;
        dao.insertMealPlan(activeMeal);

        MealPlan emptyExpiredMeal = new MealPlan(userId, "Ara Öğün", "TICK", 9, -1, 3);
        emptyExpiredMeal.totalCalories = 0;
        dao.insertMealPlan(emptyExpiredMeal);

        // İlk çağrıda yalnızca süresi dolan ve kalorisi > 0 olan Kahvaltı atlanmalı
        boolean changedFirst = AppDatabase.autoSkipExpiredMealsSync(context, dao, userId);
        assertTrue(changedFirst);

        List<DailyLog> logsAfterFirst = dao.getDailyLogsSync(userId, today);
        assertEquals(1, logsAfterFirst.size());
        DailyLog skippedLog = logsAfterFirst.get(0);
        assertEquals("SKIPPED_MEAL", skippedLog.category);
        assertEquals((int) expiredId, skippedLog.mealPlanId);
        assertEquals(0, skippedLog.calories);

        // İkinci çağrıda çift kayıt oluşturulmamalı
        boolean changedSecond = AppDatabase.autoSkipExpiredMealsSync(context, dao, userId);
        assertFalse(changedSecond);
        assertEquals(1, dao.getDailyLogsSync(userId, today).size());
    }

    @Test
    public void autoSkipExpiredMealsSync_respectsCompletedAndManuallyRestoredMeals() {
        int userId = 1;
        String today = AppDatabase.getTodayDateString();

        MealPlan completedMeal = new MealPlan(userId, "Kahvaltı", "TICK", 7, -1, 1);
        completedMeal.totalCalories = 400;
        long completedId = dao.insertMealPlan(completedMeal);

        MealPlan restoredMeal = new MealPlan(userId, "Öğle Yemeği", "TICK", 12, -1, 2);
        restoredMeal.totalCalories = 600;
        long restoredId = dao.insertMealPlan(restoredMeal);

        // Tamamlanan öğün kaydı ekle
        dao.insertLog(new DailyLog(
                userId, (int) completedId, "Kahvaltı", "MEAL",
                400, 22.0, 0, System.currentTimeMillis(), today
        ));

        // Öğle yemeğini kullanıcı "Düzelt" ile geri almış gibi işaretle
        AppDatabase.markMealManuallyRestored(context, (int) restoredId);

        boolean changed = AppDatabase.autoSkipExpiredMealsSync(context, dao, userId);
        assertFalse(changed);
        assertEquals(1, dao.getDailyLogsSync(userId, today).size());

        // Geçersiz parametre korumaları
        assertFalse(AppDatabase.autoSkipExpiredMealsSync(context, dao, -1));
        assertFalse(AppDatabase.autoSkipExpiredMealsSync(context, null, userId));
    }
}
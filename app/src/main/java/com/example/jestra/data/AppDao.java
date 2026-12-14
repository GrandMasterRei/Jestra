package com.example.jestra.data;

import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/**
 * Kullanıcı profilleri, hızlı tetikleyiciler, öğün planları, öğün malzemeleri
 * ve günlük beslenme kayıtları için Room veri erişim arayüzü (DAO).
 */
@Dao
public interface AppDao {

    class FrequentFoodItem {
        public String title;
        public int calories;
        public double protein;
        public double carbs;
        public double fat;
        public int useCount;
    }

    // --- KULLANICI ---
    @Insert
    long insertUser(User user);   // e-posta çakışırsa SQLiteConstraintException fırlatır; yakala

    @Update
    void updateUser(User user);

    @WorkerThread
    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    User getUserByEmail(String email);

    @WorkerThread
    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    User getUserById(int userId);

    // --- HIZLI TETİKLEYİCİLER (SU) ---
    @Insert
    void insertQuickTrigger(QuickTrigger trigger);

    @Update
    void updateQuickTrigger(QuickTrigger trigger);

    @Query("SELECT * FROM quick_triggers WHERE userId = :userId")
    LiveData<List<QuickTrigger>> getQuickTriggersLive(int userId);

    @WorkerThread
    @Query("SELECT * FROM quick_triggers WHERE userId = :userId")
    List<QuickTrigger> getQuickTriggersSync(int userId);

    // --- ÖĞÜN PLANLARI ---
    @Insert
    long insertMealPlan(MealPlan mealPlan);

    @Update
    void updateMealPlan(MealPlan mealPlan);

    @Delete
    void deleteMealPlan(MealPlan mealPlan);

    @Query("DELETE FROM meal_plans WHERE userId = :userId")
    void deleteAllMealPlansForUser(int userId);

    @Query("SELECT * FROM meal_plans WHERE userId = :userId ORDER BY mealOrder ASC")
    LiveData<List<MealPlan>> getMealPlansLive(int userId);

    @WorkerThread
    @Query("SELECT * FROM meal_plans WHERE userId = :userId ORDER BY mealOrder ASC")
    List<MealPlan> getMealPlansSync(int userId);

    @WorkerThread
    @Query("SELECT * FROM meal_plans WHERE id = :mealPlanId LIMIT 1")
    MealPlan getMealPlanById(int mealPlanId);

    // --- ÖĞÜN MALZEMELERİ ---
    @Insert
    void insertMealItem(MealItem item);

    @Delete
    void deleteMealItem(MealItem item);

    @Query("DELETE FROM meal_items WHERE mealPlanId = :mealPlanId")
    void deleteMealItemsByPlanId(int mealPlanId);

    @Query("SELECT * FROM meal_items WHERE mealPlanId = :mealPlanId ORDER BY id ASC")
    LiveData<List<MealItem>> getMealItemsLive(int mealPlanId);

    @WorkerThread
    @Query("SELECT * FROM meal_items WHERE mealPlanId = :mealPlanId")
    List<MealItem> getMealItemsSync(int mealPlanId);

    // --- GÜNLÜK KAYITLAR (LOG) ---
    @Update
    void updateLog(DailyLog log);

    @WorkerThread
    @Query("SELECT * FROM daily_logs WHERE id = :logId LIMIT 1")
    DailyLog getLogById(int logId);

    @Insert
    long insertLog(DailyLog log);

    @Delete
    void deleteLog(DailyLog log);

    @Query("DELETE FROM daily_logs WHERE id = :logId")
    void deleteLogById(int logId);

    @Query("SELECT * FROM daily_logs WHERE userId = :userId AND dateString = :dateString ORDER BY timestamp DESC")
    LiveData<List<DailyLog>> getDailyLogsLive(int userId, String dateString);

    @WorkerThread
    @Query("SELECT * FROM daily_logs WHERE userId = :userId AND dateString = :dateString")
    List<DailyLog> getDailyLogsSync(int userId, String dateString);

    // --- SIK KULLANILAN BESİNLER ---
    @WorkerThread
    @Query("SELECT title, " +
            "MAX(calories) AS calories, " +
            "MAX(protein) AS protein, " +
            "MAX(carbs) AS carbs, " +
            "MAX(fat) AS fat, " +
            "COUNT(*) AS useCount " +
            "FROM daily_logs " +
            "WHERE userId = :userId " +
            "AND category = 'MEAL' " +
            "AND calories > 0 " +
            "GROUP BY title " +
            "ORDER BY useCount DESC, MAX(timestamp) DESC " +
            "LIMIT :limit")
    List<FrequentFoodItem> getFrequentMealsSync(int userId, int limit);
}
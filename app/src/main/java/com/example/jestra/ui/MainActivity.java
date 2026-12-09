package com.example.jestra.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealPlan;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.network.GlobalFoodRepository;
import com.example.jestra.service.NotificationHelper;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.widget.JestraWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private SessionManager sessionManager;
    private AppDatabase db;
    private int userId = -1;

    private TextView tvCalorieCurrent, tvCalorieSummary, tvCalorieRemaining;
    private TextView tvProteinSummary, tvWaterSummary;
    private TextView tvActiveMealStatus, tvActiveQuickStatus;
    private ProgressBar pbCalorie, pbProtein, pbWater;

    private volatile User currentUser;
    private volatile boolean isDialogSaving = false;
    private List<MealPlan> cachedMeals = new ArrayList<>();
    private List<DailyLog> cachedTodayLogs = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            redirectToLogin();
            return;
        }

        setContentView(R.layout.activity_main);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        db = AppDatabase.getDatabase(this);
        userId = sessionManager.getUserId();

        TextView tvWelcome = findViewById(R.id.tvWelcome);
        TextView tvTodayDate = findViewById(R.id.tvTodayDate);
        tvActiveMealStatus = findViewById(R.id.tvActiveMealStatus);
        tvActiveQuickStatus = findViewById(R.id.tvActiveQuickStatus);

        tvCalorieCurrent = findViewById(R.id.tvCalorieCurrent);
        tvCalorieSummary = findViewById(R.id.tvCalorieSummary);
        tvCalorieRemaining = findViewById(R.id.tvCalorieRemaining);
        tvProteinSummary = findViewById(R.id.tvProteinSummary);
        tvWaterSummary = findViewById(R.id.tvWaterSummary);

        pbCalorie = findViewById(R.id.pbCalorie);
        pbProtein = findViewById(R.id.pbProtein);
        pbWater = findViewById(R.id.pbWater);

        tvWelcome.setText(getString(R.string.hello_user, sessionManager.getUserName()));

        Locale activeLocale = getResources().getConfiguration().getLocales().get(0);
        if (activeLocale == null) activeLocale = Locale.getDefault();
        String formattedDate = new SimpleDateFormat("d MMMM yyyy", activeLocale).format(new Date());
        tvTodayDate.setText(formattedDate);

        findViewById(R.id.btnOpenSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.btnUnplannedLog).setOnClickListener(v -> showUnplannedEntryDialog());
        findViewById(R.id.btnOpenTemplates).setOnClickListener(v ->
                startActivity(new Intent(this, TemplatesActivity.class)));
        findViewById(R.id.btnOpenHistory).setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));

        findViewById(R.id.btnLogout).setOnClickListener(v -> {
            sessionManager.logout();
            JestraWidgetProvider.refreshAllWidgets(getApplicationContext());
            redirectToLogin();
        });

        db.appDao().getMealPlansLive(userId).observe(this, meals -> {
            cachedMeals = meals != null ? meals : new ArrayList<>();
            refreshDashboardUI();
        });

        db.appDao().getDailyLogsLive(userId, AppDatabase.getTodayDateString()).observe(this, logs -> {
            cachedTodayLogs = logs != null ? logs : new ArrayList<>();
            refreshDashboardUI();
        });

        JestraWidgetProvider.refreshAllWidgets(getApplicationContext());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        if (db == null || userId == -1) {
            redirectToLogin();
            return;
        }
        final Context appContext = getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            User user = db.appDao().getUserById(userId);
            if (user == null) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    sessionManager.logout();
                    JestraWidgetProvider.refreshAllWidgets(appContext);
                    redirectToLogin();
                });
                return;
            }
            AppDatabase.syncDefaultNamesForUser(appContext, db.appDao(), userId);
            currentUser = user;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                refreshDashboardUI();
            });
        });
    }

    private void redirectToLogin() {
        Intent intent = new Intent(MainActivity.this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void refreshDashboardUI() {
        int totalCal = 0;
        double totalProt = 0;
        int totalWater = 0;

        for (DailyLog log : cachedTodayLogs) {
            totalCal += log.calories;
            totalProt += log.protein;
            totalWater += log.waterMl;
        }

        int calGoal = currentUser != null ? Math.max(1, currentUser.dailyCalorieGoal) : 2200;
        int protGoal = currentUser != null ? Math.max(1, currentUser.dailyProteinGoal) : 150;
        int waterGoal = currentUser != null ? Math.max(1, currentUser.dailyWaterGoalMl) : 2500;

        tvCalorieCurrent.setText(String.valueOf(totalCal));
        tvCalorieSummary.setText(String.format(Locale.US, "%d / %d kcal", totalCal, calGoal));

        if (totalCal > calGoal) {
            int overCal = totalCal - calGoal;
            tvCalorieRemaining.setText(getString(R.string.limit_exceeded_kcal, overCal));
            tvCalorieRemaining.setTextColor(ContextCompat.getColor(this, R.color.jestra_danger));
            tvCalorieSummary.setTextColor(ContextCompat.getColor(this, R.color.jestra_danger));
        } else {
            int remainingCal = calGoal - totalCal;
            tvCalorieRemaining.setText(getString(R.string.remaining_kcal, remainingCal));
            tvCalorieRemaining.setTextColor(ContextCompat.getColor(this, R.color.jestra_text_secondary));
            tvCalorieSummary.setTextColor(ContextCompat.getColor(this, R.color.jestra_coral));
        }

        tvProteinSummary.setText(String.format(Locale.US, "%d / %d g", Math.round(totalProt), protGoal));
        tvWaterSummary.setText(totalWater >= waterGoal
                ? getString(R.string.water_goal_done, totalWater, waterGoal)
                : String.format(Locale.US, "%d / %d ml", totalWater, waterGoal));

        pbCalorie.setMax(calGoal);
        pbCalorie.setProgress(Math.min(totalCal, calGoal));

        pbProtein.setMax(protGoal);
        pbProtein.setProgress(Math.min((int) Math.round(totalProt), protGoal));

        pbWater.setMax(waterGoal);
        pbWater.setProgress(Math.min(totalWater, waterGoal));

        boolean hasAnyFilledMeal = false;
        for (MealPlan m : cachedMeals) {
            if (m.totalCalories > 0) {
                hasAnyFilledMeal = true;
                break;
            }
        }

        if (!hasAnyFilledMeal) {
            tvActiveMealStatus.setText(getString(R.string.add_items_to_plan));
        } else {
            MealPlan nextMeal = AppDatabase.resolveSmartNextMeal(cachedMeals, cachedTodayLogs, "TICK");
            if (nextMeal != null) {
                String localizedMeal = AppDatabase.localizeMealName(this, nextMeal.mealName);
                tvActiveMealStatus.setText(getString(R.string.next_meal_format, localizedMeal, nextMeal.totalCalories));
            } else {
                tvActiveMealStatus.setText(getString(R.string.all_meals_done));
            }
        }

        String hint = buildSmartCoachingHint(totalCal, calGoal, totalProt, protGoal, totalWater, waterGoal);
        tvActiveQuickStatus.setText(hint);

        boolean isAlert = totalCal > calGoal || ((float) totalWater / waterGoal) > 1.5f;
        tvActiveQuickStatus.setTextColor(isAlert
                ? ContextCompat.getColor(this, R.color.jestra_amber)
                : Color.parseColor("#94A3B8"));
    }

    private String buildSmartCoachingHint(int cal, int calGoal, double prot, int protGoal, int water, int waterGoal) {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        float waterRatio = (float) water / waterGoal;
        float calRatio = (float) cal / calGoal;
        float protRatio = (float) prot / protGoal;

        if (cal > calGoal) return getString(R.string.hint_calorie_over);
        if (waterRatio > 1.5f) return getString(R.string.hint_water_over);
        if (hour >= 14 && waterRatio < 0.40f) return getString(R.string.hint_water_behind);
        if (calRatio >= 0.75f && protRatio < 0.50f) return getString(R.string.hint_protein_low);
        if (calRatio >= 0.85f && waterRatio >= 0.85f) return getString(R.string.hint_on_track);
        return getString(R.string.hint_widget_ready);
    }

    private void showUnplannedEntryDialog() {
        if (isDialogSaving) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etTitle = new EditText(this);
        etTitle.setHint(getString(R.string.meal_name_hint));
        etTitle.setMaxLines(1);
        etTitle.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        etTitle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        layout.addView(etTitle);

        EditText etCal = new EditText(this);
        etCal.setHint(getString(R.string.optional_calories_hint));
        etCal.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCal.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        layout.addView(etCal);

        EditText etProt = new EditText(this);
        etProt.setHint(getString(R.string.protein_hint));
        etProt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etProt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        layout.addView(etProt);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.unplanned_meal_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    if (isDialogSaving) return;
                    isDialogSaving = true;

                    String rawTitle = etTitle.getText().toString().trim();
                    if (rawTitle.isEmpty()) rawTitle = getString(R.string.unplanned_meal_title);

                    int parsedCal = 0;
                    double parsedProt = 0.0;
                    try { parsedCal = Integer.parseInt(etCal.getText().toString().trim()); } catch (Exception ignored) {}
                    try {
                        parsedProt = Double.parseDouble(etProt.getText().toString().trim().replace(',', '.'));
                        if (parsedProt < 0) parsedProt = 0.0;
                        if (parsedProt > 1000) parsedProt = 1000.0;
                    } catch (Exception ignored) {}

                    if (parsedCal > 10000) parsedCal = 10000;

                    final String queryTitle = rawTitle;
                    final int manualCal = parsedCal;
                    final double manualProt = parsedProt;
                    final Context appContext = getApplicationContext();
                    final boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

                    GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                        String finalTitle = queryTitle;
                        int finalCal = manualCal;
                        double finalProt = manualProt;
                        double finalCarbs = 0.0;
                        double finalFat = 0.0;

                        if (finalCal <= 0) {
                            List<GlobalFoodRepository.FoodMatch> matches =
                                    GlobalFoodRepository.searchGlobalFoodsSync(appContext, queryTitle, 1);
                            if (!matches.isEmpty()) {
                                GlobalFoodRepository.FoodMatch top = matches.get(0);
                                finalTitle = top.displayName + " (" + top.portionSummary + ")";
                                finalCal = top.calculatedCalories;
                                if (finalProt <= 0.0) finalProt = top.calculatedProtein;
                                finalCarbs = top.calculatedCarbs;
                                finalFat = top.calculatedFat;
                            }
                        }

                        if (finalCal <= 0) {
                            isDialogSaving = false;
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    Toast.makeText(this, getString(R.string.calorie_gt_zero), Toast.LENGTH_SHORT).show();
                                }
                            });
                            return;
                        }

                        final String commitTitle = finalTitle;
                        final int commitCal = finalCal;
                        final double commitProt = finalProt;
                        final double commitCarbs = finalCarbs;
                        final double commitFat = finalFat;

                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            try {
                                DailyLog log = new DailyLog(
                                        userId, -1, commitTitle, "MEAL",
                                        commitCal, commitProt, commitCarbs, commitFat, 0,
                                        System.currentTimeMillis(), AppDatabase.getTodayDateString()
                                );
                                db.appDao().insertLog(log);
                                SoundHelper.playCategorySound(appContext, "MEAL");

                                String notifBody = (commitCarbs > 0 || commitFat > 0)
                                        ? (isTr
                                        ? String.format(Locale.US, "%d kcal \u2022 Protein: %dg \u2022 Karb: %dg \u2022 Ya\u011f: %dg",
                                        commitCal, Math.round(commitProt), Math.round(commitCarbs), Math.round(commitFat))
                                        : String.format(Locale.US, "%d kcal \u2022 Protein: %dg \u2022 Carbs: %dg \u2022 Fat: %dg",
                                        commitCal, Math.round(commitProt), Math.round(commitCarbs), Math.round(commitFat)))
                                        : String.format(Locale.US, "%d kcal \u2022 Protein: %.1fg", commitCal, commitProt);

                                NotificationHelper.sendLogNotification(appContext, commitTitle, notifBody);
                                JestraWidgetProvider.refreshAllWidgets(appContext);
                            } finally {
                                isDialogSaving = false;
                            }
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }
}
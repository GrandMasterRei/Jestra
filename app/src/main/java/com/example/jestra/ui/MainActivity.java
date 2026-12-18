package com.example.jestra.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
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
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.widget.JestraWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Günlük kalori, protein ve su ilerlemesini gösteren, sıradaki öğünü takip eden
 * ve plansız hızlı öğün eklemeye imkân veren ana kontrol paneli ekranı.
 */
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

    private EditText createCompactMacroInput(String hint, int imeOption) {
        EditText et = BentoUiKit.createDialogInput(
                this, hint,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                6, false);
        et.setMaxLines(1);
        et.setImeOptions(imeOption);
        et.setGravity(Gravity.CENTER);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        et.setPadding(BentoUiKit.dp(this, 6), 0, BentoUiKit.dp(this, 6), 0);
        return et;
    }

    private void showUnplannedEntryDialog() {
        if (isDialogSaving) return;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etTitle = BentoUiKit.createDialogInput(
                this, getString(R.string.meal_name_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 80, false);
        etTitle.setMaxLines(1);
        etTitle.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        layout.addView(etTitle);

        EditText etCal = BentoUiKit.createDialogInput(
                this, getString(R.string.optional_calories_hint),
                InputType.TYPE_CLASS_NUMBER, 5, true);
        etCal.setMaxLines(1);
        etCal.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        layout.addView(etCal);

        LinearLayout macroRow = new LinearLayout(this);
        macroRow.setOrientation(LinearLayout.HORIZONTAL);
        macroRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText etProt = createCompactMacroInput(getString(R.string.protein_hint), EditorInfo.IME_ACTION_NEXT);
        EditText etCarbs = createCompactMacroInput(getString(R.string.carbs_hint), EditorInfo.IME_ACTION_NEXT);
        EditText etFat = createCompactMacroInput(getString(R.string.fat_hint), EditorInfo.IME_ACTION_DONE);

        LinearLayout.LayoutParams colLp1 = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f);
        colLp1.rightMargin = BentoUiKit.dp(this, 4);
        LinearLayout.LayoutParams colLp2 = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f);
        colLp2.leftMargin = BentoUiKit.dp(this, 2);
        colLp2.rightMargin = BentoUiKit.dp(this, 2);
        LinearLayout.LayoutParams colLp3 = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f);
        colLp3.leftMargin = BentoUiKit.dp(this, 4);

        macroRow.addView(etProt, colLp1);
        macroRow.addView(etCarbs, colLp2);
        macroRow.addView(etFat, colLp3);
        layout.addView(macroRow, BentoUiKit.rowParams(this, 10));

        scroll.addView(layout);

        AlertDialog dialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.unplanned_meal_title))
                .setView(scroll)
                .setPositiveButton(getString(R.string.save), null)
                .setNegativeButton(getString(R.string.cancel), (d, w) ->
                        BentoUiKit.hideKeyboard(this, layout))
                .setOnCancelListener(d ->
                        BentoUiKit.hideKeyboard(this, layout))
                .create();

        etFat.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            }
            return false;
        });

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (isDialogSaving) return;

            String rawTitle = etTitle.getText().toString().trim();
            if (rawTitle.isEmpty()) {
                String errMsg = getString(R.string.food_name_required);
                etTitle.setError(errMsg);
                etTitle.requestFocus();
                Toast.makeText(MainActivity.this, errMsg, Toast.LENGTH_SHORT).show();
                return;
            }

            String rawCalStr = etCal.getText().toString().trim();
            int parsedCal = 0;
            if (!rawCalStr.isEmpty()) {
                Integer rawCal = JestraUtils.parseStrictInt(rawCalStr);
                if (rawCal == null || rawCal <= 0 || rawCal > 10000) {
                    String errMsg = getString(R.string.invalid_calorie_range_error);
                    etCal.setError(errMsg);
                    etCal.requestFocus();
                    Toast.makeText(MainActivity.this, errMsg, Toast.LENGTH_SHORT).show();
                    return;
                }
                parsedCal = rawCal;
            }

            Double rawProt = JestraUtils.parseStrictDouble(etProt.getText().toString());
            double parsedProt = (rawProt != null && rawProt > 0.0) ? Math.min(rawProt, 1000.0) : 0.0;

            Double rawCarbs = JestraUtils.parseStrictDouble(etCarbs.getText().toString());
            double parsedCarbs = (rawCarbs != null && rawCarbs > 0.0) ? Math.min(rawCarbs, 1000.0) : 0.0;

            Double rawFat = JestraUtils.parseStrictDouble(etFat.getText().toString());
            double parsedFat = (rawFat != null && rawFat > 0.0) ? Math.min(rawFat, 1000.0) : 0.0;

            View focusTarget = dialog.getCurrentFocus() != null ? dialog.getCurrentFocus() : layout;
            isDialogSaving = true;
            BentoUiKit.hideKeyboard(this, focusTarget);
            dialog.dismiss();

            final String queryTitle = rawTitle;
            final int manualCal = parsedCal;
            final double manualProt = parsedProt;
            final double manualCarbs = parsedCarbs;
            final double manualFat = parsedFat;
            final Context appContext = getApplicationContext();

            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                try {
                    String finalTitle = queryTitle;
                    int finalCal = manualCal;
                    double finalProt = manualProt;
                    double finalCarbs = manualCarbs;
                    double finalFat = manualFat;

                    if (finalCal <= 0 && !queryTitle.isEmpty()) {
                        List<GlobalFoodRepository.FoodMatch> matches =
                                GlobalFoodRepository.searchGlobalFoodsSync(appContext, queryTitle, 1);
                        if (!matches.isEmpty()) {
                            GlobalFoodRepository.FoodMatch top = matches.get(0);
                            finalTitle = top.displayName + " (" + top.portionSummary + ")";
                            finalCal = top.calculatedCalories;
                            if (finalProt <= 0.0) finalProt = top.calculatedProtein;
                            if (finalCarbs <= 0.0) finalCarbs = top.calculatedCarbs;
                            if (finalFat <= 0.0) finalFat = top.calculatedFat;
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

                            String notifBody = (commitCarbs > 0.05 || commitFat > 0.05)
                                    ? getString(R.string.log_macros_full_format, commitCal, commitProt, commitCarbs, commitFat)
                                    : getString(R.string.log_macros_simple_format, commitCal, commitProt);

                            NotificationHelper.sendLogNotification(appContext, "MEAL", commitTitle, notifBody);
                            JestraWidgetProvider.refreshAllWidgets(appContext);
                        } finally {
                            isDialogSaving = false;
                        }
                    });
                } catch (Throwable t) {
                    isDialogSaving = false;
                }
            });
        }));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }
}
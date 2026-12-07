package com.example.jestra.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.util.NutritionCalculator;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {

    private AppDatabase db;
    private int userId;
    private User currentUser;

    private TextView tvBodyWeightSummary, tvBodyExtraSummary;
    private TextView tvGoalCalorie, tvGoalProtein, tvGoalWater, tvCurrentLanguage;
    private Button btnToggleSound;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        db = AppDatabase.getDatabase(this);

        tvBodyWeightSummary = findViewById(R.id.tvBodyWeightSummary);
        tvBodyExtraSummary = findViewById(R.id.tvBodyExtraSummary);
        tvGoalCalorie = findViewById(R.id.tvGoalCalorie);
        tvGoalProtein = findViewById(R.id.tvGoalProtein);
        tvGoalWater = findViewById(R.id.tvGoalWater);
        tvCurrentLanguage = findViewById(R.id.tvCurrentLanguage);
        btnToggleSound = findViewById(R.id.btnSettingsToggleSound);

        loadUserGoals();
        updateSoundUI();
        updateLanguageUI();

        findViewById(R.id.btnEditBodyMetrics).setOnClickListener(v -> showEditBodyMetricsDialog());
        findViewById(R.id.btnEditGoals).setOnClickListener(v -> showEditGoalsDialog());

        btnToggleSound.setOnClickListener(v -> {
            boolean next = !SoundHelper.isSoundEnabled(this);
            SoundHelper.setSoundEnabled(this, next);
            updateSoundUI();
            if (next) {
                SoundHelper.playCategorySound(this, "WATER");
            }
        });

        findViewById(R.id.btnSettingsLanguage).setOnClickListener(v -> showLanguageDialog());
    }

    private void loadUserGoals() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            currentUser = db.appDao().getUserById(userId);
            if (currentUser != null) {
                runOnUiThread(() -> {
                    float w = currentUser.weightKg > 0 ? currentUser.weightKg : 70f;
                    float tw = currentUser.targetWeightKg > 0 ? currentUser.targetWeightKg : w;
                    tvBodyWeightSummary.setText(String.format(Locale.US, "%.1f kg → %.1f kg", w, tw));

                    String fatStr = currentUser.bodyFatPercent > 0
                            ? getString(R.string.settings_fat_format, currentUser.bodyFatPercent) : "";
                    String waistStr = currentUser.waistCm > 0
                            ? getString(R.string.settings_waist_format, currentUser.waistCm) : "";

                    if (!fatStr.isEmpty() && !waistStr.isEmpty()) {
                        tvBodyExtraSummary.setText(fatStr + " • " + waistStr);
                    } else if (!fatStr.isEmpty()) {
                        tvBodyExtraSummary.setText(fatStr);
                    } else if (!waistStr.isEmpty()) {
                        tvBodyExtraSummary.setText(waistStr);
                    } else {
                        tvBodyExtraSummary.setText(getString(R.string.not_specified));
                    }

                    tvGoalCalorie.setText(currentUser.dailyCalorieGoal + " kcal");
                    tvGoalProtein.setText(currentUser.dailyProteinGoal + " g");
                    tvGoalWater.setText(currentUser.dailyWaterGoalMl + " ml");
                });
            }
        });
    }

    private void showEditBodyMetricsDialog() {
        if (currentUser == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etWeight = new EditText(this);
        etWeight.setHint(getString(R.string.weight_kg_hint));
        etWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWeight.setText(String.valueOf(currentUser.weightKg > 0 ? currentUser.weightKg : 70f));
        layout.addView(etWeight);

        EditText etTargetWeight = new EditText(this);
        etTargetWeight.setHint(getString(R.string.target_kg_hint));
        etTargetWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etTargetWeight.setText(String.valueOf(currentUser.targetWeightKg > 0 ? currentUser.targetWeightKg : 70f));
        layout.addView(etTargetWeight);

        EditText etFat = new EditText(this);
        etFat.setHint(getString(R.string.settings_fat_waist_hint));
        etFat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (currentUser.bodyFatPercent > 0) etFat.setText(String.valueOf(currentUser.bodyFatPercent));
        layout.addView(etFat);

        EditText etWaist = new EditText(this);
        etWaist.setHint(getString(R.string.settings_waist_hint));
        etWaist.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (currentUser.waistCm > 0) etWaist.setText(String.valueOf(currentUser.waistCm));
        layout.addView(etWaist);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.body_metrics_header))
                .setView(layout)
                .setPositiveButton(getString(R.string.settings_recalc_save_btn), (d, w) -> {
                    float weight = parseFloatOr(etWeight.getText().toString(), 70f);
                    float targetW = parseFloatOr(etTargetWeight.getText().toString(), weight);
                    float fat = parseFloatOr(etFat.getText().toString(), 0f);
                    float waist = parseFloatOr(etWaist.getText().toString(), 0f);

                    int height = currentUser.heightCm > 0 ? currentUser.heightCm : 175;
                    int age = currentUser.age > 0 ? currentUser.age : 25;
                    String gender = currentUser.gender != null ? currentUser.gender : "MALE";
                    String goal = targetW <= weight - 0.5f ? "LOSE"
                            : (targetW >= weight + 0.5f ? "GAIN" : "MAINTAIN");

                    NutritionCalculator.PlanResult res = NutritionCalculator.calculate(
                            this, gender, age, height, weight, targetW, 1, goal);

                    currentUser.weightKg = weight;
                    currentUser.targetWeightKg = targetW;
                    currentUser.bodyFatPercent = fat;
                    currentUser.waistCm = waist;
                    currentUser.goalType = goal;
                    currentUser.dailyCalorieGoal = res.recommendedCalories;
                    currentUser.dailyProteinGoal = res.recommendedProtein;
                    currentUser.dailyWaterGoalMl = res.recommendedWaterMl;

                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        db.appDao().updateUser(currentUser);
                        JestraWidgetProvider.refreshAllWidgets(this);
                        runOnUiThread(() -> {
                            loadUserGoals();
                            Toast.makeText(this, res.statusMessage, Toast.LENGTH_LONG).show();
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showEditGoalsDialog() {
        if (currentUser == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etCal = new EditText(this);
        etCal.setHint(getString(R.string.calorie_target_label));
        etCal.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCal.setText(String.valueOf(currentUser.dailyCalorieGoal));
        layout.addView(etCal);

        EditText etProt = new EditText(this);
        etProt.setHint(getString(R.string.protein_target_label));
        etProt.setInputType(InputType.TYPE_CLASS_NUMBER);
        etProt.setText(String.valueOf(currentUser.dailyProteinGoal));
        layout.addView(etProt);

        EditText etWater = new EditText(this);
        etWater.setHint(getString(R.string.water_target_label));
        etWater.setInputType(InputType.TYPE_CLASS_NUMBER);
        etWater.setText(String.valueOf(currentUser.dailyWaterGoalMl));
        layout.addView(etWater);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.daily_targets_card))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    int cal = currentUser.dailyCalorieGoal;
                    int prot = currentUser.dailyProteinGoal;
                    int water = currentUser.dailyWaterGoalMl;

                    try { cal = Integer.parseInt(etCal.getText().toString().trim()); } catch (Exception ignored) {}
                    try { prot = Integer.parseInt(etProt.getText().toString().trim()); } catch (Exception ignored) {}
                    try { water = Integer.parseInt(etWater.getText().toString().trim()); } catch (Exception ignored) {}

                    if (cal <= 0 || prot <= 0 || water <= 0) {
                        Toast.makeText(this, getString(R.string.values_gt_zero_toast), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    float weight = currentUser.weightKg > 0 ? currentUser.weightKg : 70f;
                    float targetW = currentUser.targetWeightKg > 0 ? currentUser.targetWeightKg : weight;
                    int height = currentUser.heightCm > 0 ? currentUser.heightCm : 175;
                    int age = currentUser.age > 0 ? currentUser.age : 25;
                    String gender = currentUser.gender != null ? currentUser.gender : "MALE";
                    String goal = currentUser.goalType != null ? currentUser.goalType : "MAINTAIN";

                    NutritionCalculator.PlanResult ref = NutritionCalculator.calculate(
                            this, gender, age, height, weight, targetW, 1, goal);
                    NutritionCalculator.CustomEvalResult eval =
                            NutritionCalculator.evaluateCustomPlan(this, ref, weight, cal, water);

                    currentUser.dailyCalorieGoal = cal;
                    currentUser.dailyProteinGoal = prot;
                    currentUser.dailyWaterGoalMl = water;

                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        db.appDao().updateUser(currentUser);
                        JestraWidgetProvider.refreshAllWidgets(this);
                        runOnUiThread(() -> {
                            loadUserGoals();
                            if (eval.isWarning) {
                                Toast.makeText(this, eval.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void updateSoundUI() {
        boolean on = SoundHelper.isSoundEnabled(this);
        if (on) {
            btnToggleSound.setText(getString(R.string.sound_on));
            btnToggleSound.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.jestra_cyan_soft)));
            btnToggleSound.setTextColor(ContextCompat.getColor(this, R.color.jestra_cyan));
        } else {
            btnToggleSound.setText(getString(R.string.sound_off));
            btnToggleSound.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.jestra_danger_soft)));
            btnToggleSound.setTextColor(ContextCompat.getColor(this, R.color.jestra_danger));
        }
    }

    private void updateLanguageUI() {
        String tags = JestraWidgetProvider.getSavedLanguageTag(this);
        if (tags.startsWith("tr")) {
            tvCurrentLanguage.setText("Türkçe");
        } else if (tags.startsWith("en")) {
            tvCurrentLanguage.setText("English");
        } else {
            tvCurrentLanguage.setText(getString(R.string.system_language_auto));
        }
    }

    private void showLanguageDialog() {
        String[] langs = {getString(R.string.system_language_auto), "Türkçe", "English"};
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.app_language_label))
                .setItems(langs, (d, which) -> {
                    if (which == 0) {
                        JestraWidgetProvider.saveSelectedLanguage(this, "");
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
                    } else if (which == 1) {
                        JestraWidgetProvider.saveSelectedLanguage(this, "tr");
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("tr"));
                    } else {
                        JestraWidgetProvider.saveSelectedLanguage(this, "en");
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"));
                    }
                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        AppDatabase.syncDefaultNamesForUser(this, db.appDao(), userId);
                        JestraWidgetProvider.refreshAllWidgets(this);
                    });
                    recreate();
                })
                .show();
    }

    private float parseFloatOr(String s, float fallback) {
        try {
            String t = s.trim().replace(",", ".");
            return t.isEmpty() ? fallback : Float.parseFloat(t);
        } catch (Exception e) {
            return fallback;
        }
    }
}
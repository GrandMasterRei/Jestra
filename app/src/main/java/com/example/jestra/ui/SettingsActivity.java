package com.example.jestra.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.os.LocaleListCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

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
    private volatile User currentUser;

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

        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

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
            User loaded = db.appDao().getUserById(userId);
            currentUser = loaded;
            if (loaded != null) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    float w = loaded.weightKg > 0 ? loaded.weightKg : 70f;
                    float tw = loaded.targetWeightKg > 0 ? loaded.targetWeightKg : w;
                    tvBodyWeightSummary.setText(String.format(Locale.US, "%.1f kg \u2192 %.1f kg", w, tw));

                    String fatStr = loaded.bodyFatPercent > 0
                            ? getString(R.string.settings_fat_format, loaded.bodyFatPercent) : "";
                    String waistStr = loaded.waistCm > 0
                            ? getString(R.string.settings_waist_format, loaded.waistCm) : "";

                    if (!fatStr.isEmpty() && !waistStr.isEmpty()) {
                        tvBodyExtraSummary.setText(getString(R.string.bullet_pair_format, fatStr, waistStr));
                    } else if (!fatStr.isEmpty()) {
                        tvBodyExtraSummary.setText(fatStr);
                    } else if (!waistStr.isEmpty()) {
                        tvBodyExtraSummary.setText(waistStr);
                    } else {
                        tvBodyExtraSummary.setText(getString(R.string.not_specified));
                    }

                    tvGoalCalorie.setText(getString(R.string.kcal_value_format, loaded.dailyCalorieGoal));
                    tvGoalProtein.setText(getString(R.string.grams_value_format, loaded.dailyProteinGoal));
                    tvGoalWater.setText(getString(R.string.ml_value_format, loaded.dailyWaterGoalMl));
                });
            }
        });
    }

    private void showEditBodyMetricsDialog() {
        User userSnapshot = currentUser;
        if (userSnapshot == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etWeight = new EditText(this);
        etWeight.setHint(getString(R.string.weight_kg_hint));
        etWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWeight.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        etWeight.setText(String.valueOf(userSnapshot.weightKg > 0 ? userSnapshot.weightKg : 70f));
        layout.addView(etWeight);

        EditText etTargetWeight = new EditText(this);
        etTargetWeight.setHint(getString(R.string.target_kg_hint));
        etTargetWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etTargetWeight.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        etTargetWeight.setText(String.valueOf(userSnapshot.targetWeightKg > 0 ? userSnapshot.targetWeightKg : 70f));
        layout.addView(etTargetWeight);

        EditText etFat = new EditText(this);
        etFat.setHint(getString(R.string.settings_fat_waist_hint));
        etFat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etFat.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        if (userSnapshot.bodyFatPercent > 0) etFat.setText(String.valueOf(userSnapshot.bodyFatPercent));
        layout.addView(etFat);

        EditText etWaist = new EditText(this);
        etWaist.setHint(getString(R.string.settings_waist_hint));
        etWaist.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWaist.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        if (userSnapshot.waistCm > 0) etWaist.setText(String.valueOf(userSnapshot.waistCm));
        layout.addView(etWaist);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.body_metrics_header))
                .setView(layout)
                .setPositiveButton(getString(R.string.settings_recalc_save_btn), (d, w) -> {
                    float weight = parseFloatOr(etWeight.getText().toString(), 70f);
                    float targetW = parseFloatOr(etTargetWeight.getText().toString(), weight);
                    float fat = parseFloatOr(etFat.getText().toString(), 0f);
                    float waist = parseFloatOr(etWaist.getText().toString(), 0f);

                    if (weight < 30f || weight > 300f || targetW < 30f || targetW > 300f) {
                        Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (fat < 0f || fat > 70f) fat = 0f;
                    if (waist < 0f || waist > 250f) waist = 0f;

                    int height = userSnapshot.heightCm > 0 ? userSnapshot.heightCm : 175;
                    int age = userSnapshot.age > 0 ? userSnapshot.age : 25;
                    String gender = userSnapshot.gender != null ? userSnapshot.gender : "MALE";
                    String goal = targetW <= weight - 0.5f ? "LOSE"
                            : (targetW >= weight + 0.5f ? "GAIN" : "MAINTAIN");

                    NutritionCalculator.PlanResult res = NutritionCalculator.calculate(
                            this, gender, age, height, weight, targetW, 1, goal);

                    userSnapshot.weightKg = weight;
                    userSnapshot.targetWeightKg = targetW;
                    userSnapshot.bodyFatPercent = fat;
                    userSnapshot.waistCm = waist;
                    userSnapshot.goalType = goal;
                    userSnapshot.dailyCalorieGoal = res.recommendedCalories;
                    userSnapshot.dailyProteinGoal = res.recommendedProtein;
                    userSnapshot.dailyWaterGoalMl = res.recommendedWaterMl;

                    final Context appContext = getApplicationContext();
                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        db.appDao().updateUser(userSnapshot);
                        JestraWidgetProvider.refreshAllWidgets(appContext);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            loadUserGoals();
                            Toast.makeText(this, res.statusMessage, Toast.LENGTH_LONG).show();
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showEditGoalsDialog() {
        User userSnapshot = currentUser;
        if (userSnapshot == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etCal = new EditText(this);
        etCal.setHint(getString(R.string.calorie_target_label));
        etCal.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCal.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        etCal.setText(String.valueOf(userSnapshot.dailyCalorieGoal));
        layout.addView(etCal);

        EditText etProt = new EditText(this);
        etProt.setHint(getString(R.string.protein_target_label));
        etProt.setInputType(InputType.TYPE_CLASS_NUMBER);
        etProt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        etProt.setText(String.valueOf(userSnapshot.dailyProteinGoal));
        layout.addView(etProt);

        EditText etWater = new EditText(this);
        etWater.setHint(getString(R.string.water_target_label));
        etWater.setInputType(InputType.TYPE_CLASS_NUMBER);
        etWater.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        etWater.setText(String.valueOf(userSnapshot.dailyWaterGoalMl));
        layout.addView(etWater);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.daily_targets_card))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    int cal = userSnapshot.dailyCalorieGoal;
                    int prot = userSnapshot.dailyProteinGoal;
                    int water = userSnapshot.dailyWaterGoalMl;

                    try { cal = Integer.parseInt(etCal.getText().toString().trim()); } catch (Exception ignored) {}
                    try { prot = Integer.parseInt(etProt.getText().toString().trim()); } catch (Exception ignored) {}
                    try { water = Integer.parseInt(etWater.getText().toString().trim()); } catch (Exception ignored) {}

                    if (cal <= 0 || cal > 15000 || prot <= 0 || prot > 1000 || water <= 0 || water > 15000) {
                        Toast.makeText(this, getString(R.string.values_gt_zero_toast), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    float weight = userSnapshot.weightKg > 0 ? userSnapshot.weightKg : 70f;
                    float targetW = userSnapshot.targetWeightKg > 0 ? userSnapshot.targetWeightKg : weight;
                    int height = userSnapshot.heightCm > 0 ? userSnapshot.heightCm : 175;
                    int age = userSnapshot.age > 0 ? userSnapshot.age : 25;
                    String gender = userSnapshot.gender != null ? userSnapshot.gender : "MALE";
                    String goal = userSnapshot.goalType != null ? userSnapshot.goalType : "MAINTAIN";

                    NutritionCalculator.PlanResult ref = NutritionCalculator.calculate(
                            this, gender, age, height, weight, targetW, 1, goal);
                    NutritionCalculator.CustomEvalResult eval =
                            NutritionCalculator.evaluateCustomPlan(this, ref, weight, cal, water);

                    userSnapshot.dailyCalorieGoal = cal;
                    userSnapshot.dailyProteinGoal = prot;
                    userSnapshot.dailyWaterGoalMl = water;

                    final Context appContext = getApplicationContext();
                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        db.appDao().updateUser(userSnapshot);
                        JestraWidgetProvider.refreshAllWidgets(appContext);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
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
            tvCurrentLanguage.setText(getString(R.string.language_turkish));
        } else if (tags.startsWith("en")) {
            tvCurrentLanguage.setText(getString(R.string.language_english));
        } else {
            tvCurrentLanguage.setText(getString(R.string.system_language_auto));
        }
    }

    private void showLanguageDialog() {
        String[] langs = {
                getString(R.string.system_language_auto),
                getString(R.string.language_turkish),
                getString(R.string.language_english)
        };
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
                    final Context appContext = getApplicationContext();
                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        AppDatabase.syncDefaultNamesForUser(appContext, db.appDao(), userId);
                        JestraWidgetProvider.refreshAllWidgets(appContext);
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
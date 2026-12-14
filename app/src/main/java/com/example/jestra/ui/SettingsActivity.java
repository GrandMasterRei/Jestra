package com.example.jestra.ui;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.os.LocaleListCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.service.ReminderReceiver;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.util.NutritionCalculator;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Locale;

/**
 * Kullanıcının vücut ölçülerini, günlük kalori/protein/su hedeflerini,
 * bildirim hatırlatıcısını, ses efektlerini ve uygulama dilini yönettiği ayarlar ekranı.
 */
public class SettingsActivity extends AppCompatActivity {

    private AppDatabase db;
    private int userId;
    private volatile User currentUser;

    private TextView tvBodyWeightSummary, tvBodyExtraSummary;
    private TextView tvGoalCalorie, tvGoalProtein, tvGoalWater, tvCurrentLanguage;
    private Button btnToggleSound;
    private SwitchCompat switchDailyReminder;
    private boolean isUpdatingReminderSwitch;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    enableDailyReminder();
                } else {
                    setReminderSwitchChecked(false);
                    ReminderReceiver.setReminderEnabled(this, false);
                    Toast.makeText(this, R.string.notification_permission_denied_toast, Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        if (userId == -1) {
            finish();
            return;
        }

        setContentView(R.layout.activity_settings);

        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        db = AppDatabase.getDatabase(this);

        tvBodyWeightSummary = findViewById(R.id.tvBodyWeightSummary);
        tvBodyExtraSummary = findViewById(R.id.tvBodyExtraSummary);
        tvGoalCalorie = findViewById(R.id.tvGoalCalorie);
        tvGoalProtein = findViewById(R.id.tvGoalProtein);
        tvGoalWater = findViewById(R.id.tvGoalWater);
        tvCurrentLanguage = findViewById(R.id.tvCurrentLanguage);
        btnToggleSound = findViewById(R.id.btnSettingsToggleSound);
        switchDailyReminder = findViewById(R.id.switchDailyReminder);

        loadUserGoals();
        updateSoundUI();
        updateLanguageUI();
        setupDailyReminderSwitch();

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

    private void setupDailyReminderSwitch() {
        boolean enabled = ReminderReceiver.isReminderEnabled(this) && hasNotificationPermission();
        setReminderSwitchChecked(enabled);

        switchDailyReminder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingReminderSwitch) {
                return;
            }
            if (isChecked) {
                if (!hasNotificationPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setReminderSwitchChecked(false);
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    enableDailyReminder();
                }
            } else {
                ReminderReceiver.setReminderEnabled(this, false);
                ReminderReceiver.cancelReminder(this);
                Toast.makeText(this, R.string.reminder_disabled_toast, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void enableDailyReminder() {
        setReminderSwitchChecked(true);
        ReminderReceiver.setReminderEnabled(this, true);
        ReminderReceiver.scheduleReminder(this);
        Toast.makeText(this, R.string.reminder_enabled_toast, Toast.LENGTH_SHORT).show();
    }

    private void setReminderSwitchChecked(boolean checked) {
        isUpdatingReminderSwitch = true;
        switchDailyReminder.setChecked(checked);
        isUpdatingReminderSwitch = false;
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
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

        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etWeight = BentoUiKit.createDialogInput(
                this, getString(R.string.weight_kg_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, false);
        etWeight.setText(String.valueOf(userSnapshot.weightKg > 0 ? userSnapshot.weightKg : 70f));
        layout.addView(etWeight);

        EditText etTargetWeight = BentoUiKit.createDialogInput(
                this, getString(R.string.target_kg_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
        etTargetWeight.setText(String.valueOf(userSnapshot.targetWeightKg > 0 ? userSnapshot.targetWeightKg : 70f));
        layout.addView(etTargetWeight);

        EditText etFat = BentoUiKit.createDialogInput(
                this, getString(R.string.settings_fat_waist_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 5, true);
        if (userSnapshot.bodyFatPercent > 0) etFat.setText(String.valueOf(userSnapshot.bodyFatPercent));
        layout.addView(etFat);

        EditText etWaist = BentoUiKit.createDialogInput(
                this, getString(R.string.settings_waist_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 5, true);
        if (userSnapshot.waistCm > 0) etWaist.setText(String.valueOf(userSnapshot.waistCm));
        layout.addView(etWaist);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.body_metrics_header))
                .setView(layout)
                .setPositiveButton(getString(R.string.settings_recalc_save_btn), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etWaist);

                    String rawWeight = etWeight.getText().toString().trim();
                    Float parsedWeight = rawWeight.isEmpty() ? 70f : JestraUtils.parseStrictFloat(rawWeight);

                    String rawTarget = etTargetWeight.getText().toString().trim();
                    Float parsedTarget = rawTarget.isEmpty()
                            ? (parsedWeight != null ? parsedWeight : 70f)
                            : JestraUtils.parseStrictFloat(rawTarget);

                    if (parsedWeight == null || parsedTarget == null
                            || parsedWeight < 30f || parsedWeight > 300f
                            || parsedTarget < 30f || parsedTarget > 300f) {
                        Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String rawFat = etFat.getText().toString().trim();
                    Float parsedFat = rawFat.isEmpty() ? 0f : JestraUtils.parseStrictFloat(rawFat);
                    float fat = (parsedFat != null && parsedFat >= 0f && parsedFat <= 70f) ? parsedFat : 0f;

                    String rawWaist = etWaist.getText().toString().trim();
                    Float parsedWaist = rawWaist.isEmpty() ? 0f : JestraUtils.parseStrictFloat(rawWaist);
                    float waist = (parsedWaist != null && parsedWaist >= 0f && parsedWaist <= 250f) ? parsedWaist : 0f;

                    float weight = parsedWeight;
                    float targetW = parsedTarget;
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
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etWaist))
                .show();
    }

    private void showEditGoalsDialog() {
        User userSnapshot = currentUser;
        if (userSnapshot == null) return;

        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etCal = BentoUiKit.createDialogInput(
                this, getString(R.string.calorie_target_label), InputType.TYPE_CLASS_NUMBER, 5, false);
        etCal.setText(String.valueOf(userSnapshot.dailyCalorieGoal));
        layout.addView(etCal);

        EditText etProt = BentoUiKit.createDialogInput(
                this, getString(R.string.protein_target_label), InputType.TYPE_CLASS_NUMBER, 4, true);
        etProt.setText(String.valueOf(userSnapshot.dailyProteinGoal));
        layout.addView(etProt);

        EditText etWater = BentoUiKit.createDialogInput(
                this, getString(R.string.water_target_label), InputType.TYPE_CLASS_NUMBER, 5, true);
        etWater.setText(String.valueOf(userSnapshot.dailyWaterGoalMl));
        layout.addView(etWater);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.daily_targets_card))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etWater);

                    Integer parsedCal = JestraUtils.parseStrictInt(etCal.getText().toString());
                    Integer parsedProt = JestraUtils.parseStrictInt(etProt.getText().toString());
                    Integer parsedWater = JestraUtils.parseStrictInt(etWater.getText().toString());

                    if (parsedCal == null || parsedCal <= 0 || parsedCal > 15000
                            || parsedProt == null || parsedProt <= 0 || parsedProt > 1000
                            || parsedWater == null || parsedWater <= 0 || parsedWater > 15000) {
                        Toast.makeText(this, getString(R.string.values_gt_zero_toast), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    int cal = parsedCal;
                    int prot = parsedProt;
                    int water = parsedWater;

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
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etWater))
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
        BentoUiKit.darkDialogBuilder(this)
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
}
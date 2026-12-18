package com.example.jestra.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.service.ReminderReceiver;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.InsetsUtils;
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
        InsetsUtils.applyKeyboardInsets(findViewById(android.R.id.content));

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

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etWeight = BentoUiKit.createDialogInput(
                this, getString(R.string.weight_kg_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, false);
        etWeight.setMaxLines(1);
        etWeight.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        if (userSnapshot.weightKg > 0) {
            etWeight.setText(String.valueOf(userSnapshot.weightKg));
        }
        layout.addView(etWeight);

        EditText etTargetWeight = BentoUiKit.createDialogInput(
                this, getString(R.string.target_kg_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
        etTargetWeight.setMaxLines(1);
        etTargetWeight.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        if (userSnapshot.targetWeightKg > 0) {
            etTargetWeight.setText(String.valueOf(userSnapshot.targetWeightKg));
        }
        layout.addView(etTargetWeight);

        EditText etFat = BentoUiKit.createDialogInput(
                this, getString(R.string.settings_fat_waist_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 5, true);
        etFat.setMaxLines(1);
        etFat.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        if (userSnapshot.bodyFatPercent > 0) {
            etFat.setText(String.valueOf(userSnapshot.bodyFatPercent));
        }
        layout.addView(etFat);

        EditText etWaist = BentoUiKit.createDialogInput(
                this, getString(R.string.settings_waist_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 5, true);
        etWaist.setMaxLines(1);
        etWaist.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (userSnapshot.waistCm > 0) {
            etWaist.setText(String.valueOf(userSnapshot.waistCm));
        }
        layout.addView(etWaist);

        scroll.addView(layout);

        AlertDialog dialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.body_metrics_header))
                .setView(scroll)
                .setPositiveButton(getString(R.string.settings_recalc_save_btn), null)
                .setNegativeButton(getString(R.string.cancel), (d, w) ->
                        BentoUiKit.hideKeyboard(this, layout))
                .setOnCancelListener(d ->
                        BentoUiKit.hideKeyboard(this, layout))
                .create();

        etWaist.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            }
            return false;
        });

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String rawWeight = etWeight.getText().toString().trim();
            if (rawWeight.isEmpty()) {
                String msg = getString(R.string.current_weight_required_error);
                etWeight.setError(msg);
                etWeight.requestFocus();
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                return;
            }
            Float parsedWeight = JestraUtils.parseStrictFloat(rawWeight);
            if (parsedWeight == null || parsedWeight < 30f || parsedWeight > 300f) {
                String msg = getString(R.string.invalid_weight_error);
                etWeight.setError(msg);
                etWeight.requestFocus();
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                return;
            }

            String rawTarget = etTargetWeight.getText().toString().trim();
            if (rawTarget.isEmpty()) {
                String msg = getString(R.string.target_weight_required_error);
                etTargetWeight.setError(msg);
                etTargetWeight.requestFocus();
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                return;
            }
            Float parsedTarget = JestraUtils.parseStrictFloat(rawTarget);
            if (parsedTarget == null || parsedTarget < 30f || parsedTarget > 300f) {
                String msg = getString(R.string.invalid_weight_error);
                etTargetWeight.setError(msg);
                etTargetWeight.requestFocus();
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                return;
            }

            View focusTarget = dialog.getCurrentFocus() != null ? dialog.getCurrentFocus() : layout;
            BentoUiKit.hideKeyboard(this, focusTarget);
            dialog.dismiss();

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
        }));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void showEditGoalsDialog() {
        User userSnapshot = currentUser;
        if (userSnapshot == null) return;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etCal = BentoUiKit.createDialogInput(
                this, getString(R.string.calorie_target_label), InputType.TYPE_CLASS_NUMBER, 5, false);
        etCal.setMaxLines(1);
        etCal.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        etCal.setText(String.valueOf(userSnapshot.dailyCalorieGoal));
        layout.addView(etCal);

        EditText etProt = BentoUiKit.createDialogInput(
                this, getString(R.string.protein_target_label), InputType.TYPE_CLASS_NUMBER, 4, true);
        etProt.setMaxLines(1);
        etProt.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        etProt.setText(String.valueOf(userSnapshot.dailyProteinGoal));
        layout.addView(etProt);

        EditText etWater = BentoUiKit.createDialogInput(
                this, getString(R.string.water_target_label), InputType.TYPE_CLASS_NUMBER, 5, true);
        etWater.setMaxLines(1);
        etWater.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etWater.setText(String.valueOf(userSnapshot.dailyWaterGoalMl));
        layout.addView(etWater);

        scroll.addView(layout);

        AlertDialog dialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.daily_targets_card))
                .setView(scroll)
                .setPositiveButton(getString(R.string.save), null)
                .setNegativeButton(getString(R.string.cancel), (d, w) ->
                        BentoUiKit.hideKeyboard(this, layout))
                .setOnCancelListener(d ->
                        BentoUiKit.hideKeyboard(this, layout))
                .create();

        etWater.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            }
            return false;
        });

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Integer parsedCal = JestraUtils.parseStrictInt(etCal.getText().toString());
            Integer parsedProt = JestraUtils.parseStrictInt(etProt.getText().toString());
            Integer parsedWater = JestraUtils.parseStrictInt(etWater.getText().toString());

            if (parsedCal == null || parsedCal <= 0 || parsedCal > 15000
                    || parsedProt == null || parsedProt <= 0 || parsedProt > 1000
                    || parsedWater == null || parsedWater <= 0 || parsedWater > 15000) {
                Toast.makeText(this, getString(R.string.values_gt_zero_toast), Toast.LENGTH_SHORT).show();
                return;
            }

            View focusTarget = dialog.getCurrentFocus() != null ? dialog.getCurrentFocus() : layout;
            BentoUiKit.hideKeyboard(this, focusTarget);
            dialog.dismiss();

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
        }));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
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
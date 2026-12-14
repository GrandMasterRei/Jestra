package com.example.jestra.ui;

import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteConstraintException;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.util.InsetsUtils;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.util.NutritionCalculator;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Locale;

/**
 * Yeni kullanıcı kaydı, vücut ölçümlerine göre bilimsel günlük makro/su hedefi
 * hesaplama ve profil doğrulama işlemlerini yöneten ekran.
 */
public class RegisterActivity extends AppCompatActivity {

    private static final int MIN_AGE = 10;
    private static final int MAX_AGE = 110;
    private static final float MIN_HEIGHT_CM = 100f;
    private static final float MAX_HEIGHT_CM = 250f;
    private static final float MIN_WEIGHT_KG = 30f;
    private static final float MAX_WEIGHT_KG = 300f;

    private static final String KEY_LAST_UNIT_POS = "state_last_unit_pos";
    private static final String KEY_PLAN_FEEDBACK_TEXT = "state_plan_feedback_text";
    private static final String KEY_PLAN_FEEDBACK_WARNING = "state_plan_feedback_warning";

    private ScrollView svRegister;
    private View cardDailyTargets;

    private EditText etName, etEmail, etPassword;
    private EditText etAge, etHeight, etWeight, etTargetWeight;
    private EditText etCalGoal, etProtGoal, etWaterGoal;
    private Spinner spUnitSystem, spGender, spGoalType, spActivity;
    private TextView tvPlanFeedback;

    private AppDatabase db;
    private SessionManager sessionManager;
    private int lastUnitPos = 0;
    private boolean isPlanFeedbackWarning = false;
    private volatile boolean isRegistering = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        db = AppDatabase.getDatabase(this);
        sessionManager = new SessionManager(this);

        svRegister = findViewById(R.id.svRegister);
        InsetsUtils.applyKeyboardInsets(svRegister);
        cardDailyTargets = findViewById(R.id.cardDailyTargets);

        etName = findViewById(R.id.etRegName);
        etEmail = findViewById(R.id.etRegEmail);
        etPassword = findViewById(R.id.etRegPassword);

        etAge = findViewById(R.id.etRegAge);
        etHeight = findViewById(R.id.etRegHeight);
        etWeight = findViewById(R.id.etRegWeight);
        etTargetWeight = findViewById(R.id.etRegTargetWeight);

        spUnitSystem = findViewById(R.id.spRegUnitSystem);
        spGender = findViewById(R.id.spRegGender);
        spGoalType = findViewById(R.id.spRegGoalType);
        spActivity = findViewById(R.id.spRegActivity);

        etCalGoal = findViewById(R.id.etRegCalorieGoal);
        etProtGoal = findViewById(R.id.etRegProteinGoal);
        etWaterGoal = findViewById(R.id.etRegWaterGoal);
        tvPlanFeedback = findViewById(R.id.tvPlanFeedback);

        if (savedInstanceState != null) {
            lastUnitPos = savedInstanceState.getInt(KEY_LAST_UNIT_POS, 0);
            isPlanFeedbackWarning = savedInstanceState.getBoolean(KEY_PLAN_FEEDBACK_WARNING, false);
            String savedFeedback = savedInstanceState.getString(KEY_PLAN_FEEDBACK_TEXT);
            if (savedFeedback != null && !savedFeedback.isEmpty()) {
                tvPlanFeedback.setText(savedFeedback);
                int colorRes = isPlanFeedbackWarning ? R.color.jestra_danger : R.color.jestra_cyan;
                tvPlanFeedback.setTextColor(ContextCompat.getColor(this, colorRes));
            }
        }

        ArrayAdapter<String> unitAdapter = new ArrayAdapter<>(
                this,
                R.layout.item_spinner_dark,
                new String[]{
                        getString(R.string.unit_metric),
                        getString(R.string.unit_imperial)
                }
        );
        unitAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown_dark);
        spUnitSystem.setAdapter(unitAdapter);

        ArrayAdapter<String> genderAdapter = new ArrayAdapter<>(
                this,
                R.layout.item_spinner_dark,
                new String[]{
                        getString(R.string.gender_male),
                        getString(R.string.gender_female)
                }
        );
        genderAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown_dark);
        spGender.setAdapter(genderAdapter);

        ArrayAdapter<String> goalAdapter = new ArrayAdapter<>(
                this,
                R.layout.item_spinner_dark,
                new String[]{
                        getString(R.string.goal_lose),
                        getString(R.string.goal_maintain),
                        getString(R.string.goal_gain)
                }
        );
        goalAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown_dark);
        spGoalType.setAdapter(goalAdapter);
        spGoalType.setSelection(1);

        ArrayAdapter<String> activityAdapter = new ArrayAdapter<>(
                this,
                R.layout.item_spinner_dark,
                new String[]{
                        getString(R.string.act_sedentary),
                        getString(R.string.act_light),
                        getString(R.string.act_moderate),
                        getString(R.string.act_very)
                }
        );
        activityAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown_dark);
        spActivity.setAdapter(activityAdapter);
        spActivity.setSelection(1);

        spUnitSystem.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                boolean isImperial = (pos == 1);
                etHeight.setHint(getString(isImperial ? R.string.height_in_hint : R.string.height_cm_hint));
                etWeight.setHint(getString(isImperial ? R.string.weight_lbs_hint : R.string.weight_kg_hint));
                etTargetWeight.setHint(getString(isImperial ? R.string.target_lbs_hint : R.string.target_kg_hint));

                if (pos != lastUnitPos) {
                    convertExistingInputs(isImperial);
                    lastUnitPos = pos;
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        spGoalType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == 1 && !etWeight.getText().toString().trim().isEmpty()
                        && etTargetWeight.getText().toString().trim().isEmpty()) {
                    etTargetWeight.setText(etWeight.getText().toString().trim());
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        findViewById(R.id.btnCalculatePlan).setOnClickListener(v -> runScientificCalculation());
        findViewById(R.id.btnRegister).setOnClickListener(v -> attemptRegister());
        findViewById(R.id.tvBackToLogin).setOnClickListener(v -> finish());
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_LAST_UNIT_POS, lastUnitPos);
        CharSequence feedback = tvPlanFeedback != null ? tvPlanFeedback.getText() : null;
        if (feedback != null && feedback.length() > 0) {
            outState.putString(KEY_PLAN_FEEDBACK_TEXT, feedback.toString());
        }
        outState.putBoolean(KEY_PLAN_FEEDBACK_WARNING, isPlanFeedbackWarning);
    }

    private void convertExistingInputs(boolean toImperial) {
        String hStr = etHeight.getText().toString().trim();
        if (!hStr.isEmpty()) {
            float h = JestraUtils.parseFloatOr(hStr, 0f);
            if (h > 0f) {
                float converted = toImperial ? (h / 2.54f) : (h * 2.54f);
                etHeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
        String wStr = etWeight.getText().toString().trim();
        if (!wStr.isEmpty()) {
            float w = JestraUtils.parseFloatOr(wStr, 0f);
            if (w > 0f) {
                float converted = toImperial ? (w / 0.45359237f) : (w * 0.45359237f);
                etWeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
        String twStr = etTargetWeight.getText().toString().trim();
        if (!twStr.isEmpty()) {
            float tw = JestraUtils.parseFloatOr(twStr, 0f);
            if (tw > 0f) {
                float converted = toImperial ? (tw / 0.45359237f) : (tw * 0.45359237f);
                etTargetWeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
    }

    private float getMetricHeightCm() {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        float raw = JestraUtils.parseFloatOr(etHeight.getText().toString(), isImperial ? 69f : 175f);
        return isImperial ? raw * 2.54f : raw;
    }

    private float getMetricWeightKg() {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        float raw = JestraUtils.parseFloatOr(etWeight.getText().toString(), isImperial ? 154f : 70f);
        return isImperial ? raw * 0.45359237f : raw;
    }

    private float getMetricTargetWeightKg(float currentKg) {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        String rawStr = etTargetWeight.getText().toString().trim();
        if (rawStr.isEmpty()) {
            return currentKg;
        }
        float raw = JestraUtils.parseFloatOr(rawStr, isImperial ? (currentKg / 0.45359237f) : currentKg);
        return isImperial ? raw * 0.45359237f : raw;
    }

    private NutritionCalculator.PlanResult buildCurrentReference() {
        String gender = spGender.getSelectedItemPosition() == 1 ? "FEMALE" : "MALE";
        int age = JestraUtils.parseIntOr(etAge.getText().toString(), 25);
        int heightCm = Math.round(getMetricHeightCm());
        float weightKg = getMetricWeightKg();
        float targetKg = getMetricTargetWeightKg(weightKg);

        String goal = "MAINTAIN";
        int goalIdx = spGoalType.getSelectedItemPosition();

        if (targetKg <= weightKg - 0.5f) {
            goal = "LOSE";
            if (goalIdx != 0) spGoalType.setSelection(0);
        } else if (targetKg >= weightKg + 0.5f) {
            goal = "GAIN";
            if (goalIdx != 2) spGoalType.setSelection(2);
        } else if (goalIdx == 0) {
            goal = "LOSE";
        } else if (goalIdx == 2) {
            goal = "GAIN";
        }

        return NutritionCalculator.calculate(
                this,
                gender,
                age,
                heightCm,
                weightKg,
                targetKg,
                spActivity.getSelectedItemPosition(),
                goal
        );
    }

    private void runScientificCalculation() {
        Integer ageInput = JestraUtils.parseStrictInt(etAge.getText().toString());
        if (ageInput == null || ageInput < MIN_AGE || ageInput > MAX_AGE) {
            etAge.setError(getString(R.string.invalid_age_error));
            etAge.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_age_error), Toast.LENGTH_SHORT).show();
            return;
        }

        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;

        Float heightInput = JestraUtils.parseStrictFloat(etHeight.getText().toString());
        float heightCmValue = heightInput == null ? -1f
                : (isImperial ? heightInput * 2.54f : heightInput);
        if (heightInput == null || heightCmValue < MIN_HEIGHT_CM || heightCmValue > MAX_HEIGHT_CM) {
            etHeight.setError(getString(R.string.invalid_height_error));
            etHeight.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_height_error), Toast.LENGTH_SHORT).show();
            return;
        }

        Float weightInput = JestraUtils.parseStrictFloat(etWeight.getText().toString());
        float weightKgValue = weightInput == null ? -1f
                : (isImperial ? weightInput * 0.45359237f : weightInput);
        if (weightInput == null || weightKgValue < MIN_WEIGHT_KG || weightKgValue > MAX_WEIGHT_KG) {
            etWeight.setError(getString(R.string.invalid_weight_error));
            etWeight.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
            return;
        }

        String rawTargetStr = etTargetWeight.getText().toString().trim();
        if (!rawTargetStr.isEmpty()) {
            Float targetInput = JestraUtils.parseStrictFloat(rawTargetStr);
            float targetKgValue = targetInput == null ? -1f
                    : (isImperial ? targetInput * 0.45359237f : targetInput);
            if (targetInput == null || targetKgValue < MIN_WEIGHT_KG || targetKgValue > MAX_WEIGHT_KG) {
                etTargetWeight.setError(getString(R.string.invalid_weight_error));
                etTargetWeight.requestFocus();
                Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
                return;
            }
        }

        NutritionCalculator.PlanResult res = buildCurrentReference();

        etCalGoal.setError(null);
        etProtGoal.setError(null);
        etWaterGoal.setError(null);
        etCalGoal.setText(String.valueOf(res.recommendedCalories));
        etProtGoal.setText(String.valueOf(res.recommendedProtein));
        etWaterGoal.setText(String.valueOf(res.recommendedWaterMl));

        isPlanFeedbackWarning = res.isWarning;
        tvPlanFeedback.setText(res.statusMessage);
        int colorRes = res.isWarning ? R.color.jestra_danger : R.color.jestra_cyan;
        tvPlanFeedback.setTextColor(ContextCompat.getColor(this, colorRes));

        hideKeyboard();
        if (svRegister != null && cardDailyTargets != null) {
            svRegister.post(() -> svRegister.smoothScrollTo(0, cardDailyTargets.getTop()));
        }
    }

    private void attemptRegister() {
        if (isRegistering) return;

        String name = etName.getText().toString().trim();
        String email = etEmail.getText().toString().trim().toLowerCase(Locale.ROOT);
        String password = etPassword.getText().toString();

        if (name.isEmpty()) {
            etName.setError(getString(R.string.name_required_error));
            etName.requestFocus();
            Toast.makeText(this, getString(R.string.name_required_error), Toast.LENGTH_SHORT).show();
            return;
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError(getString(R.string.invalid_email_error));
            etEmail.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_email_error), Toast.LENGTH_SHORT).show();
            return;
        }
        if (password.length() < 4) {
            etPassword.setError(getString(R.string.short_password_error));
            etPassword.requestFocus();
            Toast.makeText(this, getString(R.string.short_password_error), Toast.LENGTH_SHORT).show();
            return;
        }

        Integer ageInput = JestraUtils.parseStrictInt(etAge.getText().toString());
        if (ageInput == null || ageInput < MIN_AGE || ageInput > MAX_AGE) {
            etAge.setError(getString(R.string.invalid_age_error));
            etAge.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_age_error), Toast.LENGTH_SHORT).show();
            return;
        }
        final int age = ageInput;

        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;

        Float heightInput = JestraUtils.parseStrictFloat(etHeight.getText().toString());
        float heightCmValue = heightInput == null ? -1f
                : (isImperial ? heightInput * 2.54f : heightInput);
        if (heightInput == null || heightCmValue < MIN_HEIGHT_CM || heightCmValue > MAX_HEIGHT_CM) {
            etHeight.setError(getString(R.string.invalid_height_error));
            etHeight.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_height_error), Toast.LENGTH_SHORT).show();
            return;
        }
        final int heightCm = Math.round(heightCmValue);

        Float weightInput = JestraUtils.parseStrictFloat(etWeight.getText().toString());
        float weightKgValue = weightInput == null ? -1f
                : (isImperial ? weightInput * 0.45359237f : weightInput);
        if (weightInput == null || weightKgValue < MIN_WEIGHT_KG || weightKgValue > MAX_WEIGHT_KG) {
            etWeight.setError(getString(R.string.invalid_weight_error));
            etWeight.requestFocus();
            Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
            return;
        }
        final float weightKg = weightKgValue;

        String rawTargetStr = etTargetWeight.getText().toString().trim();
        float targetKg;
        if (rawTargetStr.isEmpty()) {
            targetKg = weightKg;
        } else {
            Float targetInput = JestraUtils.parseStrictFloat(rawTargetStr);
            float parsedTargetKg = targetInput == null ? -1f
                    : (isImperial ? targetInput * 0.45359237f : targetInput);
            if (targetInput == null || parsedTargetKg < MIN_WEIGHT_KG || parsedTargetKg > MAX_WEIGHT_KG) {
                etTargetWeight.setError(getString(R.string.invalid_weight_error));
                etTargetWeight.requestFocus();
                Toast.makeText(this, getString(R.string.invalid_weight_error), Toast.LENGTH_SHORT).show();
                return;
            }
            targetKg = parsedTargetKg;
        }

        String gender = spGender.getSelectedItemPosition() == 1 ? "FEMALE" : "MALE";
        String goal = spGoalType.getSelectedItemPosition() == 0
                ? "LOSE"
                : (spGoalType.getSelectedItemPosition() == 2 ? "GAIN" : "MAINTAIN");

        NutritionCalculator.PlanResult ref = buildCurrentReference();

        String rawCalStr = etCalGoal.getText().toString().trim();
        Integer parsedCal = rawCalStr.isEmpty() ? ref.recommendedCalories : JestraUtils.parseStrictInt(rawCalStr);
        if (parsedCal == null || parsedCal < 800 || parsedCal > 15000) {
            etCalGoal.setError(getString(R.string.min_cal_water_toast));
            etCalGoal.requestFocus();
            Toast.makeText(this, getString(R.string.min_cal_water_toast), Toast.LENGTH_SHORT).show();
            return;
        }

        String rawProtStr = etProtGoal.getText().toString().trim();
        Integer parsedProt = rawProtStr.isEmpty() ? ref.recommendedProtein : JestraUtils.parseStrictInt(rawProtStr);
        if (parsedProt == null || parsedProt <= 0 || parsedProt > 1000) {
            etProtGoal.setError(getString(R.string.values_gt_zero_toast));
            etProtGoal.requestFocus();
            Toast.makeText(this, getString(R.string.values_gt_zero_toast), Toast.LENGTH_SHORT).show();
            return;
        }

        String rawWaterStr = etWaterGoal.getText().toString().trim();
        Integer parsedWater = rawWaterStr.isEmpty() ? ref.recommendedWaterMl : JestraUtils.parseStrictInt(rawWaterStr);
        if (parsedWater == null || parsedWater < 500 || parsedWater > 15000) {
            etWaterGoal.setError(getString(R.string.min_cal_water_toast));
            etWaterGoal.requestFocus();
            Toast.makeText(this, getString(R.string.min_cal_water_toast), Toast.LENGTH_SHORT).show();
            return;
        }

        final int finalCal = parsedCal;
        final int finalProt = parsedProt;
        final int finalWater = parsedWater;

        NutritionCalculator.CustomEvalResult eval =
                NutritionCalculator.evaluateCustomPlan(this, ref, weightKg, finalCal, finalWater);
        isPlanFeedbackWarning = eval.isWarning;
        tvPlanFeedback.setText(eval.message);
        tvPlanFeedback.setTextColor(ContextCompat.getColor(
                this, eval.isWarning ? R.color.jestra_danger : R.color.jestra_cyan));

        isRegistering = true;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                User existing = db.appDao().getUserByEmail(email);
                if (existing != null) {
                    isRegistering = false;
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        etEmail.setError(getString(R.string.email_exists_error));
                        etEmail.requestFocus();
                    });
                    return;
                }

                User newUser = new User(name, email, password,
                        finalCal, finalProt, finalWater);
                newUser.gender = gender;
                newUser.age = age;
                newUser.heightCm = heightCm;
                newUser.weightKg = Math.round(weightKg * 10f) / 10f;
                newUser.targetWeightKg = Math.round(targetKg * 10f) / 10f;
                newUser.goalType = goal;

                long newId;
                try {
                    newId = db.appDao().insertUser(newUser);
                } catch (SQLiteConstraintException e) {
                    isRegistering = false;
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        etEmail.setError(getString(R.string.email_exists_error));
                        etEmail.requestFocus();
                    });
                    return;
                }

                if (newId == -1L) {
                    isRegistering = false;
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(this, getString(R.string.register_failed_error),
                                Toast.LENGTH_LONG).show();
                    });
                    return;
                }

                AppDatabase.seedDefaultUserData(db, (int) newId);

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    sessionManager.createLoginSession((int) newId, name, email);
                    JestraWidgetProvider.refreshAllWidgets(this);

                    Intent intent = new Intent(this, MainActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                });
            } catch (Exception e) {
                isRegistering = false;
                throw e;
            }
        });
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }
}
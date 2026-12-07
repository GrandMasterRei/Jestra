package com.example.jestra.ui;

import android.content.Context;
import android.content.Intent;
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

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.util.NutritionCalculator;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Locale;

public class RegisterActivity extends AppCompatActivity {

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        db = AppDatabase.getDatabase(this);
        sessionManager = new SessionManager(this);

        svRegister = findViewById(R.id.svRegister);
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

        spUnitSystem.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        getString(R.string.unit_metric),
                        getString(R.string.unit_imperial)
                }
        ));

        spGender.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        getString(R.string.gender_male),
                        getString(R.string.gender_female)
                }
        ));

        spGoalType.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        getString(R.string.goal_lose),
                        getString(R.string.goal_maintain),
                        getString(R.string.goal_gain)
                }
        ));
        spGoalType.setSelection(1);

        spActivity.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        getString(R.string.act_sedentary),
                        getString(R.string.act_light),
                        getString(R.string.act_moderate),
                        getString(R.string.act_very)
                }
        ));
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

    private void convertExistingInputs(boolean toImperial) {
        String hStr = etHeight.getText().toString().trim();
        if (!hStr.isEmpty()) {
            float h = parseFloatOr(hStr, 0f);
            if (h > 0f) {
                float converted = toImperial ? (h / 2.54f) : (h * 2.54f);
                etHeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
        String wStr = etWeight.getText().toString().trim();
        if (!wStr.isEmpty()) {
            float w = parseFloatOr(wStr, 0f);
            if (w > 0f) {
                float converted = toImperial ? (w / 0.45359237f) : (w * 0.45359237f);
                etWeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
        String twStr = etTargetWeight.getText().toString().trim();
        if (!twStr.isEmpty()) {
            float tw = parseFloatOr(twStr, 0f);
            if (tw > 0f) {
                float converted = toImperial ? (tw / 0.45359237f) : (tw * 0.45359237f);
                etTargetWeight.setText(String.format(Locale.US, "%.1f", converted));
            }
        }
    }

    private float getMetricHeightCm() {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        float raw = parseFloatOr(etHeight.getText().toString(), isImperial ? 69f : 175f);
        return isImperial ? raw * 2.54f : raw;
    }

    private float getMetricWeightKg() {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        float raw = parseFloatOr(etWeight.getText().toString(), isImperial ? 154f : 70f);
        return isImperial ? raw * 0.45359237f : raw;
    }

    private float getMetricTargetWeightKg(float currentKg) {
        boolean isImperial = spUnitSystem.getSelectedItemPosition() == 1;
        String rawStr = etTargetWeight.getText().toString().trim();
        if (rawStr.isEmpty()) {
            return currentKg;
        }
        float raw = parseFloatOr(rawStr, isImperial ? (currentKg / 0.45359237f) : currentKg);
        return isImperial ? raw * 0.45359237f : raw;
    }

    private NutritionCalculator.PlanResult buildCurrentReference() {
        String gender = spGender.getSelectedItemPosition() == 1 ? "FEMALE" : "MALE";
        int age = parseIntOr(etAge.getText().toString(), 25);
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
        int age = parseIntOr(etAge.getText().toString(), 0);
        float heightRaw = parseFloatOr(etHeight.getText().toString(), 0f);
        float weightRaw = parseFloatOr(etWeight.getText().toString(), 0f);

        if (age < 10 || age > 110) {
            etAge.setError(getString(R.string.age_label));
            etAge.requestFocus();
            return;
        }
        if (heightRaw <= 0f) {
            etHeight.setError(etHeight.getHint());
            etHeight.requestFocus();
            return;
        }
        if (weightRaw <= 0f) {
            etWeight.setError(etWeight.getHint());
            etWeight.requestFocus();
            return;
        }

        NutritionCalculator.PlanResult res = buildCurrentReference();

        etCalGoal.setText(String.valueOf(res.recommendedCalories));
        etProtGoal.setText(String.valueOf(res.recommendedProtein));
        etWaterGoal.setText(String.valueOf(res.recommendedWaterMl));

        tvPlanFeedback.setText(res.statusMessage);
        int colorRes = res.isWarning ? R.color.jestra_danger : R.color.jestra_cyan;
        tvPlanFeedback.setTextColor(ContextCompat.getColor(this, colorRes));

        hideKeyboard();
        if (svRegister != null && cardDailyTargets != null) {
            svRegister.post(() -> svRegister.smoothScrollTo(0, cardDailyTargets.getTop()));
        }
    }

    private void attemptRegister() {
        String name = etName.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString().trim();

        if (name.isEmpty()) {
            etName.setError(getString(R.string.name_required_error));
            etName.requestFocus();
            return;
        }

        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError(getString(R.string.invalid_email_error));
            etEmail.requestFocus();
            return;
        }

        if (password.length() < 4) {
            etPassword.setError(getString(R.string.short_password_error));
            etPassword.requestFocus();
            return;
        }

        NutritionCalculator.PlanResult ref = buildCurrentReference();

        int finalCal = parseIntOr(etCalGoal.getText().toString(), ref.recommendedCalories);
        int finalProt = parseIntOr(etProtGoal.getText().toString(), ref.recommendedProtein);
        int finalWater = parseIntOr(etWaterGoal.getText().toString(), ref.recommendedWaterMl);

        if (finalCal < 800 || finalWater < 500) {
            Toast.makeText(this, getString(R.string.min_cal_water_toast), Toast.LENGTH_SHORT).show();
            return;
        }

        float weightKg = getMetricWeightKg();
        float targetKg = getMetricTargetWeightKg(weightKg);
        int heightCm = Math.round(getMetricHeightCm());
        int age = parseIntOr(etAge.getText().toString(), 25);
        String gender = spGender.getSelectedItemPosition() == 1 ? "FEMALE" : "MALE";
        String goal = spGoalType.getSelectedItemPosition() == 0
                ? "LOSE"
                : (spGoalType.getSelectedItemPosition() == 2 ? "GAIN" : "MAINTAIN");

        boolean hasCustomBodyMetrics = !etWeight.getText().toString().trim().isEmpty();
        if (hasCustomBodyMetrics) {
            NutritionCalculator.CustomEvalResult eval =
                    NutritionCalculator.evaluateCustomPlan(this, ref, weightKg, finalCal, finalWater);
            tvPlanFeedback.setText(eval.message);
            tvPlanFeedback.setTextColor(ContextCompat.getColor(
                    this, eval.isWarning ? R.color.jestra_danger : R.color.jestra_cyan));
        }

        AppDatabase.databaseWriteExecutor.execute(() -> {
            User existing = db.appDao().getUserByEmail(email);
            if (existing != null) {
                runOnUiThread(() -> {
                    etEmail.setError(getString(R.string.email_exists_error));
                    etEmail.requestFocus();
                });
                return;
            }

            User newUser = new User(name, email, password, finalCal, finalProt, finalWater);
            newUser.gender = gender;
            newUser.age = age;
            newUser.heightCm = heightCm;
            newUser.weightKg = Math.round(weightKg * 10f) / 10f;
            newUser.targetWeightKg = Math.round(targetKg * 10f) / 10f;
            newUser.goalType = goal;

            long newId = db.appDao().insertUser(newUser);
            AppDatabase.seedDefaultUserData(db.appDao(), (int) newId);

            runOnUiThread(() -> {
                sessionManager.createLoginSession((int) newId, name, email);
                JestraWidgetProvider.refreshAllWidgets(RegisterActivity.this);

                Intent intent = new Intent(RegisterActivity.this, MainActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            });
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

    private int parseIntOr(String s, int fallback) {
        try {
            String t = s.trim();
            return t.isEmpty() ? fallback : Integer.parseInt(t);
        } catch (Exception e) {
            return fallback;
        }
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
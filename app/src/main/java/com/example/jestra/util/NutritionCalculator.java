package com.example.jestra.util;

import android.content.Context;

import com.example.jestra.R;

public class NutritionCalculator {

    public static class PlanResult {
        public final int bmr;
        public final int tdee;
        public final int recommendedCalories;
        public final int recommendedProtein;
        public final int recommendedWaterMl;
        public final int estimatedWeeks;
        public final float targetBmi;
        public final String statusMessage;
        public final boolean isWarning;

        public PlanResult(int bmr, int tdee, int recommendedCalories, int recommendedProtein,
                          int recommendedWaterMl, int estimatedWeeks, float targetBmi,
                          String statusMessage, boolean isWarning) {
            this.bmr = bmr;
            this.tdee = tdee;
            this.recommendedCalories = recommendedCalories;
            this.recommendedProtein = recommendedProtein;
            this.recommendedWaterMl = recommendedWaterMl;
            this.estimatedWeeks = estimatedWeeks;
            this.targetBmi = targetBmi;
            this.statusMessage = statusMessage;
            this.isWarning = isWarning;
        }
    }

    public static PlanResult calculate(Context context, String gender, int age, int heightCm,
                                       float weightKg, float targetWeightKg,
                                       int activityIndex, String goalType) {

        if (age <= 0 || age > 130) {
            throw new IllegalArgumentException("age geçersiz: " + age);
        }
        if (heightCm <= 0) {
            throw new IllegalArgumentException("heightCm pozitif olmalı: " + heightCm);
        }
        if (Float.isNaN(weightKg) || Float.isInfinite(weightKg) || weightKg <= 0f) {
            throw new IllegalArgumentException("weightKg geçersiz: " + weightKg);
        }
        if (Float.isNaN(targetWeightKg) || Float.isInfinite(targetWeightKg) || targetWeightKg <= 0f) {
            throw new IllegalArgumentException("targetWeightKg geçersiz: " + targetWeightKg);
        }

        double base = (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * age);
        double bmrDouble = "FEMALE".equals(gender) ? (base - 161.0) : (base + 5.0);
        int bmr = Math.max(1000, (int) Math.round(bmrDouble));

        int safeActivity = Math.max(0, Math.min(3, activityIndex));
        double multiplier = 1.375;
        if (safeActivity == 0) multiplier = 1.2;
        else if (safeActivity == 2) multiplier = 1.55;
        else if (safeActivity == 3) multiplier = 1.725;

        int tdee = (int) Math.round(bmr * multiplier);

        float diffKg = targetWeightKg - weightKg;
        float absDiff = Math.abs(diffKg);

        String effectiveGoal = goalType;
        if (absDiff < 0.5f) effectiveGoal = "MAINTAIN";
        else if (diffKg <= -0.5f) effectiveGoal = "LOSE";
        else if (diffKg >= 0.5f) effectiveGoal = "GAIN";

        boolean goalDirectionAligned = goalType != null
                && !goalType.isEmpty()
                && !goalType.equals(effectiveGoal);

        int dailyDelta = 0;
        double proteinPerKg = 1.6;

        if ("LOSE".equals(effectiveGoal)) {
            if (absDiff <= 2.5f) dailyDelta = -250;
            else if (absDiff <= 6.0f) dailyDelta = -450;
            else dailyDelta = -550;
            proteinPerKg = 1.8;
        } else if ("GAIN".equals(effectiveGoal)) {
            if (absDiff <= 2.5f) dailyDelta = 250;
            else if (absDiff <= 6.0f) dailyDelta = 350;
            else dailyDelta = 450;
            proteinPerKg = 1.8;
        }

        int targetCal = Math.max(bmr, tdee + dailyDelta);
        int actualDailyOffset = Math.abs(targetCal - tdee);

        int estimatedWeeks = 0;
        if (absDiff >= 0.5f && actualDailyOffset > 0) {
            float totalKcalNeeded = absDiff * 7700f;
            estimatedWeeks = Math.max(1, Math.round(totalKcalNeeded / (actualDailyOffset * 7f)));
        }

        int targetProtein = Math.max(50, (int) Math.round(weightKg * proteinPerKg));
        int targetWater = Math.max(1500, Math.round((weightKg * 35f) / 50f) * 50);

        float heightM = Math.max(1.2f, heightCm / 100f);
        float targetBmi = targetWeightKg / (heightM * heightM);

        String message;
        boolean warning = false;

        if (targetBmi < 18.5f) {
            warning = true;
            message = context.getString(R.string.calc_bmi_low_warning, targetBmi);
        } else if (targetBmi > 27.5f && diffKg > 0.5f) {
            warning = true;
            message = context.getString(R.string.calc_bmi_high_warning, targetBmi);
        } else if (estimatedWeeks > 0) {
            int resId = diffKg < 0 ? R.string.calc_weeks_lose : R.string.calc_weeks_gain;
            message = context.getString(resId, absDiff, estimatedWeeks, bmr);
        } else {
            message = context.getString(R.string.calc_maintain_msg, bmr);
        }

        if (goalDirectionAligned) {
            message = message + "\n" + context.getString(R.string.warn_goal_weight_mismatch, targetWeightKg);
        }

        return new PlanResult(bmr, tdee, targetCal, targetProtein, targetWater,
                estimatedWeeks, targetBmi, message, warning);
    }

    public static class CustomEvalResult {
        public final String message;
        public final boolean isWarning;

        public CustomEvalResult(String message, boolean isWarning) {
            this.message = message;
            this.isWarning = isWarning;
        }
    }

    public static CustomEvalResult evaluateCustomPlan(Context context, PlanResult ref,
                                                      float weightKg, int customCal, int customWater) {
        if (customCal < ref.bmr) {
            return new CustomEvalResult(context.getString(R.string.warn_cal_below_bmr, ref.bmr), true);
        }
        if (customCal > ref.tdee + 750) {
            return new CustomEvalResult(context.getString(R.string.warn_cal_too_high, ref.tdee), true);
        }
        float safeWeight = Math.max(30f, weightKg);
        int minSafeWater = Math.round(safeWeight * 25f);
        int maxSafeWater = Math.round(safeWeight * 65f);
        if (customWater < minSafeWater) {
            return new CustomEvalResult(context.getString(R.string.warn_water_low, ref.recommendedWaterMl), true);
        }
        if (customWater > maxSafeWater) {
            return new CustomEvalResult(context.getString(R.string.warn_water_high, ref.recommendedWaterMl), true);
        }
        return new CustomEvalResult(ref.statusMessage, ref.isWarning);
    }
}
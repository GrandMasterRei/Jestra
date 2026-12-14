package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.util.NutritionCalculator;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NutritionCalculatorTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
    }

    @Test
    public void calculate_maleMaintainPlan_computesAccurateBmrTdeeAndMacros() {
        // BMR = (10 * 80) + (6.25 * 180) - (5 * 25) + 5 = 1805
        // TDEE (activityIndex=2 -> 1.55) = round(1805 * 1.55) = 2798
        NutritionCalculator.PlanResult result = NutritionCalculator.calculate(
                context, "MALE", 25, 180, 80f, 80f, 2, "MAINTAIN"
        );

        assertNotNull(result);
        assertEquals(1805, result.bmr);
        assertEquals(2798, result.tdee);
        assertEquals(2798, result.recommendedCalories);
        assertEquals(128, result.recommendedProtein);
        assertEquals(2800, result.recommendedWaterMl);
        assertEquals(0, result.estimatedWeeks);
        assertEquals(24.69f, result.targetBmi, 0.05f);
        assertFalse(result.isWarning);
        assertNotNull(result.statusMessage);
        assertFalse(result.statusMessage.isEmpty());
    }

    @Test
    public void calculate_femaleLosePlan_clampsCaloriesAtBmrAndEstimatesWeeks() {
        // BMR = (10 * 60) + (6.25 * 165) - (5 * 30) - 161 = 1320.25 -> 1320
        // TDEE (activityIndex=0 -> 1.2) = round(1320 * 1.2) = 1584
        // 5 kg fark -> -450 kcal delta -> 1134 kcal BMR altında kaldığı için 1320'ye sabitlenir
        NutritionCalculator.PlanResult result = NutritionCalculator.calculate(
                context, "FEMALE", 30, 165, 60f, 55f, 0, "LOSE"
        );

        assertEquals(1320, result.bmr);
        assertEquals(1584, result.tdee);
        assertEquals(1320, result.recommendedCalories);
        assertEquals(108, result.recommendedProtein);
        assertEquals(2100, result.recommendedWaterMl);
        assertEquals(21, result.estimatedWeeks);
        assertFalse(result.isWarning);
    }

    @Test
    public void calculate_gainPlanAndActivityBounds_clampsActivityAndAddsSurplus() {
        // activityIndex=99 -> güvenli üst sınır 3'e (1.725) sabitlenir
        // diffKg = +8.0 kg (> 6.0) -> +450 kcal fazla
        NutritionCalculator.PlanResult result = NutritionCalculator.calculate(
                context, "MALE", 22, 175, 70f, 78f, 99, "GAIN"
        );

        assertEquals(1689, result.bmr);
        assertEquals(2914, result.tdee);
        assertEquals(3364, result.recommendedCalories);
        assertEquals(126, result.recommendedProtein);
        assertTrue(result.estimatedWeeks > 0);
        assertFalse(result.isWarning);
    }

    @Test
    public void calculate_extremeTargetBmiAndGoalMismatch_triggersWarnings() {
        // Düşük hedef BKİ (< 18.5) uyarısı
        NutritionCalculator.PlanResult lowBmi = NutritionCalculator.calculate(
                context, "FEMALE", 24, 180, 62f, 52f, 1, "LOSE"
        );
        assertTrue(lowBmi.targetBmi < 18.5f);
        assertTrue(lowBmi.isWarning);

        // Yüksek hedef BKİ (> 27.5 ve kilo alma hedefi) uyarısı
        NutritionCalculator.PlanResult highBmi = NutritionCalculator.calculate(
                context, "MALE", 28, 170, 82f, 90f, 1, "GAIN"
        );
        assertTrue(highBmi.targetBmi > 27.5f);
        assertTrue(highBmi.isWarning);

        // Hedef kilo düşüş yönündeyken goalType="GAIN" verilirse ek uyumsuzluk satırı eklenir
        NutritionCalculator.PlanResult mismatch = NutritionCalculator.calculate(
                context, "MALE", 26, 178, 80f, 74f, 1, "GAIN"
        );
        assertTrue(mismatch.statusMessage.contains("\n"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_invalidAge_throwsIllegalArgumentException() {
        NutritionCalculator.calculate(context, "MALE", 0, 175, 70f, 70f, 1, "MAINTAIN");
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_invalidHeight_throwsIllegalArgumentException() {
        NutritionCalculator.calculate(context, "MALE", 25, -175, 70f, 70f, 1, "MAINTAIN");
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_invalidWeight_throwsIllegalArgumentException() {
        NutritionCalculator.calculate(context, "MALE", 25, 175, Float.NaN, 70f, 1, "MAINTAIN");
    }

    @Test
    public void evaluateCustomPlan_validatesCalorieAndWaterBoundaries() {
        NutritionCalculator.PlanResult ref = NutritionCalculator.calculate(
                context, "MALE", 25, 180, 80f, 80f, 1, "MAINTAIN"
        );

        // BMR altı kalori uyarısı
        NutritionCalculator.CustomEvalResult lowCal =
                NutritionCalculator.evaluateCustomPlan(context, ref, 80f, ref.bmr - 100, 2500);
        assertTrue(lowCal.isWarning);

        // TDEE + 750 üstü kalori uyarısı
        NutritionCalculator.CustomEvalResult highCal =
                NutritionCalculator.evaluateCustomPlan(context, ref, 80f, ref.tdee + 800, 2500);
        assertTrue(highCal.isWarning);

        // Düşük su uyarısı (< 80 * 25 = 2000 ml)
        NutritionCalculator.CustomEvalResult lowWater =
                NutritionCalculator.evaluateCustomPlan(context, ref, 80f, ref.recommendedCalories, 1200);
        assertTrue(lowWater.isWarning);

        // Aşırı su uyarısı (> 80 * 65 = 5200 ml)
        NutritionCalculator.CustomEvalResult highWater =
                NutritionCalculator.evaluateCustomPlan(context, ref, 80f, ref.recommendedCalories, 6000);
        assertTrue(highWater.isWarning);

        // Güvenli aralıktaki özel plan uyarısız onaylanır
        NutritionCalculator.CustomEvalResult safePlan =
                NutritionCalculator.evaluateCustomPlan(context, ref, 80f, ref.recommendedCalories, 2600);
        assertFalse(safePlan.isWarning);
        assertEquals(ref.statusMessage, safePlan.message);
    }
}
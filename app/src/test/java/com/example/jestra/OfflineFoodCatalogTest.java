package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.network.FoodCatalogHelper;
import com.example.jestra.network.GlobalFoodRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OfflineFoodCatalogTest {

    private Context context;
    private Locale originalLocale;

    @Before
    public void setUp() {
        originalLocale = Locale.getDefault();
        context = ApplicationProvider.getApplicationContext();
        FoodCatalogHelper.getInstance(context);
    }

    @After
    public void tearDown() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void instantSearch_worksForBothTurkishAndEnglishQueries() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        List<GlobalFoodRepository.FoodMatch> trChicken =
                GlobalFoodRepository.queryCacheInstant(context, "izgara tavuk", 5);
        assertFalse(trChicken.isEmpty());
        assertTrue(trChicken.get(0).displayName.contains("Tavuk"));

        List<GlobalFoodRepository.FoodMatch> etiCin =
                GlobalFoodRepository.queryCacheInstant(context, "eti cin", 5);
        assertFalse(etiCin.isEmpty());
        assertTrue(etiCin.get(0).displayName.contains("Eti Cin"));

        Locale.setDefault(Locale.US);
        List<GlobalFoodRepository.FoodMatch> enChicken =
                GlobalFoodRepository.queryCacheInstant(context, "chicken breast", 5);
        assertFalse(enChicken.isEmpty());
        assertTrue(enChicken.get(0).displayName.contains("Chicken Breast"));
    }

    @Test
    public void barcodeLookup_returnsEmbeddedCatalogProductWithLocalizedName() {
        Locale.setDefault(Locale.US);
        GlobalFoodRepository.FoodMatch enMatch =
                GlobalFoodRepository.lookupBarcodeSync(context, "2000000025175");
        assertNotNull(enMatch);
        assertEquals("Rolled Oats", enMatch.displayName);
        assertEquals(379, enMatch.kcalPer100);

        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        GlobalFoodRepository.FoodMatch trMatch =
                GlobalFoodRepository.lookupBarcodeSync(context, "2000000025175");
        assertNotNull(trMatch);
        assertEquals("Yulaf Ezmesi", trMatch.displayName);
    }

    @Test
    public void turkishKitchenUnitsAndCounts_calculateAccurately() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));

        // 2 yumurta -> 2 * 55g = 110g -> 143 * 1.1 = 157 kcal
        List<GlobalFoodRepository.FoodMatch> eggs =
                GlobalFoodRepository.queryCacheInstant(context, "2 yumurta", 3);
        assertFalse(eggs.isEmpty());
        assertEquals(157, eggs.get(0).calculatedCalories);

        // 10 badem -> 10 * 1.2g = 12g -> 579 * 0.12 = 69 kcal
        List<GlobalFoodRepository.FoodMatch> almonds =
                GlobalFoodRepository.queryCacheInstant(context, "10 badem", 3);
        assertFalse(almonds.isEmpty());
        assertEquals(69, almonds.get(0).calculatedCalories);

        // 1 kepçe mercimek çorbası -> 150ml -> 68 * 1.5 = 102 kcal
        List<GlobalFoodRepository.FoodMatch> soup =
                GlobalFoodRepository.queryCacheInstant(context, "1 kepçe mercimek çorbası", 3);
        assertFalse(soup.isEmpty());
        assertEquals(102, soup.get(0).calculatedCalories);

        // İngilizce dilim testi: 2 slices whole wheat bread -> 60g -> 148 kcal
        Locale.setDefault(Locale.US);
        List<GlobalFoodRepository.FoodMatch> bread =
                GlobalFoodRepository.queryCacheInstant(context, "2 slices whole wheat bread", 3);
        assertFalse(bread.isEmpty());
        assertEquals(148, bread.get(0).calculatedCalories);
    }
}
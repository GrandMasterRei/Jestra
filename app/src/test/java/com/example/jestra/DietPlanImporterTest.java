package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.network.FoodCatalogHelper;
import com.example.jestra.util.DietPlanImporter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DietPlanImporterTest {

    private Context context;
    private Locale originalLocale;

    @Before
    public void setUp() {
        originalLocale = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        context = ApplicationProvider.getApplicationContext();
        FoodCatalogHelper.getInstance(context);
    }

    @After
    public void tearDown() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void parseDietText_parsesMealsAndDeduplicatesItems() {
        String samplePlan = ""
                + "Jestra G\u00fcnl\u00fck Beslenme Program\u0131\n"
                + "Kahvalt\u0131 08:00 - 09:30:\n"
                + "2 yumurta, 2 yumurta, yulaf ezmesi, 350 kcal\n"
                + "\u00d6\u011fle Yeme\u011fi:\n"
                + "200g \u0131zgara tavuk + 1 kep\u00e7e mercimek \u00e7orbas\u0131\n"
                + "Ara \u00d6\u011f\u00fcn:\n"
                + "10 badem\n";

        List<DietPlanImporter.ParsedMeal> meals = DietPlanImporter.parseDietText(context, samplePlan);
        assertNotNull(meals);
        assertEquals(3, meals.size());

        DietPlanImporter.ParsedMeal breakfast = meals.get(0);
        assertEquals(7, breakfast.startHour);
        assertEquals(11, breakfast.endHour);
        assertEquals(1, breakfast.sortOrder);
        assertEquals(2, breakfast.matchedItems.size());
        assertTrue(breakfast.totalCalories > 0);
        assertTrue(breakfast.totalProtein > 0.0);

        DietPlanImporter.ParsedMeal lunch = meals.get(1);
        assertEquals(12, lunch.startHour);
        assertEquals(16, lunch.endHour);
        assertEquals(2, lunch.sortOrder);
        assertEquals(2, lunch.matchedItems.size());
        assertTrue(lunch.totalCalories > 0);

        DietPlanImporter.ParsedMeal snack = meals.get(2);
        assertEquals(15, snack.startHour);
        assertEquals(18, snack.endHour);
        assertEquals(3, snack.sortOrder);
        assertEquals(1, snack.matchedItems.size());
        assertEquals(69, snack.totalCalories);
    }

    @Test
    public void parseDietText_emptyOrNull_returnsEmptyList() {
        assertTrue(DietPlanImporter.parseDietText(context, null).isEmpty());
        assertTrue(DietPlanImporter.parseDietText(context, "   \n  ").isEmpty());
        assertTrue(DietPlanImporter.parseDietText(null, "Kahvalt\u0131: 2 yumurta").isEmpty());
        assertTrue(DietPlanImporter.parseDietText(context, "Sadece baslik satiri ogun yok").isEmpty());
    }

    @Test
    public void extractTextFromUri_readsUtf8WithBomAndSimplePdfStreams() throws Exception {
        assertEquals("", DietPlanImporter.extractTextFromUri(null, null));

        File txtFile = new File(context.getCacheDir(), "test_diet_plan.txt");
        String content = "\uFEFFKahvalt\u0131: 2 yumurta, yulaf ezmesi";
        try (FileOutputStream fos = new FileOutputStream(txtFile)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        String extractedTxt = DietPlanImporter.extractTextFromUri(context, Uri.fromFile(txtFile));
        assertEquals("Kahvalt\u0131: 2 yumurta, yulaf ezmesi", extractedTxt);
        assertTrue(txtFile.delete());

        File pdfFile = new File(context.getCacheDir(), "test_diet_plan.pdf");
        String pdfContent = "%PDF-1.4\n"
                + "1 0 obj << /Length 58 >> stream\n"
                + "BT (Kahvalti: 2 yumurta) Tj ET\n"
                + "[(Ogle: 200g izgara tavuk)] TJ\n"
                + "endstream endobj\n";
        try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
            fos.write(pdfContent.getBytes(StandardCharsets.ISO_8859_1));
        }
        String extractedPdf = DietPlanImporter.extractTextFromUri(context, Uri.fromFile(pdfFile));
        assertTrue(extractedPdf.contains("Kahvalti: 2 yumurta"));
        assertTrue(extractedPdf.contains("Ogle: 200g izgara tavuk"));
        assertTrue(pdfFile.delete());
    }
}
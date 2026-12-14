package com.example.jestra.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FoodCatalogHelper {

    private static final String ASSET_DB_PATH = "databases/jestra_foods.db";
    private static final String DB_NAME = "jestra_foods.db";
    private static final String PREFS_NAME = "jestra_catalog_prefs";
    private static final String KEY_DB_VERSION = "catalog_db_version";
    private static final int CATALOG_DB_VERSION = 2;

    private static volatile FoodCatalogHelper instance;
    private final File dbFile;

    private FoodCatalogHelper(Context context) {
        Context appContext = context.getApplicationContext();
        this.dbFile = appContext.getDatabasePath(DB_NAME);
        ensureDatabaseCopied(appContext);
    }

    public static FoodCatalogHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (FoodCatalogHelper.class) {
                if (instance == null) {
                    instance = new FoodCatalogHelper(context);
                }
            }
        }
        return instance;
    }

    private void ensureDatabaseCopied(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int installedVersion = prefs.getInt(KEY_DB_VERSION, 0);

        if (dbFile.exists() && installedVersion == CATALOG_DB_VERSION) {
            return;
        }

        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try (InputStream in = context.getAssets().open(ASSET_DB_PATH);
             OutputStream out = new FileOutputStream(dbFile, false)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            prefs.edit().putInt(KEY_DB_VERSION, CATALOG_DB_VERSION).apply();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to copy " + ASSET_DB_PATH, e);
        }
    }

    static boolean isTurkishLocale() {
        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();
        if (!appLocales.isEmpty() && appLocales.get(0) != null) {
            return "tr".equalsIgnoreCase(appLocales.get(0).getLanguage());
        }
        return "tr".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    static String normalizeForCatalog(String input) {
        if (input == null) return "";
        String lower = input.toLowerCase(Locale.forLanguageTag("tr-TR"))
                .replace('ı', 'i')
                .replace('ğ', 'g')
                .replace('ü', 'u')
                .replace('ş', 's')
                .replace('ö', 'o')
                .replace('ç', 'c');
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public GlobalFoodRepository.FoodMatch findByBarcode(String cleanBarcode) {
        if (cleanBarcode == null || cleanBarcode.isEmpty() || !dbFile.exists()) {
            return null;
        }
        boolean isTr = isTurkishLocale();
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = db.rawQuery(
                     "SELECT barcode, name_tr, name_en, brand, kcal_per_100g, protein_per_100g, " +
                             "carbs_per_100g, fat_per_100g, serving_label_tr, serving_label_en, serving_grams, unit_grams " +
                             "FROM foods WHERE barcode = ? LIMIT 1",
                     new String[]{cleanBarcode}
             )) {
            if (cursor.moveToFirst()) {
                return mapCursorToFoodMatch(cursor, isTr, new GlobalFoodRepository.ParsedInput());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    List<GlobalFoodRepository.FoodMatch> searchByParsedInput(
            GlobalFoodRepository.ParsedInput parsed, int maxResults
    ) {
        List<GlobalFoodRepository.FoodMatch> results = new ArrayList<>();
        if (parsed == null || !dbFile.exists()) return results;

        String norm = normalizeForCatalog(parsed.cleanQuery);
        if (norm.isEmpty()) return results;

        String[] rawTokens = norm.split("\\s+");
        List<String> tokens = new ArrayList<>();
        for (String t : rawTokens) {
            if (!t.isEmpty()) tokens.add(t);
        }
        if (tokens.isEmpty()) return results;

        int safeLimit = Math.max(1, Math.min(maxResults, 50));
        boolean isTr = isTurkishLocale();

        // Çok kelimeli sıra bağımsız eşleşme (örn. "izgara tavuk" -> "Tavuk Göğsü (Izgara / Haşlama)")
        StringBuilder trAnd = new StringBuilder();
        StringBuilder enAnd = new StringBuilder();
        List<String> args = new ArrayList<>();

        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) trAnd.append(" AND ");
            trAnd.append("normalized_tr LIKE ?");
            args.add("%" + tokens.get(i) + "%");
        }
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) enAnd.append(" AND ");
            enAnd.append("normalized_en LIKE ?");
            args.add("%" + tokens.get(i) + "%");
        }

        // Öncelik: Tam eşleşme -> İlk kelimeyle başlayan -> İçeren -> Kısa isim
        String firstTokenPrefix = tokens.get(0) + "%";
        String fullPrefix = norm + "%";
        args.add(norm);
        args.add(norm);
        args.add(fullPrefix);
        args.add(fullPrefix);
        args.add(firstTokenPrefix);
        args.add(firstTokenPrefix);
        args.add(String.valueOf(safeLimit));

        String sql = "SELECT barcode, name_tr, name_en, brand, kcal_per_100g, protein_per_100g, " +
                "carbs_per_100g, fat_per_100g, serving_label_tr, serving_label_en, serving_grams, unit_grams " +
                "FROM foods " +
                "WHERE (" + trAnd + ") OR (" + enAnd + ") " +
                "ORDER BY CASE " +
                "  WHEN normalized_tr = ? OR normalized_en = ? THEN 0 " +
                "  WHEN normalized_tr LIKE ? OR normalized_en LIKE ? THEN 1 " +
                "  WHEN normalized_tr LIKE ? OR normalized_en LIKE ? THEN 2 " +
                "  ELSE 3 " +
                "END, LENGTH(name_tr) ASC " +
                "LIMIT ?";

        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = db.rawQuery(sql, args.toArray(new String[0]))) {
            while (cursor.moveToNext()) {
                results.add(mapCursorToFoodMatch(cursor, isTr, parsed));
            }
        } catch (Exception ignored) {
        }
        return results;
    }

    private GlobalFoodRepository.FoodMatch mapCursorToFoodMatch(
            Cursor c, boolean isTr, GlobalFoodRepository.ParsedInput parsed
    ) {
        String barcode = c.isNull(0) ? "" : c.getString(0);
        String rawName = isTr ? c.getString(1) : c.getString(2);
        String brand = c.isNull(3) ? "" : c.getString(3).trim();

        String displayName = rawName;
        if (!brand.isEmpty()
                && !"Jestra".equalsIgnoreCase(brand)
                && !rawName.toLowerCase(Locale.ROOT).contains(brand.toLowerCase(Locale.ROOT))) {
            displayName = brand + " - " + rawName;
        }

        int kcal100 = c.getInt(4);
        double prot100 = c.getDouble(5);
        double carb100 = c.getDouble(6);
        double fat100 = c.getDouble(7);
        String srvLabel = isTr ? c.getString(8) : c.getString(9);
        double srvGrams = c.getDouble(10);
        double unitGrams = c.getDouble(11);

        return GlobalFoodRepository.buildMatch(
                barcode,
                displayName,
                kcal100,
                prot100,
                carb100,
                fat100,
                srvGrams,
                unitGrams,
                srvLabel,
                parsed,
                true
        );
    }
}
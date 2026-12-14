package com.example.jestra.util;

import android.content.Context;
import android.os.LocaleList;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;

/**
 * Uygulama genelinde tekrarlayan dil kontrolü ve güvenli sayı ayrıştırma
 * (parse) işlemlerini merkezileştiren yardımcı sınıf.
 */
public final class JestraUtils {

    private JestraUtils() {
    }

    /**
     * Uygulama veya sistem dilinin Türkçe olup olmadığını döndürür.
     */
    public static boolean isTurkish() {
        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();
        if (!appLocales.isEmpty() && appLocales.get(0) != null) {
            return "tr".equalsIgnoreCase(appLocales.get(0).getLanguage());
        }
        return "tr".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    /**
     * Verilen {@link Context} yapılandırmasına göre arayüz dilinin Türkçe olup olmadığını döndürür.
     */
    public static boolean isTurkish(Context context) {
        if (context != null) {
            LocaleList locales = context.getResources().getConfiguration().getLocales();
            if (!locales.isEmpty() && locales.get(0) != null) {
                return "tr".equalsIgnoreCase(locales.get(0).getLanguage());
            }
        }
        return isTurkish();
    }

    /**
     * Metni tam sayıya çevirir; boş veya geçersizse varsayılan değeri döndürür.
     */
    public static int parseIntOr(String raw, int fallback) {
        Integer parsed = parseStrictInt(raw);
        return parsed != null ? parsed : fallback;
    }

    /**
     * Metni ondalıklı sayıya (float) çevirir; virgül ayırıcısını destekler, geçersizse varsayılanı döndürür.
     */
    public static float parseFloatOr(String raw, float fallback) {
        Float parsed = parseStrictFloat(raw);
        return parsed != null ? parsed : fallback;
    }

    /**
     * Metni çift duyarlıklı ondalıklı sayıya (double) çevirir; geçersizse varsayılanı döndürür.
     */
    public static double parseDoubleOr(String raw, double fallback) {
        Double parsed = parseStrictDouble(raw);
        return parsed != null ? parsed : fallback;
    }

    /**
     * Metni sıkı biçimde {@link Integer} olarak ayrıştırır; geçersizse {@code null} döndürür.
     */
    public static Integer parseStrictInt(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Metni sıkı biçimde {@link Float} olarak ayrıştırır (virgülü noktaya çevirir); geçersizse {@code null} döndürür.
     */
    public static Float parseStrictFloat(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim().replace(',', '.');
        if (trimmed.isEmpty()) return null;
        try {
            float val = Float.parseFloat(trimmed);
            return (Float.isNaN(val) || Float.isInfinite(val)) ? null : val;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Metni sıkı biçimde {@link Double} olarak ayrıştırır (virgülü noktaya çevirir); geçersizse {@code null} döndürür.
     */
    public static Double parseStrictDouble(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim().replace(',', '.');
        if (trimmed.isEmpty()) return null;
        try {
            double val = Double.parseDouble(trimmed);
            return (Double.isNaN(val) || Double.isInfinite(val)) ? null : val;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
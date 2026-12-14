package com.example.jestra.util;

import android.content.Context;
import android.net.Uri;

import com.example.jestra.data.AppDatabase;
import com.example.jestra.network.GlobalFoodRepository;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

public class DietPlanImporter {

    private static final ExecutorService BULK_EXECUTOR = Executors.newFixedThreadPool(4);
    private static final int MAX_IMPORT_BYTES = 10 * 1024 * 1024;
    private static final int MAX_INFLATE_ITERATIONS = 10_000;
    private static final int MAX_ITEMS_PER_MEAL = 15;

    public static class ParsedMeal {
        public String mealName;
        public int startHour;
        public int endHour;
        public int sortOrder;
        public int totalCalories;
        public double totalProtein;
        public List<String> matchedItems = new ArrayList<>();
        public List<String> unmatchedItems = new ArrayList<>();

        public ParsedMeal(String mealName, int startHour, int endHour, int sortOrder) {
            this.mealName = mealName;
            this.startHour = startHour;
            this.endHour = endHour;
            this.sortOrder = sortOrder;
        }
    }

    public static String extractTextFromUri(Context context, Uri uri) {
        if (context == null || uri == null) return "";
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return "";
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = is.read(chunk)) != -1) {
                if (buffer.size() + n > MAX_IMPORT_BYTES) {
                    return "";
                }
                buffer.write(chunk, 0, n);
            }
            byte[] data = buffer.toByteArray();
            if (hasPdfHeader(data)) {
                return extractTextFromPdfBytes(data);
            }
            String text = new String(data, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            return text;
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean hasPdfHeader(byte[] data) {
        if (data == null || data.length < 5) return false;
        int limit = Math.min(data.length - 4, 1024);
        for (int i = 0; i <= limit; i++) {
            if (data[i] == '%' && data[i + 1] == 'P' && data[i + 2] == 'D'
                    && data[i + 3] == 'F' && data[i + 4] == '-') {
                return true;
            }
        }
        return false;
    }

    private static String extractTextFromPdfBytes(byte[] pdfBytes) {
        String rawLatin = new String(pdfBytes, StandardCharsets.ISO_8859_1);
        List<String> decodedStreams = new ArrayList<>();
        Map<String, String> toUnicodeMap = new HashMap<>();

        int searchPos = 0;
        while (searchPos < rawLatin.length()) {
            int streamIdx = findNextStreamKeyword(rawLatin, searchPos);
            if (streamIdx == -1) break;

            int dataStart = streamIdx + 6;
            if (dataStart < rawLatin.length() && rawLatin.charAt(dataStart) == '\r') dataStart++;
            if (dataStart < rawLatin.length() && rawLatin.charAt(dataStart) == '\n') dataStart++;

            int endStreamIdx = rawLatin.indexOf("endstream", dataStart);
            if (endStreamIdx == -1) break;

            int streamLen = endStreamIdx - dataStart;
            if (streamLen > 0 && streamLen < 4_000_000) {
                byte[] inflated = tryInflate(pdfBytes, dataStart, streamLen);
                String content = (inflated != null)
                        ? new String(inflated, StandardCharsets.ISO_8859_1)
                        : rawLatin.substring(dataStart, endStreamIdx);

                if (content.contains("beginbfchar") || content.contains("beginbfrange")) {
                    parseToUnicodeCMap(content, toUnicodeMap);
                } else {
                    decodedStreams.add(content);
                }
            }
            searchPos = endStreamIdx + 9;
        }

        StringBuilder extracted = new StringBuilder();
        for (String stream : decodedStreams) {
            parsePdfOperators(stream, toUnicodeMap, extracted);
        }

        return extracted.toString().trim();
    }

    private static int findNextStreamKeyword(String src, int fromIndex) {
        int pos = fromIndex;
        while (pos < src.length()) {
            int idx = src.indexOf("stream", pos);
            if (idx == -1) return -1;

            boolean validStart = (idx == 0) || isPdfDelimiterOrWhitespace(src.charAt(idx - 1));
            int afterIdx = idx + 6;
            boolean validEnd = afterIdx < src.length()
                    && (src.charAt(afterIdx) == '\r' || src.charAt(afterIdx) == '\n');

            if (validStart && validEnd) {
                return idx;
            }
            pos = idx + 6;
        }
        return -1;
    }

    private static boolean isPdfDelimiterOrWhitespace(char c) {
        return c == ' ' || c == '\r' || c == '\n' || c == '\t' || c == '>' || c == ']';
    }

    private static void parseToUnicodeCMap(String cmap, Map<String, String> outMap) {
        Matcher charBlock = Pattern.compile("beginbfchar(.*?)endbfchar", Pattern.DOTALL).matcher(cmap);
        while (charBlock.find()) {
            Matcher pair = Pattern.compile("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").matcher(charBlock.group(1));
            while (pair.find()) {
                String srcHex = pair.group(1).toUpperCase(Locale.ROOT);
                String dstUnicode = decodeHexUtf16Be(pair.group(2));
                if (!dstUnicode.isEmpty()) {
                    outMap.put(srcHex, dstUnicode);
                }
            }
        }

        Matcher rangeBlock = Pattern.compile("beginbfrange(.*?)endbfrange", Pattern.DOTALL).matcher(cmap);
        while (rangeBlock.find()) {
            String body = rangeBlock.group(1);

            Matcher arrayRange = Pattern.compile(
                    "<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*\\[(.*?)\\]", Pattern.DOTALL
            ).matcher(body);
            while (arrayRange.find()) {
                try {
                    int start = Integer.parseInt(arrayRange.group(1), 16);
                    int end = Integer.parseInt(arrayRange.group(2), 16);
                    int hexLen = arrayRange.group(1).length();
                    Matcher destHexM = Pattern.compile("<([0-9A-Fa-f]+)>").matcher(arrayRange.group(3));
                    int code = start;
                    while (destHexM.find() && code <= end && (code - start) < 1024) {
                        String key = String.format(Locale.ROOT, "%0" + hexLen + "X", code);
                        String dstUnicode = decodeHexUtf16Be(destHexM.group(1));
                        if (!dstUnicode.isEmpty()) {
                            outMap.put(key, dstUnicode);
                        }
                        code++;
                    }
                } catch (Exception ignored) {
                }
            }

            Matcher linearRange = Pattern.compile(
                    "<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>"
            ).matcher(body);
            while (linearRange.find()) {
                try {
                    int start = Integer.parseInt(linearRange.group(1), 16);
                    int end = Integer.parseInt(linearRange.group(2), 16);
                    int dstStart = Integer.parseInt(linearRange.group(3), 16);
                    int hexLen = linearRange.group(1).length();
                    for (int code = start; code <= end && (code - start) < 1024; code++) {
                        String key = String.format(Locale.ROOT, "%0" + hexLen + "X", code);
                        outMap.put(key, new String(Character.toChars(dstStart + (code - start))));
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String decodeHexUtf16Be(String hex) {
        if (hex == null || hex.length() < 2) return "";
        try {
            int len = hex.length();
            byte[] bytes = new byte[len / 2];
            for (int i = 0; i < len - 1; i += 2) {
                bytes[i / 2] = (byte) Integer.parseInt(hex.substring(i, i + 2), 16);
            }
            if (bytes.length >= 2) {
                return new String(bytes, StandardCharsets.UTF_16BE);
            }
            return new String(bytes, getTurkishSingleByteCharset());
        } catch (Exception e) {
            return "";
        }
    }

    private static String decodePdfHexToken(String hex, Map<String, String> toUnicodeMap) {
        String cleanHex = hex.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (cleanHex.isEmpty()) return "";

        if (!toUnicodeMap.isEmpty()) {
            String direct = toUnicodeMap.get(cleanHex);
            if (direct != null) return direct;

            String decoded4 = tryDecodeWithStep(cleanHex, 4, toUnicodeMap);
            String decoded2 = tryDecodeWithStep(cleanHex, 2, toUnicodeMap);

            if (decoded4 != null && decoded2 != null) {
                return decoded4.length() >= decoded2.length() ? decoded4 : decoded2;
            }
            if (decoded4 != null) return decoded4;
            if (decoded2 != null) return decoded2;
        }
        if (cleanHex.startsWith("FEFF") && cleanHex.length() > 4) {
            return decodeHexUtf16Be(cleanHex.substring(4));
        }
        return decodeHexUtf16Be(cleanHex);
    }

    private static String tryDecodeWithStep(String cleanHex, int step, Map<String, String> toUnicodeMap) {
        if (step <= 0 || cleanHex.length() % step != 0) return null;
        int totalChunks = cleanHex.length() / step;
        int hitChunks = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cleanHex.length(); i += step) {
            String chunk = cleanHex.substring(i, i + step);
            String mapped = toUnicodeMap.get(chunk);
            if (mapped != null) {
                sb.append(mapped);
                hitChunks++;
            }
        }
        if (hitChunks > 0 && (hitChunks * 2 >= totalChunks)) {
            return sb.toString();
        }
        return null;
    }

    private static byte[] tryInflate(byte[] src, int offset, int length) {
        byte[] standard = inflateInternal(src, offset, length, false);
        if (standard != null) return standard;
        return inflateInternal(src, offset, length, true);
    }

    private static byte[] inflateInternal(byte[] src, int offset, int length, boolean nowrap) {
        Inflater inflater = new Inflater(nowrap);
        try {
            inflater.setInput(src, offset, length);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int iterations = 0;
            while (!inflater.finished()) {
                if (++iterations > MAX_INFLATE_ITERATIONS) {
                    return null;
                }
                int count = inflater.inflate(buf);
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    break;
                }
                out.write(buf, 0, count);
            }
            return out.size() > 0 ? out.toByteArray() : null;
        } catch (Exception e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static void parsePdfOperators(
            String contentStream, Map<String, String> toUnicodeMap, StringBuilder out
    ) {
        Matcher tokenMatcher = Pattern.compile(
                "\\[(.*?)\\]\\s*TJ"
                        + "|\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*(Tj|'|\\\")"
                        + "|<([0-9A-Fa-f\\s]+)>\\s*(Tj|'|\\\")"
                        + "|(?:^|[\\s\\]\\)>])(Td|TD|T\\*|ET)(?=$|[\\s\\[\\(<])",
                Pattern.DOTALL
        ).matcher(contentStream);

        while (tokenMatcher.find()) {
            if (tokenMatcher.group(1) != null) {
                String inside = tokenMatcher.group(1);
                Matcher itemM = Pattern.compile(
                        "\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)|<([0-9A-Fa-f\\s]+)>"
                ).matcher(inside);
                while (itemM.find()) {
                    if (itemM.group(1) != null) {
                        out.append(unescapePdfLiteral(itemM.group(1)));
                    } else if (itemM.group(2) != null) {
                        out.append(decodePdfHexToken(itemM.group(2), toUnicodeMap));
                    }
                }
                out.append("\n");
            } else if (tokenMatcher.group(2) != null) {
                String op = tokenMatcher.group(3);
                if ("'".equals(op) || "\"".equals(op)) {
                    out.append("\n");
                }
                out.append(unescapePdfLiteral(tokenMatcher.group(2))).append(" ");
            } else if (tokenMatcher.group(4) != null) {
                String op = tokenMatcher.group(5);
                if ("'".equals(op) || "\"".equals(op)) {
                    out.append("\n");
                }
                out.append(decodePdfHexToken(tokenMatcher.group(4), toUnicodeMap)).append(" ");
            } else if (tokenMatcher.group(6) != null) {
                out.append("\n");
            }
        }
    }

    private static String unescapePdfLiteral(String raw) {
        ByteArrayOutputStream bytesOut = new ByteArrayOutputStream();
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < len) {
                char next = raw.charAt(i + 1);
                if (next >= '0' && next <= '7') {
                    int octVal = 0;
                    int digits = 0;
                    while (i + 1 < len && digits < 3) {
                        char d = raw.charAt(i + 1);
                        if (d >= '0' && d <= '7') {
                            octVal = (octVal * 8) + (d - '0');
                            i++;
                            digits++;
                        } else {
                            break;
                        }
                    }
                    bytesOut.write(octVal & 0xFF);
                } else {
                    i++;
                    switch (next) {
                        case 'n':
                            bytesOut.write('\n');
                            break;
                        case 'r':
                            bytesOut.write('\r');
                            break;
                        case 't':
                            bytesOut.write('\t');
                            break;
                        case 'b':
                            bytesOut.write('\b');
                            break;
                        case 'f':
                            bytesOut.write('\f');
                            break;
                        case '\r':
                            if (i + 1 < len && raw.charAt(i + 1) == '\n') i++;
                            break;
                        case '\n':
                            break;
                        default:
                            bytesOut.write((byte) next);
                            break;
                    }
                }
            } else {
                bytesOut.write((byte) c);
            }
        }
        return new String(bytesOut.toByteArray(), getTurkishSingleByteCharset());
    }

    private static Charset getTurkishSingleByteCharset() {
        try {
            return Charset.forName("windows-1254");
        } catch (Exception e) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    public static List<ParsedMeal> parseDietText(Context context, String rawText) {
        Map<String, ParsedMeal> mealMap = new LinkedHashMap<>();
        if (context == null || rawText == null || rawText.trim().isEmpty()) {
            return new ArrayList<>();
        }
        Locale trLocale = Locale.forLanguageTag("tr-TR");
        String workingText = rawText.toLowerCase(trLocale);
        int plainSectionIdx = workingText.indexOf("d\u00fcz metin format\u0131");
        if (plainSectionIdx != -1) {
            String tail = workingText.substring(plainSectionIdx);
            int trBreakfast = tail.indexOf("kahvalt\u0131");
            int enBreakfast = tail.indexOf("breakfast");
            int firstBreakfast = -1;
            if (trBreakfast != -1 && enBreakfast != -1) {
                firstBreakfast = Math.min(trBreakfast, enBreakfast);
            } else if (trBreakfast != -1) {
                firstBreakfast = trBreakfast;
            } else if (enBreakfast != -1) {
                firstBreakfast = enBreakfast;
            }
            if (firstBreakfast != -1) {
                workingText = tail.substring(firstBreakfast);
            }
        }
        workingText = workingText.replaceAll("[ \t]+", " ");
        String normalized = workingText
                .replaceAll("(?iu)(?:^|\\s)(ara\\s*\u00f6\u011f\u00fcn|ara\\s+ogun|snack|gece)\\s*:?", "\n###SNACK### ")
                .replaceAll("(?iu)(?:^|\\s)(kahvalt\u0131|kahvalti|breakfast)\\s*:?", "\n###BREAKFAST### ")
                .replaceAll("(?iu)(?:^|\\s)(\u00f6\u011fle\\s+yeme\u011fi|ogle\\s+yemegi|\u00f6\u011flen|\u00f6\u011fle|lunch)\\s*:?", "\n###LUNCH### ")
                .replaceAll("(?iu)(?:^|\\s)(ak\u015fam\\s+yeme\u011fi|aksam\\s+yemegi|ak\u015fam|dinner)\\s*:?", "\n###DINNER### ");

        String currentKey = null;
        Map<String, Set<String>> uniqueItemsPerMeal = new LinkedHashMap<>();
        String[] lines = normalized.split("[\r\n]+");
        for (String line : lines) {
            String clean = line.trim();
            if (clean.isEmpty()) continue;
            if (clean.startsWith("###BREAKFAST###")) {
                currentKey = "BREAKFAST";
                clean = clean.replace("###BREAKFAST###", "").trim();
            } else if (clean.startsWith("###LUNCH###")) {
                currentKey = "LUNCH";
                clean = clean.replace("###LUNCH###", "").trim();
            } else if (clean.startsWith("###DINNER###")) {
                currentKey = "DINNER";
                clean = clean.replace("###DINNER###", "").trim();
            } else if (clean.startsWith("###SNACK###")) {
                currentKey = "SNACK";
                clean = clean.replace("###SNACK###", "").trim();
            }
            if (currentKey == null || clean.isEmpty()) continue;

            clean = clean.replaceAll("\\b\\d{1,2}:\\d{2}\\s*-?\\s*\\d{1,2}:\\d{2}\\b", " ");
            clean = clean.replaceAll("(?iu)\\b\\d+(?:[.,]\\d+)?\\s*(kcal|g\\s+protein|protein)\\b", " ");
            clean = clean.replaceAll("(?iu)(jestra g\u00fcnl\u00fck beslenme program\u0131|page \\d+ of \\d+|sayfa \\d+|\u00f6\u011f\u00fcn\\s*/\\s*saat|besinler ve porsiyon|makro \u00f6zeti)", " ");

            getOrCreateMeal(context, mealMap, currentKey);
            Set<String> seenSet = uniqueItemsPerMeal.computeIfAbsent(currentKey, k -> new LinkedHashSet<>());
            for (String seg : clean.split("(?<!\\d),(?!\\d)|[;+\u2022|\r\n]+")) {
                String itemText = seg.trim()
                        .replaceAll("^\\d+[\\)\\.\\-]\\s+", "")
                        .replaceAll("^[:.\\-\\s]+|[:.\\-\\s]+$", "");
                if (!isValidFoodToken(itemText, trLocale)) continue;
                seenSet.add(itemText);
            }
        }

        List<String[]> workItems = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : uniqueItemsPerMeal.entrySet()) {
            int count = 0;
            for (String foodToken : entry.getValue()) {
                workItems.add(new String[]{entry.getKey(), foodToken});
                count++;
                if (count >= MAX_ITEMS_PER_MEAL) break;
            }
        }

        final Context appCtx = context.getApplicationContext();
        List<Callable<GlobalFoodRepository.FoodMatch>> tasks = new ArrayList<>();
        for (String[] pair : workItems) {
            final String q = pair[1];
            tasks.add(() -> {
                List<GlobalFoodRepository.FoodMatch> m =
                        GlobalFoodRepository.searchGlobalFoodsSync(appCtx, q, 1);
                return m.isEmpty() ? null : m.get(0);
            });
        }

        try {
            List<Future<GlobalFoodRepository.FoodMatch>> futures =
                    BULK_EXECUTOR.invokeAll(tasks, 14, TimeUnit.SECONDS);
            for (int i = 0; i < futures.size(); i++) {
                GlobalFoodRepository.FoodMatch top = null;
                try {
                    if (!futures.get(i).isCancelled()) top = futures.get(i).get();
                } catch (Exception ignored) {
                }
                String mealKey = workItems.get(i)[0];
                String rawFoodToken = workItems.get(i)[1];
                ParsedMeal meal = mealMap.get(mealKey);
                if (meal == null) continue;
                if (top != null) {
                    meal.totalCalories += top.calculatedCalories;
                    meal.totalProtein = Math.round((meal.totalProtein + top.calculatedProtein) * 10.0) / 10.0;
                    meal.matchedItems.add(String.format(Locale.US, "%s \u2022 %s (%d kcal)",
                            top.displayName, top.portionSummary, top.calculatedCalories));
                } else {
                    meal.unmatchedItems.add(rawFoodToken);
                }
            }
        } catch (Exception ignored) {
        }

        List<ParsedMeal> result = new ArrayList<>();
        for (ParsedMeal m : mealMap.values()) {
            if (m.totalCalories > 0) {
                result.add(m);
            }
        }
        return result;
    }

    private static boolean isValidFoodToken(String text, Locale trLocale) {
        if (text == null || text.length() < 2 || text.length() > 70) return false;
        if (text.matches("(?iu)^\\d+(?:[.,]\\d+)?\\s*(?:g|gr|gram|kg|ml|lt|l|kcal|adet)?$")) return false;
        String lower = text.toLowerCase(trLocale);
        return !lower.equals("kahvalt\u0131") && !lower.equals("\u00f6\u011fle yeme\u011fi")
                && !lower.equals("\u00f6\u011fle") && !lower.equals("ara \u00f6\u011f\u00fcn")
                && !lower.equals("ak\u015fam yeme\u011fi") && !lower.equals("ak\u015fam");
    }

    private static ParsedMeal getOrCreateMeal(Context context, Map<String, ParsedMeal> map, String key) {
        if (map.containsKey(key)) return map.get(key);
        ParsedMeal m;
        switch (key) {
            case "LUNCH":
                m = new ParsedMeal(AppDatabase.localizeMealName(context, "Lunch"), 12, 16, 2);
                break;
            case "SNACK":
                m = new ParsedMeal(AppDatabase.localizeMealName(context, "Snack"), 15, 18, 3);
                break;
            case "DINNER":
                m = new ParsedMeal(AppDatabase.localizeMealName(context, "Dinner"), 17, 22, 4);
                break;
            default:
                m = new ParsedMeal(AppDatabase.localizeMealName(context, "Breakfast"), 7, 11, 1);
                break;
        }
        map.put(key, m);
        return m;
    }
}
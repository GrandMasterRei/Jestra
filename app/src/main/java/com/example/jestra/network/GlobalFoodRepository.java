package com.example.jestra.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.LruCache;

import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Cache;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class GlobalFoodRepository {

    public static final ExecutorService NETWORK_EXECUTOR = Executors.newCachedThreadPool();

    public static class FoodMatch {
        public final String barcode;
        public final String displayName;
        public final int kcalPer100;
        public final double proteinPer100;
        public final double carbsPer100;
        public final double fatPer100;
        public final double servingQuantity;
        public final String servingLabel;
        public final int calculatedCalories;
        public final double calculatedProtein;
        public final double calculatedCarbs;
        public final double calculatedFat;
        public final String portionSummary;
        public final boolean fromCache;

        public FoodMatch(
                String barcode,
                String displayName,
                int kcalPer100,
                double proteinPer100,
                double carbsPer100,
                double fatPer100,
                double servingQuantity,
                String servingLabel,
                int calculatedCalories,
                double calculatedProtein,
                double calculatedCarbs,
                double calculatedFat,
                String portionSummary,
                boolean fromCache
        ) {
            this.barcode = barcode;
            this.displayName = displayName;
            this.kcalPer100 = kcalPer100;
            this.proteinPer100 = proteinPer100;
            this.carbsPer100 = carbsPer100;
            this.fatPer100 = fatPer100;
            this.servingQuantity = servingQuantity;
            this.servingLabel = servingLabel;
            this.calculatedCalories = calculatedCalories;
            this.calculatedProtein = calculatedProtein;
            this.calculatedCarbs = calculatedCarbs;
            this.calculatedFat = calculatedFat;
            this.portionSummary = portionSummary;
            this.fromCache = fromCache;
        }

        public double getResolvedMassGrams() {
            if (portionSummary != null) {
                Matcher pm = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:g|ml)\\b", Pattern.CASE_INSENSITIVE)
                        .matcher(portionSummary);
                double lastMatch = -1;
                while (pm.find()) {
                    try {
                        lastMatch = Double.parseDouble(pm.group(1).replace(",", "."));
                    } catch (Exception ignored) {
                    }
                }
                if (lastMatch > 0) return lastMatch;
            }
            if (kcalPer100 > 0 && calculatedCalories > 0) {
                return Math.max(1.0, Math.round((calculatedCalories * 100.0) / kcalPer100));
            }
            return (servingQuantity > 0 && servingQuantity <= 500) ? servingQuantity : 100.0;
        }

        public FoodMatch withCustomAmount(double gramsOrMl, String unitSuffix) {
            double sanitized = (Double.isNaN(gramsOrMl) || Double.isInfinite(gramsOrMl)) ? 1.0 : gramsOrMl;
            double safeAmount = Math.max(1.0, sanitized);
            double ratio = safeAmount / 100.0;
            String label = Math.round(safeAmount) + " " + (unitSuffix != null ? unitSuffix : "g");
            int scaledCal = (kcalPer100 <= 0) ? 0 : Math.max(1, (int) Math.round(kcalPer100 * ratio));
            return new FoodMatch(
                    barcode,
                    displayName,
                    kcalPer100,
                    proteinPer100,
                    carbsPer100,
                    fatPer100,
                    servingQuantity,
                    servingLabel,
                    scaledCal,
                    round1(proteinPer100 * ratio),
                    round1(carbsPer100 * ratio),
                    round1(fatPer100 * ratio),
                    label,
                    fromCache
            );
        }
    }

    static class ParsedInput {
        String cleanQuery = "";
        double explicitGramsOrMl = -1;
        double explicitCount = -1;
        String countUnitName = "";
        String unitSuffix = "g";
    }

    private static class ScoredCandidate {
        final FoodMatch match;
        final int score;

        ScoredCandidate(FoodMatch match, int score) {
            this.match = match;
            this.score = score;
        }
    }

    private static final String CACHE_PREF = "jestra_global_food_cache_v3";
    private static final String KEY_CACHE_JSON = "cached_products_v3";
    private static final int MAX_CACHE_ITEMS = 120;

    private static final String API_FIELDS =
            "code,product_name,product_name_tr,product_name_en,generic_name,brands,quantity,serving_size,serving_quantity,nutriments";

    private static final LruCache<String, FoodMatch> MEMORY_BARCODE_CACHE = new LruCache<>(120);
    private static final LruCache<String, List<FoodMatch>> MEMORY_QUERY_CACHE = new LruCache<>(80);

    private static volatile List<FoodMatch> RAM_PERSISTENT_INDEX = null;
    private static OpenFoodApiService apiService;

    private static synchronized OpenFoodApiService getApi(Context context) {
        if (apiService == null) {
            OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(3500, TimeUnit.MILLISECONDS)
                    .readTimeout(4500, TimeUnit.MILLISECONDS)
                    .writeTimeout(3500, TimeUnit.MILLISECONDS)
                    .connectionPool(new ConnectionPool(6, 45, TimeUnit.SECONDS))
                    .retryOnConnectionFailure(true);

            if (context != null) {
                File cacheDir = new File(context.getApplicationContext().getCacheDir(), "off_http_cache");
                clientBuilder.cache(new Cache(cacheDir, 10L * 1024 * 1024));
            }

            Retrofit retrofit = new Retrofit.Builder()
                    .baseUrl("https://world.openfoodfacts.org/")
                    .client(clientBuilder.build())
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
            apiService = retrofit.create(OpenFoodApiService.class);
        }
        return apiService;
    }

    public static void warmUpCacheIndexAsync(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        NETWORK_EXECUTOR.execute(() -> {
            try {
                FoodCatalogHelper.getInstance(appCtx);
            } catch (Exception ignored) {
            }
            if (RAM_PERSISTENT_INDEX == null) {
                ensureRamIndexLoaded(appCtx);
            }
        });
    }

    private static synchronized List<FoodMatch> ensureRamIndexLoaded(Context context) {
        if (RAM_PERSISTENT_INDEX != null) return RAM_PERSISTENT_INDEX;
        List<FoodMatch> loaded = new ArrayList<>();
        if (context == null) {
            RAM_PERSISTENT_INDEX = loaded;
            return loaded;
        }
        try {
            SharedPreferences prefs = context.getSharedPreferences(CACHE_PREF, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(prefs.getString(KEY_CACHE_JSON, "[]"));
            ParsedInput emptyInput = new ParsedInput();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                int k = o.optInt("k", 0);
                if (k > 0) {
                    double sq = o.optDouble("sq", 0.0);
                    loaded.add(buildMatch(
                            o.optString("b", ""),
                            o.optString("n"),
                            k,
                            o.optDouble("p", 0.0),
                            o.optDouble("c", 0.0),
                            o.optDouble("f", 0.0),
                            sq,
                            sq,
                            o.optString("sl", ""),
                            emptyInput,
                            true
                    ));
                }
            }
        } catch (Exception ignored) {
        }
        RAM_PERSISTENT_INDEX = loaded;
        return loaded;
    }

    @WorkerThread
    public static FoodMatch lookupBarcodeSync(Context context, String rawBarcode) {
        if (rawBarcode == null) return null;
        String barcode = rawBarcode.replaceAll("[^0-9]", "").trim();
        if (barcode.length() < 6) return null;

        Context appCtx = context != null ? context.getApplicationContext() : null;
        String langPrefix = FoodCatalogHelper.isTurkishLocale() ? "tr:" : "en:";
        String barcodeCacheKey = langPrefix + barcode;

        FoodMatch memHit = MEMORY_BARCODE_CACHE.get(barcodeCacheKey);
        if (memHit != null) return memHit;

        if (appCtx != null) {
            try {
                FoodMatch catalogHit = FoodCatalogHelper.getInstance(appCtx).findByBarcode(barcode);
                if (catalogHit != null) {
                    MEMORY_BARCODE_CACHE.put(barcodeCacheKey, catalogHit);
                    return catalogHit;
                }
            } catch (Exception ignored) {
            }
        }

        for (FoodMatch item : ensureRamIndexLoaded(appCtx)) {
            if (barcode.equals(item.barcode)) {
                MEMORY_BARCODE_CACHE.put(barcodeCacheKey, item);
                return item;
            }
        }

        String trProductUrl = "https://tr.openfoodfacts.org/api/v2/product/" + barcode + ".json";
        String worldProductUrl = "https://world.openfoodfacts.org/api/v2/product/" + barcode + ".json";

        CompletionService<FoodSearchResponse.ProductItem> ecs =
                new ExecutorCompletionService<>(NETWORK_EXECUTOR);

        Future<FoodSearchResponse.ProductItem> fWorld = ecs.submit(() -> fetchSingleProductV2(appCtx, worldProductUrl));
        Future<FoodSearchResponse.ProductItem> fTr = ecs.submit(() -> fetchSingleProductV2(appCtx, trProductUrl));

        FoodSearchResponse.ProductItem resolvedItem = null;
        try {
            for (int i = 0; i < 2; i++) {
                Future<FoodSearchResponse.ProductItem> completed = ecs.poll(5, TimeUnit.SECONDS);
                if (completed == null) break;
                FoodSearchResponse.ProductItem candidate = completed.get();
                if (candidate != null && candidate.nutriments != null && candidate.getBestName() != null) {
                    double srv = candidate.getResolvedServingGramsOrMl();
                    double kcal = candidate.nutriments.getResolvedKcalPer100(srv);
                    double protein = candidate.nutriments.getResolvedProteinPer100(srv);
                    double carbs = candidate.nutriments.getResolvedCarbsPer100();
                    double fat = candidate.nutriments.getResolvedFatPer100();
                    String rawName = candidate.getBestName();
                    boolean hasAnyMacro = protein > 0 || carbs > 0 || fat > 0;
                    if (kcal <= 0 && !hasAnyMacro && (rawName == null || rawName.trim().length() < 3)) {
                        continue;
                    }
                    resolvedItem = candidate;
                    break;
                }
            }
        } catch (Exception ignored) {
        } finally {
            fWorld.cancel(true);
            fTr.cancel(true);
        }

        if (resolvedItem == null) return null;

        String name = resolvedItem.getBestName();
        double srvGrams = resolvedItem.getResolvedServingGramsOrMl();
        int kcal100 = (int) Math.round(resolvedItem.nutriments.getResolvedKcalPer100(srvGrams));
        double prot100 = round1(resolvedItem.nutriments.getResolvedProteinPer100(srvGrams));
        double carb100 = round1(resolvedItem.nutriments.getResolvedCarbsPer100());
        double fat100 = round1(resolvedItem.nutriments.getResolvedFatPer100());
        String srvLabel = resolvedItem.getResolvedPortionLabel();

        FoodMatch match = buildMatch(
                barcode, name, kcal100, prot100, carb100, fat100,
                srvGrams, srvGrams, srvLabel, new ParsedInput(), false
        );

        MEMORY_BARCODE_CACHE.put(barcodeCacheKey, match);
        batchSaveProductsToCache(appCtx, Collections.singletonList(match));
        return match;
    }

    private static FoodSearchResponse.ProductItem fetchSingleProductV2(Context context, String url) {
        try {
            Response<FoodSearchResponse.SingleProductResponse> resp =
                    getApi(context).getProductByBarcodeV2(url, API_FIELDS).execute();
            if (resp.isSuccessful() && resp.body() != null && resp.body().status == 1) {
                return resp.body().product;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static List<FoodMatch> queryCacheInstant(Context context, String rawUserQuery, int maxResults) {
        List<FoodMatch> results = new ArrayList<>();
        if (context == null || rawUserQuery == null || rawUserQuery.trim().length() < 2 || maxResults <= 0) {
            return results;
        }
        ParsedInput parsed = parseUserInput(rawUserQuery);
        if (parsed.cleanQuery.length() < 2) return results;

        Context appCtx = context.getApplicationContext();
        Set<String> seenNames = new HashSet<>();

        try {
            List<FoodMatch> catalogHits = FoodCatalogHelper.getInstance(appCtx)
                    .searchByParsedInput(parsed, maxResults);
            for (FoodMatch hit : catalogHits) {
                String norm = normalizeForSearch(hit.displayName);
                if (!seenNames.contains(norm)) {
                    seenNames.add(norm);
                    results.add(hit);
                    if (results.size() >= maxResults) return results;
                }
            }
        } catch (Exception ignored) {
        }

        List<FoodMatch> source = RAM_PERSISTENT_INDEX;
        if (source == null) {
            warmUpCacheIndexAsync(appCtx);
            return results;
        }
        results.addAll(filterRamIndex(source, parsed, seenNames, maxResults - results.size()));
        return results;
    }

    @WorkerThread
    public static List<FoodMatch> searchGlobalFoodsSync(Context context, String rawUserQuery, int maxResults) {
        List<FoodMatch> results = new ArrayList<>();
        if (rawUserQuery == null || rawUserQuery.trim().isEmpty() || maxResults <= 0) return results;

        String langPrefix = FoodCatalogHelper.isTurkishLocale() ? "tr:" : "en:";
        String cacheKey = langPrefix + normalizeForSearch(rawUserQuery) + "|" + maxResults;
        List<FoodMatch> memCachedList = MEMORY_QUERY_CACHE.get(cacheKey);
        if (memCachedList != null && !memCachedList.isEmpty()) {
            return new ArrayList<>(memCachedList);
        }

        Context appCtx = context != null ? context.getApplicationContext() : null;
        ParsedInput parsed = parseUserInput(rawUserQuery);
        if (parsed.cleanQuery.isEmpty()) return results;

        Set<String> seenBarcodes = new HashSet<>();
        Set<String> seenNames = new HashSet<>();

        if (appCtx != null) {
            try {
                List<FoodMatch> catalogHits = FoodCatalogHelper.getInstance(appCtx)
                        .searchByParsedInput(parsed, maxResults);
                for (FoodMatch hit : catalogHits) {
                    if (results.size() >= maxResults) break;
                    if (!hit.barcode.isEmpty()) seenBarcodes.add(hit.barcode);
                    seenNames.add(normalizeForSearch(hit.displayName));
                    results.add(hit);
                }
            } catch (Exception ignored) {
            }
        }

        if (maxResults == 1 && !results.isEmpty()) {
            MEMORY_QUERY_CACHE.put(cacheKey, new ArrayList<>(results));
            return results;
        }

        String trV2Url = "https://tr.openfoodfacts.org/api/v2/search";
        String worldV2Url = "https://world.openfoodfacts.org/api/v2/search";

        CompletionService<List<FoodSearchResponse.ProductItem>> ecs =
                new ExecutorCompletionService<>(NETWORK_EXECUTOR);
        Future<List<FoodSearchResponse.ProductItem>> fTr =
                ecs.submit(() -> fetchV2(appCtx, trV2Url, parsed.cleanQuery, 15));
        Future<List<FoodSearchResponse.ProductItem>> fWorld =
                ecs.submit(() -> fetchV2(appCtx, worldV2Url, parsed.cleanQuery, 20));

        List<FoodSearchResponse.ProductItem> combinedRaw = new ArrayList<>();
        long deadlineMs = System.currentTimeMillis() + 3800L;
        try {
            for (int i = 0; i < 2; i++) {
                long remainingMs = deadlineMs - System.currentTimeMillis();
                if (remainingMs <= 100L) break;
                Future<List<FoodSearchResponse.ProductItem>> completed =
                        ecs.poll(remainingMs, TimeUnit.MILLISECONDS);
                if (completed == null) break;
                List<FoodSearchResponse.ProductItem> batch = completed.get();
                if (batch != null && !batch.isEmpty()) {
                    combinedRaw.addAll(batch);
                }
            }
        } catch (Exception ignored) {
        } finally {
            fTr.cancel(true);
            fWorld.cancel(true);
        }

        List<ScoredCandidate> scoredList = new ArrayList<>();
        List<FoodMatch> itemsToBatchCache = new ArrayList<>();

        String normQuery = normalizeForSearch(parsed.cleanQuery);
        String[] queryTokens = normQuery.split("\\s+");

        for (FoodSearchResponse.ProductItem item : combinedRaw) {
            String name = item.getBestName();
            if (name == null || item.nutriments == null) continue;

            double srvGrams = item.getResolvedServingGramsOrMl();
            double kcal100 = item.nutriments.getResolvedKcalPer100(srvGrams);
            double protein = item.nutriments.getResolvedProteinPer100(srvGrams);
            double carbs = item.nutriments.getResolvedCarbsPer100();
            double fat = item.nutriments.getResolvedFatPer100();
            boolean hasAnyMacro = protein > 0 || carbs > 0 || fat > 0;
            if (kcal100 <= 0 && !hasAnyMacro && name.trim().length() < 3) {
                continue;
            }

            String barcode = (item.code != null) ? item.code.trim() : "";
            if (!barcode.isEmpty()) {
                if (seenBarcodes.contains(barcode)) continue;
                seenBarcodes.add(barcode);
            }

            String normNameKey = normalizeForSearch(name);
            if (seenNames.contains(normNameKey)) continue;
            seenNames.add(normNameKey);

            int roundedKcal100 = (int) Math.round(kcal100);
            double prot100 = round1(protein);
            double carb100 = round1(carbs);
            double fat100 = round1(fat);
            String srvLabel = item.getResolvedPortionLabel();

            FoodMatch match = buildMatch(
                    barcode, name, roundedKcal100, prot100, carb100, fat100,
                    srvGrams, srvGrams, srvLabel, parsed, false
            );
            itemsToBatchCache.add(match);
            if (!barcode.isEmpty()) {
                MEMORY_BARCODE_CACHE.put(langPrefix + barcode, match);
            }

            int score = computeRelevanceScore(normNameKey, queryTokens, prot100, carb100, fat100);
            scoredList.add(new ScoredCandidate(match, score));
        }

        if (!itemsToBatchCache.isEmpty()) {
            batchSaveProductsToCache(appCtx, itemsToBatchCache);
        }

        Collections.sort(scoredList, (a, b) -> Integer.compare(b.score, a.score));

        for (ScoredCandidate sc : scoredList) {
            if (results.size() >= maxResults) break;
            results.add(sc.match);
        }

        if (results.size() < maxResults) {
            List<FoodMatch> cachedMatches = filterRamIndex(
                    ensureRamIndexLoaded(appCtx), parsed, seenNames, maxResults - results.size()
            );
            results.addAll(cachedMatches);
        }

        if (!results.isEmpty()) {
            MEMORY_QUERY_CACHE.put(cacheKey, new ArrayList<>(results));
        }

        return results;
    }

    private static List<FoodSearchResponse.ProductItem> fetchV2(Context context, String url, String query, int pageSize) {
        try {
            Response<FoodSearchResponse> resp = getApi(context)
                    .searchFoodV2(url, query, "unique_scans_n", pageSize, API_FIELDS)
                    .execute();
            if (resp.isSuccessful() && resp.body() != null && resp.body().products != null) {
                return resp.body().products;
            }
        } catch (Exception ignored) {
        }
        return Collections.emptyList();
    }

    private static int computeRelevanceScore(
            String normProductName, String[] queryTokens, double prot, double carb, double fat
    ) {
        int score = 0;
        int matchedTokens = 0;

        for (String token : queryTokens) {
            if (token.isEmpty()) continue;
            if (normProductName.startsWith(token)) {
                score += 55;
                matchedTokens++;
            } else if (normProductName.contains(token)) {
                score += 30;
                matchedTokens++;
            }
        }

        if (queryTokens.length > 0 && matchedTokens == queryTokens.length) {
            score += 45;
        }
        if (prot > 0 || carb > 0 || fat > 0) {
            score += 10;
        }
        score -= Math.min(25, normProductName.length() / 5);
        return score;
    }

    static FoodMatch buildMatch(
            String barcode,
            String displayName,
            int kcalPer100,
            double proteinPer100,
            double carbsPer100,
            double fatPer100,
            double servingQty,
            double unitQty,
            String servingLabel,
            ParsedInput parsed,
            boolean fromCache
    ) {
        double ratio;
        String portionText;
        double effectiveUnit = (unitQty > 0) ? unitQty : servingQty;

        if (parsed.explicitGramsOrMl > 0) {
            ratio = parsed.explicitGramsOrMl / 100.0;
            portionText = Math.round(parsed.explicitGramsOrMl) + " " + parsed.unitSuffix;
        } else if (parsed.explicitCount > 0) {
            double kitchenUnitMass = resolveKitchenUnitMass(parsed.countUnitName, effectiveUnit, servingQty);
            if (kitchenUnitMass > 0) {
                double totalMass = parsed.explicitCount * kitchenUnitMass;
                ratio = totalMass / 100.0;
                String unitDisplay = !parsed.countUnitName.isEmpty() ? parsed.countUnitName : "x";
                String massSuffix = isLiquidUnit(parsed.countUnitName, servingLabel) ? "ml" : "g";
                portionText = formatCount(parsed.explicitCount) + " " + unitDisplay
                        + " (" + Math.round(totalMass) + massSuffix + ")";
            } else {
                ratio = parsed.explicitCount;
                portionText = formatCount(parsed.explicitCount) + "x (100g)";
            }
        } else if (servingQty > 0 && servingQty <= 500) {
            ratio = servingQty / 100.0;
            portionText = (servingLabel != null && !servingLabel.isEmpty())
                    ? servingLabel : (Math.round(servingQty) + "g");
        } else {
            ratio = 1.0;
            portionText = "100g/ml";
        }

        int calcCal = (kcalPer100 <= 0) ? 0 : Math.max(1, (int) Math.round(kcalPer100 * ratio));
        double calcProt = round1(proteinPer100 * ratio);
        double calcCarbs = round1(carbsPer100 * ratio);
        double calcFat = round1(fatPer100 * ratio);

        return new FoodMatch(
                barcode,
                displayName,
                kcalPer100,
                proteinPer100,
                carbsPer100,
                fatPer100,
                servingQty,
                servingLabel,
                calcCal,
                calcProt,
                calcCarbs,
                calcFat,
                portionText,
                fromCache
        );
    }

    private static double resolveKitchenUnitMass(String unitRaw, double unitQty, double servingQty) {
        String u = normalizeForSearch(unitRaw);
        if (u.isEmpty() || "adet".equals(u) || "tane".equals(u) || "piece".equals(u) || "pieces".equals(u)) {
            return unitQty > 0 ? unitQty : 100.0;
        }
        if ("porsiyon".equals(u) || "tabak".equals(u) || "serving".equals(u) || "servings".equals(u)
                || "paket".equals(u) || "pack".equals(u) || "packet".equals(u)
                || "kutu".equals(u) || "can".equals(u) || "bar".equals(u)) {
            return servingQty > 0 ? servingQty : 150.0;
        }
        if ("dilim".equals(u) || "slice".equals(u) || "slices".equals(u)) {
            return (unitQty > 0 && unitQty <= 250) ? unitQty : 30.0;
        }
        if ("kepce".equals(u) || "ladle".equals(u)) {
            return 150.0;
        }
        if ("kase".equals(u) || "bowl".equals(u) || "bowls".equals(u)) {
            return (servingQty >= 120 && servingQty <= 350) ? servingQty : 250.0;
        }
        if ("cay bardagi".equals(u)) {
            return 100.0;
        }
        if ("su bardagi".equals(u) || "bardak".equals(u) || "fincan".equals(u)
                || "cup".equals(u) || "cups".equals(u) || "glass".equals(u) || "glasses".equals(u)) {
            return (servingQty >= 60 && servingQty <= 300) ? servingQty : 200.0;
        }
        if ("yemek kasigi".equals(u) || "yk".equals(u) || "kasik".equals(u) || "tbsp".equals(u)) {
            return (unitQty > 0 && unitQty <= 25) ? unitQty : 15.0;
        }
        if ("tatli kasigi".equals(u) || "tk".equals(u) || "tsp".equals(u)) {
            return 5.0;
        }
        if ("avuc".equals(u) || "handful".equals(u)) {
            return 25.0;
        }
        return unitQty > 0 ? unitQty : 100.0;
    }

    private static boolean isLiquidUnit(String unitRaw, String servingLabel) {
        String u = normalizeForSearch(unitRaw);
        if ("kepce".equals(u) || "cay bardagi".equals(u) || "su bardagi".equals(u)
                || "bardak".equals(u) || "fincan".equals(u) || "cup".equals(u) || "glass".equals(u)) {
            return true;
        }
        return servingLabel != null && servingLabel.toLowerCase(Locale.ROOT).contains("ml");
    }

    private static String formatCount(double count) {
        if (Math.abs(count - Math.round(count)) < 0.05) {
            return String.valueOf(Math.round(count));
        }
        return String.format(Locale.US, "%.1f", count);
    }

    static ParsedInput parseUserInput(String rawInput) {
        ParsedInput out = new ParsedInput();
        String working = rawInput.trim();

        Matcher metricM = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(gr|g|gram|grams|ml)\\b").matcher(working);
        if (metricM.find()) {
            try {
                out.explicitGramsOrMl = Double.parseDouble(metricM.group(1).replace(",", "."));
                String u = metricM.group(2).toLowerCase(Locale.ROOT);
                out.unitSuffix = u.equals("ml") ? "ml" : "g";
                working = working.replace(metricM.group(0), " ");
            } catch (Exception ignored) {
            }
        }

        if (out.explicitGramsOrMl < 0) {
            Matcher bigMetricM = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(l|lt|litre|liter|liters|kg)\\b").matcher(working);
            if (bigMetricM.find()) {
                try {
                    double val = Double.parseDouble(bigMetricM.group(1).replace(",", "."));
                    out.explicitGramsOrMl = val * 1000.0;
                    String u = bigMetricM.group(2).toLowerCase(Locale.ROOT);
                    out.unitSuffix = u.equals("kg") ? "g" : "ml";
                    working = working.replace(bigMetricM.group(0), " ");
                } catch (Exception ignored) {
                }
            }
        }

        if (out.explicitGramsOrMl < 0) {
            Matcher countM = Pattern.compile(
                    "(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(yemek\\s+kaşığı|yemek\\s+kasigi|tatlı\\s+kaşığı|tatli\\s+kasigi|çay\\s+bardağı|cay\\s+bardagi|su\\s+bardağı|su\\s+bardagi|adet|tane|bardak|kase|fincan|paket|dilim|kutu|porsiyon|tabak|kepçe|kepce|kaşık|kasik|avuç|avuc|yk|tk|piece|pieces|cup|cups|glass|glasses|bowl|bowls|pack|packs|packet|packets|slice|slices|can|cans|bar|bars|serving|servings|tbsp|tsp|handful)\\b"
            ).matcher(working);
            if (countM.find()) {
                try {
                    out.explicitCount = Double.parseDouble(countM.group(1).replace(",", "."));
                    out.countUnitName = countM.group(2).toLowerCase(Locale.forLanguageTag("tr-TR")).replaceAll("\\s+", " ");
                    working = working.replace(countM.group(0), " ");
                } catch (Exception ignored) {
                }
            }
        }

        if (out.explicitGramsOrMl < 0 && out.explicitCount < 0) {
            Matcher leadingNum = Pattern.compile("^(\\d+(?:[.,]\\d+)?)\\s+(.+)$").matcher(working.trim());
            if (leadingNum.find()) {
                try {
                    double num = Double.parseDouble(leadingNum.group(1).replace(",", "."));
                    if (num >= 25) {
                        out.explicitGramsOrMl = num;
                        out.unitSuffix = "g";
                    } else if (num > 0) {
                        out.explicitCount = num;
                    }
                    working = leadingNum.group(2);
                } catch (Exception ignored) {
                }
            }
        }

        out.cleanQuery = working.replaceAll("\\s+", " ").trim();
        return out;
    }

    private static synchronized void batchSaveProductsToCache(Context context, List<FoodMatch> newMatches) {
        if (context == null || newMatches == null || newMatches.isEmpty()) return;
        try {
            List<FoodMatch> currentRam = ensureRamIndexLoaded(context);
            List<FoodMatch> updatedRam = new ArrayList<>();
            JSONArray nextJson = new JSONArray();
            Set<String> addedNormNames = new HashSet<>();

            for (FoodMatch m : newMatches) {
                if (updatedRam.size() >= MAX_CACHE_ITEMS) break;
                String norm = normalizeForSearch(m.displayName);
                if (addedNormNames.contains(norm)) continue;
                addedNormNames.add(norm);
                updatedRam.add(m);
                nextJson.put(toCacheJson(m));
            }

            for (FoodMatch old : currentRam) {
                if (updatedRam.size() >= MAX_CACHE_ITEMS) break;
                String oldNorm = normalizeForSearch(old.displayName);
                if (!addedNormNames.contains(oldNorm)) {
                    addedNormNames.add(oldNorm);
                    updatedRam.add(old);
                    nextJson.put(toCacheJson(old));
                }
            }

            RAM_PERSISTENT_INDEX = updatedRam;
            SharedPreferences prefs = context.getSharedPreferences(CACHE_PREF, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_CACHE_JSON, nextJson.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private static JSONObject toCacheJson(FoodMatch m) throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("b", m.barcode);
        obj.put("n", m.displayName);
        obj.put("k", m.kcalPer100);
        obj.put("p", m.proteinPer100);
        obj.put("c", m.carbsPer100);
        obj.put("f", m.fatPer100);
        obj.put("sq", m.servingQuantity);
        obj.put("sl", m.servingLabel);
        return obj;
    }

    private static List<FoodMatch> filterRamIndex(
            List<FoodMatch> source, ParsedInput parsed, Set<String> seenNormNames, int limit
    ) {
        List<FoodMatch> matches = new ArrayList<>();
        if (source == null || limit <= 0) return matches;

        String normQuery = normalizeForSearch(parsed.cleanQuery);
        for (FoodMatch base : source) {
            String normName = normalizeForSearch(base.displayName);
            if (normName.contains(normQuery) && !seenNormNames.contains(normName)) {
                seenNormNames.add(normName);
                matches.add(buildMatch(
                        base.barcode,
                        base.displayName,
                        base.kcalPer100,
                        base.proteinPer100,
                        base.carbsPer100,
                        base.fatPer100,
                        base.servingQuantity,
                        base.servingQuantity,
                        base.servingLabel,
                        parsed,
                        true
                ));
                if (matches.size() >= limit) break;
            }
        }
        return matches;
    }

    private static String normalizeForSearch(String input) {
        if (input == null) return "";
        String lower = input.toLowerCase(Locale.forLanguageTag("tr-TR"))
                .replace('ı', 'i')
                .replace('ğ', 'g')
                .replace('ü', 'u')
                .replace('ş', 's')
                .replace('ö', 'o')
                .replace('ç', 'c');
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").trim();
    }

    private static double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
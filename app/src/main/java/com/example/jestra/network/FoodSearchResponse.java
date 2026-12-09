package com.example.jestra.network;

import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FoodSearchResponse {

    @SerializedName("products")
    public List<ProductItem> products;

    public static class SingleProductResponse {
        @SerializedName("status")
        public int status;

        @SerializedName("code")
        public String code;

        @SerializedName("product")
        public ProductItem product;
    }

    public static class SafeDoubleAdapter extends TypeAdapter<Double> {
        private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)");

        private static boolean isUsable(double d) {
            return !Double.isNaN(d) && !Double.isInfinite(d);
        }

        @Override
        public void write(JsonWriter out, Double value) throws IOException {
            if (value == null || value.isNaN() || value.isInfinite()) {
                out.nullValue();
            } else {
                out.value(value);
            }
        }

        @Override
        public Double read(JsonReader in) throws IOException {
            JsonToken token = in.peek();
            if (token == JsonToken.NULL) {
                in.nextNull();
                return null;
            }
            if (token == JsonToken.NUMBER) {
                try {
                    double d = in.nextDouble();
                    return isUsable(d) ? d : null;
                } catch (Exception e) {
                    return null;
                }
            }
            if (token == JsonToken.STRING) {
                String raw = in.nextString();
                if (raw == null) return null;
                Matcher m = NUMBER_PATTERN.matcher(raw.trim());
                if (m.find()) {
                    try {
                        double d = Double.parseDouble(m.group(1).replace(",", "."));
                        return isUsable(d) ? d : null;
                    } catch (NumberFormatException ignored) {
                    }
                }
                return null;
            }
            in.skipValue();
            return null;
        }
    }

    public static class ProductItem {
        @SerializedName("code")
        public String code;

        @SerializedName("product_name")
        public String productName;

        @SerializedName("product_name_tr")
        public String productNameTr;

        @SerializedName("product_name_en")
        public String productNameEn;

        @SerializedName("generic_name")
        public String genericName;

        @SerializedName("brands")
        public String brands;

        @SerializedName("quantity")
        public String quantity;

        @SerializedName("serving_size")
        public String servingSize;

        @SerializedName("serving_quantity")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double servingQuantity;

        @SerializedName("nutriments")
        public Nutriments nutriments;

        public String getBestName() {
            boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
            String rawName = isTr
                    ? firstNonEmpty(productNameTr, productName, productNameEn, genericName)
                    : firstNonEmpty(productNameEn, productName, productNameTr, genericName);

            if (rawName == null) return null;
            rawName = rawName.trim();

            if (brands != null && !brands.trim().isEmpty()) {
                String primaryBrand = brands.split(",")[0].trim();
                if (!primaryBrand.isEmpty()
                        && !rawName.toLowerCase(Locale.ROOT).contains(primaryBrand.toLowerCase(Locale.ROOT))) {
                    return primaryBrand + " - " + rawName;
                }
            }
            return rawName;
        }

        public double getResolvedServingGramsOrMl() {
            if (servingQuantity != null && servingQuantity > 0 && servingQuantity <= 2000) {
                return servingQuantity;
            }
            double fromServingSize = parseGramsOrMlFromText(servingSize);
            if (fromServingSize > 0) return fromServingSize;

            // Tek porsiyonluk kutu/paketlerde (örn: 200 ml Meysu kutusu, 150 g somon paketi)
            double fromPackageQty = parseGramsOrMlFromText(quantity);
            if (fromPackageQty > 0 && fromPackageQty <= 500) {
                return fromPackageQty;
            }
            return 0.0;
        }

        public String getResolvedPortionLabel() {
            if (servingSize != null && !servingSize.trim().isEmpty()) {
                return servingSize.trim();
            }
            double srv = getResolvedServingGramsOrMl();
            if (srv > 0) {
                if (quantity != null && !quantity.trim().isEmpty() && parseGramsOrMlFromText(quantity) == srv) {
                    return quantity.trim();
                }
                return Math.round(srv) + "g";
            }
            return "";
        }

        private double parseGramsOrMlFromText(String text) {
            if (text == null || text.trim().isEmpty()) return 0.0;
            Matcher m = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(g|gr|ml)").matcher(text);
            if (m.find()) {
                try {
                    double val = Double.parseDouble(m.group(1).replace(",", "."));
                    if (val > 0 && val <= 2000) return val;
                } catch (Exception ignored) {
                }
            }
            Matcher bigM = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(l|lt|kg)").matcher(text);
            if (bigM.find()) {
                try {
                    double val = Double.parseDouble(bigM.group(1).replace(",", ".")) * 1000.0;
                    if (val > 0 && val <= 2000) return val;
                } catch (Exception ignored) {
                }
            }
            return 0.0;
        }

        private String firstNonEmpty(String... values) {
            for (String v : values) {
                if (v != null && !v.trim().isEmpty()) {
                    return v.trim();
                }
            }
            return null;
        }
    }

    public static class Nutriments {
        @SerializedName("energy-kcal_100g")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double calories100g;

        @SerializedName("energy-kcal")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double caloriesFallback;

        @SerializedName("energy_100g")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double energyKj100g;

        @SerializedName("energy-kcal_serving")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double caloriesServing;

        @SerializedName("proteins_100g")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double proteins100g;

        @SerializedName("proteins_serving")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double proteinsServing;

        @SerializedName("carbohydrates_100g")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double carbs100g;

        @SerializedName("fat_100g")
        @JsonAdapter(SafeDoubleAdapter.class)
        public Double fat100g;

        public double getResolvedKcalPer100(double servingGrams) {
            if (calories100g != null && calories100g > 0 && calories100g <= 1000) return calories100g;
            if (caloriesFallback != null && caloriesFallback > 0 && caloriesFallback <= 1000) return caloriesFallback;
            if (energyKj100g != null && energyKj100g > 0) {
                double converted = energyKj100g / 4.184;
                if (converted <= 1000) return converted;
            }
            if (caloriesServing != null && caloriesServing > 0 && servingGrams > 0) {
                return (caloriesServing * 100.0) / servingGrams;
            }
            return 0.0;
        }

        public double getResolvedProteinPer100(double servingGrams) {
            if (proteins100g != null && proteins100g >= 0 && proteins100g <= 100) return proteins100g;
            if (proteinsServing != null && proteinsServing >= 0 && servingGrams > 0) {
                return (proteinsServing * 100.0) / servingGrams;
            }
            return 0.0;
        }

        public double getResolvedCarbsPer100() {
            return (carbs100g != null && carbs100g >= 0 && carbs100g <= 100) ? carbs100g : 0.0;
        }

        public double getResolvedFatPer100() {
            return (fat100g != null && fat100g >= 0 && fat100g <= 100) ? fat100g : 0.0;
        }
    }
}
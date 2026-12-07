# --- Gson & OpenFoodFacts Ağ Modelleri ---
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses
-keep class com.example.jestra.network.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class * extends com.google.gson.TypeAdapter {
    public <init>();
}

# --- Retrofit & OkHttp ---
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keep interface com.example.jestra.network.OpenFoodApiService { *; }
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**

# --- Room Veritabanı & Entity Sınıfları ---
-keep class com.example.jestra.data.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# --- Widget & UI Sınıfları ---
-keep class com.example.jestra.widget.** { *; }
-keep class com.example.jestra.ui.** { *; }

# --- ML Kit & CameraX ---
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
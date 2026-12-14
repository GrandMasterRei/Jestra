# Jestra — Akıllı Beslenme, Su Takibi ve Ana Ekran Widget Uygulaması

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Dil](https://img.shields.io/badge/Dil-Java-ED8B00?logo=openjdk&logoColor=white)](https://www.java.com)
[![Veritabanı](https://img.shields.io/badge/Veritaban%C4%B1-Room_%2F_SQLite-003B57?logo=sqlite&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![ML Kit](https://img.shields.io/badge/ML_Kit-Barkod_Tarama-4285F4?logo=google&logoColor=white)](https://developers.google.com/ml-kit)
[![Testler](https://img.shields.io/badge/Testler-JUnit4_%7C_Robolectric_%7C_Espresso-25A162)](https://developer.android.com/training/testing)

**[English](README.md) | [Türkçe](README.tr.md)**

**Jestra**, günlük kalori, protein, makro ve su tüketimini minimum etkileşimle takip etmek amacıyla geliştirilmiş yerel (native) bir Android uygulamasıdır. Mobil Programlama projesi olarak geliştirilen ve gerçek günlük kullanıma uygun mimariyle tasarlanan uygulama; **Etkileşimli Ana Ekran Widget'ı**, **CameraX + ML Kit Barkod Tarayıcısı**, **Hibrit Yerel/Bulut Besin Arama Motoru**, **Zamanlanmış Hatırlatıcı Bildirimleri** ve **Otomatik Diyet Planı PDF/Metin Ayrıştırıcısı** ile saniyeler içinde öğün ve su kaydı yapılmasını sağlar.

---

## Temel Özellikler

- **Etkileşimli Ana Ekran Widget'ı (`JestraWidgetProvider` & `WidgetQuickAddActivity`)**
  - Günlük kalori, protein ve su hedeflerini doğrudan Android ana ekranı üzerinden canlı takip etme.
  - Sıradaki aktif öğünü tek dokunuşla tamamlama, tek tıkla su ekleme, yanlış işlemleri geri alma (Undo) ve hızlı besin ekleme penceresini açma.
- **Hibrit Besin Arama ve Barkod Tarayıcı (`GlobalFoodRepository` & `BarcodeScannerActivity`)**
  - Canlı **OpenFoodFacts API** sorgularını gömülü çevrimdışı SQLite besin kataloğu (`jestra_foods.db`) ile birleştirerek hızlı Türk ve dünya mutfağı eşleştirmesi sunma.
  - **CameraX + Google ML Kit** altyapısıyla `EAN-13`, `EAN-8`, `UPC-A`, `UPC-E`, `Code-128`, `Code-39` barkodlarını gerçek zamanlı okuma, manuel barkod girişi ve gramaj bazlı otomatik kalori/makro ölçekleme.
- **Otomatik Diyet Planı İçe Aktarıcı (`DietPlanImporter`)**
  - Diyetisyen **PDF dosyalarını**, **`.txt` belgelerini** veya yapıştırılan metin listelerini otomatik analiz ederek zaman aralıklı öğün şablonlarına (Kahvaltı, Öğle, Akşam, Ara Öğün) dönüştürme.
- **Akıllı Öğün Zamanlaması, Hatırlatıcılar ve Lifecycle Koruması**
  - `AlarmManager` ve `ReminderReceiver` tabanlı günlük su/öğün hatırlatıcı bildirimleri ile kategori bazlı `NotificationHelper` ve `SoundHelper` geri bildirimleri.
  - Ekran döndürme (orientation change) sırasında veri kaybını önleyen `ViewModel` ve `onSaveInstanceState` yönetimi ile uygulama içi anlık **Türkçe / İngilizce** dil değişimi.
- **Bilimsel Kalori ve Hidrasyon Hesaplayıcı (`NutritionCalculator`)**
  - BMR/TDEE formülleri, aktivite düzeyi ve hedefe (`Kilo Verme`, `Koruma`, `Kilo Alma`) göre günlük kalori, protein ve su hedefi hesaplama; Metrik (`cm`, `kg`) ve Emperyal (`in`, `lbs`) birim desteği.

---

## Sistem Mimarisi

```text
app/src/
├── main/java/com/example/jestra/
│   ├── data/          # Room veritabanı, DAO, tablolar (User, MealPlan, MealItem, DailyLog, QuickTrigger) ve SessionManager
│   ├── network/       # Retrofit istemcisi, OpenFoodFacts API servisi, FoodCatalogHelper ve GlobalFoodRepository
│   ├── service/       # NotificationHelper, ReminderReceiver (AlarmManager) ve SoundHelper
│   ├── ui/            # Ekranlar, ViewModel sınıfları ve Adapter yapıları (Main, Login, Register, Templates, MealDetail, History, Settings, Scanner, QuickAdd)
│   ├── util/          # NutritionCalculator, PasswordHasher (PBKDF2) ve DietPlanImporter (çok iş parçacıklı PDF/metin ayrıştırıcı)
│   └── widget/        # JestraWidgetProvider (AppWidgetProvider ve yerelleştirme sarmalayıcısı)
├── test/              # JUnit 4 + Robolectric birim testleri (Hesaplayıcı, Hash, Veritabanı mantığı, Çevrimdışı katalog, PDF/metin ayrıştırıcı)
└── androidTest/       # Espresso arayüz (UI) ve ekran döndürme testleri
```

---

## Teknoloji Yığını ve Ortam

| Katman | Teknolojiler |
| :--- | :--- |
| **Dil ve Arayüz** | Java, AndroidX AppCompat, Material Components, ViewModel, Edge-to-Edge WindowInsets |
| **Yerel Depolama** | Room Persistence Library (SQLite), Gömülü `jestra_foods.db`, SharedPreferences |
| **Ağ ve Ayrıştırma** | Retrofit 2, OkHttp 3, Gson (`SafeDoubleAdapter`), Eşzamanlı Thread Havuzları |
| **Görüntü İşleme ve PDF** | CameraX, Google ML Kit Barkod Tarama, Yerel PDF Metin Çıkarımı |
| **Sistem ve Test** | `AppWidgetProvider`, `AlarmManager`, `NotificationManager`, JUnit 4, Robolectric, Espresso |
| **Hedef SDK** | `minSdk 26` (Android 8.0) — `targetSdk 37` |

---

## Geliştirici

**Ahmet Muharrem Kızıltepe** ([@GrandMasterRei](https://github.com)) tarafından geliştirilmiştir.
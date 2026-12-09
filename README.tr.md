---

### 2. `README.tr.md` (Türkçe Dokümantasyon)

```markdown
# Jestra — Akıllı Beslenme, Su Takibi ve Ana Ekran Widget Uygulaması

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Dil](https://img.shields.io/badge/Dil-Java-ED8B00?logo=openjdk&logoColor=white)](https://www.java.com)
[![Veritabanı](https://img.shields.io/badge/Veritaban%C4%B1-Room%20SQLite-003B57?logo=sqlite&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![ML Kit](https://img.shields.io/badge/Taray%C4%B1c%C4%B1-CameraX%20%2B%20ML%20Kit-4285F4?logo=google&logoColor=white)](https://developers.google.com/ml-kit)
[![API](https://img.shields.io/badge/API-OpenFoodFacts-FF6F00)](https://world.openfoodfacts.org)

**[English](README.md) | [Türkçe](README.tr.md)**

**Jestra**, günlük kalori, protein, makro ve su tüketimini minimum etkileşimle takip etmek için geliştirilmiş yerel (native) bir Android uygulamasıdır. **Etkileşimli Ana Ekran Widget'ı**, **CameraX + ML Kit Barkod Tarayıcısı**, **Hibrit Yerel/Bulut Besin Arama Motoru** ve **Otomatik Diyet Listesi PDF/Metin Ayrıştırıcısı** sayesinde uygulamayı açmaya gerek kalmadan saniyeler içinde öğün ve su kaydı yapılmasını sağlar.

---

## Öne Çıkan Özellikler

- **Etkileşimli Ana Ekran Widget'ı (`JestraWidgetProvider` & `WidgetQuickAddActivity`)**
    - Günlük kalori, protein ve su hedeflerini doğrudan telefon ana ekranından canlı takip etme.
    - Tek dokunuşla sıradaki öğünü tamamlama, tek tıkla su ekleme, yanlış işlemleri geri alma (Undo) ve hızlı besin ekleme penceresini açma.
- **Hibrit Besin Arama ve Barkod Tarayıcı (`GlobalFoodRepository` & `BarcodeScannerActivity`)**
    - **OpenFoodFacts API** sorgularını yerel Türk ve dünya mutfağı besin veritabanıyla birleştirerek çevrimiçi ve çevrimdışı hızlı sonuç üretme.
    - **CameraX + Google ML Kit** altyapısıyla `EAN-13`, `EAN-8`, `UPC-A`, `UPC-E`, `Code-128` barkodlarını gerçek zamanlı okuma ve gramaj bazlı otomatik kalori/makro ölçekleme.
- **Otomatik Diyet Planı İçe Aktarıcı (`DietPlanImporter`)**
    - Diyetisyen **PDF dosyalarını**, **`.txt` belgelerini** veya yapıştırılan metin listelerini otomatik analiz ederek zaman aralıklı öğün şablonlarına (Kahvaltı, Öğle, Akşam, Ara Öğün) dönüştürme.
- **Bilimsel Kalori ve Hidrasyon Hesaplayıcı (`NutritionCalculator`)**
    - BMR/TDEE, aktivite düzeyi ve hedefe (`Kilo Verme`, `Koruma`, `Kilo Alma`) göre günlük kalori, protein ve su hedefi hesaplama; Metrik (`cm`, `kg`) ve Emperyal (`in`, `lbs`) birim desteği.
- **Akıllı Öğün Zamanlaması ve Çift Dil Desteği**
    - Zaman aralığı geçen öğünlerin otomatik yönetimi, geçmiş kayıt inceleme, bildirim/ses geri bildirimleri ve uygulama içi anlık **Türkçe / İngilizce** dil değişimi.

---

## Mimari ve Paket Yapısı

```text
app/src/main/java/com/example/jestra/
├── data/          # Room veritabanı, DAO, tablolar (User, MealPlan, MealItem, DailyLog, QuickTrigger) ve SessionManager
├── network/       # Retrofit istemcisi, OpenFoodFacts API servisi, SafeDoubleAdapter ve hibrit besin deposu
├── service/       # NotificationHelper ve kategori bazlı SoundHelper
├── ui/            # Ekranlar (Main, Login, Register, Templates, MealDetail, History, Settings, Scanner, QuickAdd) ve Adapter sınıfları
├── util/          # NutritionCalculator (BMR/TDEE/makro hesaplama) ve DietPlanImporter (çok iş parçacıklı PDF/metin ayrıştırıcı)
└── widget/        # JestraWidgetProvider (AppWidgetProvider ve yerelleştirme sarmalayıcısı)
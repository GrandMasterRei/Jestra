# Jestra — Home Screen Nutrition, Meal & Hydration Tracker

![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026--37)-3DDC84?logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Language-Java%2011-ED8B00?logo=openjdk&logoColor=white)
![Architecture](https://img.shields.io/badge/Storage-Room%20SQLite%20%2B%20LiveData-4285F4)
![API](https://img.shields.io/badge/Food%20DB-OpenFoodFacts%20v2-orange)
![Vision](https://img.shields.io/badge/Scanner-CameraX%20%2B%20ML%20Kit-0F9D58)

**Jestra** is an offline-first Android nutrition, meal planning, and hydration tracking application designed around **zero-friction logging directly from the home screen**. Instead of forcing users to navigate through multiple screens for every glass of water or snack, Jestra brings real-time macro progress, scheduled meal checklists, quick food parsing, and barcode scanning straight to an interactive Android AppWidget.

---

## Key Features

### Interactive Home Screen Widget (`JestraWidgetProvider`)
* **One-Tap Hydration & Meal Logging:** Log customizable water portions or mark scheduled meals as completed directly from the home screen with instant **Undo** support.
* **Lightweight Quick-Add Overlay (`WidgetQuickAddActivity`):** Opens a floating overlay without bringing the main application task to the foreground, allowing fast food/water entry and returning straight to the launcher.
* **Smart Auto-Skip Engine:** Automatically marks missed meal time windows as skipped and allows one-tap restoration or retroactive completion.

### Hybrid Food & Nutrition Search Engine (`GlobalFoodRepository`)
* **Natural Language Portion Parser:** Understands unit-aware queries in both Turkish and English (e.g., `200g tavuk göğsü`, `3 haşlanmış yumurta`, `1 kase yoğurt`, `2 slices bread`).
* **Whole-Food Reference Dictionary + OpenFoodFacts v2:** Resolves common unprocessed foods immediately from a built-in reference table while querying regional (`tr.openfoodfacts.org`) and global (`world.openfoodfacts.org`) v2 APIs in parallel using an `ExecutorCompletionService` race pattern.
* **Multi-Layer Caching:** Combines an in-memory `LruCache`, persistent `SharedPreferences` index, and OkHttp disk cache for instant offline/repeat lookups.

### Real-Time Barcode Scanner (`BarcodeScannerActivity`)
* Built with **CameraX** and **Google ML Kit Barcode Scanning** to detect packaged product barcodes (EAN-13, EAN-8, UPC-A/E) and fetch per-100g and per-serving macro breakdowns automatically.

### Smart Diet Plan Importer (`DietPlanImporter`)
* **Custom Pure-Java PDF & Text Parser:** Extracts text streams from dietitian PDF documents (supporting `FlateDecode` inflation, `ToUnicode` CMap `bfchar`/`bfrange` glyph decoding, and Windows-1254 octal escapes) as well as pasted plain text.
* Automatically groups foods into time-windowed meals (`Breakfast`, `Lunch`, `Snack`, `Dinner`), calculates total calories/protein, and populates the user's daily meal plan.

### Scientific Goal Calculator & Bilingual UI
* Computes **BMR**, **TDEE**, **BMI** target health warnings, and daily calorie, protein, and hydration targets from metric (`cm/kg`) or imperial (`in/lbs`) body metrics.
* Full runtime localization in **English** and **Turkish** (`System Auto`, `EN`, `TR`).

---

## Tech Stack

| Category | Technology / Library | Purpose |
| :--- | :--- | :--- |
| **Language & SDK** | Java 11, Android SDK 26–37 | Core application logic & modern Android APIs |
| **Local Persistence** | Room (`2.6.1`), LiveData, ViewModel | Reactive SQLite ORM for users, logs, meal plans, and triggers |
| **Networking & Caching** | Retrofit (`2.11.0`), OkHttp (`4.12.0`), Gson | OpenFoodFacts v2 REST client with HTTP disk caching & resilient `TypeAdapter`s |
| **Camera & Vision** | CameraX (`1.3.4`), ML Kit Barcode (`17.3.0`) | Live camera preview and on-device barcode recognition |
| **Home Screen UI** | `AppWidgetProvider`, RemoteViews | Real-time home screen widget with custom broadcast actions |

---

## Project Structure

```text
app/src/main/java/com/example/jestra/
├── data/          # Room entities (DailyLog, MealPlan, MealItem, QuickTrigger, User), DAO, AppDatabase & SessionManager
├── network/       # OpenFoodApiService, FoodSearchResponse models, and GlobalFoodRepository
├── ui/            # MainActivity, TemplatesActivity, MealDetailActivity, HistoryActivity, SettingsActivity, WidgetQuickAddActivity & BarcodeScannerActivity
├── util/          # DietPlanImporter (PDF CMap & text parser) and scientific nutrition calculators
└── widget/        # JestraWidgetProvider (home screen widget state, actions & locale context)
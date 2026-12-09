# Jestra — Smart Nutrition, Hydration & Home Screen Widget Tracker

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Language-Java-ED8B00?logo=openjdk&logoColor=white)](https://www.java.com)
[![Architecture](https://img.shields.io/badge/Database-Room%20SQLite-003B57?logo=sqlite&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![ML Kit](https://img.shields.io/badge/Scanner-CameraX%20%2B%20ML%20Kit-4285F4?logo=google&logoColor=white)](https://developers.google.com/ml-kit)
[![API](https://img.shields.io/badge/API-OpenFoodFacts-FF6F00)](https://world.openfoodfacts.org)

**[English](README.md) | [Türkçe](README.tr.md)**

**Jestra** is a native Android nutrition, calorie, macro, and hydration tracking application engineered around speed and zero-friction daily logging. Featuring an interactive **Home Screen Widget**, a **CameraX + ML Kit Barcode Scanner**, a **Hybrid Local/Cloud Food Search Engine**, and an **Automated Diet Plan PDF/Text Importer**, Jestra lets users log meals and water in seconds without navigating deep menus.

---

## Key Features

- **Interactive Home Screen Widget (`JestraWidgetProvider` & `WidgetQuickAddActivity`)**
    - View real-time daily calorie, protein, and hydration progress directly from the Android home screen.
    - Complete scheduled meals with a single tap, log custom water portions, undo accidental actions, or launch an instant floating quick-add overlay.
- **Hybrid Food Search & Barcode Scanner (`GlobalFoodRepository` & `BarcodeScannerActivity`)**
    - Combines live **OpenFoodFacts API** queries with an offline-capable curated local database for instant Turkish and international food matching.
    - Real-time **CameraX + Google ML Kit** barcode scanning supporting `EAN-13`, `EAN-8`, `UPC-A`, `UPC-E`, `Code-128`, `Code-39`, and manual barcode entry with automatic portion scaling.
- **Automated Diet Plan Importer (`DietPlanImporter`)**
    - Extracts and parses structured meal plans from **PDF files**, **`.txt` documents**, or pasted plain text.
    - Automatically groups foods into time-windowed meals (Breakfast, Lunch, Dinner, Snacks) and resolves calories and macros concurrently.
- **Scientific Goal & Hydration Engine (`NutritionCalculator`)**
    - Calculates personalized daily calorie, protein, and water targets based on BMR/TDEE, activity level, and weight goal (`Lose`, `Maintain`, `Gain`) with full Metric (`cm`, `kg`) and Imperial (`in`, `lbs`) support.
- **Smart Meal Scheduling & Bilingual Localization**
    - Time-windowed meal tracking with automatic expiration handling, manual restore options, daily history logs, audio/notification feedback, and runtime **English / Turkish** switching.

---

## Architecture & Project Structure

Jestra follows a clean modular package structure backed by **Room (SQLite)**, **LiveData**, and **Retrofit2 / OkHttp3**:

```text
app/src/main/java/com/example/jestra/
├── data/          # Room database, DAO, entities (User, MealPlan, MealItem, DailyLog, QuickTrigger) & SessionManager
├── network/       # Retrofit client, OpenFoodFacts API service, SafeDoubleAdapter & hybrid food repository
├── service/       # NotificationHelper & category-aware SoundHelper
├── ui/            # Activities (Main, Login, Register, Templates, MealDetail, History, Settings, Scanner, QuickAdd) & Adapters
├── util/          # NutritionCalculator (BMR/TDEE/macros) & DietPlanImporter (multi-threaded PDF/text parser)
└── widget/        # JestraWidgetProvider (AppWidgetProvider & localization context wrapper)
# Jestra — Smart Nutrition, Hydration & Home Screen Widget App

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Language-Java-ED8B00?logo=openjdk&logoColor=white)](https://www.java.com)
[![Database](https://img.shields.io/badge/Database-Room_%2F_SQLite-003B57?logo=sqlite&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![ML Kit](https://img.shields.io/badge/ML_Kit-Barcode_Scanning-4285F4?logo=google&logoColor=white)](https://developers.google.com/ml-kit)
[![Tests](https://img.shields.io/badge/Tests-JUnit4_%7C_Robolectric_%7C_Espresso-25A162)](https://developer.android.com/training/testing)

**[English](README.md) | [Türkçe](README.tr.md)**

**Jestra** is a native Android nutrition, calorie, macro, and hydration tracking application designed around speed and zero-friction daily logging. Built as a Mobile Programming capstone project and engineered for real-world daily usage, Jestra combines an interactive **Home Screen Widget**, a **CameraX + ML Kit Barcode Scanner**, a **Hybrid Local/Cloud Food Search Engine**, **Scheduled Reminder Notifications**, and an **Automated Diet Plan PDF/Text Importer**.

---

## Core Capabilities

- **Interactive Home Screen Widget (`JestraWidgetProvider` & `WidgetQuickAddActivity`)**
  - Displays real-time daily calorie, protein, and hydration progress directly on the Android home screen.
  - Supports one-tap completion for the active scheduled meal, quick water intake logging, instant undo, and a floating quick-add overlay.
- **Hybrid Food Search & Barcode Scanner (`GlobalFoodRepository` & `BarcodeScannerActivity`)**
  - Pairs live **OpenFoodFacts API** lookups with a pre-packaged offline SQLite catalog (`jestra_foods.db`) for fast Turkish and international food matching.
  - Real-time **CameraX + Google ML Kit** barcode scanning (`EAN-13`, `EAN-8`, `UPC-A`, `UPC-E`, `Code-128`, `Code-39`) plus manual barcode entry and custom gram scaling.
- **Automated Diet Plan Importer (`DietPlanImporter`)**
  - Extracts and parses structured dietitian plans from **PDF files**, **`.txt` documents**, or pasted text.
  - Groups items into time-windowed meals (Breakfast, Lunch, Dinner, Snacks) and resolves calories and macros concurrently.
- **Smart Scheduling, Notifications & Lifecycle Resilience**
  - Daily scheduled meal and hydration reminders powered by `AlarmManager` + `ReminderReceiver`, alongside category-aware `NotificationHelper` and `SoundHelper` feedback.
  - Configuration-change and screen-rotation state preservation via `ViewModel` and `onSaveInstanceState`, plus runtime **English / Turkish** switching.
- **Scientific Goal & Hydration Calculator (`NutritionCalculator`)**
  - Computes personalized daily calorie, protein, and water targets using BMR/TDEE formulas, activity levels, and weight goals (`Lose`, `Maintain`, `Gain`) across Metric (`cm`, `kg`) and Imperial (`in`, `lbs`) units.

---

## System Architecture

```text
app/src/
├── main/java/com/example/jestra/
│   ├── data/          # Room database, DAO, entities (User, MealPlan, MealItem, DailyLog, QuickTrigger) & SessionManager
│   ├── network/       # Retrofit client, OpenFoodFacts API service, FoodCatalogHelper & GlobalFoodRepository
│   ├── service/       # NotificationHelper, ReminderReceiver (AlarmManager) & SoundHelper
│   ├── ui/            # Activities, ViewModels & Adapters (Main, Login, Register, Templates, MealDetail, History, Settings, Scanner, QuickAdd)
│   ├── util/          # NutritionCalculator, PasswordHasher (PBKDF2) & DietPlanImporter (multi-threaded PDF/text parser)
│   └── widget/        # JestraWidgetProvider (AppWidgetProvider & localization context wrapper)
├── test/              # JUnit 4 + Robolectric unit tests (Calculator, Hasher, Database logic, Offline catalog, PDF/text importer)
└── androidTest/       # Espresso UI & orientation-change instrumentation tests
```

---

## Tech Stack & Environment

| Layer | Technologies |
| :--- | :--- |
| **Language & UI** | Java, AndroidX AppCompat, Material Components, ViewModel, Edge-to-Edge WindowInsets |
| **Local Storage** | Room Persistence Library (SQLite), Pre-populated `jestra_foods.db`, SharedPreferences |
| **Networking** | Retrofit 2, OkHttp 3, Gson (`SafeDoubleAdapter`), Concurrent Executor Pools |
| **Vision & Parsing** | CameraX, Google ML Kit Barcode Scanning, Native PDF Text Extraction |
| **System & Testing** | `AppWidgetProvider`, `AlarmManager`, `NotificationManager`, JUnit 4, Robolectric, Espresso |
| **Target SDK** | `minSdk 26` (Android 8.0) — `targetSdk 37` |

---

## Author

Developed by **Ahmet Muharrem Kızıltepe** ([@GrandMasterRei](https://github.com)).
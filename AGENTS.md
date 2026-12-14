# Jestra Project Context
- Stack: Android (Java), Room (AppDatabase v1), Retrofit2 (OpenFoodFacts), CameraX + ML Kit, AppWidget.
- Architecture: Clean package structure (`data`, `network`, `service`, `ui`, `util`, `widget`). Do NOT duplicate classes across packages.
- Rules:
  1. Never scan the whole codebase; read ONLY the files specified in the prompt.
  2. Always use `strings.xml` (EN + `values-tr`) and `@color/...` instead of hardcoded strings/hex.
  3. Keep responses concise and modify files directly using minimal diffs.

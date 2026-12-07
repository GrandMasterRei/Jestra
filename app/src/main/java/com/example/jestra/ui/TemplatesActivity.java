package com.example.jestra.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealItem;
import com.example.jestra.data.MealPlan;
import com.example.jestra.data.QuickTrigger;
import com.example.jestra.data.SessionManager;
import com.example.jestra.util.DietPlanImporter;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TemplatesActivity extends AppCompatActivity {

    private AppDatabase db;
    private int userId;
    private QuickTrigger waterTrigger;
    private TextView tvWaterAmount;

    private List<MealPlan> cachedMeals = new ArrayList<>();
    private List<DailyLog> cachedTodayLogs = new ArrayList<>();
    private MealPlanAdapter adapter;

    private final ActivityResultLauncher<String[]> pickDietFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleSelectedDietUri);

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_templates);

        SessionManager sessionManager = new SessionManager(this);
        userId = sessionManager.getUserId();
        db = AppDatabase.getDatabase(this);

        tvWaterAmount = findViewById(R.id.tvWaterAmount);
        Button btnResetPlan = findViewById(R.id.btnResetPlan);
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        if (btnResetPlan != null) {
            btnResetPlan.setText(isTr ? "Sıfırla" : "Reset");
            btnResetPlan.setOnClickListener(v -> showResetPlanDialog());
        }

        RecyclerView rvMeals = findViewById(R.id.rvMealPlans);
        rvMeals.setLayoutManager(new LinearLayoutManager(this));

        adapter = new MealPlanAdapter(new MealPlanAdapter.OnMealActionListener() {
            @Override
            public void onEditMeal(MealPlan plan) {
                Intent intent = new Intent(TemplatesActivity.this, MealDetailActivity.class);
                intent.putExtra("MEAL_PLAN_ID", plan.id);
                startActivity(intent);
            }

            @Override
            public void onSkipMeal(MealPlan plan) {
                AppDatabase.databaseWriteExecutor.execute(() -> {
                    List<DailyLog> currentLogs = db.appDao().getDailyLogsSync(userId, AppDatabase.getTodayDateString());
                    for (DailyLog log : currentLogs) {
                        if (log.mealPlanId == plan.id && ("SKIPPED_MEAL".equals(log.category) || "MEAL".equals(log.category))) {
                            return;
                        }
                    }
                    String localized = AppDatabase.localizeMealName(TemplatesActivity.this, plan.mealName);
                    DailyLog skipLog = new DailyLog(
                            userId, plan.id, localized, "SKIPPED_MEAL",
                            0, 0.0, 0, System.currentTimeMillis(), AppDatabase.getTodayDateString()
                    );
                    db.appDao().insertLog(skipLog);
                    JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
                    runOnUiThread(() -> Toast.makeText(TemplatesActivity.this,
                            getString(R.string.meal_skipped_toast, localized), Toast.LENGTH_SHORT).show());
                });
            }

            @Override
            public void onUndoSkipMeal(int skipLogId, MealPlan plan) {
                String localized = AppDatabase.localizeMealName(TemplatesActivity.this, plan.mealName);
                boolean tr = Locale.getDefault().getLanguage().startsWith("tr");

                new AlertDialog.Builder(TemplatesActivity.this)
                        .setTitle(localized)
                        .setMessage(tr
                                ? "Bu öğünün atlandı durumunu nasıl düzeltmek istersin?"
                                : "How would you like to restore this skipped meal?")
                        .setPositiveButton(tr ? "Tamamlandı İşaretle" : "Mark Completed", (d, w) ->
                                AppDatabase.databaseWriteExecutor.execute(() -> {
                                    db.appDao().deleteLogById(skipLogId);
                                    AppDatabase.markMealManuallyRestored(TemplatesActivity.this, plan.id);
                                    DailyLog completed = new DailyLog(
                                            userId, plan.id, localized, "MEAL",
                                            plan.totalCalories, plan.totalProtein, 0.0, 0.0, 0,
                                            System.currentTimeMillis(), AppDatabase.getTodayDateString()
                                    );
                                    db.appDao().insertLog(completed);
                                    JestraWidgetProvider.setUndoVisible(TemplatesActivity.this, true);
                                    JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
                                }))
                        .setNeutralButton(tr ? "Tekrar Aktif Et" : "Re-activate", (d, w) ->
                                AppDatabase.databaseWriteExecutor.execute(() -> {
                                    db.appDao().deleteLogById(skipLogId);
                                    AppDatabase.markMealManuallyRestored(TemplatesActivity.this, plan.id);
                                    JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
                                    runOnUiThread(() -> Toast.makeText(TemplatesActivity.this,
                                            getString(R.string.meal_restored_toast, localized), Toast.LENGTH_SHORT).show());
                                }))
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show();
            }

            @Override
            public void onDeleteMeal(MealPlan plan) {
                String localized = AppDatabase.localizeMealName(TemplatesActivity.this, plan.mealName);
                new AlertDialog.Builder(TemplatesActivity.this)
                        .setTitle(getString(R.string.delete_meal_title))
                        .setMessage(getString(R.string.delete_meal_msg, localized))
                        .setPositiveButton(getString(R.string.delete_btn), (d, w) -> AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().deleteMealItemsByPlanId(plan.id);
                            db.appDao().deleteMealPlan(plan);
                            JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
                        }))
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show();
            }
        });
        rvMeals.setAdapter(adapter);

        AppDatabase.databaseWriteExecutor.execute(() -> {
            AppDatabase.syncDefaultNamesForUser(this, db.appDao(), userId);
            AppDatabase.autoSkipExpiredMealsSync(this, db.appDao(), userId);
        });

        db.appDao().getQuickTriggersLive(userId).observe(this, triggers -> {
            if (triggers == null) return;
            for (QuickTrigger t : triggers) {
                if ("WATER".equals(t.category)) {
                    waterTrigger = t;
                    tvWaterAmount.setText(getString(R.string.one_tap_water_format, t.waterMl));
                    break;
                }
            }
        });

        db.appDao().getMealPlansLive(userId).observe(this, meals -> {
            cachedMeals = new ArrayList<>();
            if (meals != null) {
                for (MealPlan m : meals) {
                    m.mealName = AppDatabase.localizeMealName(this, m.mealName);
                    cachedMeals.add(m);
                }
            }
            adapter.updateData(cachedMeals, cachedTodayLogs);
        });

        db.appDao().getDailyLogsLive(userId, AppDatabase.getTodayDateString()).observe(this, logs -> {
            cachedTodayLogs = logs != null ? logs : new ArrayList<>();
            adapter.updateData(cachedMeals, cachedTodayLogs);
        });

        findViewById(R.id.btnImportDietPdf).setOnClickListener(v ->
                pickDietFileLauncher.launch(new String[]{"application/pdf", "text/plain"}));
        findViewById(R.id.btnPasteDietText).setOnClickListener(v -> showPasteDietDialog());
        findViewById(R.id.btnEditWater).setOnClickListener(v -> showWaterEditDialog());
        findViewById(R.id.btnAddExtraMeal).setOnClickListener(v -> showAddExtraMealDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppDatabase.databaseWriteExecutor.execute(() ->
                AppDatabase.autoSkipExpiredMealsSync(this, db.appDao(), userId));
    }

    private void showResetPlanDialog() {
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        new AlertDialog.Builder(this)
                .setTitle(isTr ? "Öğün Planını Sıfırla" : "Reset Meal Plan")
                .setMessage(isTr
                        ? "Mevcut tüm öğün planlarını ve içindeki besinleri silmek istiyor musun?"
                        : "Do you want to clear all current meal plans and their items?")
                .setPositiveButton(isTr ? "Tamamen Temizle" : "Clear All", (d, w) ->
                        resetPlanInternal(false))
                .setNeutralButton(isTr ? "Varsayılana Dön" : "Restore Defaults", (d, w) ->
                        resetPlanInternal(true))
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void resetPlanInternal(boolean restoreDefaults) {
        final Context appCtx = getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<MealPlan> existing = db.appDao().getMealPlansSync(userId);
            for (MealPlan old : existing) {
                db.appDao().deleteMealItemsByPlanId(old.id);
            }
            db.appDao().deleteAllMealPlansForUser(userId);

            if (restoreDefaults) {
                db.appDao().insertMealPlan(new MealPlan(userId, "Kahvaltı", "TICK", 7, 11, 1));
                db.appDao().insertMealPlan(new MealPlan(userId, "Öğle Yemeği", "TICK", 12, 16, 2));
                db.appDao().insertMealPlan(new MealPlan(userId, "Akşam Yemeği", "TICK", 17, 22, 3));
                AppDatabase.syncDefaultNamesForUser(appCtx, db.appDao(), userId);
            }

            JestraWidgetProvider.refreshAllWidgets(appCtx);
        });
    }

    private void handleSelectedDietUri(Uri uri) {
        if (uri == null) return;
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        AlertDialog loading = new AlertDialog.Builder(this)
                .setMessage(isTr ? "PDF / dosya çözümleniyor..." : "Analyzing PDF / file...")
                .setCancelable(false)
                .show();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            String text = DietPlanImporter.extractTextFromUri(this, uri);
            List<DietPlanImporter.ParsedMeal> parsed = DietPlanImporter.parseDietText(this, text);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    loading.dismiss();
                    showParsedMealsPreview(parsed);
                }
            });
        });
    }

    private void showPasteDietDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etDiet = new EditText(this);
        etDiet.setHint(getString(R.string.diet_text_dialog_hint));
        etDiet.setMinLines(4);
        etDiet.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        layout.addView(etDiet);

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.diet_text_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.analyze_btn), (d, w) -> {
                    final String input = etDiet.getText().toString();
                    AlertDialog loading = new AlertDialog.Builder(this)
                            .setMessage(isTr ? "Öğünler ve kaloriler hesaplanıyor..." : "Analyzing meals and calories...")
                            .setCancelable(false)
                            .show();

                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        List<DietPlanImporter.ParsedMeal> parsed = DietPlanImporter.parseDietText(this, input);
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                loading.dismiss();
                                showParsedMealsPreview(parsed);
                            }
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showParsedMealsPreview(List<DietPlanImporter.ParsedMeal> parsedMeals) {
        if (parsedMeals == null || parsedMeals.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_foods_found_toast), Toast.LENGTH_LONG).show();
            return;
        }

        StringBuilder preview = new StringBuilder();
        for (DietPlanImporter.ParsedMeal pm : parsedMeals) {
            preview.append(String.format(Locale.US, "• %s (%d kcal • %dg Protein)\n",
                    pm.mealName, pm.totalCalories, Math.round(pm.totalProtein)));
            for (String item : pm.matchedItems) {
                preview.append("   - ").append(item).append("\n");
            }
            preview.append("\n");
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.detected_plan_title))
                .setMessage(preview.toString().trim())
                .setPositiveButton(getString(R.string.apply_plan_btn), (d, w) -> applyImportedMeals(parsedMeals))
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void applyImportedMeals(List<DietPlanImporter.ParsedMeal> parsedMeals) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<MealPlan> existing = db.appDao().getMealPlansSync(userId);
            for (MealPlan old : existing) {
                db.appDao().deleteMealItemsByPlanId(old.id);
                db.appDao().deleteMealPlan(old);
            }

            for (DietPlanImporter.ParsedMeal pm : parsedMeals) {
                MealPlan newPlan = new MealPlan(userId, pm.mealName, "TICK",
                        pm.startHour, pm.endHour, pm.sortOrder);
                newPlan.totalCalories = pm.totalCalories;
                newPlan.totalProtein = pm.totalProtein;
                long newPlanId = db.appDao().insertMealPlan(newPlan);

                int itemCount = Math.max(1, pm.matchedItems.size());
                double fallbackProtPerItem = Math.round((pm.totalProtein / itemCount) * 10.0) / 10.0;

                for (String rawLine : pm.matchedItems) {
                    int kcal = 0;
                    try {
                        int openP = rawLine.lastIndexOf('(');
                        int kcalIdx = rawLine.lastIndexOf(" kcal");
                        if (openP != -1 && kcalIdx > openP) {
                            kcal = Integer.parseInt(rawLine.substring(openP + 1, kcalIdx).trim());
                        }
                    } catch (Exception ignored) {
                    }
                    String cleanName = rawLine.contains("(")
                            ? rawLine.substring(0, rawLine.lastIndexOf('(')).trim()
                            : rawLine;
                    db.appDao().insertMealItem(new MealItem(
                            (int) newPlanId, cleanName, 100, kcal, fallbackProtPerItem, 0.0, 0.0));
                }
            }

            AppDatabase.autoSkipExpiredMealsSync(this, db.appDao(), userId);
            JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
            runOnUiThread(() -> Toast.makeText(TemplatesActivity.this,
                    getString(R.string.meals_imported_toast, parsedMeals.size()), Toast.LENGTH_SHORT).show());
        });
    }

    private void showWaterEditDialog() {
        if (waterTrigger == null) return;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etMl = new EditText(this);
        etMl.setHint("ml (200, 500, 1000...)");
        etMl.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMl.setText(String.valueOf(waterTrigger.waterMl));
        layout.addView(etMl);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.widget_water_portion))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    int ml = 200;
                    try { ml = Integer.parseInt(etMl.getText().toString().trim()); } catch (Exception ignored) {}
                    if (ml > 0) {
                        waterTrigger.waterMl = ml;
                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().updateQuickTrigger(waterTrigger);
                            JestraWidgetProvider.refreshAllWidgets(TemplatesActivity.this);
                        });
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showAddExtraMealDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etName = new EditText(this);
        etName.setHint(getString(R.string.new_meal_name_hint));
        etName.setMaxLines(1);
        etName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        layout.addView(etName);

        EditText etStart = new EditText(this);
        etStart.setHint(getString(R.string.start_hour_hint));
        etStart.setInputType(InputType.TYPE_CLASS_NUMBER);
        layout.addView(etStart);

        EditText etEnd = new EditText(this);
        etEnd.setHint(getString(R.string.end_hour_hint));
        etEnd.setInputType(InputType.TYPE_CLASS_NUMBER);
        layout.addView(etEnd);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.new_meal_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.add_btn), (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, getString(R.string.enter_meal_name_toast), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int sH = 15, eH = 18;
                    try { sH = Integer.parseInt(etStart.getText().toString().trim()); } catch (Exception ignored) {}
                    try { eH = Integer.parseInt(etEnd.getText().toString().trim()); } catch (Exception ignored) {}

                    MealPlan newPlan = new MealPlan(userId, name, "TICK", sH, eH, 99);
                    AppDatabase.databaseWriteExecutor.execute(() -> db.appDao().insertMealPlan(newPlan));
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }
}
package com.example.jestra.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealItem;
import com.example.jestra.data.MealPlan;
import com.example.jestra.data.QuickTrigger;
import com.example.jestra.data.SessionManager;
import com.example.jestra.network.GlobalFoodRepository;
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
    private AlertDialog loadingDialog;

    private final ActivityResultLauncher<String[]> pickDietFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleSelectedDietUri);

    private void showLoading(String message) {
        dismissLoading();
        loadingDialog = new AlertDialog.Builder(this)
                .setMessage(message)
                .setCancelable(false)
                .show();
    }

    private void dismissLoading() {
        if (loadingDialog != null) {
            if (loadingDialog.isShowing()) {
                try {
                    loadingDialog.dismiss();
                } catch (IllegalArgumentException ignored) {
                }
            }
            loadingDialog = null;
        }
    }

    @Override
    protected void onDestroy() {
        dismissLoading();
        super.onDestroy();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_templates);

        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        SessionManager sessionManager = new SessionManager(this);
        userId = sessionManager.getUserId();
        db = AppDatabase.getDatabase(this);

        tvWaterAmount = findViewById(R.id.tvWaterAmount);
        Button btnResetPlan = findViewById(R.id.btnResetPlan);
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        if (btnResetPlan != null) {
            btnResetPlan.setText(isTr ? "S\u0131f\u0131rla" : "Reset");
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
                final Context appCtx = getApplicationContext();

                AppDatabase.databaseWriteExecutor.execute(() -> {
                    List<DailyLog> currentLogs = db.appDao().getDailyLogsSync(
                            userId,
                            AppDatabase.getTodayDateString()
                    );

                    for (DailyLog log : currentLogs) {
                        if (log.mealPlanId == plan.id &&
                                ("SKIPPED_MEAL".equals(log.category) ||
                                        "MEAL".equals(log.category))) {
                            return;
                        }
                    }

                    String localized = AppDatabase.localizeMealName(appCtx, plan.mealName);

                    DailyLog skipLog = new DailyLog(
                            userId,
                            plan.id,
                            localized,
                            "SKIPPED_MEAL",
                            0,
                            0.0,
                            0,
                            System.currentTimeMillis(),
                            AppDatabase.getTodayDateString()
                    );

                    db.appDao().insertLog(skipLog);
                    JestraWidgetProvider.refreshAllWidgets(appCtx);

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;

                        Toast.makeText(
                                TemplatesActivity.this,
                                getString(R.string.meal_skipped_toast, localized),
                                Toast.LENGTH_SHORT
                        ).show();
                    });
                });
            }

            @Override
            public void onUndoSkipMeal(int skipLogId, MealPlan plan) {
                final Context appCtx = getApplicationContext();

                String localized = AppDatabase.localizeMealName(
                        TemplatesActivity.this,
                        plan.mealName
                );

                boolean tr = Locale.getDefault().getLanguage().startsWith("tr");

                new AlertDialog.Builder(TemplatesActivity.this)
                        .setTitle(localized)
                        .setMessage(tr
                                ? "Bu \u00f6\u011f\u00fcn\u00fcn atland\u0131 durumunu nas\u0131l d\u00fczeltmek istersin?"
                                : "How would you like to restore this skipped meal?")
                        .setPositiveButton(
                                tr ? "Tamamland\u0131 \u0130\u015faretle" : "Mark Completed",
                                (d, w) -> AppDatabase.databaseWriteExecutor.execute(() -> {
                                    db.appDao().deleteLogById(skipLogId);

                                    AppDatabase.markMealManuallyRestored(appCtx, plan.id);

                                    DailyLog completed = new DailyLog(
                                            userId,
                                            plan.id,
                                            localized,
                                            "MEAL",
                                            plan.totalCalories,
                                            plan.totalProtein,
                                            0.0,
                                            0.0,
                                            0,
                                            System.currentTimeMillis(),
                                            AppDatabase.getTodayDateString()
                                    );

                                    db.appDao().insertLog(completed);

                                    JestraWidgetProvider.setUndoVisible(appCtx, true);
                                    JestraWidgetProvider.refreshAllWidgets(appCtx);
                                })
                        )
                        .setNeutralButton(
                                tr ? "Tekrar Aktif Et" : "Re-activate",
                                (d, w) -> AppDatabase.databaseWriteExecutor.execute(() -> {
                                    db.appDao().deleteLogById(skipLogId);

                                    AppDatabase.markMealManuallyRestored(appCtx, plan.id);
                                    JestraWidgetProvider.refreshAllWidgets(appCtx);

                                    runOnUiThread(() -> {
                                        if (isFinishing() || isDestroyed()) return;

                                        Toast.makeText(
                                                TemplatesActivity.this,
                                                getString(R.string.meal_restored_toast, localized),
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    });
                                })
                        )
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show();
            }

            @Override
            public void onDeleteMeal(MealPlan plan) {
                final Context appCtx = getApplicationContext();

                String localized = AppDatabase.localizeMealName(
                        TemplatesActivity.this,
                        plan.mealName
                );

                new AlertDialog.Builder(TemplatesActivity.this)
                        .setTitle(getString(R.string.delete_meal_title))
                        .setMessage(getString(R.string.delete_meal_msg, localized))
                        .setPositiveButton(
                                getString(R.string.delete_btn),
                                (d, w) -> AppDatabase.databaseWriteExecutor.execute(() -> {
                                    db.appDao().deleteMealItemsByPlanId(plan.id);
                                    db.appDao().deleteMealPlan(plan);
                                    JestraWidgetProvider.refreshAllWidgets(appCtx);
                                })
                        )
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show();
            }
        });

        rvMeals.setAdapter(adapter);

        final Context appCtx = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            AppDatabase.syncDefaultNamesForUser(appCtx, db.appDao(), userId);
            AppDatabase.autoSkipExpiredMealsSync(appCtx, db.appDao(), userId);
        });

        db.appDao().getQuickTriggersLive(userId).observe(this, triggers -> {
            if (triggers == null) return;

            for (QuickTrigger t : triggers) {
                if ("WATER".equals(t.category)) {
                    waterTrigger = t;
                    tvWaterAmount.setText(
                            getString(R.string.one_tap_water_format, t.waterMl)
                    );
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

        db.appDao().getDailyLogsLive(
                userId,
                AppDatabase.getTodayDateString()
        ).observe(this, logs -> {
            cachedTodayLogs = logs != null ? logs : new ArrayList<>();
            adapter.updateData(cachedMeals, cachedTodayLogs);
        });

        findViewById(R.id.btnImportDietPdf).setOnClickListener(v ->
                pickDietFileLauncher.launch(
                        new String[]{"application/pdf", "text/plain"}
                ));

        findViewById(R.id.btnPasteDietText).setOnClickListener(v -> showPasteDietDialog());
        findViewById(R.id.btnEditWater).setOnClickListener(v -> showWaterEditDialog());
        findViewById(R.id.btnAddExtraMeal).setOnClickListener(v -> showAddExtraMealDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();

        final Context appCtx = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() ->
                AppDatabase.autoSkipExpiredMealsSync(appCtx, db.appDao(), userId));
    }

    private void showResetPlanDialog() {
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        new AlertDialog.Builder(this)
                .setTitle(isTr ? "\u00d6\u011f\u00fcn Plan\u0131n\u0131 S\u0131f\u0131rla" : "Reset Meal Plan")
                .setMessage(isTr
                        ? "Mevcut t\u00fcm \u00f6\u011f\u00fcn planlar\u0131n\u0131 ve i\u00e7indeki besinleri silmek istiyor musun?"
                        : "Do you want to clear all current meal plans and their items?")
                .setPositiveButton(
                        isTr ? "Tamamen Temizle" : "Clear All",
                        (d, w) -> resetPlanInternal(false)
                )
                .setNeutralButton(
                        isTr ? "Varsay\u0131lana D\u00f6n" : "Restore Defaults",
                        (d, w) -> resetPlanInternal(true)
                )
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void resetPlanInternal(boolean restoreDefaults) {
        final Context appCtx = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                List<MealPlan> existing = db.appDao().getMealPlansSync(userId);

                for (MealPlan old : existing) {
                    db.appDao().deleteMealItemsByPlanId(old.id);
                }

                db.appDao().deleteAllMealPlansForUser(userId);

                if (restoreDefaults) {
                    db.appDao().insertMealPlan(
                            new MealPlan(userId, "Kahvalt\u0131", "TICK", 7, 11, 1)
                    );

                    db.appDao().insertMealPlan(
                            new MealPlan(userId, "\u00d6\u011fle Yeme\u011fi", "TICK", 12, 16, 2)
                    );

                    db.appDao().insertMealPlan(
                            new MealPlan(userId, "Ak\u015fam Yeme\u011fi", "TICK", 17, 22, 3)
                    );
                }
            });

            if (restoreDefaults) {
                AppDatabase.syncDefaultNamesForUser(appCtx, db.appDao(), userId);
            }

            JestraWidgetProvider.refreshAllWidgets(appCtx);
        });
    }

    private void handleSelectedDietUri(Uri uri) {
        if (uri == null) return;

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        showLoading(isTr
                ? "PDF / dosya \u00e7\u00f6z\u00fcmleniyor..."
                : "Analyzing PDF / file...");

        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            String text = DietPlanImporter.extractTextFromUri(this, uri);
            List<DietPlanImporter.ParsedMeal> parsed =
                    DietPlanImporter.parseDietText(this, text);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                dismissLoading();
                showParsedMealsPreview(parsed);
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
        etDiet.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
        );

        layout.addView(etDiet);

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.diet_text_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.analyze_btn), (d, w) -> {
                    final String input = etDiet.getText().toString();

                    showLoading(isTr
                            ? "\u00d6\u011f\u00fcnler ve kaloriler hesaplan\u0131yor..."
                            : "Analyzing meals and calories...");

                    GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                        List<DietPlanImporter.ParsedMeal> parsed =
                                DietPlanImporter.parseDietText(this, input);

                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;

                            dismissLoading();
                            showParsedMealsPreview(parsed);
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showParsedMealsPreview(List<DietPlanImporter.ParsedMeal> parsedMeals) {
        if (parsedMeals == null || parsedMeals.isEmpty()) {
            Toast.makeText(
                    this,
                    getString(R.string.no_foods_found_toast),
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        StringBuilder preview = new StringBuilder();

        for (DietPlanImporter.ParsedMeal pm : parsedMeals) {
            preview.append(String.format(
                    Locale.US,
                    "\u2022 %s (%d kcal \u2022 %dg Protein)\n",
                    pm.mealName,
                    pm.totalCalories,
                    Math.round(pm.totalProtein)
            ));

            for (String item : pm.matchedItems) {
                preview.append("   - ").append(item).append("\n");
            }

            preview.append("\n");
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.detected_plan_title))
                .setMessage(preview.toString().trim())
                .setPositiveButton(
                        getString(R.string.apply_plan_btn),
                        (d, w) -> applyImportedMeals(parsedMeals)
                )
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void applyImportedMeals(List<DietPlanImporter.ParsedMeal> parsedMeals) {
        final Context appCtx = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                List<MealPlan> existing = db.appDao().getMealPlansSync(userId);

                for (MealPlan old : existing) {
                    db.appDao().deleteMealItemsByPlanId(old.id);
                    db.appDao().deleteMealPlan(old);
                }

                for (DietPlanImporter.ParsedMeal pm : parsedMeals) {
                    MealPlan newPlan = new MealPlan(
                            userId,
                            pm.mealName,
                            "TICK",
                            pm.startHour,
                            pm.endHour,
                            pm.sortOrder
                    );

                    newPlan.totalCalories = pm.totalCalories;
                    newPlan.totalProtein = pm.totalProtein;

                    long newPlanId = db.appDao().insertMealPlan(newPlan);

                    int itemCount = Math.max(1, pm.matchedItems.size());

                    double fallbackProtPerItem =
                            Math.round((pm.totalProtein / itemCount) * 10.0) / 10.0;

                    for (String rawLine : pm.matchedItems) {
                        int kcal = 0;

                        try {
                            int openP = rawLine.lastIndexOf('(');
                            int kcalIdx = rawLine.lastIndexOf(" kcal");

                            if (openP != -1 && kcalIdx > openP) {
                                kcal = Integer.parseInt(
                                        rawLine.substring(openP + 1, kcalIdx).trim()
                                );
                            }
                        } catch (Exception ignored) {
                        }

                        String cleanName = rawLine.contains("(")
                                ? rawLine.substring(0, rawLine.lastIndexOf('(')).trim()
                                : rawLine;

                        db.appDao().insertMealItem(new MealItem(
                                (int) newPlanId,
                                cleanName,
                                100,
                                kcal,
                                fallbackProtPerItem,
                                0.0,
                                0.0
                        ));
                    }
                }
            });

            AppDatabase.autoSkipExpiredMealsSync(appCtx, db.appDao(), userId);
            JestraWidgetProvider.refreshAllWidgets(appCtx);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                Toast.makeText(
                        this,
                        getString(R.string.meals_imported_toast, parsedMeals.size()),
                        Toast.LENGTH_SHORT
                ).show();
            });
        });
    }

    private void showWaterEditDialog() {
        if (waterTrigger == null) return;

        final Context appCtx = getApplicationContext();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etMl = new EditText(this);
        etMl.setHint("ml (200, 500, 1000...)");
        etMl.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMl.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        etMl.setText(String.valueOf(waterTrigger.waterMl));

        layout.addView(etMl);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.widget_water_portion))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    int ml = 200;

                    try {
                        ml = Integer.parseInt(etMl.getText().toString().trim());
                    } catch (Exception ignored) {
                    }

                    if (ml > 0 && ml <= 5000) {
                        waterTrigger.waterMl = ml;

                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().updateQuickTrigger(waterTrigger);
                            JestraWidgetProvider.refreshAllWidgets(appCtx);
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
        etName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50)});
        etName.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );

        layout.addView(etName);

        EditText etStart = new EditText(this);
        etStart.setHint(getString(R.string.start_hour_hint));
        etStart.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStart.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        layout.addView(etStart);

        EditText etEnd = new EditText(this);
        etEnd.setHint(getString(R.string.end_hour_hint));
        etEnd.setInputType(InputType.TYPE_CLASS_NUMBER);
        etEnd.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        layout.addView(etEnd);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.new_meal_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.add_btn), (d, w) -> {
                    String name = etName.getText().toString().trim();

                    if (name.isEmpty()) {
                        Toast.makeText(
                                this,
                                getString(R.string.enter_meal_name_toast),
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    int sH = 15, eH = 18;

                    String sStr = etStart.getText().toString().trim();
                    String eStr = etEnd.getText().toString().trim();

                    try {
                        if (!sStr.isEmpty()) sH = Integer.parseInt(sStr);
                    } catch (Exception ignored) {
                    }

                    try {
                        if (!eStr.isEmpty()) eH = Integer.parseInt(eStr);
                    } catch (Exception ignored) {
                    }

                    boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

                    if (sH < 0 || sH > 23 || eH < 0 || eH > 23 || sH >= eH) {
                        Toast.makeText(
                                this,
                                isTr
                                        ? "Ba\u015flang\u0131\u00e7 saati biti\u015ften k\u00fc\u00e7\u00fck olmal\u0131 (0-23)."
                                        : "Start hour must be before end hour (0-23).",
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }

                    MealPlan newPlan = new MealPlan(
                            userId,
                            name,
                            "TICK",
                            sH,
                            eH,
                            99
                    );

                    AppDatabase.databaseWriteExecutor.execute(() ->
                            db.appDao().insertMealPlan(newPlan));
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }
}
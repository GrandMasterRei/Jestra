package com.example.jestra.ui;

import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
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
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.DietPlanImporter;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Günlük öğün şablonlarını düzenleyen, PDF veya metinden otomatik diyet programı
 * içe aktaran ve tek dokunuşluk su porsiyonunu yapılandıran öğün planlayıcı ekranı.
 */
public class TemplatesActivity extends AppCompatActivity {

    private AppDatabase db;
    private int userId;
    private QuickTrigger waterTrigger;
    private TextView tvWaterAmount;

    private List<MealPlan> cachedMeals = new ArrayList<>();
    private List<DailyLog> cachedTodayLogs = new ArrayList<>();
    private MealPlanAdapter adapter;
    private AlertDialog loadingDialog;
    private AlertDialog previewDialog;
    private TemplatesViewModel viewModel;

    public static class TemplatesViewModel extends AndroidViewModel {
        final MutableLiveData<String> loadingMessage = new MutableLiveData<>(null);
        final MutableLiveData<List<DietPlanImporter.ParsedMeal>> pendingParsedMeals = new MutableLiveData<>(null);
        final MutableLiveData<Boolean> importEmptyError = new MutableLiveData<>(false);
        final MutableLiveData<Integer> importedCountEvent = new MutableLiveData<>(null);

        public TemplatesViewModel(@NonNull Application application) {
            super(application);
        }

        void importFromUri(Uri uri, String message) {
            loadingMessage.setValue(message);
            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                try {
                    Context appCtx = getApplication();
                    String text = DietPlanImporter.extractTextFromUri(appCtx, uri);
                    List<DietPlanImporter.ParsedMeal> parsed =
                            DietPlanImporter.parseDietText(appCtx, text);
                    loadingMessage.postValue(null);
                    if (parsed == null || parsed.isEmpty()) {
                        importEmptyError.postValue(true);
                    } else {
                        pendingParsedMeals.postValue(parsed);
                    }
                } catch (Throwable t) {
                    loadingMessage.postValue(null);
                    importEmptyError.postValue(true);
                }
            });
        }

        void importFromText(String input, String message) {
            loadingMessage.setValue(message);
            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                try {
                    Context appCtx = getApplication();
                    List<DietPlanImporter.ParsedMeal> parsed =
                            DietPlanImporter.parseDietText(appCtx, input);
                    loadingMessage.postValue(null);
                    if (parsed == null || parsed.isEmpty()) {
                        importEmptyError.postValue(true);
                    } else {
                        pendingParsedMeals.postValue(parsed);
                    }
                } catch (Throwable t) {
                    loadingMessage.postValue(null);
                    importEmptyError.postValue(true);
                }
            });
        }

        void applyImportedMeals(int userId, List<DietPlanImporter.ParsedMeal> parsedMeals) {
            final Context appCtx = getApplication();
            final AppDatabase db = AppDatabase.getDatabase(appCtx);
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
                            int openP = rawLine.lastIndexOf('(');
                            int kcalIdx = rawLine.lastIndexOf(" kcal");
                            if (openP != -1 && kcalIdx > openP) {
                                Integer parsedKcal = JestraUtils.parseStrictInt(
                                        rawLine.substring(openP + 1, kcalIdx));
                                if (parsedKcal != null && parsedKcal > 0) {
                                    kcal = parsedKcal;
                                }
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
                importedCountEvent.postValue(parsedMeals.size());
            });
        }
    }

    private final ActivityResultLauncher<String[]> pickDietFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleSelectedDietUri);

    private void showLoading(String message) {
        if (isFinishing() || isDestroyed()) return;
        dismissLoading();
        loadingDialog = BentoUiKit.darkDialogBuilder(this)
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
        if (previewDialog != null) {
            if (previewDialog.isShowing()) {
                try {
                    previewDialog.dismiss();
                } catch (IllegalArgumentException ignored) {
                }
            }
            previewDialog = null;
        }
        super.onDestroy();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SessionManager sessionManager = new SessionManager(this);
        userId = sessionManager.getUserId();
        if (userId == -1) {
            finish();
            return;
        }

        setContentView(R.layout.activity_templates);

        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        db = AppDatabase.getDatabase(this);
        viewModel = new ViewModelProvider(this).get(TemplatesViewModel.class);

        viewModel.loadingMessage.observe(this, msg -> {
            if (msg != null) {
                showLoading(msg);
            } else {
                dismissLoading();
            }
        });
        viewModel.pendingParsedMeals.observe(this, parsed -> {
            if (parsed != null && !parsed.isEmpty()) {
                showParsedMealsPreview(parsed);
            }
        });
        viewModel.importEmptyError.observe(this, empty -> {
            if (Boolean.TRUE.equals(empty)) {
                viewModel.importEmptyError.setValue(false);
                Toast.makeText(
                        this,
                        getString(R.string.no_foods_found_toast),
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        viewModel.importedCountEvent.observe(this, count -> {
            if (count != null) {
                viewModel.importedCountEvent.setValue(null);
                Toast.makeText(
                        this,
                        getString(R.string.meals_imported_toast, count),
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        tvWaterAmount = findViewById(R.id.tvWaterAmount);
        Button btnResetPlan = findViewById(R.id.btnResetPlan);

        if (btnResetPlan != null) {
            btnResetPlan.setText(getString(R.string.reset_btn));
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

                BentoUiKit.darkDialogBuilder(TemplatesActivity.this)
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

                BentoUiKit.darkDialogBuilder(TemplatesActivity.this)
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

        BentoUiKit.darkDialogBuilder(this)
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
        viewModel.importFromUri(uri, isTr
                ? "PDF / dosya \u00e7\u00f6z\u00fcmleniyor..."
                : "Analyzing PDF / file...");
    }

    private void showPasteDietDialog() {
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etDiet = BentoUiKit.createDialogInput(
                this, getString(R.string.diet_text_dialog_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0, false);
        etDiet.setMinLines(4);
        etDiet.setGravity(Gravity.TOP | Gravity.START);
        layout.addView(etDiet);

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.diet_text_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.analyze_btn), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etDiet);
                    final String input = etDiet.getText().toString();
                    viewModel.importFromText(input, isTr
                            ? "\u00d6\u011f\u00fcnler ve kaloriler hesaplan\u0131yor..."
                            : "Analyzing meals and calories...");
                })
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etDiet))
                .show();
    }

    private void showParsedMealsPreview(List<DietPlanImporter.ParsedMeal> parsedMeals) {
        if (isFinishing() || isDestroyed() || parsedMeals == null || parsedMeals.isEmpty()) {
            return;
        }
        if (previewDialog != null && previewDialog.isShowing()) {
            return;
        }

        StringBuilder preview = new StringBuilder();

        for (DietPlanImporter.ParsedMeal pm : parsedMeals) {
            String macroSummary = getString(
                    R.string.meal_macro_badge_format,
                    pm.totalCalories,
                    Math.round(pm.totalProtein)
            );
            preview.append(String.format(
                    Locale.US,
                    "\u2022 %s (%s)\n",
                    pm.mealName,
                    macroSummary
            ));

            for (String item : pm.matchedItems) {
                preview.append("   - ").append(item).append("\n");
            }

            preview.append("\n");
        }

        previewDialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.detected_plan_title))
                .setMessage(preview.toString().trim())
                .setPositiveButton(
                        getString(R.string.apply_plan_btn),
                        (d, w) -> {
                            viewModel.pendingParsedMeals.setValue(null);
                            viewModel.applyImportedMeals(userId, parsedMeals);
                        }
                )
                .setNegativeButton(getString(R.string.cancel), (d, w) ->
                        viewModel.pendingParsedMeals.setValue(null))
                .setOnCancelListener(d -> viewModel.pendingParsedMeals.setValue(null))
                .show();
    }

    private void showWaterEditDialog() {
        if (waterTrigger == null) return;

        final Context appCtx = getApplicationContext();

        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etMl = BentoUiKit.createDialogInput(
                this, "ml (200, 500, 1000...)", InputType.TYPE_CLASS_NUMBER, 4, false);
        etMl.setText(String.valueOf(waterTrigger.waterMl));
        etMl.setSelectAllOnFocus(true);
        layout.addView(etMl);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.widget_water_portion))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etMl);
                    Integer parsedMl = JestraUtils.parseStrictInt(etMl.getText().toString());
                    if (parsedMl != null && parsedMl > 0 && parsedMl <= 5000) {
                        waterTrigger.waterMl = parsedMl;

                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().updateQuickTrigger(waterTrigger);
                            JestraWidgetProvider.refreshAllWidgets(appCtx);
                        });
                    }
                })
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etMl))
                .show();
    }

    private void showAddExtraMealDialog() {
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etName = BentoUiKit.createDialogInput(
                this, getString(R.string.new_meal_name_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 50, false);
        layout.addView(etName);

        EditText etStart = BentoUiKit.createDialogInput(
                this, getString(R.string.start_hour_hint), InputType.TYPE_CLASS_NUMBER, 2, true);
        layout.addView(etStart);

        EditText etEnd = BentoUiKit.createDialogInput(
                this, getString(R.string.end_hour_hint), InputType.TYPE_CLASS_NUMBER, 2, true);
        layout.addView(etEnd);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.new_meal_dialog_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.add_btn), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etEnd);
                    String name = etName.getText().toString().trim();

                    if (name.isEmpty()) {
                        Toast.makeText(
                                this,
                                getString(R.string.enter_meal_name_toast),
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    String sStr = etStart.getText().toString().trim();
                    String eStr = etEnd.getText().toString().trim();

                    Integer parsedStart = sStr.isEmpty() ? 15 : JestraUtils.parseStrictInt(sStr);
                    Integer parsedEnd = eStr.isEmpty() ? 18 : JestraUtils.parseStrictInt(eStr);

                    boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

                    if (parsedStart == null || parsedEnd == null
                            || parsedStart < 0 || parsedStart > 23
                            || parsedEnd < 0 || parsedEnd > 23
                            || parsedStart >= parsedEnd) {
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
                            parsedStart,
                            parsedEnd,
                            99
                    );

                    AppDatabase.databaseWriteExecutor.execute(() ->
                            db.appDao().insertMealPlan(newPlan));
                })
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etEnd))
                .show();
    }
}
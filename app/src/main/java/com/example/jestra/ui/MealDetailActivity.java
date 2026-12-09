package com.example.jestra.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.MealItem;
import com.example.jestra.data.MealPlan;
import com.example.jestra.network.GlobalFoodRepository;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MealDetailActivity extends AppCompatActivity {

    private AppDatabase db;
    private int mealPlanId;
    private volatile MealPlan currentMealPlan;
    private volatile boolean isMutating = false;

    private TextView tvMealName, tvMealMeta, tvMealTotals;
    private EditText etApiSearch;
    private ProgressBar progressApi;

    private static class StartForResult extends ActivityResultContract<Intent, ActivityResult> {
        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, Intent input) {
            return input;
        }

        @Override
        public ActivityResult parseResult(int resultCode, Intent intent) {
            return new ActivityResult(resultCode, intent);
        }
    }

    private final ActivityResultLauncher<Intent> barcodeLauncher =
            registerForActivityResult(new StartForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String barcode = result.getData().getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE);
                    if (barcode != null && !barcode.isEmpty()) {
                        lookupScannedBarcodeForMeal(barcode);
                    }
                }
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_meal_detail);

        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        mealPlanId = getIntent().getIntExtra("MEAL_PLAN_ID", -1);
        if (mealPlanId == -1) {
            finish();
            return;
        }

        db = AppDatabase.getDatabase(this);

        tvMealName = findViewById(R.id.tvDetailMealName);
        tvMealMeta = findViewById(R.id.tvDetailMealMeta);
        tvMealTotals = findViewById(R.id.tvDetailMealTotals);

        etApiSearch = findViewById(R.id.etDetailApiSearch);
        etApiSearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        progressApi = findViewById(R.id.progressDetailApi);

        etApiSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchFoodSmart();
                return true;
            }
            return false;
        });

        RecyclerView rvItems = findViewById(R.id.rvMealItems);
        rvItems.setLayoutManager(new LinearLayoutManager(this));

        MealItemAdapter adapter = new MealItemAdapter(item ->
                mutateItemsAndRecalculate(() -> db.appDao().deleteMealItem(item)));

        rvItems.setAdapter(adapter);

        loadMealPlanHeader();

        db.appDao().getMealItemsLive(mealPlanId).observe(this, adapter::setItems);

        View btnApiSearch = findViewById(R.id.btnDetailApiSearch);
        btnApiSearch.setOnClickListener(v -> searchFoodSmart());
        injectBarcodeButtonNextTo(btnApiSearch);

        findViewById(R.id.btnEditMealSchedule).setOnClickListener(v -> showEditScheduleDialog());
        findViewById(R.id.btnManualAddFood).setOnClickListener(v -> showManualFoodDialog());
    }

    private void injectBarcodeButtonNextTo(View anchorButton) {
        if (anchorButton == null || !(anchorButton.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) anchorButton.getParent();
        int idx = parent.indexOfChild(anchorButton);

        float d = getResources().getDisplayMetrics().density;
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        TextView btnBarcode = new TextView(this);
        btnBarcode.setText(isTr ? "Barkod" : "Barcode");
        btnBarcode.setTextColor(Color.parseColor("#0F172A"));
        btnBarcode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnBarcode.setTypeface(null, android.graphics.Typeface.BOLD);
        btnBarcode.setGravity(Gravity.CENTER);
        btnBarcode.setMaxLines(1);
        btnBarcode.setMinWidth(Math.round(64 * d));
        btnBarcode.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(Color.parseColor("#E2E8F0"));
        bg.setCornerRadius(12 * d);
        btnBarcode.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(48 * d));
        lp.leftMargin = Math.round(8 * d);
        lp.gravity = Gravity.CENTER_VERTICAL;
        btnBarcode.setOnClickListener(v ->
                barcodeLauncher.launch(new Intent(this, BarcodeScannerActivity.class)));

        parent.addView(btnBarcode, idx + 1, lp);
    }

    private void lookupScannedBarcodeForMeal(String barcode) {
        final Context appContext = getApplicationContext();
        progressApi.setVisibility(View.VISIBLE);
        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            GlobalFoodRepository.FoodMatch match =
                    GlobalFoodRepository.lookupBarcodeSync(appContext, barcode);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                progressApi.setVisibility(View.GONE);
                if (match == null) {
                    Toast.makeText(this, getString(R.string.no_food_match), Toast.LENGTH_SHORT).show();
                    return;
                }
                etApiSearch.setText(match.displayName);
                showGramsPromptForApiFood(match);
            });
        });
    }

    private void loadMealPlanHeader() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            currentMealPlan = db.appDao().getMealPlanById(mealPlanId);
            if (currentMealPlan != null) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    updateHeaderUI();
                });
            }
        });
    }

    private void updateHeaderUI() {
        if (currentMealPlan == null) return;
        tvMealName.setText(AppDatabase.localizeMealName(this, currentMealPlan.mealName));
        tvMealMeta.setText(getString(R.string.meal_time_format,
                currentMealPlan.startHour, currentMealPlan.endHour));
        tvMealTotals.setText(getString(R.string.meal_total_format,
                currentMealPlan.totalCalories, Math.round(currentMealPlan.totalProtein)));
    }

    private void recalculateTotalsInDb() {
        List<MealItem> items = db.appDao().getMealItemsSync(mealPlanId);

        int sumCal = 0;
        double sumProt = 0.0;
        for (MealItem item : items) {
            sumCal += item.calories;
            sumProt += item.protein;
        }
        sumProt = Math.round(sumProt * 10.0) / 10.0;

        MealPlan plan = db.appDao().getMealPlanById(mealPlanId);
        if (plan != null) {
            plan.totalCalories = sumCal;
            plan.totalProtein = sumProt;
            db.appDao().updateMealPlan(plan);
            currentMealPlan = plan;
        }
    }

    private void mutateItemsAndRecalculate(Runnable mutation) {
        if (isMutating) return;
        isMutating = true;

        final Context appContext = getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    mutation.run();
                    recalculateTotalsInDb();
                });
                JestraWidgetProvider.refreshAllWidgets(appContext);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    updateHeaderUI();
                });
            } finally {
                isMutating = false;
            }
        });
    }

    private void showEditScheduleDialog() {
        if (currentMealPlan == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etStart = new EditText(this);
        etStart.setHint(getString(R.string.start_hour_hint));
        etStart.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStart.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        etStart.setText(String.valueOf(currentMealPlan.startHour));
        layout.addView(etStart);

        EditText etEnd = new EditText(this);
        etEnd.setHint(getString(R.string.end_hour_hint));
        etEnd.setInputType(InputType.TYPE_CLASS_NUMBER);
        etEnd.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        etEnd.setText(String.valueOf(currentMealPlan.endHour));
        layout.addView(etEnd);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.edit_schedule_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    int sH = parseIntSafe(etStart.getText().toString(), currentMealPlan.startHour);
                    int eH = parseIntSafe(etEnd.getText().toString(), currentMealPlan.endHour);

                    boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
                    if (sH < 0 || sH > 23 || eH < 0 || eH > 23 || sH >= eH) {
                        Toast.makeText(this, isTr
                                        ? "Ba\u015flang\u0131\u00e7 saati biti\u015ften k\u00fc\u00e7\u00fck olmal\u0131 (0-23)."
                                        : "Start hour must be before end hour (0-23).",
                                Toast.LENGTH_LONG).show();
                        return;
                    }

                    currentMealPlan.startHour = sH;
                    currentMealPlan.endHour = eH;
                    currentMealPlan.gestureType = "TICK";
                    final MealPlan toSave = currentMealPlan;
                    final Context appContext = getApplicationContext();

                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        db.appDao().updateMealPlan(toSave);
                        JestraWidgetProvider.refreshAllWidgets(appContext);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            updateHeaderUI();
                        });
                    });
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void searchFoodSmart() {
        String query = etApiSearch.getText().toString().trim();
        if (query.isEmpty()) {
            etApiSearch.setError(getString(R.string.enter_search_query));
            return;
        }

        final Context appContext = getApplicationContext();
        progressApi.setVisibility(View.VISIBLE);
        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            List<GlobalFoodRepository.FoodMatch> matches =
                    GlobalFoodRepository.searchGlobalFoodsSync(appContext, query, 15);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                progressApi.setVisibility(View.GONE);
                showSearchResultsDialog(matches);
            });
        });
    }

    private void showSearchResultsDialog(List<GlobalFoodRepository.FoodMatch> items) {
        if (items == null || items.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_food_match), Toast.LENGTH_SHORT).show();
            return;
        }

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        List<String> labels = new ArrayList<>();
        for (GlobalFoodRepository.FoodMatch m : items) {
            labels.add(isTr
                    ? String.format(Locale.US, "%s (100g: %d kcal \u2022 Protein: %.0fg \u2022 Karb: %.0fg \u2022 Ya\u011f: %.0fg)",
                    m.displayName, m.kcalPer100, m.proteinPer100, m.carbsPer100, m.fatPer100)
                    : String.format(Locale.US, "%s (100g: %d kcal \u2022 Protein: %.0fg \u2022 Carbs: %.0fg \u2022 Fat: %.0fg)",
                    m.displayName, m.kcalPer100, m.proteinPer100, m.carbsPer100, m.fatPer100));
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.select_food_title))
                .setItems(labels.toArray(new String[0]), (dialog, which) -> showGramsPromptForApiFood(items.get(which)))
                .show();
    }

    private void showGramsPromptForApiFood(GlobalFoodRepository.FoodMatch food) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etGrams = new EditText(this);
        etGrams.setHint(getString(R.string.grams_prompt_hint));
        etGrams.setInputType(InputType.TYPE_CLASS_NUMBER);
        etGrams.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        etGrams.setText(food.servingQuantity > 0 && food.servingQuantity <= 500
                ? String.valueOf(Math.round(food.servingQuantity)) : "100");
        layout.addView(etGrams);

        new AlertDialog.Builder(this)
                .setTitle(food.displayName)
                .setView(layout)
                .setPositiveButton(getString(R.string.add_to_meal_btn), (d, w) -> {
                    int grams = parseIntSafe(etGrams.getText().toString(), 100);
                    if (grams <= 0) grams = 100;
                    if (grams > 5000) grams = 5000;
                    double ratio = grams / 100.0;

                    int finalCal = (int) Math.round(food.kcalPer100 * ratio);
                    double finalProt = Math.round((food.proteinPer100 * ratio) * 10.0) / 10.0;
                    double finalCarbs = Math.round((food.carbsPer100 * ratio) * 10.0) / 10.0;
                    double finalFat = Math.round((food.fatPer100 * ratio) * 10.0) / 10.0;

                    MealItem item = new MealItem(
                            mealPlanId, food.displayName, grams, finalCal, finalProt, finalCarbs, finalFat);
                    mutateItemsAndRecalculate(() -> db.appDao().insertMealItem(item));
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showManualFoodDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        EditText etName = new EditText(this);
        etName.setHint(getString(R.string.food_name_hint));
        etName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        layout.addView(etName);

        EditText etGrams = new EditText(this);
        etGrams.setHint(getString(R.string.grams_hint));
        etGrams.setInputType(InputType.TYPE_CLASS_NUMBER);
        etGrams.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        layout.addView(etGrams);

        EditText etCal = new EditText(this);
        etCal.setHint(getString(R.string.total_calories_hint));
        etCal.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCal.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        layout.addView(etCal);

        EditText etProt = new EditText(this);
        etProt.setHint(getString(R.string.total_protein_hint));
        etProt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etProt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        layout.addView(etProt);

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.manual_food_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.add_btn), (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, getString(R.string.food_name_required), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int grams = parseIntSafe(etGrams.getText().toString(), 100);
                    if (grams <= 0) grams = 100;
                    if (grams > 5000) grams = 5000;

                    int cal = parseIntSafe(etCal.getText().toString(), 0);
                    double prot = 0.0;
                    try {
                        prot = Double.parseDouble(etProt.getText().toString().trim().replace(',', '.'));
                        if (prot < 0) prot = 0.0;
                        if (prot > 1000) prot = 1000.0;
                    } catch (Exception ignored) {}

                    if (cal <= 0 || cal > 10000) {
                        Toast.makeText(this, getString(R.string.calorie_gt_zero), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    MealItem item = new MealItem(mealPlanId, name, grams, cal, prot, 0.0, 0.0);
                    mutateItemsAndRecalculate(() -> db.appDao().insertMealItem(item));
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }
}
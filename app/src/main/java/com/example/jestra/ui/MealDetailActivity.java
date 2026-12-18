package com.example.jestra.ui;

import android.app.AlertDialog;
import android.app.Application;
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
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.MealItem;
import com.example.jestra.data.MealPlan;
import com.example.jestra.network.GlobalFoodRepository;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.InsetsUtils;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Seçilen öğün planının saat aralığını ve besin içeriğini yöneten; metin araması,
 * barkod tarama veya manuel giriş ile besin ekleyip toplam makroları güncelleyen ekran.
 */
public class MealDetailActivity extends AppCompatActivity {

    private AppDatabase db;
    private int mealPlanId;
    private volatile MealPlan currentMealPlan;
    private volatile boolean isMutating = false;

    private TextView tvMealName, tvMealMeta, tvMealTotals;
    private EditText etApiSearch;
    private ProgressBar progressApi;
    private AlertDialog activeSearchDialog;
    private MealDetailViewModel viewModel;

    public static class MealDetailViewModel extends AndroidViewModel {
        final MutableLiveData<Boolean> isSearching = new MutableLiveData<>(false);
        final MutableLiveData<List<GlobalFoodRepository.FoodMatch>> searchResults = new MutableLiveData<>(null);
        final MutableLiveData<GlobalFoodRepository.FoodMatch> selectedFoodForGrams = new MutableLiveData<>(null);
        final MutableLiveData<Boolean> noMatchEvent = new MutableLiveData<>(false);

        public MealDetailViewModel(@NonNull Application application) {
            super(application);
        }

        void searchFood(String query) {
            isSearching.setValue(true);
            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                try {
                    List<GlobalFoodRepository.FoodMatch> matches =
                            GlobalFoodRepository.searchGlobalFoodsSync(getApplication(), query, 15);
                    isSearching.postValue(false);
                    if (matches == null || matches.isEmpty()) {
                        noMatchEvent.postValue(true);
                    } else {
                        searchResults.postValue(matches);
                    }
                } catch (Throwable t) {
                    isSearching.postValue(false);
                    noMatchEvent.postValue(true);
                }
            });
        }

        void lookupBarcode(String barcode) {
            isSearching.setValue(true);
            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                try {
                    GlobalFoodRepository.FoodMatch match =
                            GlobalFoodRepository.lookupBarcodeSync(getApplication(), barcode);
                    isSearching.postValue(false);
                    if (match == null) {
                        noMatchEvent.postValue(true);
                    } else {
                        selectedFoodForGrams.postValue(match);
                    }
                } catch (Throwable t) {
                    isSearching.postValue(false);
                    noMatchEvent.postValue(true);
                }
            });
        }
    }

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

        View svMealDetail = findViewById(R.id.svMealDetail);
        InsetsUtils.applyKeyboardInsets(svMealDetail != null ? svMealDetail : findViewById(android.R.id.content));

        mealPlanId = getIntent().getIntExtra("MEAL_PLAN_ID", -1);
        if (mealPlanId == -1) {
            finish();
            return;
        }

        db = AppDatabase.getDatabase(this);
        viewModel = new ViewModelProvider(this).get(MealDetailViewModel.class);

        tvMealName = findViewById(R.id.tvDetailMealName);
        tvMealMeta = findViewById(R.id.tvDetailMealMeta);
        tvMealTotals = findViewById(R.id.tvDetailMealTotals);

        etApiSearch = findViewById(R.id.etDetailApiSearch);
        etApiSearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        progressApi = findViewById(R.id.progressDetailApi);

        viewModel.isSearching.observe(this, searching ->
                progressApi.setVisibility(Boolean.TRUE.equals(searching) ? View.VISIBLE : View.GONE));
        viewModel.noMatchEvent.observe(this, noMatch -> {
            if (Boolean.TRUE.equals(noMatch)) {
                viewModel.noMatchEvent.setValue(false);
                Toast.makeText(this, getString(R.string.no_food_match), Toast.LENGTH_SHORT).show();
            }
        });
        viewModel.searchResults.observe(this, items -> {
            if (items != null && !items.isEmpty()) {
                showSearchResultsDialog(items);
            }
        });
        viewModel.selectedFoodForGrams.observe(this, food -> {
            if (food != null) {
                if (etApiSearch.getText().toString().trim().isEmpty()) {
                    etApiSearch.setText(food.displayName);
                }
                showGramsPromptForApiFood(food);
            }
        });

        etApiSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                BentoUiKit.hideKeyboard(this, etApiSearch);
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
        btnApiSearch.setOnClickListener(v -> {
            BentoUiKit.hideKeyboard(this, etApiSearch);
            searchFoodSmart();
        });
        injectBarcodeButtonNextTo(btnApiSearch);

        findViewById(R.id.btnEditMealSchedule).setOnClickListener(v -> showEditScheduleDialog());
        findViewById(R.id.btnManualAddFood).setOnClickListener(v -> showManualFoodDialog());
    }

    @Override
    protected void onDestroy() {
        if (activeSearchDialog != null) {
            if (activeSearchDialog.isShowing()) {
                try {
                    activeSearchDialog.dismiss();
                } catch (IllegalArgumentException ignored) {
                }
            }
            activeSearchDialog = null;
        }
        super.onDestroy();
    }

    private void injectBarcodeButtonNextTo(View anchorButton) {
        if (anchorButton == null || !(anchorButton.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) anchorButton.getParent();
        int idx = parent.indexOfChild(anchorButton);

        float d = getResources().getDisplayMetrics().density;
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        TextView btnBarcode = new TextView(this);
        btnBarcode.setText(isTr ? "Barkod" : "Barcode");
        btnBarcode.setContentDescription(getString(R.string.scan_barcode_title));
        btnBarcode.setTextColor(Color.parseColor("#22D3EE"));
        btnBarcode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnBarcode.setTypeface(null, android.graphics.Typeface.BOLD);
        btnBarcode.setGravity(Gravity.CENTER);
        btnBarcode.setMaxLines(1);
        btnBarcode.setMinWidth(Math.round(68 * d));
        btnBarcode.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setStroke(Math.round(1 * d), Color.parseColor("#334155"));
        bg.setCornerRadius(14 * d);
        btnBarcode.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(48 * d));
        lp.leftMargin = Math.round(8 * d);
        lp.gravity = Gravity.CENTER_VERTICAL;
        btnBarcode.setOnClickListener(v -> {
            BentoUiKit.hideKeyboard(this, getCurrentFocus());
            barcodeLauncher.launch(new Intent(this, BarcodeScannerActivity.class));
        });

        parent.addView(btnBarcode, idx + 1, lp);
    }

    private void lookupScannedBarcodeForMeal(String barcode) {
        viewModel.lookupBarcode(barcode);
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

        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etStart = BentoUiKit.createDialogInput(
                this, getString(R.string.start_hour_hint), InputType.TYPE_CLASS_NUMBER, 2, false);
        etStart.setText(String.valueOf(currentMealPlan.startHour));
        layout.addView(etStart);

        EditText etEnd = BentoUiKit.createDialogInput(
                this, getString(R.string.end_hour_hint), InputType.TYPE_CLASS_NUMBER, 2, true);
        etEnd.setText(String.valueOf(currentMealPlan.endHour));
        layout.addView(etEnd);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.edit_schedule_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.save), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etEnd);
                    Integer parsedStart = JestraUtils.parseStrictInt(etStart.getText().toString());
                    Integer parsedEnd = JestraUtils.parseStrictInt(etEnd.getText().toString());

                    int sH = parsedStart != null ? parsedStart : currentMealPlan.startHour;
                    int eH = parsedEnd != null ? parsedEnd : currentMealPlan.endHour;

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
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etEnd))
                .setOnCancelListener(d -> BentoUiKit.hideKeyboard(this, getCurrentFocus()))
                .show();
    }

    private void searchFoodSmart() {
        String query = etApiSearch.getText().toString().trim();
        if (query.isEmpty()) {
            etApiSearch.setError(getString(R.string.enter_search_query));
            return;
        }
        viewModel.searchFood(query);
    }

    private void showSearchResultsDialog(List<GlobalFoodRepository.FoodMatch> items) {
        if (isFinishing() || isDestroyed() || items == null || items.isEmpty()) {
            return;
        }
        if (activeSearchDialog != null && activeSearchDialog.isShowing()) {
            return;
        }

        List<String> labels = new ArrayList<>();
        for (GlobalFoodRepository.FoodMatch m : items) {
            String per100Macros = getString(
                    R.string.log_macros_full_format,
                    m.kcalPer100,
                    m.proteinPer100,
                    m.carbsPer100,
                    m.fatPer100
            );
            labels.add(String.format(Locale.US, "%s (100g: %s)", m.displayName, per100Macros));
        }

        activeSearchDialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.select_food_title))
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    GlobalFoodRepository.FoodMatch chosen = items.get(which);
                    viewModel.searchResults.setValue(null);
                    viewModel.selectedFoodForGrams.setValue(chosen);
                })
                .setOnCancelListener(d -> viewModel.searchResults.setValue(null))
                .show();
    }

    private void showGramsPromptForApiFood(GlobalFoodRepository.FoodMatch food) {
        if (isFinishing() || isDestroyed() || food == null) {
            return;
        }
        if (activeSearchDialog != null && activeSearchDialog.isShowing()) {
            activeSearchDialog.dismiss();
        }
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etGrams = BentoUiKit.createDialogInput(
                this, getString(R.string.grams_prompt_hint), InputType.TYPE_CLASS_NUMBER, 4, false);
        etGrams.setText(food.servingQuantity > 0 && food.servingQuantity <= 500
                ? String.valueOf(Math.round(food.servingQuantity)) : "100");
        etGrams.setSelectAllOnFocus(true);
        layout.addView(etGrams);

        activeSearchDialog = BentoUiKit.darkDialogBuilder(this)
                .setTitle(food.displayName)
                .setView(layout)
                .setPositiveButton(getString(R.string.add_to_meal_btn), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etGrams);
                    viewModel.selectedFoodForGrams.setValue(null);
                    Integer parsedGrams = JestraUtils.parseStrictInt(etGrams.getText().toString());
                    int grams = (parsedGrams != null && parsedGrams > 0) ? Math.min(parsedGrams, 5000) : 100;
                    double ratio = grams / 100.0;

                    int finalCal = (int) Math.round(food.kcalPer100 * ratio);
                    double finalProt = Math.round((food.proteinPer100 * ratio) * 10.0) / 10.0;
                    double finalCarbs = Math.round((food.carbsPer100 * ratio) * 10.0) / 10.0;
                    double finalFat = Math.round((food.fatPer100 * ratio) * 10.0) / 10.0;

                    MealItem item = new MealItem(
                            mealPlanId, food.displayName, grams, finalCal, finalProt, finalCarbs, finalFat);
                    mutateItemsAndRecalculate(() -> db.appDao().insertMealItem(item));
                })
                .setNegativeButton(getString(R.string.cancel), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, etGrams);
                    viewModel.selectedFoodForGrams.setValue(null);
                })
                .setOnCancelListener(d -> {
                    BentoUiKit.hideKeyboard(this, etGrams);
                    viewModel.selectedFoodForGrams.setValue(null);
                })
                .show();
    }

    private void showManualFoodDialog() {
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        EditText etName = BentoUiKit.createDialogInput(
                this, getString(R.string.food_name_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 80, false);
        layout.addView(etName);

        EditText etGrams = BentoUiKit.createDialogInput(
                this, getString(R.string.grams_hint), InputType.TYPE_CLASS_NUMBER, 4, true);
        layout.addView(etGrams);

        EditText etCal = BentoUiKit.createDialogInput(
                this, getString(R.string.total_calories_hint), InputType.TYPE_CLASS_NUMBER, 5, true);
        layout.addView(etCal);

        EditText etProt = BentoUiKit.createDialogInput(
                this, getString(R.string.total_protein_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
        etProt.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        layout.addView(etProt);

        EditText etCarbs = BentoUiKit.createDialogInput(
                this, getString(R.string.total_carbs_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
        etCarbs.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        layout.addView(etCarbs);

        EditText etFat = BentoUiKit.createDialogInput(
                this, getString(R.string.total_fat_hint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
        etFat.setImeOptions(EditorInfo.IME_ACTION_DONE);
        layout.addView(etFat);

        BentoUiKit.darkDialogBuilder(this)
                .setTitle(getString(R.string.manual_food_title))
                .setView(layout)
                .setPositiveButton(getString(R.string.add_btn), (d, w) -> {
                    BentoUiKit.hideKeyboard(this, getCurrentFocus());
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, getString(R.string.food_name_required), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    Integer parsedGrams = JestraUtils.parseStrictInt(etGrams.getText().toString());
                    int grams = (parsedGrams != null && parsedGrams > 0) ? Math.min(parsedGrams, 5000) : 100;

                    Integer parsedCal = JestraUtils.parseStrictInt(etCal.getText().toString());
                    int cal = parsedCal != null ? parsedCal : 0;

                    double prot = parseDoubleClamped(etProt.getText().toString(), 0.0, 1000.0);
                    double carbs = parseDoubleClamped(etCarbs.getText().toString(), 0.0, 1000.0);
                    double fat = parseDoubleClamped(etFat.getText().toString(), 0.0, 1000.0);

                    if (cal <= 0 || cal > 10000) {
                        Toast.makeText(this, getString(R.string.calorie_gt_zero), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    MealItem item = new MealItem(mealPlanId, name, grams, cal, prot, carbs, fat);
                    mutateItemsAndRecalculate(() -> db.appDao().insertMealItem(item));
                })
                .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, getCurrentFocus()))
                .setOnCancelListener(d -> BentoUiKit.hideKeyboard(this, getCurrentFocus()))
                .show();
    }

    private double parseDoubleClamped(String s, double min, double max) {
        try {
            double val = Double.parseDouble(s.trim().replace(',', '.'));
            if (val < min) return min;
            if (val > max) return max;
            return Math.round(val * 10.0) / 10.0;
        } catch (Exception e) {
            return min;
        }
    }
}
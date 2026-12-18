package com.example.jestra.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.jestra.R;
import com.example.jestra.data.AppDao;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.network.GlobalFoodRepository;
import com.example.jestra.service.NotificationHelper;
import com.example.jestra.service.SoundHelper;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.InsetsUtils;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;


public class WidgetQuickAddActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "EXTRA_MODE";
    public static final String MODE_FOOD = "FOOD";
    public static final String MODE_WATER = "WATER";
    public static final String EXTRA_OPEN_BARCODE = "EXTRA_OPEN_BARCODE";

    private static final String KEY_MODE = "state_mode";
    private static final String KEY_ACTIVE_CUSTOM_GRAMS = "state_active_custom_grams";
    private static final String KEY_SESSION_LOG_IDS = "state_session_log_ids";

    private AppDatabase db;
    private int userId;
    private String mode = MODE_FOOD;

    private LinearLayout layoutWaterControls, layoutFoodControls;
    private LinearLayout layoutLiveDetailSection, layoutSessionItemsList;
    private LinearLayout layoutApiCandidates, layoutFrequentRow, layoutPortionAdjuster;
    private HorizontalScrollView hsvFrequentRow;

    private TextView tvQuickTitle, tvTopPrimaryValue, tvTopGoalValue, tvTopDeltaBadge, tvTopSubMetric;
    private ProgressBar pbTopProgress;

    private EditText etFoodInput, etKcalInput;
    private EditText etProteinInput, etCarbsInput, etFatInput;
    private LinearLayout layoutManualMacrosRow;
    private boolean pendingAutoOpenBarcode = false;

    // Arka plan kaydı bitmeden ikinci dokunuşu engeller (çift kayıt koruması)
    private volatile boolean isCommitInProgress = false;
    private Button btnSubmitFood, btnAddAnother, btnDone;
    private TextView tvInlineFeedback;

    private Spinner spWaterVolume;
    private final int[] waterValuesMl = new int[]{200, 500, 1000};

    private final Object stateLock = new Object();
    private volatile int currentCal = 0;
    private volatile double currentProt = 0.0;
    private volatile double currentCarbs = 0.0;
    private volatile double currentFat = 0.0;
    private volatile int currentWater = 0;

    private volatile int calGoal = 2200;
    private volatile int protGoal = 150;
    private volatile int waterGoal = 2500;

    private volatile int sessionAddedCal = 0;
    private volatile double sessionAddedProt = 0.0;
    private volatile int sessionAddedWater = 0;

    private GlobalFoodRepository.FoodMatch activeSelectedFood = null;
    private double activeCustomGrams = 100.0;

    private final List<DailyLog> sessionAddedLogs = new ArrayList<>();
    private ArrayList<Integer> pendingRestoredLogIds = null;
    private final AtomicInteger searchGeneration = new AtomicInteger(0);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingInstantCacheRunnable;
    private ValueAnimator activeProgressAnimator;

    private final ActivityResultLauncher<Intent> barcodeLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String barcode = result.getData().getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE);
                    if (barcode != null && !barcode.isEmpty()) {
                        handleScannedBarcode(barcode);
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
        setContentView(R.layout.activity_widget_quick_add);

        String restoredMode = null;
        if (savedInstanceState != null) {
            restoredMode = savedInstanceState.getString(KEY_MODE);
            activeCustomGrams = savedInstanceState.getDouble(KEY_ACTIVE_CUSTOM_GRAMS, 100.0);
            ArrayList<Integer> savedIds = savedInstanceState.getIntegerArrayList(KEY_SESSION_LOG_IDS);
            if (savedIds != null && !savedIds.isEmpty()) {
                synchronized (stateLock) {
                    pendingRestoredLogIds = new ArrayList<>(savedIds);
                }
            }
        }

        bindViewsAndListeners();
        if (savedInstanceState == null && getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_OPEN_BARCODE, false)) {
            pendingAutoOpenBarcode = true;
            getIntent().removeExtra(EXTRA_OPEN_BARCODE);
        }
        handleIntentAndInit(getIntent(), restoredMode);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_MODE, mode);
        outState.putDouble(KEY_ACTIVE_CUSTOM_GRAMS, activeCustomGrams);
        ArrayList<Integer> logIds = new ArrayList<>();
        synchronized (stateLock) {
            if (!sessionAddedLogs.isEmpty()) {
                for (DailyLog log : sessionAddedLogs) {
                    if (log != null && log.id > 0) {
                        logIds.add(log.id);
                    }
                }
            } else if (pendingRestoredLogIds != null) {
                logIds.addAll(pendingRestoredLogIds);
            }
        }
        outState.putIntegerArrayList(KEY_SESSION_LOG_IDS, logIds);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        if (activeProgressAnimator != null) {
            activeProgressAnimator.cancel();
        }
        synchronized (stateLock) {
            sessionAddedCal = 0;
            sessionAddedProt = 0.0;
            sessionAddedWater = 0;
            sessionAddedLogs.clear();
            pendingRestoredLogIds = null;
        }
        activeSelectedFood = null;
        isCommitInProgress = false;
        searchGeneration.incrementAndGet();
        if (btnSubmitFood != null) {
            btnSubmitFood.setEnabled(true);
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_BARCODE, false)) {
            pendingAutoOpenBarcode = true;
            intent.removeExtra(EXTRA_OPEN_BARCODE);
        }
        handleIntentAndInit(intent, null);
    }

    @Override
    protected void onPause() {
        BentoUiKit.hideKeyboard(this, getCurrentFocus());
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        isCommitInProgress = false;
        searchGeneration.incrementAndGet();
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        if (activeProgressAnimator != null) {
            activeProgressAnimator.cancel();
        }
        super.onDestroy();
    }

    private void handleIntentAndInit(Intent intent, @Nullable String restoredMode) {
        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        if (userId == -1) {
            finish();
            return;
        }

        String requestedMode = restoredMode != null
                ? restoredMode
                : (intent != null ? intent.getStringExtra(EXTRA_MODE) : null);
        mode = pendingAutoOpenBarcode
                ? MODE_FOOD
                : (MODE_WATER.equals(requestedMode) ? MODE_WATER : MODE_FOOD);
        db = AppDatabase.getDatabase(this);

        configureModeUI();
        loadInitialTotalsAndFrequents();

        if (pendingAutoOpenBarcode) {
            pendingAutoOpenBarcode = false;
            BentoUiKit.hideKeyboard(this, getCurrentFocus());
            barcodeLauncher.launch(new Intent(this, BarcodeScannerActivity.class));
        }
    }

    private void bindViewsAndListeners() {
        View rootBackdrop = findViewById(R.id.rootBackdrop);
        InsetsUtils.applyKeyboardInsets(findViewById(R.id.svQuickAdd));
        rootBackdrop.setOnClickListener(v -> closeOverlay());
        findViewById(R.id.cardContainer).setBackground(BentoUiKit.cardBg(this, "#11192C", "#263348", 22));
        findViewById(R.id.overviewCard).setBackground(BentoUiKit.cardBg(this, "#172136", "#25344F", 16));

        tvQuickTitle = findViewById(R.id.tvQuickTitle);
        TextView btnQuickClose = findViewById(R.id.btnQuickClose);
        btnQuickClose.setBackground(BentoUiKit.cardBg(this, "#1B263B", "#2A3954", 14));
        btnQuickClose.setOnClickListener(v -> closeOverlay());

        tvTopPrimaryValue = findViewById(R.id.tvTopPrimaryValue);
        tvTopGoalValue = findViewById(R.id.tvTopGoalValue);
        tvTopDeltaBadge = findViewById(R.id.tvTopDeltaBadge);
        tvTopSubMetric = findViewById(R.id.tvTopSubMetric);
        pbTopProgress = findViewById(R.id.pbTopProgress);

        layoutWaterControls = findViewById(R.id.layoutWaterControls);
        findViewById(R.id.layoutWaterDropdown).setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        spWaterVolume = findViewById(R.id.spWaterVolume);
        setupWaterSpinner();

        Button btnAddWater = findViewById(R.id.btnAddWater);
        btnAddWater.setBackground(BentoUiKit.cardBg(this, "#0284C7", null, 14));
        btnAddWater.setOnClickListener(v -> {
            int pos = spWaterVolume.getSelectedItemPosition();
            handleAddWater((pos >= 0 && pos < waterValuesMl.length) ? waterValuesMl[pos] : 200);
        });

        layoutFoodControls = findViewById(R.id.layoutFoodControls);
        hsvFrequentRow = findViewById(R.id.hsvFrequentRow);
        layoutFrequentRow = findViewById(R.id.layoutFrequentRow);
        etFoodInput = findViewById(R.id.etFoodInput);
        etFoodInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        etFoodInput.setImeHintLocales(new LocaleList(Locale.forLanguageTag("tr-TR"), Locale.forLanguageTag("en-US")));
        etFoodInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(80)
        });
        etFoodInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                handleAddFood();
                return true;
            }
            return false;
        });
        etFoodInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                int gen = searchGeneration.incrementAndGet();
                activeSelectedFood = null;
                layoutPortionAdjuster.setVisibility(View.GONE);
                scheduleInstantCacheLookup(s != null ? s.toString() : "", gen);
            }
        });

        TextView btnScanBarcode = findViewById(R.id.btnScanBarcode);
        btnScanBarcode.setText(getString(R.string.quick_barcode_btn));
        btnScanBarcode.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        btnScanBarcode.setOnClickListener(v -> {
            BentoUiKit.hideKeyboard(this, getCurrentFocus());
            barcodeLauncher.launch(new Intent(this, BarcodeScannerActivity.class));
        });

        etKcalInput = findViewById(R.id.etKcalInput);
        etKcalInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        layoutManualMacrosRow = findViewById(R.id.layoutManualMacrosRow);
        etProteinInput = findViewById(R.id.etProteinInput);
        etCarbsInput = findViewById(R.id.etCarbsInput);
        etFatInput = findViewById(R.id.etFatInput);

        etProteinInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 12));
        etCarbsInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 12));
        etFatInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 12));
        etFatInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                handleAddFood();
                return true;
            }
            return false;
        });
        etKcalInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);

        btnSubmitFood = findViewById(R.id.btnSubmitFood);
        btnSubmitFood.setBackground(BentoUiKit.cardBg(this, "#F43F5E", null, 14));
        btnSubmitFood.setOnClickListener(v -> handleAddFood());

        tvInlineFeedback = findViewById(R.id.tvInlineFeedback);
        layoutPortionAdjuster = findViewById(R.id.layoutPortionAdjuster);
        layoutApiCandidates = findViewById(R.id.layoutApiCandidates);

        layoutLiveDetailSection = findViewById(R.id.layoutLiveDetailSection);
        layoutSessionItemsList = findViewById(R.id.layoutSessionItemsList);

        btnAddAnother = findViewById(R.id.btnAddAnother);
        btnAddAnother.setBackground(BentoUiKit.cardBg(this, "#1E293B", "#334155", 13));
        btnAddAnother.setOnClickListener(v -> resetInputsForAnother(true));

        btnDone = findViewById(R.id.btnDone);
        btnDone.setOnClickListener(v -> closeOverlay());
    }

    private void setupWaterSpinner() {
        String[] options = new String[]{"200 ml", "500 ml", "1 L"};
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, options) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tv.setTypeface(null, android.graphics.Typeface.BOLD);
                return tv;
            }

            @Override
            public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setBackgroundColor(Color.parseColor("#172136"));
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tv.setPadding(BentoUiKit.dp(getContext(), 16), BentoUiKit.dp(getContext(), 14),
                        BentoUiKit.dp(getContext(), 16), BentoUiKit.dp(getContext(), 14));
                return tv;
            }
        };
        spWaterVolume.setAdapter(spinnerAdapter);
    }

    private void configureModeUI() {
        boolean isWater = MODE_WATER.equals(mode);
        tvQuickTitle.setText(getString(isWater ? R.string.quick_water_title : R.string.quick_food_title));
        tvTopGoalValue.setText(isWater
                ? getString(R.string.goal_ml_format, waterGoal)
                : getString(R.string.goal_kcal_format, calGoal));

        tvTopDeltaBadge.setVisibility(View.GONE);
        tvTopDeltaBadge.setTextColor(Color.parseColor(isWater ? "#22D3EE" : "#FB7185"));
        tvTopDeltaBadge.setBackground(BentoUiKit.cardBg(this,
                isWater ? "#112B3C" : "#2C1822",
                isWater ? "#1E4E68" : "#5C2838", 10));

        pbTopProgress.setProgressDrawable(ContextCompat.getDrawable(this,
                isWater ? R.drawable.progress_water : R.drawable.progress_widget_calorie));

        layoutWaterControls.setVisibility(isWater ? View.VISIBLE : View.GONE);
        layoutFoodControls.setVisibility(isWater ? View.GONE : View.VISIBLE);
        hsvFrequentRow.setVisibility(View.GONE);
        resetInputsForAnother(false);

        if (isWater) {
            if (etFoodInput != null) etFoodInput.clearFocus();
            if (etKcalInput != null) etKcalInput.clearFocus();

            View focused = getCurrentFocus();
            BentoUiKit.hideKeyboard(this, focused != null ? focused : getWindow().getDecorView());

            int adjustFlags = getWindow().getAttributes().softInputMode
                    & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
            getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | adjustFlags);
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                    .hide(WindowInsetsCompat.Type.ime());
        } else {
            int adjustFlags = getWindow().getAttributes().softInputMode
                    & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
            int stateFlag = pendingAutoOpenBarcode
                    ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    : WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
            getWindow().setSoftInputMode(stateFlag | adjustFlags);
        }

        layoutLiveDetailSection.setVisibility(View.GONE);
        layoutSessionItemsList.removeAllViews();

        btnAddAnother.setVisibility(isWater ? View.GONE : View.VISIBLE);
        btnDone.setBackground(BentoUiKit.cardBg(this, isWater ? "#0284C7" : "#F43F5E", null, 13));
        LinearLayout.LayoutParams doneLp = (LinearLayout.LayoutParams) btnDone.getLayoutParams();
        doneLp.leftMargin = isWater ? 0 : BentoUiKit.dp(this, 6);
        btnDone.setLayoutParams(doneLp);
    }


    private void handleScannedBarcode(String barcode) {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        final int currentGen = searchGeneration.incrementAndGet();
        final Context appContext = getApplicationContext();

        layoutApiCandidates.setVisibility(View.GONE);
        layoutApiCandidates.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.GONE);
        tvInlineFeedback.setTextColor(Color.parseColor("#22D3EE"));
        tvInlineFeedback.setText(getString(R.string.quick_barcode_scanning, barcode));
        tvInlineFeedback.setVisibility(View.VISIBLE);
        btnSubmitFood.setEnabled(false);

        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            GlobalFoodRepository.FoodMatch match = GlobalFoodRepository.lookupBarcodeSync(appContext, barcode);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || currentGen != searchGeneration.get()) return;
                btnSubmitFood.setEnabled(true);

                if (match == null) {
                    tvInlineFeedback.setTextColor(Color.parseColor("#FBBF24"));
                    tvInlineFeedback.setText(getString(R.string.quick_barcode_not_found));
                    etFoodInput.requestFocus();
                    return;
                }

                double initialGrams = (match.servingQuantity > 0 && match.servingQuantity <= 500)
                        ? match.servingQuantity : 100.0;
                activateFoodForPortionEditing(match, initialGrams,
                        getString(R.string.quick_barcode_matched));
            });
        });
    }

    private void activateFoodForPortionEditing(
            GlobalFoodRepository.FoodMatch match, double initialGrams, String hintMsg) {
        activeSelectedFood = match;
        activeCustomGrams = Math.max(1.0, initialGrams);

        tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
        tvInlineFeedback.setText(hintMsg);
        tvInlineFeedback.setVisibility(View.VISIBLE);

        renderPortionAdjusterBar();
        renderSingleSelectedProductCard();
    }

    private double extractTypedGramsOrDefault(String rawQuery, GlobalFoodRepository.FoodMatch match) {
        if (match != null) {
            return match.getResolvedMassGrams();
        }
        return 100.0;
    }

    private String formatAmountText(double amount) {
        if (Math.abs(amount - Math.round(amount)) < 0.05) {
            return String.valueOf(Math.round(amount));
        }
        return String.format(Locale.US, "%.1f", amount);
    }

    private void renderPortionAdjusterBar() {
        if (activeSelectedFood == null) return;

        layoutPortionAdjuster.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.VISIBLE);

        String unit = activeSelectedFood.servingLabel != null
                && activeSelectedFood.servingLabel.toLowerCase(Locale.ROOT).contains("ml") ? "ml" : "g";

        final EditText etCustomAmount = new EditText(this);
        etCustomAmount.setMaxLines(1);
        etCustomAmount.setGravity(Gravity.CENTER);
        etCustomAmount.setTextColor(Color.WHITE);
        etCustomAmount.setHintTextColor(Color.parseColor("#64748B"));
        etCustomAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        etCustomAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etCustomAmount.setHint(unit);
        etCustomAmount.setSelectAllOnFocus(true);
        etCustomAmount.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etCustomAmount.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                BentoUiKit.hideKeyboard(this, etCustomAmount);
                return true;
            }
            return false;
        });
        etCustomAmount.setPadding(BentoUiKit.dp(this, 4), 0, BentoUiKit.dp(this, 4), 0);
        etCustomAmount.setBackground(BentoUiKit.cardBg(this, "#172136", "#38BDF8", 10));
        etCustomAmount.setText(formatAmountText(activeCustomGrams));

        for (double delta : new double[]{-50, -25, +25, +50}) {
            String label = (delta > 0 ? "+" : "") + Math.round(delta) + unit;
            TextView chip = BentoUiKit.label(this, label, "#E2E8F0", 11, true);
            chip.setGravity(Gravity.CENTER);
            chip.setMinWidth(BentoUiKit.dp(this, 48));
            chip.setPadding(BentoUiKit.dp(this, 8), 0, BentoUiKit.dp(this, 8), 0);
            chip.setBackground(BentoUiKit.cardBg(this, "#1E293B", "#334155", 10));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, BentoUiKit.dp(this, 48));
            lp.rightMargin = BentoUiKit.dp(this, 5);
            chip.setOnClickListener(v -> {
                activeCustomGrams = Math.max(5.0, activeCustomGrams + delta);
                etCustomAmount.setText(formatAmountText(activeCustomGrams));
                renderSingleSelectedProductCard();
            });
            layoutPortionAdjuster.addView(chip, lp);
        }

        layoutPortionAdjuster.addView(etCustomAmount, new LinearLayout.LayoutParams(
                BentoUiKit.dp(this, 66), BentoUiKit.dp(this, 48)));

        etCustomAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String value = s != null ? s.toString().trim().replace(',', '.') : "";
                if (value.isEmpty()) return;
                try {
                    double typedAmount = Double.parseDouble(value);
                    if (typedAmount >= 1.0 && typedAmount <= 5000.0
                            && Math.abs(typedAmount - activeCustomGrams) > 0.01) {
                        activeCustomGrams = typedAmount;
                        renderSingleSelectedProductCard();
                    }
                } catch (NumberFormatException ignored) {}
            }
        });
    }

    private void renderSingleSelectedProductCard() {
        if (activeSelectedFood == null) return;
        String unit = activeSelectedFood.servingLabel != null
                && activeSelectedFood.servingLabel.toLowerCase(Locale.ROOT).contains("ml") ? "ml" : "g";
        renderCandidateChoices(Collections.singletonList(
                activeSelectedFood.withCustomAmount(activeCustomGrams, unit)), true);
    }

    private void scheduleInstantCacheLookup(String rawText, final int lookupGen) {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        final String trimmed = rawText.trim();
        if (trimmed.length() < 2) {
            layoutApiCandidates.setVisibility(View.GONE);
            layoutApiCandidates.removeAllViews();
            return;
        }
        final Context appContext = getApplicationContext();
        pendingInstantCacheRunnable = () -> {
            if (isFinishing() || isDestroyed() || lookupGen != searchGeneration.get()) return;
            GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
                List<GlobalFoodRepository.FoodMatch> cached =
                        GlobalFoodRepository.queryCacheInstant(appContext, trimmed, 4);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || lookupGen != searchGeneration.get()) return;
                    if (!cached.isEmpty()) {
                        tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
                        tvInlineFeedback.setText(getString(R.string.quick_cache_pick_hint));
                        tvInlineFeedback.setVisibility(View.VISIBLE);
                        renderCandidateChoices(cached, false);
                    }
                });
            });
        };
        mainHandler.postDelayed(pendingInstantCacheRunnable, 180);
    }

    private void loadInitialTotalsAndFrequents() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            User user = db.appDao().getUserById(userId);
            List<DailyLog> logs = db.appDao().getDailyLogsSync(userId, AppDatabase.getTodayDateString());

            int c = 0, w = 0;
            double p = 0.0, cb = 0.0, ft = 0.0;
            if (logs != null) {
                for (DailyLog log : logs) {
                    if (log == null) continue;
                    c += log.calories;
                    p += log.protein;
                    cb += log.carbs;
                    ft += log.fat;
                    w += log.waterMl;
                }
            }

            final int snapCal, snapWater;
            final double snapProt, snapCarbs, snapFat;
            final boolean hasSession;
            synchronized (stateLock) {
                if (user != null) {
                    calGoal = Math.max(1, user.dailyCalorieGoal);
                    protGoal = Math.max(1, user.dailyProteinGoal);
                    waterGoal = Math.max(1, user.dailyWaterGoalMl);
                }
                currentCal = c;
                currentProt = p;
                currentCarbs = cb;
                currentFat = ft;
                currentWater = w;

                if (pendingRestoredLogIds != null && !pendingRestoredLogIds.isEmpty() && logs != null) {
                    sessionAddedLogs.clear();
                    sessionAddedCal = 0;
                    sessionAddedProt = 0.0;
                    sessionAddedWater = 0;
                    for (Integer restoredId : pendingRestoredLogIds) {
                        if (restoredId == null) continue;
                        for (DailyLog log : logs) {
                            if (log != null && log.id == restoredId) {
                                sessionAddedLogs.add(log);
                                sessionAddedCal += log.calories;
                                sessionAddedProt = Math.round((sessionAddedProt + log.protein) * 10.0) / 10.0;
                                sessionAddedWater += log.waterMl;
                                break;
                            }
                        }
                    }
                    pendingRestoredLogIds = null;
                }

                hasSession = !sessionAddedLogs.isEmpty();
                snapCal = currentCal;
                snapProt = currentProt;
                snapCarbs = currentCarbs;
                snapFat = currentFat;
                snapWater = currentWater;
            }

            List<AppDao.FrequentFoodItem> frequents = MODE_FOOD.equals(mode)
                    ? db.appDao().getFrequentMealsSync(userId, 5)
                    : new ArrayList<>();

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderTopOverview(snapCal, snapProt, snapCarbs, snapFat, snapWater, hasSession);
                renderFrequentChips(frequents);
                if (hasSession) {
                    expandAndRefreshSessionList();
                }
            });
        });
    }

    private void renderFrequentChips(List<AppDao.FrequentFoodItem> frequents) {
        if (frequents == null || frequents.isEmpty()) return;
        hsvFrequentRow.setVisibility(View.VISIBLE);
        layoutFrequentRow.removeAllViews();

        for (AppDao.FrequentFoodItem item : frequents) {
            if (item == null || item.title == null) continue;
            String shortTitle = item.title.length() > 22 ? item.title.substring(0, 20) + "\u2026" : item.title;
            TextView chip = BentoUiKit.label(this, "\u26A1 " + shortTitle + " (" + item.calories + ")", "#CBD5E1", 11, false);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setMinHeight(BentoUiKit.dp(this, 48));
            chip.setPadding(BentoUiKit.dp(this, 10), 0, BentoUiKit.dp(this, 10), 0);
            chip.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 12));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, BentoUiKit.dp(this, 48));
            lp.rightMargin = BentoUiKit.dp(this, 6);
            chip.setOnClickListener(v -> {
                resetInputsForAnother(false);
                commitFoodEntry(item.title, item.calories, item.protein, item.carbs, item.fat);
            });
            layoutFrequentRow.addView(chip, lp);
        }
    }

    private void handleAddFood() {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }

        int manualCal = 0;
        String kStr = etKcalInput.getText().toString().trim();
        if (!kStr.isEmpty()) {
            try {
                manualCal = Integer.parseInt(kStr);
            } catch (NumberFormatException e) {
                manualCal = -1;
            }
            if (manualCal <= 0 || manualCal > 10000) {
                tvInlineFeedback.setTextColor(Color.parseColor("#FBBF24"));
                tvInlineFeedback.setText(getString(R.string.invalid_calorie_range_error));
                tvInlineFeedback.setVisibility(View.VISIBLE);
                etKcalInput.requestFocus();
                return;
            }
        }

        double manualProt = parseMacroInput(etProteinInput);
        double manualCarbs = parseMacroInput(etCarbsInput);
        double manualFat = parseMacroInput(etFatInput);

        if (activeSelectedFood != null) {
            String unit = activeSelectedFood.servingLabel != null
                    && activeSelectedFood.servingLabel.toLowerCase(Locale.ROOT).contains("ml") ? "ml" : "g";
            GlobalFoodRepository.FoodMatch scaled = activeSelectedFood.withCustomAmount(activeCustomGrams, unit);

            searchGeneration.incrementAndGet();
            activeSelectedFood = null;
            layoutPortionAdjuster.setVisibility(View.GONE);
            layoutApiCandidates.setVisibility(View.GONE);
            layoutApiCandidates.removeAllViews();
            tvInlineFeedback.setVisibility(View.GONE);

            String titleWithPortion = scaled.displayName + " (" + scaled.portionSummary + ")";
            if (manualCal > 0) {
                double p = hasText(etProteinInput) ? manualProt : scaled.calculatedProtein;
                double cb = hasText(etCarbsInput) ? manualCarbs : scaled.calculatedCarbs;
                double ft = hasText(etFatInput) ? manualFat : scaled.calculatedFat;
                commitFoodEntry(titleWithPortion, manualCal, p, cb, ft);
            } else {
                commitFoodEntry(titleWithPortion, scaled.calculatedCalories,
                        scaled.calculatedProtein, scaled.calculatedCarbs, scaled.calculatedFat);
            }
            return;
        }

        String foodText = etFoodInput.getText().toString().trim();
        if (foodText.isEmpty()) {
            etFoodInput.requestFocus();
            return;
        }

        layoutApiCandidates.setVisibility(View.GONE);
        layoutApiCandidates.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.GONE);

        if (manualCal > 0) {
            tvInlineFeedback.setVisibility(View.GONE);
            commitFoodEntry(foodText, manualCal, manualProt, manualCarbs, manualFat);
            return;
        }

        BentoUiKit.hideKeyboard(this, getCurrentFocus());
        final int currentGen = searchGeneration.incrementAndGet();
        final Context appContext = getApplicationContext();

        tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
        tvInlineFeedback.setText(getString(R.string.quick_searching_db));
        tvInlineFeedback.setVisibility(View.VISIBLE);
        btnSubmitFood.setEnabled(false);

        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            List<GlobalFoodRepository.FoodMatch> matches =
                    GlobalFoodRepository.searchGlobalFoodsSync(appContext, foodText, 8);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || currentGen != searchGeneration.get()) return;
                btnSubmitFood.setEnabled(true);

                if (matches.isEmpty()) {
                    tvInlineFeedback.setTextColor(Color.parseColor("#FBBF24"));
                    tvInlineFeedback.setText(getString(R.string.quick_enter_kcal_hint));
                    etKcalInput.requestFocus();
                    return;
                }
                if (matches.size() == 1) {
                    GlobalFoodRepository.FoodMatch single = matches.get(0);
                    activateFoodForPortionEditing(single, extractTypedGramsOrDefault(foodText, single),
                            getString(R.string.quick_portion_adjust_hint));
                    return;
                }
                tvInlineFeedback.setTextColor(Color.parseColor("#94A3B8"));
                tvInlineFeedback.setText(getString(R.string.quick_select_product_hint));
                renderCandidateChoices(matches, false);
            });
        });
    }

    private void renderCandidateChoices(List<GlobalFoodRepository.FoodMatch> matches, boolean isReadyToCommit) {
        layoutApiCandidates.removeAllViews();
        layoutApiCandidates.setVisibility(View.VISIBLE);

        for (final GlobalFoodRepository.FoodMatch match : matches) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(BentoUiKit.dp(this, 48));
            row.setPadding(BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 10),
                    BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 10));
            row.setBackground(BentoUiKit.cardBg(this,
                    isReadyToCommit ? "#1E293B" : "#1B263B",
                    isReadyToCommit ? "#38BDF8" : "#334155", 12));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView tvName = BentoUiKit.label(this, match.displayName, "#FFFFFF", 13, isReadyToCommit);
            tvName.setMaxLines(1);
            textCol.addView(tvName);

            String macroLine = getString(R.string.quick_macro_detail_format,
                    match.portionSummary,
                    Math.round(match.calculatedProtein),
                    Math.round(match.calculatedCarbs),
                    Math.round(match.calculatedFat));
            textCol.addView(BentoUiKit.label(this, macroLine, "#94A3B8", 11, false));
            row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvMacros = BentoUiKit.label(this,
                    isReadyToCommit
                            ? getString(R.string.quick_add_kcal_format, match.calculatedCalories)
                            : String.format(Locale.US, "+%d kcal", match.calculatedCalories),
                    isReadyToCommit ? "#2DD4BF" : "#FB7185", 12, true);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.leftMargin = BentoUiKit.dp(this, 8);
            row.addView(tvMacros, mLp);

            row.setOnClickListener(v -> {
                if (isReadyToCommit || activeSelectedFood != null) {
                    searchGeneration.incrementAndGet();
                    activeSelectedFood = null;
                    layoutPortionAdjuster.setVisibility(View.GONE);
                    layoutApiCandidates.setVisibility(View.GONE);
                    layoutApiCandidates.removeAllViews();
                    tvInlineFeedback.setVisibility(View.GONE);

                    commitFoodEntry(match.displayName + " (" + match.portionSummary + ")",
                            match.calculatedCalories, match.calculatedProtein, match.calculatedCarbs, match.calculatedFat);
                } else {
                    String currentInput = etFoodInput != null ? etFoodInput.getText().toString() : "";
                    activateFoodForPortionEditing(match, extractTypedGramsOrDefault(currentInput, match),
                            getString(R.string.quick_portion_adjust_hint));
                }
            });
            layoutApiCandidates.addView(row, BentoUiKit.rowParams(this, 6));
        }
    }

    private void commitFoodEntry(String displayTitle, int finalCal, double finalProt, double finalCarbs, double finalFat) {
        if (isCommitInProgress) return;
        isCommitInProgress = true;

        BentoUiKit.hideKeyboard(this, getCurrentFocus());
        final Context appContext = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            DailyLog log = new DailyLog(userId, -1, displayTitle, "MEAL",
                    finalCal, finalProt, finalCarbs, finalFat, 0,
                    System.currentTimeMillis(), AppDatabase.getTodayDateString());
            log.id = (int) db.appDao().insertLog(log);

            final int prevCal, snapCal, snapWater;
            final double snapProt, snapCarbs, snapFat;
            synchronized (stateLock) {
                prevCal = currentCal;
                currentCal += finalCal;
                currentProt = Math.round((currentProt + finalProt) * 10.0) / 10.0;
                currentCarbs = Math.round((currentCarbs + finalCarbs) * 10.0) / 10.0;
                currentFat = Math.round((currentFat + finalFat) * 10.0) / 10.0;

                sessionAddedCal += finalCal;
                sessionAddedProt = Math.round((sessionAddedProt + finalProt) * 10.0) / 10.0;
                sessionAddedLogs.add(0, log);

                snapCal = currentCal;
                snapProt = currentProt;
                snapCarbs = currentCarbs;
                snapFat = currentFat;
                snapWater = currentWater;
            }

            SoundHelper.playCategorySound(appContext, (prevCal < calGoal && snapCal >= calGoal) ? "GOAL_REACHED" : "MEAL");
            String notifSummary = getString(R.string.quick_notif_macro_format,
                    finalCal, Math.round(finalProt), Math.round(finalCarbs), Math.round(finalFat));
            NotificationHelper.sendLogNotification(appContext, "MEAL", displayTitle, notifSummary);

            JestraWidgetProvider.setUndoVisible(appContext, true);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                isCommitInProgress = false;
                if (isFinishing() || isDestroyed()) return;
                etFoodInput.setText("");
                etKcalInput.setText("");
                animateProgressChange(prevCal, snapCal);
                renderTopOverview(snapCal, snapProt, snapCarbs, snapFat, snapWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void handleAddWater(int addMl) {
        if (isCommitInProgress) return;
        isCommitInProgress = true;

        BentoUiKit.hideKeyboard(this, getCurrentFocus());
        final Context appContext = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            String title = getString(R.string.widget_water_default_title) + " (+" + addMl + " ml)";
            DailyLog log = new DailyLog(userId, -1, title, "WATER",
                    0, 0.0, 0.0, 0.0, addMl,
                    System.currentTimeMillis(), AppDatabase.getTodayDateString());
            log.id = (int) db.appDao().insertLog(log);

            final int prevWater, snapCal, snapWater;
            final double snapProt, snapCarbs, snapFat;
            synchronized (stateLock) {
                prevWater = currentWater;
                currentWater += addMl;
                sessionAddedWater += addMl;
                sessionAddedLogs.add(0, log);

                snapCal = currentCal;
                snapProt = currentProt;
                snapCarbs = currentCarbs;
                snapFat = currentFat;
                snapWater = currentWater;
            }

            SoundHelper.playCategorySound(appContext, (prevWater < waterGoal && snapWater >= waterGoal) ? "GOAL_REACHED" : "WATER");
            NotificationHelper.sendLogNotification(appContext, "WATER",
                    getString(R.string.widget_notif_water_title),
                    getString(R.string.widget_notif_water_msg, addMl));

            JestraWidgetProvider.setUndoVisible(appContext, true);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                isCommitInProgress = false;
                if (isFinishing() || isDestroyed()) return;
                animateProgressChange(prevWater, snapWater);
                renderTopOverview(snapCal, snapProt, snapCarbs, snapFat, snapWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void renderTopOverview(int cal, double prot, double carbs, double fat, int water, boolean showDelta) {
        if (MODE_WATER.equals(mode)) {
            tvTopPrimaryValue.setText(getString(R.string.ml_value_format, water));
            tvTopGoalValue.setText(getString(R.string.goal_ml_format, waterGoal));
            pbTopProgress.setMax(waterGoal);
            pbTopProgress.setProgress(Math.min(water, waterGoal));
            tvTopSubMetric.setText(getString(R.string.percent_label_format,
                    Math.round((water * 100f) / waterGoal),
                    getString(R.string.water_intake_label)));

            if (showDelta && sessionAddedWater > 0) {
                tvTopDeltaBadge.setText(getString(R.string.water_plus_ml_format, sessionAddedWater));
                tvTopDeltaBadge.setVisibility(View.VISIBLE);
            } else {
                tvTopDeltaBadge.setVisibility(View.GONE);
            }
        } else {
            tvTopPrimaryValue.setText(String.valueOf(cal));
            tvTopGoalValue.setText(getString(R.string.goal_kcal_format, calGoal));
            pbTopProgress.setMax(calGoal);
            pbTopProgress.setProgress(Math.min(cal, calGoal));
            tvTopSubMetric.setText(getString(R.string.quick_top_macro_summary,
                    Math.round(prot), protGoal, Math.round(carbs), Math.round(fat)));

            if (showDelta && sessionAddedCal > 0) {
                tvTopDeltaBadge.setText(String.format(Locale.US, "+%d kcal", sessionAddedCal));
                tvTopDeltaBadge.setVisibility(View.VISIBLE);
            } else {
                tvTopDeltaBadge.setVisibility(View.GONE);
            }
        }
    }

    private void animateProgressChange(int fromVal, int toVal) {
        if (activeProgressAnimator != null) {
            activeProgressAnimator.cancel();
        }
        activeProgressAnimator = ValueAnimator.ofInt(fromVal, toVal);
        activeProgressAnimator.setDuration(240);
        activeProgressAnimator.setInterpolator(new DecelerateInterpolator());
        activeProgressAnimator.addUpdateListener(a -> {
            int val = (int) a.getAnimatedValue();
            if (MODE_WATER.equals(mode)) {
                tvTopPrimaryValue.setText(getString(R.string.ml_value_format, val));
                pbTopProgress.setProgress(Math.min(val, waterGoal));
            } else {
                tvTopPrimaryValue.setText(String.valueOf(val));
                pbTopProgress.setProgress(Math.min(val, calGoal));
            }
        });
        activeProgressAnimator.start();
    }

    private void expandAndRefreshSessionList() {
        final List<DailyLog> snapshot;
        synchronized (stateLock) {
            snapshot = new ArrayList<>(sessionAddedLogs);
        }

        layoutLiveDetailSection.setVisibility(snapshot.isEmpty() ? View.GONE : View.VISIBLE);
        layoutSessionItemsList.removeAllViews();

        for (DailyLog item : snapshot) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 4),
                    BentoUiKit.dp(this, 6), BentoUiKit.dp(this, 4));
            row.setBackground(BentoUiKit.cardBg(this, "#172136", "#25344F", 11));

            row.addView(BentoUiKit.label(this, item.title, "#FFFFFF", 13, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvItemMeta = "WATER".equals(item.category)
                    ? BentoUiKit.label(this, "+" + item.waterMl + " ml", "#22D3EE", 12, true)
                    : BentoUiKit.label(this,
                    getString(R.string.quick_session_macro_format,
                            item.calories, Math.round(item.protein),
                            Math.round(item.carbs), Math.round(item.fat)),
                    "#FB7185", 12, true);
            row.addView(tvItemMeta);

            final TextView btnRemove = BentoUiKit.label(this, "\u21BA", "#94A3B8", 16, false);
            btnRemove.setGravity(Gravity.CENTER);
            btnRemove.setContentDescription(getString(R.string.undo_btn));
            btnRemove.setOnClickListener(v -> {
                btnRemove.setEnabled(false);
                undoSessionItem(item);
            });
            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                    BentoUiKit.dp(this, 48), BentoUiKit.dp(this, 48));
            delLp.leftMargin = BentoUiKit.dp(this, 4);
            row.addView(btnRemove, delLp);

            layoutSessionItemsList.addView(row, BentoUiKit.rowParams(this, 6));
        }
    }

    private void undoSessionItem(DailyLog item) {
        final Context appContext = getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String today = AppDatabase.getTodayDateString();
            db.appDao().deleteLogById(item.id);

            final int snapCal, snapWater;
            final double snapProt, snapCarbs, snapFat;
            synchronized (stateLock) {
                currentCal = Math.max(0, currentCal - item.calories);
                currentProt = Math.max(0.0, Math.round((currentProt - item.protein) * 10.0) / 10.0);
                currentCarbs = Math.max(0.0, Math.round((currentCarbs - item.carbs) * 10.0) / 10.0);
                currentFat = Math.max(0.0, Math.round((currentFat - item.fat) * 10.0) / 10.0);
                currentWater = Math.max(0, currentWater - item.waterMl);

                sessionAddedCal = Math.max(0, sessionAddedCal - item.calories);
                sessionAddedProt = Math.max(0.0, Math.round((sessionAddedProt - item.protein) * 10.0) / 10.0);
                sessionAddedWater = Math.max(0, sessionAddedWater - item.waterMl);
                sessionAddedLogs.remove(item);

                snapCal = currentCal;
                snapProt = currentProt;
                snapCarbs = currentCarbs;
                snapFat = currentFat;
                snapWater = currentWater;
            }

            List<DailyLog> remainingLogs = db.appDao().getDailyLogsSync(userId, today);
            boolean hasUserActionLog = false;
            if (remainingLogs != null) {
                for (DailyLog remaining : remainingLogs) {
                    if (remaining != null && !"SKIPPED_MEAL".equals(remaining.category)) {
                        hasUserActionLog = true;
                        break;
                    }
                }
            }
            if (!hasUserActionLog) {
                JestraWidgetProvider.setUndoVisible(appContext, false);
            }

            SoundHelper.playUnrecognizedHint(appContext);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderTopOverview(snapCal, snapProt, snapCarbs, snapFat, snapWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void resetInputsForAnother(boolean requestFocus) {
        searchGeneration.incrementAndGet();
        activeSelectedFood = null;
        if (etFoodInput != null) {
            etFoodInput.setText("");
            if (requestFocus && !MODE_WATER.equals(mode)) {
                etFoodInput.requestFocus();
            }
        }
        if (etKcalInput != null) etKcalInput.setText("");
        if (etProteinInput != null) etProteinInput.setText("");
        if (etCarbsInput != null) etCarbsInput.setText("");
        if (etFatInput != null) etFatInput.setText("");
        if (layoutPortionAdjuster != null) layoutPortionAdjuster.setVisibility(View.GONE);
        if (layoutApiCandidates != null) {
            layoutApiCandidates.setVisibility(View.GONE);
            layoutApiCandidates.removeAllViews();
        }
        if (tvInlineFeedback != null) tvInlineFeedback.setVisibility(View.GONE);
    }

    private void closeOverlay() {
        BentoUiKit.hideKeyboard(this, getCurrentFocus());
        finish();
    }

    private double parseMacroInput(EditText et) {
        if (et == null) return 0.0;
        String raw = et.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) return 0.0;
        try {
            double val = Double.parseDouble(raw);
            if (val < 0.0) return 0.0;
            if (val > 1000.0) return 1000.0;
            return Math.round(val * 10.0) / 10.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private boolean hasText(EditText et) {
        return et != null && !et.getText().toString().trim().isEmpty();
    }

}
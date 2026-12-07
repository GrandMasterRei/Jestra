package com.example.jestra.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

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
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WidgetQuickAddActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "EXTRA_MODE";
    public static final String MODE_FOOD = "FOOD";
    public static final String MODE_WATER = "WATER";

    private AppDatabase db;
    private int userId;
    private String mode = MODE_FOOD;

    private LinearLayout cardContainer;
    private LinearLayout layoutLiveDetailSection;
    private LinearLayout layoutSessionItemsList;
    private LinearLayout layoutApiCandidates;
    private LinearLayout layoutFrequentRow;
    private LinearLayout layoutPortionAdjuster;

    private TextView tvTopPrimaryValue;
    private TextView tvTopGoalValue;
    private TextView tvTopDeltaBadge;
    private TextView tvTopSubMetric;
    private ProgressBar pbTopProgress;

    private EditText etFoodInput;
    private EditText etKcalInput;
    private Button btnSubmitFood;
    private TextView tvInlineFeedback;

    private Spinner spWaterVolume;
    private final int[] waterValuesMl = new int[]{200, 500, 1000};

    private int currentCal = 0;
    private double currentProt = 0.0;
    private double currentCarbs = 0.0;
    private double currentFat = 0.0;
    private int currentWater = 0;

    private int calGoal = 2200;
    private int protGoal = 150;
    private int waterGoal = 2500;

    private int sessionAddedCal = 0;
    private double sessionAddedProt = 0.0;
    private int sessionAddedWater = 0;

    private GlobalFoodRepository.FoodMatch activeSelectedFood = null;
    private double activeCustomGrams = 100.0;

    private final List<DailyLog> sessionAddedLogs = new ArrayList<>();
    private final AtomicInteger searchGeneration = new AtomicInteger(0);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingInstantCacheRunnable;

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
        handleIntentAndInit(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        sessionAddedCal = 0;
        sessionAddedProt = 0.0;
        sessionAddedWater = 0;
        sessionAddedLogs.clear();
        activeSelectedFood = null;
        searchGeneration.incrementAndGet();
        handleIntentAndInit(intent);
    }

    @Override
    protected void onDestroy() {
        searchGeneration.incrementAndGet();
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        super.onDestroy();
    }

    private void handleIntentAndInit(Intent intent) {
        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        if (userId == -1) {
            finish();
            return;
        }

        String requestedMode = intent != null ? intent.getStringExtra(EXTRA_MODE) : null;
        mode = MODE_WATER.equals(requestedMode) ? MODE_WATER : MODE_FOOD;

        db = AppDatabase.getDatabase(this);
        buildFloatingBentoUI();
        loadInitialTotalsAndFrequents();
    }

    private void buildFloatingBentoUI() {
        FrameLayout rootBackdrop = new FrameLayout(this);
        rootBackdrop.setPadding(BentoUiKit.dp(this, 18), BentoUiKit.dp(this, 20),
                BentoUiKit.dp(this, 18), BentoUiKit.dp(this, 20));
        rootBackdrop.setOnClickListener(v -> finish());

        ScrollView scrollWrapper = new ScrollView(this);
        scrollWrapper.setVerticalScrollBarEnabled(false);
        scrollWrapper.setOverScrollMode(View.OVER_SCROLL_NEVER);

        cardContainer = new LinearLayout(this);
        cardContainer.setOrientation(LinearLayout.VERTICAL);
        cardContainer.setPadding(BentoUiKit.dp(this, 18), BentoUiKit.dp(this, 18),
                BentoUiKit.dp(this, 18), BentoUiKit.dp(this, 18));
        cardContainer.setBackground(BentoUiKit.cardBg(this, "#11192C", "#263348", 22));
        cardContainer.setClickable(true);

        scrollWrapper.addView(cardContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rootBackdrop.addView(scrollWrapper, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 1. Üst Başlık
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = BentoUiKit.label(this,
                MODE_WATER.equals(mode) ? getString(R.string.quick_water_title) : getString(R.string.quick_food_title),
                "#FFFFFF", 17, true);
        headerRow.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnClose = BentoUiKit.label(this, "✕", "#94A3B8", 14, false);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(BentoUiKit.cardBg(this, "#1B263B", "#2A3954", 14));
        btnClose.setOnClickListener(v -> finish());
        headerRow.addView(btnClose, new LinearLayout.LayoutParams(BentoUiKit.dp(this, 30), BentoUiKit.dp(this, 30)));
        cardContainer.addView(headerRow);

        // 2. Üst Canlı Genel Durum Kartı
        LinearLayout overviewCard = new LinearLayout(this);
        overviewCard.setOrientation(LinearLayout.VERTICAL);
        overviewCard.setPadding(BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 12),
                BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 12));
        overviewCard.setBackground(BentoUiKit.cardBg(this, "#172136", "#25344F", 16));
        cardContainer.addView(overviewCard, BentoUiKit.rowParams(this, 12));

        LinearLayout metricRow = new LinearLayout(this);
        metricRow.setOrientation(LinearLayout.HORIZONTAL);
        metricRow.setGravity(Gravity.BOTTOM);

        tvTopPrimaryValue = BentoUiKit.label(this, "0", "#FFFFFF", 26, true);
        tvTopPrimaryValue.setIncludeFontPadding(false);
        metricRow.addView(tvTopPrimaryValue);

        tvTopGoalValue = BentoUiKit.label(this,
                MODE_WATER.equals(mode) ? " / 2500 ml" : " / 2200 kcal", "#94A3B8", 12, false);
        LinearLayout.LayoutParams goalLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        goalLp.leftMargin = BentoUiKit.dp(this, 6);
        metricRow.addView(tvTopGoalValue, goalLp);

        tvTopDeltaBadge = BentoUiKit.label(this, "", MODE_WATER.equals(mode) ? "#22D3EE" : "#FB7185", 11, true);
        tvTopDeltaBadge.setVisibility(View.GONE);
        tvTopDeltaBadge.setPadding(BentoUiKit.dp(this, 9), BentoUiKit.dp(this, 3),
                BentoUiKit.dp(this, 9), BentoUiKit.dp(this, 3));
        tvTopDeltaBadge.setBackground(BentoUiKit.cardBg(this,
                MODE_WATER.equals(mode) ? "#112B3C" : "#2C1822",
                MODE_WATER.equals(mode) ? "#1E4E68" : "#5C2838", 10));
        metricRow.addView(tvTopDeltaBadge);
        overviewCard.addView(metricRow);

        pbTopProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbTopProgress.setProgressDrawable(ContextCompat.getDrawable(this,
                MODE_WATER.equals(mode) ? R.drawable.progress_water : R.drawable.progress_widget_calorie));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, BentoUiKit.dp(this, 8));
        pbLp.topMargin = BentoUiKit.dp(this, 10);
        overviewCard.addView(pbTopProgress, pbLp);

        tvTopSubMetric = BentoUiKit.label(this, "", "#94A3B8", 12, false);
        overviewCard.addView(tvTopSubMetric, BentoUiKit.rowParams(this, 7));

        // 3. Ekleme Kontrolleri
        if (MODE_WATER.equals(mode)) {
            buildCleanWaterControls();
        } else {
            buildFoodControls();
        }

        // 4. Oturum Detay Listesi
        layoutLiveDetailSection = new LinearLayout(this);
        layoutLiveDetailSection.setOrientation(LinearLayout.VERTICAL);
        layoutLiveDetailSection.setVisibility(View.GONE);
        cardContainer.addView(layoutLiveDetailSection, BentoUiKit.rowParams(this, 14));

        layoutLiveDetailSection.addView(BentoUiKit.label(
                this, getString(R.string.quick_session_added_header), "#94A3B8", 11, true));

        layoutSessionItemsList = new LinearLayout(this);
        layoutSessionItemsList.setOrientation(LinearLayout.VERTICAL);
        layoutLiveDetailSection.addView(layoutSessionItemsList, BentoUiKit.rowParams(this, 6));

        LinearLayout footerButtons = new LinearLayout(this);
        footerButtons.setOrientation(LinearLayout.HORIZONTAL);
        layoutLiveDetailSection.addView(footerButtons, BentoUiKit.rowParams(this, 12));

        if (!MODE_WATER.equals(mode)) {
            Button btnAddAnother = new Button(this);
            btnAddAnother.setText(getString(R.string.quick_add_another_btn));
            btnAddAnother.setTextColor(Color.WHITE);
            btnAddAnother.setAllCaps(false);
            btnAddAnother.setBackground(BentoUiKit.cardBg(this, "#1E293B", "#334155", 13));
            btnAddAnother.setOnClickListener(v -> resetInputsForAnother());
            LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 44), 1f);
            b1Lp.rightMargin = BentoUiKit.dp(this, 6);
            footerButtons.addView(btnAddAnother, b1Lp);
        }

        Button btnDone = new Button(this);
        btnDone.setText(getString(R.string.quick_done_btn));
        btnDone.setTextColor(Color.WHITE);
        btnDone.setAllCaps(false);
        btnDone.setBackground(BentoUiKit.cardBg(this, MODE_WATER.equals(mode) ? "#0284C7" : "#F43F5E", null, 13));
        btnDone.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 44), 1f);
        if (!MODE_WATER.equals(mode)) b2Lp.leftMargin = BentoUiKit.dp(this, 6);
        footerButtons.addView(btnDone, b2Lp);

        setContentView(rootBackdrop);
    }

    private void buildCleanWaterControls() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        cardContainer.addView(row, BentoUiKit.rowParams(this, 14));

        LinearLayout dropdownWrapper = new LinearLayout(this);
        dropdownWrapper.setOrientation(LinearLayout.HORIZONTAL);
        dropdownWrapper.setGravity(Gravity.CENTER_VERTICAL);
        dropdownWrapper.setPadding(BentoUiKit.dp(this, 12), 0, BentoUiKit.dp(this, 12), 0);
        dropdownWrapper.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));

        spWaterVolume = new Spinner(this, Spinner.MODE_DROPDOWN);
        spWaterVolume.setBackgroundColor(Color.TRANSPARENT);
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
                tv.setPadding(BentoUiKit.dp(this.getContext(), 16), BentoUiKit.dp(this.getContext(), 14),
                        BentoUiKit.dp(this.getContext(), 16), BentoUiKit.dp(this.getContext(), 14));
                return tv;
            }
        };
        spWaterVolume.setAdapter(spinnerAdapter);
        dropdownWrapper.addView(spWaterVolume, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        dropdownWrapper.addView(BentoUiKit.label(this, "▾", "#38BDF8", 15, false));

        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f);
        dLp.rightMargin = BentoUiKit.dp(this, 10);
        row.addView(dropdownWrapper, dLp);

        Button btnAddWater = new Button(this);
        btnAddWater.setText(getString(R.string.quick_water_add_btn));
        btnAddWater.setTextColor(Color.WHITE);
        btnAddWater.setAllCaps(false);
        btnAddWater.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btnAddWater.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAddWater.setBackground(BentoUiKit.cardBg(this, "#0284C7", null, 14));
        btnAddWater.setOnClickListener(v -> {
            int pos = spWaterVolume.getSelectedItemPosition();
            handleAddWater((pos >= 0 && pos < waterValuesMl.length) ? waterValuesMl[pos] : 200);
        });
        row.addView(btnAddWater, new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f));
    }

    private void buildFoodControls() {
        // Sık Yenenler (1-Tap Hızlı Seçim Şeridi)
        HorizontalScrollView freqScroll = new HorizontalScrollView(this);
        freqScroll.setHorizontalScrollBarEnabled(false);
        layoutFrequentRow = new LinearLayout(this);
        layoutFrequentRow.setOrientation(LinearLayout.HORIZONTAL);
        freqScroll.addView(layoutFrequentRow);
        freqScroll.setVisibility(View.GONE);
        cardContainer.addView(freqScroll, BentoUiKit.rowParams(this, 10));

        // Arama Kutusu + Barkod Tarayıcı Butonu
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        cardContainer.addView(searchRow, BentoUiKit.rowParams(this, 10));

        etFoodInput = new EditText(this);
        etFoodInput.setHint(getString(R.string.quick_food_hint));
        etFoodInput.setHintTextColor(Color.parseColor("#64748B"));
        etFoodInput.setTextColor(Color.WHITE);
        etFoodInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        etFoodInput.setMaxLines(1);
        etFoodInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etFoodInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            etFoodInput.setImeHintLocales(new LocaleList(
                    Locale.forLanguageTag("tr-TR"),
                    Locale.forLanguageTag("en-US")
            ));
        }
        etFoodInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                handleAddFood();
                return true;
            }
            return false;
        });
        etFoodInput.setPadding(BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 12),
                BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 12));
        etFoodInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1f);
        etLp.rightMargin = BentoUiKit.dp(this, 8);
        searchRow.addView(etFoodInput, etLp);

        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        TextView btnScanBarcode = BentoUiKit.label(this, isTr ? "Barkod" : "Barcode", "#22D3EE", 12, true);
        btnScanBarcode.setGravity(Gravity.CENTER);
        btnScanBarcode.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        btnScanBarcode.setOnClickListener(v -> {
            BentoUiKit.hideKeyboard(this, getCurrentFocus());
            barcodeLauncher.launch(new Intent(this, BarcodeScannerActivity.class));
        });
        searchRow.addView(btnScanBarcode, new LinearLayout.LayoutParams(
                BentoUiKit.dp(this, 68), BentoUiKit.dp(this, 48)));

        etFoodInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                activeSelectedFood = null;
                if (layoutPortionAdjuster != null) layoutPortionAdjuster.setVisibility(View.GONE);
                scheduleInstantCacheLookup(s != null ? s.toString() : "");
            }
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        cardContainer.addView(row, BentoUiKit.rowParams(this, 10));

        etKcalInput = new EditText(this);
        etKcalInput.setHint(getString(R.string.optional_calories_hint));
        etKcalInput.setHintTextColor(Color.parseColor("#64748B"));
        etKcalInput.setTextColor(Color.WHITE);
        etKcalInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        etKcalInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        etKcalInput.setPadding(BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 11),
                BentoUiKit.dp(this, 14), BentoUiKit.dp(this, 11));
        etKcalInput.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 14));
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 0.85f);
        kLp.rightMargin = BentoUiKit.dp(this, 10);
        row.addView(etKcalInput, kLp);

        btnSubmitFood = new Button(this);
        btnSubmitFood.setText(getString(R.string.quick_food_calc_btn));
        btnSubmitFood.setTextColor(Color.WHITE);
        btnSubmitFood.setAllCaps(false);
        btnSubmitFood.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btnSubmitFood.setTypeface(null, android.graphics.Typeface.BOLD);
        btnSubmitFood.setBackground(BentoUiKit.cardBg(this, "#F43F5E", null, 14));
        btnSubmitFood.setOnClickListener(v -> handleAddFood());
        row.addView(btnSubmitFood, new LinearLayout.LayoutParams(0, BentoUiKit.dp(this, 48), 1.15f));

        tvInlineFeedback = BentoUiKit.label(this, "", "#FBBF24", 12, false);
        tvInlineFeedback.setVisibility(View.GONE);
        cardContainer.addView(tvInlineFeedback, BentoUiKit.rowParams(this, 8));

        // Barkod veya ürün seçimi sonrası anlık gramaj değiştirme çubuğu
        layoutPortionAdjuster = new LinearLayout(this);
        layoutPortionAdjuster.setOrientation(LinearLayout.HORIZONTAL);
        layoutPortionAdjuster.setGravity(Gravity.CENTER_VERTICAL);
        layoutPortionAdjuster.setVisibility(View.GONE);
        cardContainer.addView(layoutPortionAdjuster, BentoUiKit.rowParams(this, 8));

        layoutApiCandidates = new LinearLayout(this);
        layoutApiCandidates.setOrientation(LinearLayout.VERTICAL);
        layoutApiCandidates.setVisibility(View.GONE);
        cardContainer.addView(layoutApiCandidates, BentoUiKit.rowParams(this, 8));
    }

    private void handleScannedBarcode(String barcode) {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }
        final int currentGen = searchGeneration.incrementAndGet();
        final Context appContext = getApplicationContext();
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        layoutApiCandidates.setVisibility(View.GONE);
        layoutApiCandidates.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.GONE);
        tvInlineFeedback.setTextColor(Color.parseColor("#22D3EE"));
        tvInlineFeedback.setText(isTr ? "Barkod sorgulanıyor (" + barcode + ")..." : "Scanning barcode (" + barcode + ")...");
        tvInlineFeedback.setVisibility(View.VISIBLE);
        btnSubmitFood.setEnabled(false);

        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            GlobalFoodRepository.FoodMatch match = GlobalFoodRepository.lookupBarcodeSync(appContext, barcode);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || currentGen != searchGeneration.get()) return;
                btnSubmitFood.setEnabled(true);

                if (match == null) {
                    tvInlineFeedback.setTextColor(Color.parseColor("#FBBF24"));
                    tvInlineFeedback.setText(isTr
                            ? "Barkod veritabanında bulunamadı. Ürün adını veya kalorisini girebilirsin."
                            : "Barcode not found. Enter product name or calories.");
                    etFoodInput.requestFocus();
                    return;
                }

                double initialGrams = (match.servingQuantity > 0 && match.servingQuantity <= 500)
                        ? match.servingQuantity : 100.0;
                activateFoodForPortionEditing(match, initialGrams, isTr
                        ? "Barkod bulundu! Gramajı ayarla veya karta dokun:"
                        : "Barcode matched! Adjust portion or tap card to add:");
            });
        });
    }

    private void activateFoodForPortionEditing(
            GlobalFoodRepository.FoodMatch match, double initialGrams, String hintMsg
    ) {
        activeSelectedFood = match;
        activeCustomGrams = Math.max(1.0, initialGrams);

        tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
        tvInlineFeedback.setText(hintMsg);
        tvInlineFeedback.setVisibility(View.VISIBLE);

        renderPortionAdjusterBar();
        renderSingleSelectedProductCard();
    }

    private double extractTypedGramsOrDefault(String rawQuery, GlobalFoodRepository.FoodMatch match) {
        if (rawQuery != null) {
            Matcher m = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(gr|g|gram|ml)\\b").matcher(rawQuery);
            if (m.find()) {
                try {
                    return Double.parseDouble(m.group(1).replace(",", "."));
                } catch (Exception ignored) {
                }
            }
            Matcher kgM = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(kg|lt|l|litre)\\b").matcher(rawQuery);
            if (kgM.find()) {
                try {
                    return Double.parseDouble(kgM.group(1).replace(",", ".")) * 1000.0;
                } catch (Exception ignored) {
                }
            }
        }
        if (match != null && match.portionSummary != null) {
            Matcher pm = Pattern.compile("\\((\\d+)\\s*(?:g|ml)\\)").matcher(match.portionSummary);
            if (pm.find()) {
                try {
                    return Double.parseDouble(pm.group(1));
                } catch (Exception ignored) {
                }
            }
        }
        return (match != null && match.servingQuantity > 0 && match.servingQuantity <= 500)
                ? match.servingQuantity : 100.0;
    }

    private void renderPortionAdjusterBar() {
        if (activeSelectedFood == null) return;

        layoutPortionAdjuster.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.VISIBLE);

        String unit = activeSelectedFood.servingLabel != null
                && activeSelectedFood.servingLabel.toLowerCase(Locale.ROOT).contains("ml")
                ? "ml" : "g";

        final EditText etCustomAmount = new EditText(this);
        etCustomAmount.setMaxLines(1);
        etCustomAmount.setGravity(Gravity.CENTER);
        etCustomAmount.setTextColor(Color.WHITE);
        etCustomAmount.setHintTextColor(Color.parseColor("#64748B"));
        etCustomAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        etCustomAmount.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCustomAmount.setHint(unit);
        etCustomAmount.setSelectAllOnFocus(true);
        etCustomAmount.setPadding(BentoUiKit.dp(this, 4), 0, BentoUiKit.dp(this, 4), 0);
        etCustomAmount.setBackground(BentoUiKit.cardBg(this, "#172136", "#38BDF8", 10));
        etCustomAmount.setText(String.valueOf(Math.round(activeCustomGrams)));

        double[] deltas = new double[]{-50, -25, +25, +50};
        for (double delta : deltas) {
            String label = (delta > 0 ? "+" : "") + Math.round(delta) + unit;

            TextView chip = BentoUiKit.label(this, label, "#E2E8F0", 11, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(BentoUiKit.dp(this, 8), BentoUiKit.dp(this, 7),
                    BentoUiKit.dp(this, 8), BentoUiKit.dp(this, 7));
            chip.setBackground(BentoUiKit.cardBg(this, "#1E293B", "#334155", 10));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, BentoUiKit.dp(this, 36));
            lp.rightMargin = BentoUiKit.dp(this, 5);

            chip.setOnClickListener(v -> {
                activeCustomGrams = Math.max(5.0, activeCustomGrams + delta);
                etCustomAmount.setText(String.valueOf(Math.round(activeCustomGrams)));
                renderSingleSelectedProductCard();
            });

            layoutPortionAdjuster.addView(chip, lp);
        }

        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                BentoUiKit.dp(this, 66), BentoUiKit.dp(this, 36));
        layoutPortionAdjuster.addView(etCustomAmount, inputLp);

        etCustomAmount.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String value = s != null ? s.toString().trim() : "";
                if (value.isEmpty()) return;
                try {
                    int typedAmount = Integer.parseInt(value);
                    if (typedAmount >= 1 && typedAmount <= 5000 && typedAmount != Math.round(activeCustomGrams)) {
                        activeCustomGrams = typedAmount;
                        renderSingleSelectedProductCard();
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        });
    }

    private void renderSingleSelectedProductCard() {
        if (activeSelectedFood == null) return;

        String unit = activeSelectedFood.servingLabel != null
                && activeSelectedFood.servingLabel.toLowerCase(Locale.ROOT).contains("ml")
                ? "ml" : "g";

        GlobalFoodRepository.FoodMatch recalculated =
                activeSelectedFood.withCustomAmount(activeCustomGrams, unit);

        List<GlobalFoodRepository.FoodMatch> singleList = new ArrayList<>();
        singleList.add(recalculated);
        renderCandidateChoices(singleList, true);
    }

    private void scheduleInstantCacheLookup(String rawText) {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }

        String trimmed = rawText.trim();
        if (trimmed.length() < 2) {
            layoutApiCandidates.setVisibility(View.GONE);
            layoutApiCandidates.removeAllViews();
            return;
        }

        pendingInstantCacheRunnable = () -> {
            if (isFinishing() || isDestroyed()) return;

            List<GlobalFoodRepository.FoodMatch> cached =
                    GlobalFoodRepository.queryCacheInstant(getApplicationContext(), trimmed, 4);

            if (!cached.isEmpty()) {
                boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
                tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
                tvInlineFeedback.setText(isTr
                        ? "Kayıtlı geçmişten hızlı seçim:"
                        : "Quick pick from cache:");
                tvInlineFeedback.setVisibility(View.VISIBLE);
                renderCandidateChoices(cached, false);
            }
        };

        mainHandler.postDelayed(pendingInstantCacheRunnable, 180);
    }

    private void loadInitialTotalsAndFrequents() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            User user = db.appDao().getUserById(userId);
            if (user != null) {
                calGoal = Math.max(1, user.dailyCalorieGoal);
                protGoal = Math.max(1, user.dailyProteinGoal);
                waterGoal = Math.max(1, user.dailyWaterGoalMl);
            }

            List<DailyLog> logs =
                    db.appDao().getDailyLogsSync(userId, AppDatabase.getTodayDateString());

            int c = 0;
            double p = 0.0;
            double cb = 0.0;
            double ft = 0.0;
            int w = 0;

            if (logs != null) {
                for (DailyLog log : logs) {
                    c += log.calories;
                    p += log.protein;
                    cb += log.carbs;
                    ft += log.fat;
                    w += log.waterMl;
                }
            }

            currentCal = c;
            currentProt = p;
            currentCarbs = cb;
            currentFat = ft;
            currentWater = w;

            List<AppDao.FrequentFoodItem> frequents = MODE_FOOD.equals(mode)
                    ? db.appDao().getFrequentMealsSync(userId, 5)
                    : new ArrayList<>();

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderTopOverview(currentCal, currentProt, currentCarbs, currentFat, currentWater, false);
                renderFrequentChips(frequents);
            });
        });
    }

    private void renderFrequentChips(List<AppDao.FrequentFoodItem> frequents) {
        if (layoutFrequentRow == null || frequents == null || frequents.isEmpty()) return;

        View parentScroll = (View) layoutFrequentRow.getParent();
        parentScroll.setVisibility(View.VISIBLE);
        layoutFrequentRow.removeAllViews();

        for (AppDao.FrequentFoodItem item : frequents) {
            String shortTitle = item.title.length() > 22
                    ? item.title.substring(0, 20) + "…" : item.title;

            TextView chip = BentoUiKit.label(this,
                    "⚡ " + shortTitle + " (" + item.calories + ")",
                    "#CBD5E1", 11, false);

            chip.setPadding(BentoUiKit.dp(this, 10), BentoUiKit.dp(this, 6),
                    BentoUiKit.dp(this, 10), BentoUiKit.dp(this, 6));
            chip.setBackground(BentoUiKit.cardBg(this, "#172136", "#2A3954", 12));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = BentoUiKit.dp(this, 6);

            chip.setOnClickListener(v ->
                    commitFoodEntry(item.title, item.calories,
                            item.protein, item.carbs, item.fat));

            layoutFrequentRow.addView(chip, lp);
        }
    }

    private void handleAddFood() {
        if (pendingInstantCacheRunnable != null) {
            mainHandler.removeCallbacks(pendingInstantCacheRunnable);
        }

        String foodText = etFoodInput.getText().toString().trim();
        if (foodText.isEmpty()) {
            etFoodInput.requestFocus();
            return;
        }

        int manualCal = 0;
        try {
            String kStr = etKcalInput.getText().toString().trim();
            if (!kStr.isEmpty()) manualCal = Integer.parseInt(kStr);
        } catch (Exception ignored) {
        }

        layoutApiCandidates.setVisibility(View.GONE);
        layoutApiCandidates.removeAllViews();
        layoutPortionAdjuster.setVisibility(View.GONE);

        if (manualCal > 0) {
            tvInlineFeedback.setVisibility(View.GONE);
            commitFoodEntry(foodText, manualCal, 0.0, 0.0, 0.0);
            return;
        }

        BentoUiKit.hideKeyboard(this, getCurrentFocus());

        final int currentGen = searchGeneration.incrementAndGet();
        final Context appContext = getApplicationContext();
        final boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        tvInlineFeedback.setTextColor(Color.parseColor("#38BDF8"));
        tvInlineFeedback.setText(isTr
                ? "Besin veritabanında aranıyor..."
                : "Searching nutrition database...");
        tvInlineFeedback.setVisibility(View.VISIBLE);
        btnSubmitFood.setEnabled(false);

        GlobalFoodRepository.NETWORK_EXECUTOR.execute(() -> {
            List<GlobalFoodRepository.FoodMatch> matches =
                    GlobalFoodRepository.searchGlobalFoodsSync(appContext, foodText, 8);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || currentGen != searchGeneration.get()) return;

                btnSubmitFood.setEnabled(true);

                if (matches.isEmpty()) {
                    tvInlineFeedback.setTextColor(Color.parseColor("#FBBF24"));
                    tvInlineFeedback.setText(getString(R.string.quick_enter_kcal_hint));
                    etKcalInput.requestFocus();
                    return;
                }

                if (matches.size() == 1) {
                    GlobalFoodRepository.FoodMatch single = matches.get(0);
                    double grams = extractTypedGramsOrDefault(foodText, single);
                    activateFoodForPortionEditing(single, grams, isTr
                            ? "Gramajı ayarla veya karta dokunarak ekle:"
                            : "Adjust portion or tap card to add:");
                    return;
                }

                tvInlineFeedback.setTextColor(Color.parseColor("#94A3B8"));
                tvInlineFeedback.setText(isTr
                        ? "Eşleşen ürünü seç (gramaj ayarlanabilir):"
                        : "Select matching product (portion adjustable):");

                renderCandidateChoices(matches, false);
            });
        });
    }

    private void renderCandidateChoices(
            List<GlobalFoodRepository.FoodMatch> matches, boolean isReadyToCommit
    ) {
        layoutApiCandidates.removeAllViews();
        layoutApiCandidates.setVisibility(View.VISIBLE);
        final boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        for (final GlobalFoodRepository.FoodMatch match : matches) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 10),
                    BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 10));
            row.setBackground(BentoUiKit.cardBg(
                    this,
                    isReadyToCommit ? "#1E293B" : "#1B263B",
                    isReadyToCommit ? "#38BDF8" : "#334155",
                    12
            ));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView tvName = BentoUiKit.label(this,
                    match.displayName, "#FFFFFF", 13, isReadyToCommit);
            tvName.setMaxLines(1);
            textCol.addView(tvName);

            String macroLine = isTr
                    ? String.format(Locale.US, "%s • Protein: %.0fg • Karb: %.0fg • Yağ: %.0fg",
                    match.portionSummary, match.calculatedProtein,
                    match.calculatedCarbs, match.calculatedFat)
                    : String.format(Locale.US, "%s • Protein: %.0fg • Carbs: %.0fg • Fat: %.0fg",
                    match.portionSummary, match.calculatedProtein,
                    match.calculatedCarbs, match.calculatedFat);

            TextView tvPortion = BentoUiKit.label(this, macroLine, "#94A3B8", 11, false);
            textCol.addView(tvPortion);

            row.addView(textCol,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvMacros = BentoUiKit.label(this,
                    String.format(Locale.US, isReadyToCommit ? "Ekle +%d kcal" : "+%d kcal",
                            match.calculatedCalories),
                    isReadyToCommit ? "#2DD4BF" : "#FB7185", 12, true);

            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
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
                            match.calculatedCalories, match.calculatedProtein,
                            match.calculatedCarbs, match.calculatedFat);
                } else {
                    String currentInput = etFoodInput != null ? etFoodInput.getText().toString() : "";
                    double grams = extractTypedGramsOrDefault(currentInput, match);
                    activateFoodForPortionEditing(match, grams, isTr
                            ? "Gramajı ayarla veya karta dokunarak ekle:"
                            : "Adjust portion or tap card to add:");
                }
            });

            layoutApiCandidates.addView(row, BentoUiKit.rowParams(this, 6));
        }
    }

    private void commitFoodEntry(String displayTitle, int finalCal,
                                 double finalProt, double finalCarbs, double finalFat) {
        BentoUiKit.hideKeyboard(this, getCurrentFocus());

        final int prevCal = currentCal;
        final Context appContext = getApplicationContext();
        final boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");

        AppDatabase.databaseWriteExecutor.execute(() -> {
            DailyLog log = new DailyLog(
                    userId, -1, displayTitle, "MEAL",
                    finalCal, finalProt, finalCarbs, finalFat, 0,
                    System.currentTimeMillis(), AppDatabase.getTodayDateString()
            );

            long insertedId = db.appDao().insertLog(log);
            log.id = (int) insertedId;

            currentCal += finalCal;
            currentProt = Math.round((currentProt + finalProt) * 10.0) / 10.0;
            currentCarbs = Math.round((currentCarbs + finalCarbs) * 10.0) / 10.0;
            currentFat = Math.round((currentFat + finalFat) * 10.0) / 10.0;

            sessionAddedCal += finalCal;
            sessionAddedProt = Math.round((sessionAddedProt + finalProt) * 10.0) / 10.0;
            sessionAddedLogs.add(0, log);

            boolean reachedGoal = (prevCal < calGoal && currentCal >= calGoal);

            SoundHelper.playCategorySound(appContext,
                    reachedGoal ? "GOAL_REACHED" : "MEAL");

            String notifSummary = isTr
                    ? String.format(Locale.US, "%d kcal • Protein: %dg • Karb: %dg • Yağ: %dg",
                    finalCal, Math.round(finalProt), Math.round(finalCarbs), Math.round(finalFat))
                    : String.format(Locale.US, "%d kcal • Protein: %dg • Carbs: %dg • Fat: %dg",
                    finalCal, Math.round(finalProt), Math.round(finalCarbs), Math.round(finalFat));

            NotificationHelper.sendLogNotification(appContext, displayTitle, notifSummary);

            JestraWidgetProvider.setUndoVisible(appContext, true);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                etFoodInput.setText("");
                etKcalInput.setText("");

                animateProgressChange(prevCal, currentCal);
                renderTopOverview(currentCal, currentProt, currentCarbs,
                        currentFat, currentWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void handleAddWater(int addMl) {
        BentoUiKit.hideKeyboard(this, getCurrentFocus());

        final int prevWater = currentWater;
        final Context appContext = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            String title = getString(R.string.widget_water_default_title)
                    + " (+" + addMl + " ml)";

            DailyLog log = new DailyLog(
                    userId, -1, title, "WATER",
                    0, 0.0, 0.0, 0.0, addMl,
                    System.currentTimeMillis(), AppDatabase.getTodayDateString()
            );

            long insertedId = db.appDao().insertLog(log);
            log.id = (int) insertedId;

            currentWater += addMl;
            sessionAddedWater += addMl;
            sessionAddedLogs.add(0, log);

            boolean reachedGoal = (prevWater < waterGoal && currentWater >= waterGoal);

            SoundHelper.playCategorySound(appContext,
                    reachedGoal ? "GOAL_REACHED" : "WATER");

            NotificationHelper.sendLogNotification(appContext,
                    getString(R.string.widget_notif_water_title),
                    getString(R.string.widget_notif_water_msg, addMl));

            JestraWidgetProvider.setUndoVisible(appContext, true);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                animateProgressChange(prevWater, currentWater);
                renderTopOverview(currentCal, currentProt, currentCarbs,
                        currentFat, currentWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void renderTopOverview(int cal, double prot, double carbs,
                                   double fat, int water, boolean showDelta) {
        boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
        if (MODE_WATER.equals(mode)) {
            tvTopPrimaryValue.setText(water + " ml");
            tvTopGoalValue.setText("/ " + waterGoal + " ml");

            pbTopProgress.setMax(waterGoal);
            pbTopProgress.setProgress(Math.min(water, waterGoal));

            int pct = Math.round((water * 100f) / waterGoal);
            tvTopSubMetric.setText(pct + "% • "
                    + getString(R.string.water_intake_label));

            if (showDelta && sessionAddedWater > 0) {
                tvTopDeltaBadge.setText("+" + sessionAddedWater + " ml");
                tvTopDeltaBadge.setVisibility(View.VISIBLE);
            } else {
                tvTopDeltaBadge.setVisibility(View.GONE);
            }
        } else {
            tvTopPrimaryValue.setText(String.valueOf(cal));
            tvTopGoalValue.setText("/ " + calGoal + " kcal");

            pbTopProgress.setMax(calGoal);
            pbTopProgress.setProgress(Math.min(cal, calGoal));

            String macroSub = isTr
                    ? String.format(Locale.US, "Protein: %d/%dg • Karb: %dg • Yağ: %dg",
                    Math.round(prot), protGoal, Math.round(carbs), Math.round(fat))
                    : String.format(Locale.US, "Protein: %d/%dg • Carbs: %dg • Fat: %dg",
                    Math.round(prot), protGoal, Math.round(carbs), Math.round(fat));
            tvTopSubMetric.setText(macroSub);

            if (showDelta && sessionAddedCal > 0) {
                tvTopDeltaBadge.setText(String.format(Locale.US,
                        "+%d kcal", sessionAddedCal));
                tvTopDeltaBadge.setVisibility(View.VISIBLE);
            } else {
                tvTopDeltaBadge.setVisibility(View.GONE);
            }
        }
    }

    private void animateProgressChange(int fromVal, int toVal) {
        ValueAnimator anim = ValueAnimator.ofInt(fromVal, toVal);
        anim.setDuration(240);
        anim.setInterpolator(new DecelerateInterpolator());

        anim.addUpdateListener(a -> {
            int val = (int) a.getAnimatedValue();
            if (MODE_WATER.equals(mode)) {
                tvTopPrimaryValue.setText(val + " ml");
                pbTopProgress.setProgress(Math.min(val, waterGoal));
            } else {
                tvTopPrimaryValue.setText(String.valueOf(val));
                pbTopProgress.setProgress(Math.min(val, calGoal));
            }
        });

        anim.start();
    }

    private void expandAndRefreshSessionList() {
        layoutLiveDetailSection.setVisibility(
                sessionAddedLogs.isEmpty() ? View.GONE : View.VISIBLE);
        layoutSessionItemsList.removeAllViews();

        for (DailyLog item : sessionAddedLogs) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(BentoUiKit.dp(this, 12), BentoUiKit.dp(this, 9),
                    BentoUiKit.dp(this, 10), BentoUiKit.dp(this, 9));
            row.setBackground(BentoUiKit.cardBg(this, "#172136", "#25344F", 11));

            TextView tvItemTitle = BentoUiKit.label(this,
                    item.title, "#FFFFFF", 13, false);

            row.addView(tvItemTitle,
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvItemMeta;
            if ("WATER".equals(item.category)) {
                tvItemMeta = BentoUiKit.label(this,
                        "+" + item.waterMl + " ml", "#22D3EE", 12, true);
            } else {
                tvItemMeta = BentoUiKit.label(this,
                        String.format(Locale.US, "+%d kcal • Protein: %dg",
                                item.calories, Math.round(item.protein)),
                        "#FB7185", 12, true);
            }

            row.addView(tvItemMeta);

            TextView btnRemove = BentoUiKit.label(this,
                    "↺", "#94A3B8", 14, false);
            btnRemove.setGravity(Gravity.CENTER);
            btnRemove.setOnClickListener(v -> undoSessionItem(item));

            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                    BentoUiKit.dp(this, 28), BentoUiKit.dp(this, 28));
            delLp.leftMargin = BentoUiKit.dp(this, 8);

            row.addView(btnRemove, delLp);
            layoutSessionItemsList.addView(row, BentoUiKit.rowParams(this, 6));
        }
    }

    private void undoSessionItem(DailyLog item) {
        final Context appContext = getApplicationContext();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.appDao().deleteLogById(item.id);

            currentCal = Math.max(0, currentCal - item.calories);
            currentProt = Math.max(0.0,
                    Math.round((currentProt - item.protein) * 10.0) / 10.0);
            currentCarbs = Math.max(0.0,
                    Math.round((currentCarbs - item.carbs) * 10.0) / 10.0);
            currentFat = Math.max(0.0,
                    Math.round((currentFat - item.fat) * 10.0) / 10.0);
            currentWater = Math.max(0, currentWater - item.waterMl);

            sessionAddedCal = Math.max(0, sessionAddedCal - item.calories);
            sessionAddedProt = Math.max(0.0,
                    Math.round((sessionAddedProt - item.protein) * 10.0) / 10.0);
            sessionAddedWater = Math.max(0, sessionAddedWater - item.waterMl);

            sessionAddedLogs.remove(item);

            SoundHelper.playUnrecognizedHint(appContext);
            JestraWidgetProvider.refreshAllWidgets(appContext);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderTopOverview(currentCal, currentProt, currentCarbs,
                        currentFat, currentWater, true);
                expandAndRefreshSessionList();
            });
        });
    }

    private void resetInputsForAnother() {
        searchGeneration.incrementAndGet();
        activeSelectedFood = null;

        if (etFoodInput != null) {
            etFoodInput.setText("");
            etFoodInput.requestFocus();
        }
        if (etKcalInput != null) {
            etKcalInput.setText("");
        }
        if (layoutPortionAdjuster != null) {
            layoutPortionAdjuster.setVisibility(View.GONE);
        }
        if (layoutApiCandidates != null) {
            layoutApiCandidates.setVisibility(View.GONE);
            layoutApiCandidates.removeAllViews();
        }
        if (tvInlineFeedback != null) {
            tvInlineFeedback.setVisibility(View.GONE);
        }
    }
}
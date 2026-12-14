package com.example.jestra.ui;

import android.app.DatePickerDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.SessionManager;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.widget.JestraWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends AppCompatActivity {

    private AppDatabase db;
    private int userId;
    private DailyLogAdapter adapter;

    private TextView tvSelectedDate, tvDayTotals, tvEmptyHistory;
    private Button btnNextDay;

    private final Calendar selectedCal = Calendar.getInstance();
    private LiveData<List<DailyLog>> currentLiveData;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    private boolean isTurkish() {
        return getResources().getConfiguration().getLocales().get(0).getLanguage().startsWith("tr");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        if (userId == -1) {
            finish();
            return;
        }

        setContentView(R.layout.activity_history);
        db = AppDatabase.getDatabase(this);

        tvSelectedDate = findViewById(R.id.tvSelectedDate);
        tvSelectedDate.setOnClickListener(v -> {
            DatePickerDialog datePickerDialog = new DatePickerDialog(
                    HistoryActivity.this,
                    (view, year, month, dayOfMonth) -> {
                        selectedCal.set(Calendar.YEAR, year);
                        selectedCal.set(Calendar.MONTH, month);
                        selectedCal.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                        observeSelectedDate();
                    },
                    selectedCal.get(Calendar.YEAR),
                    selectedCal.get(Calendar.MONTH),
                    selectedCal.get(Calendar.DAY_OF_MONTH)
            );
            datePickerDialog.getDatePicker().setMaxDate(System.currentTimeMillis());
            datePickerDialog.show();
        });
        tvDayTotals = findViewById(R.id.tvDayTotals);
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory);
        btnNextDay = findViewById(R.id.btnNextDay);

        RecyclerView rvLogs = findViewById(R.id.rvDailyLogs);
        rvLogs.setLayoutManager(new LinearLayoutManager(this));

        adapter = new DailyLogAdapter(
                new DailyLogAdapter.OnLogActionListener() {

                    @Override
                    public void onEditLog(DailyLog log) {
                        showEditLogDialog(log);
                    }

                    @Override
                    public void onDeleteLog(DailyLog log) {
                        final Context appContext = getApplicationContext();
                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            if ("SKIPPED_MEAL".equals(log.category) && log.mealPlanId > 0) {
                                AppDatabase.markMealManuallyRestored(appContext, log.mealPlanId);
                            }
                            db.appDao().deleteLogById(log.id);
                            JestraWidgetProvider.refreshAllWidgets(appContext);
                        });
                    }
                }
        );

        rvLogs.setAdapter(adapter);

        findViewById(R.id.btnPrevDay).setOnClickListener(v -> {
            selectedCal.add(Calendar.DAY_OF_MONTH, -1);
            observeSelectedDate();
        });

        btnNextDay.setOnClickListener(v -> {
            selectedCal.add(Calendar.DAY_OF_MONTH, 1);
            observeSelectedDate();
        });

        // Ekran döndürüldüğünde önceki seçili tarihi geri yükle
        if (savedInstanceState != null) {
            long savedTime = savedInstanceState.getLong(
                    "SELECTED_DATE_MS",
                    -1L
            );

            if (savedTime != -1L) {
                selectedCal.setTimeInMillis(savedTime);
            }
        }

        observeSelectedDate();
    }

    // SEÇİLİ TARİHİN KAYITLARINI GÖZLEMLE
    private void observeSelectedDate() {
        boolean isTr = isTurkish();

        String dbDate = new SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
        ).format(selectedCal.getTime());

        String todayStr = AppDatabase.getTodayDateString();
        boolean isToday = dbDate.equals(todayStr);

        String displayDate = new SimpleDateFormat(
                "d MMMM yyyy",
                Locale.getDefault()
        ).format(selectedCal.getTime());

        String todayPrefix = isTr ? "Bugün • " : "Today • ";
        tvSelectedDate.setText(
                isToday ? todayPrefix + displayDate : displayDate
        );

        btnNextDay.setEnabled(!isToday);
        btnNextDay.setAlpha(isToday ? 0.4f : 1.0f);

        if (currentLiveData != null) {
            currentLiveData.removeObservers(this);
        }

        currentLiveData = db.appDao().getDailyLogsLive(userId, dbDate);

        currentLiveData.observe(this, logs -> {

            adapter.setLogs(logs);

            tvEmptyHistory.setVisibility(
                    logs == null || logs.isEmpty()
                            ? View.VISIBLE
                            : View.GONE
            );

            int cal = 0;
            double prot = 0.0;
            int water = 0;

            if (logs != null) {
                for (DailyLog item : logs) {
                    cal += item.calories;
                    prot += item.protein;
                    water += item.waterMl;
                }
            }

            tvDayTotals.setText(String.format(
                    Locale.US,
                    isTr ? "%d kcal  •  %.1fg Protein  •  %d ml Su"
                            : "%d kcal  •  %.1fg Protein  •  %d ml Water",
                    cal,
                    prot,
                    water
            ));
        });
    }

    // Türkçe klavye "12,5" üretebilir; Double.parseDouble sadece "12.5" kabul eder
    private double parseDecimal(String raw) throws NumberFormatException {
        return Double.parseDouble(raw.trim().replace(',', '.'));
    }

    // KAYIT DÜZENLEME
    private void showEditLogDialog(DailyLog log) {
        boolean isTr = isTurkish();
        final Context appContext = getApplicationContext();

        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        if ("WATER".equals(log.category)) {
            EditText etWater = BentoUiKit.createDialogInput(
                    this, isTr ? "Su Miktarı (ml)" : "Water Amount (ml)",
                    InputType.TYPE_CLASS_NUMBER, 5, false);
            etWater.setText(String.valueOf(log.waterMl));
            layout.addView(etWater);

            BentoUiKit.darkDialogBuilder(this)
                    .setTitle(isTr ? "Su Kaydını Düzenle" : "Edit Water Log")
                    .setView(layout)
                    .setPositiveButton(isTr ? "Kaydet" : "Save", (d, w) -> {
                        BentoUiKit.hideKeyboard(this, etWater);
                        int ml = log.waterMl;
                        try {
                            ml = Integer.parseInt(etWater.getText().toString().trim());
                        } catch (Exception ignored) {
                        }
                        if (ml > 0) {
                            log.waterMl = ml;
                            log.title = (isTr ? "Su (+" : "Water (+") + ml + " ml)";
                            AppDatabase.databaseWriteExecutor.execute(() -> {
                                db.appDao().updateLog(log);
                                JestraWidgetProvider.refreshAllWidgets(appContext);
                            });
                        }
                    })
                    .setNegativeButton(isTr ? "İptal" : "Cancel", (d, w) -> BentoUiKit.hideKeyboard(this, etWater))
                    .show();
        } else {
            EditText etTitle = BentoUiKit.createDialogInput(
                    this, isTr ? "Öğün Adı" : "Meal Name",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 80, false);
            etTitle.setText(log.title);
            layout.addView(etTitle);

            EditText etCal = BentoUiKit.createDialogInput(
                    this, isTr ? "Kalori (kcal)" : "Calories (kcal)",
                    InputType.TYPE_CLASS_NUMBER, 5, true);
            etCal.setText(String.valueOf(log.calories));
            layout.addView(etCal);

            EditText etProt = BentoUiKit.createDialogInput(
                    this, "Protein (g)",
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
            etProt.setText(String.valueOf(log.protein));
            layout.addView(etProt);

            BentoUiKit.darkDialogBuilder(this)
                    .setTitle(isTr ? "Öğün Kaydını Düzenle" : "Edit Meal Log")
                    .setView(layout)
                    .setPositiveButton(isTr ? "Kaydet" : "Save", (d, w) -> {
                        BentoUiKit.hideKeyboard(this, etProt);
                        String title = etTitle.getText().toString().trim();
                        if (!title.isEmpty()) {
                            log.title = title;
                        }
                        try {
                            log.calories = Integer.parseInt(etCal.getText().toString().trim());
                        } catch (Exception ignored) {
                        }
                        try {
                            log.protein = parseDecimal(etProt.getText().toString());
                        } catch (NumberFormatException ignored) {
                        }
                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().updateLog(log);
                            JestraWidgetProvider.refreshAllWidgets(appContext);
                        });
                    })
                    .setNegativeButton(isTr ? "İptal" : "Cancel", (d, w) -> BentoUiKit.hideKeyboard(this, etProt))
                    .show();
        }
    }

    // EKRAN DURUMUNU KAYDET
    @Override
    protected void onSaveInstanceState(
            @androidx.annotation.NonNull Bundle outState
    ) {
        super.onSaveInstanceState(outState);

        outState.putLong(
                "SELECTED_DATE_MS",
                selectedCal.getTimeInMillis()
        );
    }
}
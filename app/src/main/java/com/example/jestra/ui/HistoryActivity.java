package com.example.jestra.ui;

import android.app.AlertDialog;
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
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        SessionManager session = new SessionManager(this);
        userId = session.getUserId();
        db = AppDatabase.getDatabase(this);

        tvSelectedDate = findViewById(R.id.tvSelectedDate);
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
                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().deleteLogById(log.id);
                            JestraWidgetProvider.refreshAllWidgets(
                                    HistoryActivity.this
                            );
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

        tvSelectedDate.setText(
                isToday ? "Bugün • " + displayDate : displayDate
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
                    "%d kcal  •  %.1fg Protein  •  %d ml Su",
                    cal,
                    prot,
                    water
            ));
        });
    }

    // KAYIT DÜZENLEME
    private void showEditLogDialog(DailyLog log) {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 12);

        if ("WATER".equals(log.category)) {

            EditText etWater = new EditText(this);
            etWater.setHint("Su Miktarı (ml)");
            etWater.setInputType(InputType.TYPE_CLASS_NUMBER);
            etWater.setText(String.valueOf(log.waterMl));

            layout.addView(etWater);

            new AlertDialog.Builder(this)
                    .setTitle("Su Kaydını Düzenle")
                    .setView(layout)
                    .setPositiveButton("Kaydet", (d, w) -> {

                        int ml = log.waterMl;

                        try {
                            ml = Integer.parseInt(
                                    etWater.getText().toString().trim()
                            );
                        } catch (Exception ignored) {
                        }

                        if (ml > 0) {

                            log.waterMl = ml;
                            log.title = "Su (+" + ml + " ml)";

                            AppDatabase.databaseWriteExecutor.execute(() -> {
                                db.appDao().updateLog(log);

                                JestraWidgetProvider.refreshAllWidgets(
                                        HistoryActivity.this
                                );
                            });
                        }
                    })
                    .setNegativeButton("İptal", null)
                    .show();

        } else {

            EditText etTitle = new EditText(this);
            etTitle.setHint("Öğün Adı");
            etTitle.setText(log.title);

            layout.addView(etTitle);

            EditText etCal = new EditText(this);
            etCal.setHint("Kalori (kcal)");
            etCal.setInputType(InputType.TYPE_CLASS_NUMBER);
            etCal.setText(String.valueOf(log.calories));

            layout.addView(etCal);

            EditText etProt = new EditText(this);
            etProt.setHint("Protein (g)");
            etProt.setInputType(
                    InputType.TYPE_CLASS_NUMBER
                            | InputType.TYPE_NUMBER_FLAG_DECIMAL
            );
            etProt.setText(String.valueOf(log.protein));

            layout.addView(etProt);

            new AlertDialog.Builder(this)
                    .setTitle("Öğün Kaydını Düzenle")
                    .setView(layout)
                    .setPositiveButton("Kaydet", (d, w) -> {

                        String title = etTitle.getText().toString().trim();

                        if (!title.isEmpty()) {
                            log.title = title;
                        }

                        try {
                            log.calories = Integer.parseInt(
                                    etCal.getText().toString().trim()
                            );
                        } catch (Exception ignored) {
                        }

                        try {
                            log.protein = Double.parseDouble(
                                    etProt.getText().toString().trim()
                            );
                        } catch (Exception ignored) {
                        }

                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            db.appDao().updateLog(log);

                            JestraWidgetProvider.refreshAllWidgets(
                                    HistoryActivity.this
                            );
                        });
                    })
                    .setNegativeButton("İptal", null)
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
package com.example.jestra.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.SessionManager;
import com.example.jestra.util.BentoUiKit;
import com.example.jestra.util.JestraUtils;
import com.example.jestra.widget.JestraWidgetProvider;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Geçmiş günlere ait su ve öğün kayıtlarını tarih seçici ile listeleyen,
 * düzenleyen ve silen geçmiş kayıt ekranı.
 */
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

        if (savedInstanceState != null) {
            long savedTime = savedInstanceState.getLong("SELECTED_DATE_MS", -1L);
            if (savedTime != -1L) {
                selectedCal.setTimeInMillis(savedTime);
            }
        }

        observeSelectedDate();
    }

    private void observeSelectedDate() {
        String dbDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(selectedCal.getTime());

        String todayStr = AppDatabase.getTodayDateString();
        boolean isToday = dbDate.equals(todayStr);

        String displayDate = new SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
                .format(selectedCal.getTime());

        tvSelectedDate.setText(
                isToday ? getString(R.string.history_today_prefix, displayDate) : displayDate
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
                    logs == null || logs.isEmpty() ? View.VISIBLE : View.GONE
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

            tvDayTotals.setText(getString(
                    R.string.history_day_totals_format,
                    cal,
                    prot,
                    water
            ));
        });
    }

    private void showEditLogDialog(DailyLog log) {
        final Context appContext = getApplicationContext();
        LinearLayout layout = BentoUiKit.createDialogContainer(this);

        if ("WATER".equals(log.category)) {
            EditText etWater = BentoUiKit.createDialogInput(
                    this, getString(R.string.water_amount_hint),
                    InputType.TYPE_CLASS_NUMBER, 5, false);
            etWater.setText(String.valueOf(log.waterMl));
            layout.addView(etWater);

            AlertDialog dialog = BentoUiKit.darkDialogBuilder(this)
                    .setTitle(getString(R.string.edit_water_log_title))
                    .setView(layout)
                    .setPositiveButton(getString(R.string.save), null)
                    .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etWater))
                    .create();

            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Integer ml = JestraUtils.parseStrictInt(etWater.getText().toString());
                if (ml == null || ml <= 0 || ml > 15000) {
                    String err = getString(R.string.water_gt_zero_error);
                    etWater.setError(err);
                    etWater.requestFocus();
                    Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                    return;
                }
                BentoUiKit.hideKeyboard(this, etWater);
                dialog.dismiss();

                log.waterMl = ml;
                log.title = getString(R.string.water_log_title_format, ml);
                AppDatabase.databaseWriteExecutor.execute(() -> {
                    db.appDao().updateLog(log);
                    JestraWidgetProvider.refreshAllWidgets(appContext);
                });
            }));

            dialog.show();
        } else {
            EditText etTitle = BentoUiKit.createDialogInput(
                    this, getString(R.string.meal_name_hint),
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 80, false);
            etTitle.setText(log.title);
            layout.addView(etTitle);

            EditText etCal = BentoUiKit.createDialogInput(
                    this, getString(R.string.calories_hint),
                    InputType.TYPE_CLASS_NUMBER, 5, true);
            etCal.setText(String.valueOf(log.calories));
            layout.addView(etCal);

            EditText etProt = BentoUiKit.createDialogInput(
                    this, getString(R.string.protein_hint),
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 6, true);
            etProt.setText(String.valueOf(log.protein));
            layout.addView(etProt);

            AlertDialog dialog = BentoUiKit.darkDialogBuilder(this)
                    .setTitle(getString(R.string.edit_meal_log_title))
                    .setView(layout)
                    .setPositiveButton(getString(R.string.save), null)
                    .setNegativeButton(getString(R.string.cancel), (d, w) -> BentoUiKit.hideKeyboard(this, etProt))
                    .create();

            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String title = etTitle.getText().toString().trim();
                if (title.isEmpty()) {
                    String err = getString(R.string.food_name_required);
                    etTitle.setError(err);
                    etTitle.requestFocus();
                    Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                    return;
                }

                Integer parsedCal = JestraUtils.parseStrictInt(etCal.getText().toString());
                if (parsedCal == null || parsedCal <= 0 || parsedCal > 10000) {
                    String err = getString(R.string.calorie_gt_zero);
                    etCal.setError(err);
                    etCal.requestFocus();
                    Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                    return;
                }

                String rawProt = etProt.getText().toString().trim();
                Double parsedProt = rawProt.isEmpty() ? 0.0 : JestraUtils.parseStrictDouble(rawProt);
                if (parsedProt == null || parsedProt < 0.0 || parsedProt > 1000.0) {
                    String err = getString(R.string.invalid_protein_error);
                    etProt.setError(err);
                    etProt.requestFocus();
                    Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                    return;
                }

                BentoUiKit.hideKeyboard(this, etProt);
                dialog.dismiss();

                log.title = title;
                log.calories = parsedCal;
                log.protein = Math.round(parsedProt * 10.0) / 10.0;
                AppDatabase.databaseWriteExecutor.execute(() -> {
                    db.appDao().updateLog(log);
                    JestraWidgetProvider.refreshAllWidgets(appContext);
                });
            }));

            dialog.show();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong("SELECTED_DATE_MS", selectedCal.getTimeInMillis());
    }
}
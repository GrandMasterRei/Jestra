package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.data.AppDao;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class JestraDatabaseAndLogTest {

    private AppDatabase db;
    private AppDao dao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        dao = db.appDao();
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void insertAndAggregateDailyLogs_calculatesTotalsAccurately() {
        int userId = 1;
        String today = "2026-12-09";

        DailyLog meal = new DailyLog(
                userId, -1, "Izgara Tavuk Göğsü (200 g)", "MEAL",
                330, 62.0, 0.0, 7.2, 0,
                System.currentTimeMillis(), today
        );
        DailyLog water = new DailyLog(
                userId, -1, "Su (+500 ml)", "WATER",
                0, 0.0, 0.0, 0.0, 500,
                System.currentTimeMillis(), today
        );
        DailyLog otherDayMeal = new DailyLog(
                userId, -1, "Yulaf Ezmesi", "MEAL",
                400, 14.0, 65.0, 8.0, 0,
                System.currentTimeMillis(), "2026-12-08"
        );

        long mealId = dao.insertLog(meal);
        long waterId = dao.insertLog(water);
        dao.insertLog(otherDayMeal);

        assertTrue(mealId > 0);
        assertTrue(waterId > 0);

        List<DailyLog> todayLogs = dao.getDailyLogsSync(userId, today);
        assertNotNull(todayLogs);
        assertEquals(2, todayLogs.size());

        int totalCal = 0;
        double totalProt = 0.0;
        int totalWater = 0;
        for (DailyLog log : todayLogs) {
            totalCal += log.calories;
            totalProt += log.protein;
            totalWater += log.waterMl;
        }

        assertEquals(330, totalCal);
        assertEquals(62.0, totalProt, 0.01);
        assertEquals(500, totalWater);

        // Son eklenen su kaydını geri al (Undo)
        dao.deleteLogById((int) waterId);
        List<DailyLog> afterUndo = dao.getDailyLogsSync(userId, today);
        assertEquals(1, afterUndo.size());
        assertEquals("MEAL", afterUndo.get(0).category);
    }
}
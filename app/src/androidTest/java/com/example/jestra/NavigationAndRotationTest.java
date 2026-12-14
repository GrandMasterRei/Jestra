package com.example.jestra;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.Matchers.not;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.os.Build;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.ui.HistoryActivity;
import com.example.jestra.ui.MainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class NavigationAndRotationTest {

    private Context targetContext;
    private SessionManager sessionManager;

    @Before
    public void setUp() {
        targetContext = ApplicationProvider.getApplicationContext();
        sessionManager = new SessionManager(targetContext);

        // Android 13+ bildirim izni diyaloğunun test akışını engellememesi için izni tanımla
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                InstrumentationRegistry.getInstrumentation().getUiAutomation()
                        .executeShellCommand("pm grant " + targetContext.getPackageName()
                                + " android.permission.POST_NOTIFICATIONS");
            } catch (Exception ignored) {
            }
        }

        // MainActivity.onResume() veritabanında geçerli bir kullanıcı aradığı için test kullanıcısı oluştur
        AppDatabase db = AppDatabase.getDatabase(targetContext);
        String uniqueEmail = "espresso_" + UUID.randomUUID().toString().substring(0, 8) + "@jestra.test";
        User testUser = new User("Ahmet Test", uniqueEmail, "Test1234", 2200, 150, 2500);
        long insertedId = db.appDao().insertUser(testUser);

        sessionManager.createLoginSession((int) insertedId, testUser.fullName, testUser.email);
    }

    @After
    public void tearDown() {
        if (sessionManager != null) {
            sessionManager.logout();
        }
    }

    @Test
    public void mainActivity_survivesOrientationChangesWithoutCrashing() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.tvWelcome)).check(matches(isDisplayed()));
            onView(withId(R.id.cardHeroStatus)).check(matches(isDisplayed()));

            // Yatay (Landscape) moda döndür
            scenario.onActivity(activity ->
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            onView(withId(R.id.tvWelcome)).check(matches(isDisplayed()));
            onView(withId(R.id.btnOpenHistory)).perform(scrollTo()).check(matches(isDisplayed()));

            // Dikey (Portrait) moda geri döndür
            scenario.onActivity(activity ->
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            onView(withId(R.id.tvWelcome)).check(matches(isDisplayed()));
            onView(withId(R.id.cardHeroStatus)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void navigateToHistoryActivity_andRotateScreen_preservesSelectedDateAndUiState() {
        try (ActivityScenario<MainActivity> mainScenario = ActivityScenario.launch(MainActivity.class)) {
            // MainActivity -> HistoryActivity geçişi
            onView(withId(R.id.btnOpenHistory)).perform(scrollTo(), click());

            // Bugün seçiliyken btnNextDay devre dışı olmalı
            onView(withId(R.id.tvSelectedDate)).check(matches(isDisplayed()));
            onView(withId(R.id.tvDayTotals)).check(matches(isDisplayed()));
            onView(withId(R.id.btnNextDay)).check(matches(not(isEnabled())));

            // Önceki güne geçince btnNextDay aktifleşmeli
            onView(withId(R.id.btnPrevDay)).perform(click());
            onView(withId(R.id.btnNextDay)).check(matches(isEnabled()));

            // HistoryActivity açıkken ekran döndürme testi (onSaveInstanceState koruması)
            try (ActivityScenario<HistoryActivity> historyScenario =
                         ActivityScenario.launch(HistoryActivity.class)) {
                onView(withId(R.id.btnPrevDay)).perform(click());
                onView(withId(R.id.btnNextDay)).check(matches(isEnabled()));

                historyScenario.onActivity(activity ->
                        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();

                onView(withId(R.id.tvSelectedDate)).check(matches(isDisplayed()));
                onView(withId(R.id.tvDayTotals)).check(matches(isDisplayed()));
                onView(withId(R.id.btnNextDay)).check(matches(isEnabled()));

                historyScenario.onActivity(activity ->
                        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();

                onView(withId(R.id.tvSelectedDate)).check(matches(isDisplayed()));
            }

            // Geri tuşu ile MainActivity'ye dönüş doğrulaması
            pressBack();
            onView(withId(R.id.tvWelcome)).check(matches(isDisplayed()));
        }
    }
}
package com.example.jestra;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasErrorText;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;

import android.content.Context;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.jestra.data.SessionManager;
import com.example.jestra.ui.LoginActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class LoginActivityTest {

    private Context targetContext;

    @Before
    public void setUp() {
        targetContext = ApplicationProvider.getApplicationContext();
        SessionManager sessionManager = new SessionManager(targetContext);
        sessionManager.logout();
    }

    @Test
    public void emptyOrInvalidEmail_setsEmailError() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            // 1. Boş e-posta ile giriş denemesi
            onView(withId(R.id.btnLogin)).perform(scrollTo(), click());
            onView(withId(R.id.etLoginEmail))
                    .check(matches(hasErrorText(targetContext.getString(R.string.invalid_email_error))));

            // 2. Geçersiz formatlı e-posta ile giriş denemesi
            onView(withId(R.id.etLoginEmail))
                    .perform(scrollTo(), replaceText("gecersiz-eposta"), closeSoftKeyboard());
            onView(withId(R.id.btnLogin)).perform(scrollTo(), click());
            onView(withId(R.id.etLoginEmail))
                    .check(matches(hasErrorText(targetContext.getString(R.string.invalid_email_error))));
        }
    }

    @Test
    public void shortPassword_setsPasswordError() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            onView(withId(R.id.etLoginEmail))
                    .perform(scrollTo(), replaceText("ahmet@example.com"), closeSoftKeyboard());
            onView(withId(R.id.etLoginPassword))
                    .perform(scrollTo(), replaceText("123"), closeSoftKeyboard());

            onView(withId(R.id.btnLogin)).perform(scrollTo(), click());

            onView(withId(R.id.etLoginPassword))
                    .check(matches(hasErrorText(targetContext.getString(R.string.short_password_error))));
        }
    }

    @Test
    public void nonExistentCredentials_setsWrongCredentialsError() throws InterruptedException {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            onView(withId(R.id.etLoginEmail))
                    .perform(scrollTo(), replaceText("olmayan_kullanici_999@example.com"), closeSoftKeyboard());
            onView(withId(R.id.etLoginPassword))
                    .perform(scrollTo(), replaceText("gucluSifre123"), closeSoftKeyboard());

            onView(withId(R.id.btnLogin)).perform(scrollTo(), click());

            // Room arka plan sorgusunun tamamlanıp UI thread'de setError çağırmasını bekle
            Thread.sleep(500);

            onView(withId(R.id.etLoginPassword))
                    .check(matches(hasErrorText(targetContext.getString(R.string.wrong_credentials_error))));
        }
    }

    @Test
    public void clickGoRegister_navigatesToRegisterActivity() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            onView(withId(R.id.tvGoRegister)).perform(scrollTo(), click());

            onView(withId(R.id.etRegName)).check(matches(isDisplayed()));
            onView(withId(R.id.btnRegister)).check(matches(isDisplayed()));
        }
    }
}
package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;

import androidx.test.core.app.ApplicationProvider;

import com.example.jestra.data.SessionManager;
import com.example.jestra.ui.LoginActivity;
import com.example.jestra.ui.WidgetQuickAddActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class JestraSessionAndUiTest {

    @Test
    public void sessionManager_persistsAndClearsUserId() {
        Context context = ApplicationProvider.getApplicationContext();
        SessionManager session = new SessionManager(context);

        session.createLoginSession(42, "Ahmet Test");
        assertEquals(42, session.getUserId());

        session.logout();
        assertEquals(-1, session.getUserId());
    }

    @Test
    public void loginActivity_rendersCoreInputsWithoutCrashing() {
        LoginActivity activity = Robolectric.buildActivity(LoginActivity.class)
                .create()
                .start()
                .resume()
                .get();

        EditText etEmail = activity.findViewById(R.id.etLoginEmail);
        EditText etPassword = activity.findViewById(R.id.etLoginPassword);
        Button btnLogin = activity.findViewById(R.id.btnLogin);

        assertNotNull(etEmail);
        assertNotNull(etPassword);
        assertNotNull(btnLogin);
        assertEquals(View.VISIBLE, btnLogin.getVisibility());
    }

    @Test
    public void widgetQuickAddActivity_switchesBetweenWaterAndFoodModes() {
        Context context = ApplicationProvider.getApplicationContext();
        SessionManager session = new SessionManager(context);
        session.createLoginSession(1, "Ahmet Test");

        // 1. Su Ekleme Modu
        Intent waterIntent = new Intent(context, WidgetQuickAddActivity.class);
        waterIntent.putExtra(WidgetQuickAddActivity.EXTRA_MODE, WidgetQuickAddActivity.MODE_WATER);
        WidgetQuickAddActivity waterActivity = Robolectric.buildActivity(WidgetQuickAddActivity.class, waterIntent)
                .create()
                .start()
                .resume()
                .get();

        assertEquals(View.VISIBLE, waterActivity.findViewById(R.id.layoutWaterControls).getVisibility());
        assertEquals(View.GONE, waterActivity.findViewById(R.id.layoutFoodControls).getVisibility());

        // 2. Besin Ekleme Modu
        Intent foodIntent = new Intent(context, WidgetQuickAddActivity.class);
        foodIntent.putExtra(WidgetQuickAddActivity.EXTRA_MODE, WidgetQuickAddActivity.MODE_FOOD);
        WidgetQuickAddActivity foodActivity = Robolectric.buildActivity(WidgetQuickAddActivity.class, foodIntent)
                .create()
                .start()
                .resume()
                .get();

        assertEquals(View.VISIBLE, foodActivity.findViewById(R.id.layoutFoodControls).getVisibility());
        assertEquals(View.GONE, foodActivity.findViewById(R.id.layoutWaterControls).getVisibility());

        session.logout();
    }
}
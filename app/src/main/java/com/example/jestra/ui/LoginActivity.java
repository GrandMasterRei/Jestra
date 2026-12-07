package com.example.jestra.ui;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.widget.JestraWidgetProvider;

public class LoginActivity extends AppCompatActivity {

    private static boolean hasPlayedColdLaunchAnim = false;

    private EditText etEmail, etPassword;
    private AppDatabase db;
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new SessionManager(this);
        if (sessionManager.isLoggedIn()) {
            hasPlayedColdLaunchAnim = true;
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        db = AppDatabase.getDatabase(this);
        etEmail = findViewById(R.id.etLoginEmail);
        etPassword = findViewById(R.id.etLoginPassword);
        ImageView ivLogo = findViewById(R.id.ivLoginLogo);

        if (!hasPlayedColdLaunchAnim && ivLogo != null) {
            hasPlayedColdLaunchAnim = true;
            ivLogo.setScaleX(0.86f);
            ivLogo.setScaleY(0.86f);
            ivLogo.setAlpha(0f);
            ivLogo.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(320)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        findViewById(R.id.btnLogin).setOnClickListener(v -> attemptLogin());
        findViewById(R.id.tvGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
    }

    private void attemptLogin() {
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString().trim();

        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError(getString(R.string.invalid_email_error));
            etEmail.requestFocus();
            return;
        }
        if (password.length() < 4) {
            etPassword.setError(getString(R.string.short_password_error));
            etPassword.requestFocus();
            return;
        }

        AppDatabase.databaseWriteExecutor.execute(() -> {
            User user = db.appDao().getUserByEmail(email);
            runOnUiThread(() -> {
                if (user != null && password.equals(user.password)) {
                    sessionManager.createLoginSession(user.id, user.fullName);
                    JestraWidgetProvider.refreshAllWidgets(this);
                    Intent intent = new Intent(this, MainActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                } else {
                    etPassword.setError(getString(R.string.wrong_credentials_error));
                    etPassword.requestFocus();
                }
            });
        });
    }
}
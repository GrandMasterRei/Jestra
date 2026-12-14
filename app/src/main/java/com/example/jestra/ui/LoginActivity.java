package com.example.jestra.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.SessionManager;
import com.example.jestra.data.User;
import com.example.jestra.util.InsetsUtils;
import com.example.jestra.util.PasswordHasher;
import com.example.jestra.widget.JestraWidgetProvider;

import java.util.Locale;

/**
 * Kullanıcı e-posta ve şifre doğrulamasını gerçekleştiren, mevcut oturumu
 * kontrol eden ve kayıt ekranına yönlendirme sağlayan giriş ekranı.
 */
public class LoginActivity extends AppCompatActivity {

    private static boolean hasPlayedColdLaunchAnim = false;

    private EditText etEmail, etPassword;
    private View btnLogin;
    private AppDatabase db;
    private SessionManager sessionManager;
    private boolean isBusy = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(JestraWidgetProvider.getLocalizedContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        InsetsUtils.applyKeyboardInsets(findViewById(R.id.scrollView));

        sessionManager = new SessionManager(this);
        db = AppDatabase.getDatabase(this);

        etEmail = findViewById(R.id.etLoginEmail);
        etPassword = findViewById(R.id.etLoginPassword);
        btnLogin = findViewById(R.id.btnLogin);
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

        btnLogin.setOnClickListener(v -> attemptLogin());
        findViewById(R.id.tvGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        verifyExistingSession();
    }

    private void verifyExistingSession() {
        if (!sessionManager.isLoggedIn()) return;

        final int userId = sessionManager.getUserId();
        setBusy(true);

        AppDatabase.databaseWriteExecutor.execute(() -> {
            User user = db.appDao().getUserById(userId);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;

                if (user != null) {
                    goToMain();
                } else {
                    sessionManager.logout();
                    setBusy(false);
                }
            });
        });
    }

    private void goToMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setBusy(boolean busy) {
        isBusy = busy;
        btnLogin.setEnabled(!busy);
    }

    private void attemptLogin() {
        if (isBusy) return;

        String email = etEmail.getText().toString().trim().toLowerCase(Locale.ROOT);
        String password = etPassword.getText().toString();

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

        setBusy(true);

        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                User user = db.appDao().getUserByEmail(email);
                boolean valid = user != null && PasswordHasher.verify(password, user.password);

                if (valid && PasswordHasher.isLegacy(user.password)) {
                    user.password = PasswordHasher.hash(password);
                    db.appDao().updateUser(user);
                }

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;

                    if (valid) {
                        sessionManager.createLoginSession(user.id, user.fullName, user.email);
                        JestraWidgetProvider.refreshAllWidgets(this);
                        goToMain();
                    } else {
                        setBusy(false);
                        etPassword.setError(getString(R.string.wrong_credentials_error));
                        etPassword.requestFocus();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        setBusy(false);
                    }
                });
            }
        });
    }
}
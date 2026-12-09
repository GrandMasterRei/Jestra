package com.example.jestra.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.media.Image;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.example.jestra.widget.JestraWidgetProvider;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class BarcodeScannerActivity extends AppCompatActivity {

    public static final String EXTRA_SCANNED_BARCODE = "EXTRA_SCANNED_BARCODE";

    private PreviewView previewView;
    private ProcessCameraProvider cameraProvider;
    private Camera activeCamera;
    private BarcodeScanner barcodeScanner;
    private ExecutorService analysisExecutor;

    private final AtomicBoolean isBarcodeCaptured = new AtomicBoolean(false);
    private boolean isTorchOn = false;
    private TextView btnTorch;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            startCamera();
                        } else {
                            boolean isTr = Locale.getDefault()
                                    .getLanguage().startsWith("tr");

                            Toast.makeText(
                                    this,
                                    isTr
                                            ? "Kamera izni verilmedi. Aşağıdan barkodu elle girebilirsin."
                                            : "Camera permission denied. You can enter barcode manually below.",
                                    Toast.LENGTH_LONG
                            ).show();
                        }
                    }
            );

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(
                JestraWidgetProvider.getLocalizedContext(newBase)
        );
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        analysisExecutor = Executors.newSingleThreadExecutor();

        BarcodeScannerOptions options =
                new BarcodeScannerOptions.Builder()
                        .setBarcodeFormats(
                                Barcode.FORMAT_EAN_13,
                                Barcode.FORMAT_EAN_8,
                                Barcode.FORMAT_UPC_A,
                                Barcode.FORMAT_UPC_E,
                                Barcode.FORMAT_CODE_128
                        )
                        .build();

        barcodeScanner = BarcodeScanning.getClient(options);

        buildScannerUI();

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void buildScannerUI() {
        boolean isTr = Locale.getDefault()
                .getLanguage().startsWith("tr");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0B1120"));

        previewView = new PreviewView(this);
        previewView.setImplementationMode(
                PreviewView.ImplementationMode.COMPATIBLE
        );

        root.addView(
                previewView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        // Donanım hızlandırmalı vizör çerçevesi
        ScannerOverlayView overlay = new ScannerOverlayView(this);

        root.addView(
                overlay,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        // Üst kontrol barı (Kapat & Flaş)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(18), dp(42), dp(18), dp(12));

        TextView btnClose = new TextView(this);
        btnClose.setText("✕");
        btnClose.setTextColor(Color.WHITE);
        btnClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(
                createRoundedBg("#CC11192C", "#334155", 18)
        );
        btnClose.setOnClickListener(v -> finish());

        topBar.addView(
                btnClose,
                new LinearLayout.LayoutParams(dp(40), dp(40))
        );

        TextView tvTitle = new TextView(this);
        tvTitle.setText(
                isTr ? "Ürün Barkodu Okut" : "Scan Product Barcode"
        );
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);

        topBar.addView(
                tvTitle,
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                )
        );

        btnTorch = new TextView(this);
        btnTorch.setText("⚡");
        btnTorch.setTextColor(Color.parseColor("#94A3B8"));
        btnTorch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btnTorch.setGravity(Gravity.CENTER);
        btnTorch.setBackground(
                createRoundedBg("#CC11192C", "#334155", 18)
        );
        btnTorch.setOnClickListener(v -> toggleTorch());

        topBar.addView(
                btnTorch,
                new LinearLayout.LayoutParams(dp(40), dp(40))
        );

        root.addView(
                topBar,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP
                )
        );

        // Alt kart: Okunamayan barkodlar için elle giriş
        LinearLayout bottomCard = new LinearLayout(this);
        bottomCard.setOrientation(LinearLayout.HORIZONTAL);
        bottomCard.setGravity(Gravity.CENTER_VERTICAL);
        bottomCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        bottomCard.setBackground(
                createRoundedBg("#EE11192C", "#263348", 18)
        );

        EditText etManualCode = new EditText(this);
        etManualCode.setHint(
                isTr
                        ? "Barkod numarası (örn. 869...)"
                        : "Barcode number (e.g. 869...)"
        );
        etManualCode.setHintTextColor(Color.parseColor("#64748B"));
        etManualCode.setTextColor(Color.WHITE);
        etManualCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        etManualCode.setInputType(InputType.TYPE_CLASS_NUMBER);
        etManualCode.setPadding(dp(12), dp(10), dp(12), dp(10));
        etManualCode.setBackground(
                createRoundedBg("#172136", "#2A3954", 12)
        );

        LinearLayout.LayoutParams etLp =
                new LinearLayout.LayoutParams(0, dp(46), 1f);
        etLp.rightMargin = dp(10);

        bottomCard.addView(etManualCode, etLp);

        Button btnFindCode = new Button(this);
        btnFindCode.setText(isTr ? "Bul" : "Lookup");
        btnFindCode.setTextColor(Color.WHITE);
        btnFindCode.setAllCaps(false);
        btnFindCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btnFindCode.setTypeface(null, android.graphics.Typeface.BOLD);
        btnFindCode.setBackground(
                createRoundedBg("#F43F5E", null, 12)
        );

        btnFindCode.setOnClickListener(v -> {
            String code = etManualCode.getText()
                    .toString()
                    .replaceAll("[^0-9]", "")
                    .trim();

            if (code.length() >= 6) {
                deliverBarcodeResult(code);
            } else {
                Toast.makeText(
                        this,
                        isTr
                                ? "Geçerli bir barkod numarası gir."
                                : "Enter a valid barcode number.",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        bottomCard.addView(
                btnFindCode,
                new LinearLayout.LayoutParams(dp(84), dp(46))
        );

        FrameLayout.LayoutParams bLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM
                );

        bLp.setMargins(dp(18), dp(12), dp(18), dp(26));

        root.addView(bottomCard, bLp);

        setContentView(root);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            // Activity kapanıyorsa kamera bağlamaya çalışma
            if (isFinishing() || isDestroyed()) {
                return;
            }

            try {
                cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .build();

                imageAnalysis.setAnalyzer(analysisExecutor, this::analyzeFrame);

                cameraProvider.unbindAll();

                activeCamera = cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                );

            } catch (Exception e) {
                boolean isTr = Locale.getDefault().getLanguage().startsWith("tr");
                Toast.makeText(
                        this,
                        (isTr ? "Kamera başlatılamadı: " : "Failed to start camera: ") + e.getMessage(),
                        Toast.LENGTH_LONG
                ).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyzeFrame(@NonNull ImageProxy imageProxy) {
        if (isBarcodeCaptured.get()) {
            imageProxy.close();
            return;
        }

        Image mediaImage = imageProxy.getImage();

        if (mediaImage == null) {
            imageProxy.close();
            return;
        }

        InputImage inputImage;
        try {
            inputImage = InputImage.fromMediaImage(
                    mediaImage,
                    imageProxy.getImageInfo().getRotationDegrees()
            );
        } catch (Exception e) {
            // Kare kapatılmazsa analyzer tıkanır, bu yüzden burada da kapat
            imageProxy.close();
            return;
        }

        try {
            barcodeScanner.process(inputImage)
                    .addOnSuccessListener(barcodes -> {
                        if (isBarcodeCaptured.get()) {
                            return;
                        }

                        for (Barcode barcode : barcodes) {
                            String raw = barcode.getRawValue();

                            if (raw != null) {
                                String digits = raw
                                        .replaceAll("[^0-9]", "")
                                        .trim();

                                if (digits.length() >= 6
                                        && isBarcodeCaptured.compareAndSet(false, true)) {
                                    runOnUiThread(
                                            () -> deliverBarcodeResult(digits)
                                    );
                                    break;
                                }
                            }
                        }
                    })
                    .addOnCompleteListener(task -> imageProxy.close());
        } catch (Exception e) {
            imageProxy.close();
        }
    }

    private void deliverBarcodeResult(String barcodeDigits) {
        Intent resultIntent = new Intent();

        resultIntent.putExtra(
                EXTRA_SCANNED_BARCODE,
                barcodeDigits
        );

        setResult(RESULT_OK, resultIntent);
        finish();
    }

    private void toggleTorch() {
        if (activeCamera == null
                || !activeCamera.getCameraInfo().hasFlashUnit()) {
            return;
        }

        isTorchOn = !isTorchOn;

        activeCamera.getCameraControl().enableTorch(isTorchOn);

        btnTorch.setTextColor(
                isTorchOn
                        ? Color.parseColor("#FBBF24")
                        : Color.parseColor("#94A3B8")
        );
    }

    @Override
    protected void onDestroy() {
        // Önce kamera bağlarını kopar: analyzer artık yeni kare göndermez
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }

        if (barcodeScanner != null) {
            barcodeScanner.close();
        }

        if (analysisExecutor != null) {
            analysisExecutor.shutdownNow();
        }

        super.onDestroy();
    }

    private GradientDrawable createRoundedBg(
            String fillHex,
            String strokeHex,
            int radiusDp
    ) {
        GradientDrawable gd = new GradientDrawable();

        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(Color.parseColor(fillHex));
        gd.setCornerRadius(dp(radiusDp));

        if (strokeHex != null) {
            gd.setStroke(dp(1), Color.parseColor(strokeHex));
        }

        return gd;
    }

    private int dp(int value) {
        return Math.round(
                value * getResources().getDisplayMetrics().density
        );
    }

    // Donanım hızlandırmalı Scanner Overlay
    private static class ScannerOverlayView extends View {

        private final Paint dimPaint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint cornerPaint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        ScannerOverlayView(Context context) {
            super(context);

            dimPaint.setColor(Color.parseColor("#990B1120"));

            cornerPaint.setColor(Color.parseColor("#22D3EE"));
            cornerPaint.setStyle(Paint.Style.STROKE);
            cornerPaint.setStrokeWidth(
                    4f * context.getResources()
                            .getDisplayMetrics().density
            );
            cornerPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);

            float w = getWidth();
            float h = getHeight();

            float boxW = w * 0.78f;
            float boxH = boxW * 0.56f;

            float left = (w - boxW) / 2f;
            float top = (h - boxH) / 2.2f;

            float right = left + boxW;
            float bottom = top + boxH;

            float cLen = 26f * getResources()
                    .getDisplayMetrics().density;

            // API 26+ donanım hızlandırmalı vizör boşluğu
            int saveCount = canvas.save();

            canvas.clipOutRect(left, top, right, bottom);
            canvas.drawRect(0, 0, w, h, dimPaint);

            canvas.restoreToCount(saveCount);

            // Sol üst köşe
            canvas.drawLine(
                    left, top + cLen,
                    left, top,
                    cornerPaint
            );

            canvas.drawLine(
                    left, top,
                    left + cLen, top,
                    cornerPaint
            );

            // Sağ üst köşe
            canvas.drawLine(
                    right - cLen, top,
                    right, top,
                    cornerPaint
            );

            canvas.drawLine(
                    right, top,
                    right, top + cLen,
                    cornerPaint
            );

            // Sol alt köşe
            canvas.drawLine(
                    left, bottom - cLen,
                    left, bottom,
                    cornerPaint
            );

            canvas.drawLine(
                    left, bottom,
                    left + cLen, bottom,
                    cornerPaint
            );

            // Sağ alt köşe
            canvas.drawLine(
                    right - cLen, bottom,
                    right, bottom,
                    cornerPaint
            );

            canvas.drawLine(
                    right, bottom - cLen,
                    right, bottom,
                    cornerPaint
            );
        }
    }
}
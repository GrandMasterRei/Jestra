package com.example.jestra.util;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class InsetsUtils {

    private InsetsUtils() {}

    public static void applyKeyboardInsets(@NonNull View rootView) {
        final int initialLeft = rootView.getPaddingLeft();
        final int initialTop = rootView.getPaddingTop();
        final int initialRight = rootView.getPaddingRight();
        final int initialBottom = rootView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());

            int newLeft = initialLeft + bars.left;
            int newTop = initialTop + bars.top;
            int newRight = initialRight + bars.right;
            int newBottom = initialBottom + Math.max(bars.bottom, ime.bottom);

            if (v.getPaddingLeft() != newLeft
                    || v.getPaddingTop() != newTop
                    || v.getPaddingRight() != newRight
                    || v.getPaddingBottom() != newBottom) {
                v.setPadding(newLeft, newTop, newRight, newBottom);
            }

            if (windowInsets.isVisible(WindowInsetsCompat.Type.ime())) {
                View focused = v.findFocus();
                if (focused != null) {
                    int extraBottomPx = Math.round(20 * v.getResources().getDisplayMetrics().density);
                    focused.post(() -> {
                        if (!focused.isAttachedToWindow()) return;
                        focused.requestRectangleOnScreen(
                                new Rect(0, 0, focused.getWidth(), focused.getHeight() + extraBottomPx),
                                false
                        );
                    });
                }
            }

            return WindowInsetsCompat.CONSUMED;
        });

        ViewCompat.requestApplyInsets(rootView);
    }
}
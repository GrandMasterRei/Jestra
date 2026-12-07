package com.example.jestra.util;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class BentoUiKit {

    private BentoUiKit() {}

    public static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable cardBg(Context ctx, String fillHex, String strokeHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(Color.parseColor(fillHex));
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeHex != null) {
            gd.setStroke(dp(ctx, 1), Color.parseColor(strokeHex));
        }
        return gd;
    }

    public static TextView label(Context ctx, String text, String colorHex, int sp, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    public static LinearLayout.LayoutParams rowParams(Context ctx, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        if (topMarginDp > 0) lp.topMargin = dp(ctx, topMarginDp);
        return lp;
    }

    public static void hideKeyboard(Context ctx, View focusView) {
        if (ctx == null || focusView == null) return;
        InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(focusView.getWindowToken(), 0);
        }
    }
}
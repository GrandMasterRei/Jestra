package com.example.jestra.util;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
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

    @SuppressWarnings("deprecation")
    public static AlertDialog.Builder darkDialogBuilder(Context ctx) {
        int themeRes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : AlertDialog.THEME_DEVICE_DEFAULT_DARK;
        return new AlertDialog.Builder(ctx, themeRes);
    }

    public static LinearLayout createDialogContainer(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(ctx, 20), dp(ctx, 14), dp(ctx, 20), dp(ctx, 6));
        return layout;
    }

    public static EditText createDialogInput(Context ctx, String hint, int inputType, int maxLength, boolean addTopMargin) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setInputType(inputType);
        if (maxLength > 0) {
            et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        }
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setHintTextColor(Color.parseColor("#94A3B8"));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setMinimumHeight(dp(ctx, 48));
        et.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        et.setBackground(cardBg(ctx, "#172136", "#2A3954", 12));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        if (addTopMargin) {
            lp.topMargin = dp(ctx, 10);
        }
        et.setLayoutParams(lp);
        return et;
    }
}
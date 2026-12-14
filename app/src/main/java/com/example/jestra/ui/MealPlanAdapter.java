package com.example.jestra.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.AppDatabase;
import com.example.jestra.data.DailyLog;
import com.example.jestra.data.MealPlan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Günlük öğün şablonlarını saat aralığı, toplam kalori/protein bilgisi ve
 * tamamlandı/atlandı durum rozetleriyle kart halinde gösteren adaptör.
 */
public class MealPlanAdapter extends RecyclerView.Adapter<MealPlanAdapter.MealViewHolder> {

    public interface OnMealActionListener {
        void onEditMeal(MealPlan plan);
        void onSkipMeal(MealPlan plan);
        void onUndoSkipMeal(int skipLogId, MealPlan plan);
        void onDeleteMeal(MealPlan plan);
    }

    private final List<MealPlan> mealList = new ArrayList<>();
    private final Map<Integer, Boolean> loggedMap = new HashMap<>();
    private final Map<Integer, Integer> skippedLogIdMap = new HashMap<>();
    private final OnMealActionListener listener;

    public MealPlanAdapter(OnMealActionListener listener) {
        this.listener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateData(List<MealPlan> meals, List<DailyLog> todayLogs) {
        mealList.clear();
        if (meals != null) {
            mealList.addAll(meals);
        }

        loggedMap.clear();
        skippedLogIdMap.clear();
        if (todayLogs != null) {
            for (DailyLog log : todayLogs) {
                if ("MEAL".equals(log.category)) {
                    loggedMap.put(log.mealPlanId, true);
                } else if ("SKIPPED_MEAL".equals(log.category)) {
                    skippedLogIdMap.put(log.mealPlanId, log.id);
                }
            }
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public MealViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context ctx = parent.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        Typeface mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        LinearLayout card = new LinearLayout(ctx);
        RecyclerView.LayoutParams cardParams = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = (int) (12 * d);
        card.setLayoutParams(cardParams);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (16 * d));
        card.setBackground(createCardDrawable(d));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameBadgeRow = new LinearLayout(ctx);
        nameBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        nameBadgeRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = new TextView(ctx);
        tvName.setTextColor(Color.parseColor("#F8FAFC"));
        tvName.setTextSize(16f);
        tvName.setTypeface(mediumTypeface);
        tvName.setMaxLines(1);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        nameBadgeRow.addView(tvName);

        TextView tvStatusBadge = new TextView(ctx);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.leftMargin = (int) (8 * d);
        tvStatusBadge.setLayoutParams(statusParams);
        tvStatusBadge.setPadding((int) (8 * d), (int) (3 * d), (int) (8 * d), (int) (3 * d));
        tvStatusBadge.setTextSize(11f);
        tvStatusBadge.setTypeface(mediumTypeface);
        tvStatusBadge.setMaxLines(1);
        tvStatusBadge.setVisibility(View.GONE);
        nameBadgeRow.addView(tvStatusBadge);

        titleCol.addView(nameBadgeRow);

        TextView tvTime = new TextView(ctx);
        tvTime.setTextColor(Color.parseColor("#94A3B8"));
        tvTime.setTextSize(12f);
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        timeParams.topMargin = (int) (4 * d);
        tvTime.setLayoutParams(timeParams);
        titleCol.addView(tvTime);

        topRow.addView(titleCol);

        TextView tvMacroBadge = new TextView(ctx);
        tvMacroBadge.setPadding((int) (10 * d), (int) (5 * d), (int) (10 * d), (int) (5 * d));
        tvMacroBadge.setTextSize(12f);
        tvMacroBadge.setTypeface(mediumTypeface);
        tvMacroBadge.setMaxLines(1);
        tvMacroBadge.setTextColor(Color.parseColor("#FB7185"));
        tvMacroBadge.setBackground(createPillDrawable("#2C1822", 10 * d));
        topRow.addView(tvMacroBadge);

        card.addView(topRow);

        LinearLayout bottomRow = new LinearLayout(ctx);
        LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bottomParams.topMargin = (int) (14 * d);
        bottomRow.setLayoutParams(bottomParams);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnEdit = new TextView(ctx);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(0, (int) (48 * d), 1f);
        editParams.rightMargin = (int) (8 * d);
        btnEdit.setLayoutParams(editParams);
        btnEdit.setGravity(Gravity.CENTER);
        btnEdit.setText(ctx.getString(R.string.edit_contents_btn));
        btnEdit.setTextColor(Color.parseColor("#22D3EE"));
        btnEdit.setTextSize(13f);
        btnEdit.setTypeface(mediumTypeface);
        btnEdit.setMaxLines(1);
        btnEdit.setEllipsize(TextUtils.TruncateAt.END);
        btnEdit.setBackground(createPillDrawable("#112B3C", 12 * d));
        bottomRow.addView(btnEdit);

        TextView btnSkip = new TextView(ctx);
        LinearLayout.LayoutParams skipParams = new LinearLayout.LayoutParams(
                (int) (92 * d), (int) (48 * d));
        btnSkip.setLayoutParams(skipParams);
        btnSkip.setGravity(Gravity.CENTER);
        btnSkip.setTextColor(Color.parseColor("#CBD5E1"));
        btnSkip.setTextSize(13f);
        btnSkip.setTypeface(mediumTypeface);
        btnSkip.setMaxLines(1);
        btnSkip.setEllipsize(TextUtils.TruncateAt.END);
        btnSkip.setBackground(createPillDrawable("#1E293B", 12 * d));
        bottomRow.addView(btnSkip);

        card.addView(bottomRow);

        return new MealViewHolder(card, tvName, tvStatusBadge, tvTime, tvMacroBadge, btnEdit, btnSkip);
    }

    @Override
    public void onBindViewHolder(@NonNull MealViewHolder holder, int position) {
        MealPlan plan = mealList.get(position);
        Context ctx = holder.itemView.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;

        holder.tvName.setText(AppDatabase.localizeMealName(ctx, plan.mealName));
        holder.tvTime.setText(String.format(Locale.US, "%02d:00 - %02d:00", plan.startHour, plan.endHour));

        if (plan.totalCalories > 0 || plan.totalProtein > 0.1) {
            holder.tvMacroBadge.setVisibility(View.VISIBLE);
            holder.tvMacroBadge.setText(ctx.getString(
                    R.string.meal_macro_badge_format,
                    plan.totalCalories,
                    Math.round(plan.totalProtein)
            ));
        } else {
            holder.tvMacroBadge.setVisibility(View.GONE);
        }

        boolean isLogged = Boolean.TRUE.equals(loggedMap.get(plan.id));
        Integer skipLogId = skippedLogIdMap.get(plan.id);
        boolean isSkipped = skipLogId != null;

        if (isLogged) {
            holder.tvStatusBadge.setVisibility(View.VISIBLE);
            holder.tvStatusBadge.setText(ctx.getString(R.string.completed_badge));
            holder.tvStatusBadge.setTextColor(Color.parseColor("#22D3EE"));
            holder.tvStatusBadge.setBackground(createPillDrawable("#112B3C", 8 * d));
            holder.btnSkip.setVisibility(View.GONE);
        } else if (isSkipped) {
            holder.tvStatusBadge.setVisibility(View.VISIBLE);
            holder.tvStatusBadge.setText(ctx.getString(R.string.skipped_badge));
            holder.tvStatusBadge.setTextColor(Color.parseColor("#FBBF24"));
            holder.tvStatusBadge.setBackground(createPillDrawable("#2E2212", 8 * d));
            holder.btnSkip.setVisibility(View.VISIBLE);
            holder.btnSkip.setText(ctx.getString(R.string.undo_btn));
            holder.btnSkip.setTextColor(Color.parseColor("#F8FAFC"));
            holder.btnSkip.setBackground(createPillDrawable("#334155", 12 * d));
            holder.btnSkip.setOnClickListener(v -> {
                if (listener != null) listener.onUndoSkipMeal(skipLogId, plan);
            });
        } else {
            holder.tvStatusBadge.setVisibility(View.GONE);
            holder.btnSkip.setVisibility(View.VISIBLE);
            holder.btnSkip.setText(ctx.getString(R.string.skip_btn));
            holder.btnSkip.setTextColor(Color.parseColor("#CBD5E1"));
            holder.btnSkip.setBackground(createPillDrawable("#1E293B", 12 * d));
            holder.btnSkip.setOnClickListener(v -> {
                if (listener != null) listener.onSkipMeal(plan);
            });
        }

        holder.btnEdit.setOnClickListener(v -> {
            if (listener != null) listener.onEditMeal(plan);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onDeleteMeal(plan);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return mealList.size();
    }

    private GradientDrawable createCardDrawable(float d) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#11192C"));
        gd.setCornerRadius(16 * d);
        gd.setStroke((int) d, Color.parseColor("#263348"));
        return gd;
    }

    private GradientDrawable createPillDrawable(String hexColor, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hexColor));
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    static class MealViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName, tvStatusBadge, tvTime, tvMacroBadge, btnEdit, btnSkip;

        MealViewHolder(@NonNull View itemView, TextView tvName, TextView tvStatusBadge,
                       TextView tvTime, TextView tvMacroBadge, TextView btnEdit, TextView btnSkip) {
            super(itemView);
            this.tvName = tvName;
            this.tvStatusBadge = tvStatusBadge;
            this.tvTime = tvTime;
            this.tvMacroBadge = tvMacroBadge;
            this.btnEdit = btnEdit;
            this.btnSkip = btnSkip;
        }
    }
}
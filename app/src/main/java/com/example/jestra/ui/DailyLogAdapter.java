package com.example.jestra.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.DailyLog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DailyLogAdapter extends RecyclerView.Adapter<DailyLogAdapter.LogViewHolder> {

    public interface OnLogActionListener {
        void onEditLog(DailyLog log);
        void onDeleteLog(DailyLog log);
    }

    private List<DailyLog> logs = new ArrayList<>();
    private final OnLogActionListener listener;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.US);

    public DailyLogAdapter(OnLogActionListener listener) {
        this.listener = listener;
    }

    public void setLogs(List<DailyLog> list) {
        this.logs = list != null ? list : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public LogViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_daily_log, parent, false);
        return new LogViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LogViewHolder holder, int position) {
        DailyLog item = logs.get(position);
        float density = holder.itemView.getResources().getDisplayMetrics().density;
        boolean isTr = holder.itemView.getContext().getResources().getConfiguration()
                .getLocales().get(0).getLanguage().startsWith("tr");

        holder.tvTitle.setText(item.title);
        holder.tvTime.setText(timeFormat.format(new Date(item.timestamp)));

        if ("WATER".equals(item.category)) {
            holder.tvBadge.setText(isTr ? "SU" : "WATER");
            holder.tvBadge.setTextColor(Color.parseColor("#1D4ED8"));
            holder.tvBadge.setBackground(createPill("#DBEAFE", 6 * density));
            holder.tvMacros.setText("+" + item.waterMl + " ml");
            holder.btnEdit.setVisibility(View.VISIBLE);
        } else if ("MEAL".equals(item.category)) {
            holder.tvBadge.setText(isTr ? "ÖĞÜN" : "MEAL");
            holder.tvBadge.setTextColor(Color.parseColor("#15803D"));
            holder.tvBadge.setBackground(createPill("#DCFCE7", 6 * density));
            if (item.carbs > 0.05 || item.fat > 0.05) {
                holder.tvMacros.setText(isTr
                        ? String.format(Locale.US, "%d kcal • Protein: %.0fg • Karb: %.0fg • Yağ: %.0fg",
                        item.calories, item.protein, item.carbs, item.fat)
                        : String.format(Locale.US, "%d kcal • Protein: %.0fg • Carbs: %.0fg • Fat: %.0fg",
                        item.calories, item.protein, item.carbs, item.fat));
            } else {
                holder.tvMacros.setText(String.format(Locale.US, "%d kcal • Protein: %.1fg",
                        item.calories, item.protein));
            }
            holder.btnEdit.setVisibility(View.VISIBLE);
        } else if ("SKIPPED_MEAL".equals(item.category)) {
            holder.tvBadge.setText(isTr ? "ATLANDI" : "SKIPPED");
            holder.tvBadge.setTextColor(Color.parseColor("#B45309"));
            holder.tvBadge.setBackground(createPill("#FEF3C7", 6 * density));
            holder.tvMacros.setText(isTr ? "Bugün pas geçildi" : "Skipped today");
            holder.btnEdit.setVisibility(View.GONE);
        } else {
            holder.tvBadge.setText(isTr ? "RUTİN" : "HABIT");
            holder.tvBadge.setTextColor(Color.parseColor("#6D28D9"));
            holder.tvBadge.setBackground(createPill("#EDE9FE", 6 * density));
            holder.tvMacros.setText(isTr ? "Tamamlandı" : "Completed");
            holder.btnEdit.setVisibility(View.GONE);
        }

        holder.btnEdit.setOnClickListener(v -> listener.onEditLog(item));
        holder.btnDelete.setOnClickListener(v -> listener.onDeleteLog(item));
    }

    private GradientDrawable createPill(String hex, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(hex));
        d.setCornerRadius(radius);
        return d;
    }

    @Override
    public int getItemCount() {
        return logs.size();
    }

    static class LogViewHolder extends RecyclerView.ViewHolder {
        TextView tvBadge, tvTime, tvTitle, tvMacros;
        Button btnEdit, btnDelete;

        public LogViewHolder(@NonNull View itemView) {
            super(itemView);
            tvBadge = itemView.findViewById(R.id.tvLogCategoryBadge);
            tvTime = itemView.findViewById(R.id.tvLogTime);
            tvTitle = itemView.findViewById(R.id.tvLogTitle);
            tvMacros = itemView.findViewById(R.id.tvLogMacros);
            btnEdit = itemView.findViewById(R.id.btnEditLog);
            btnDelete = itemView.findViewById(R.id.btnDeleteLog);
        }
    }
}
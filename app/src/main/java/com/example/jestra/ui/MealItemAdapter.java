package com.example.jestra.ui;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jestra.R;
import com.example.jestra.data.MealItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MealItemAdapter extends RecyclerView.Adapter<MealItemAdapter.MealItemViewHolder> {

    public interface OnMealItemDeleteListener {
        void onDeleteItem(MealItem item);
    }

    private List<MealItem> items = new ArrayList<>();
    private final OnMealItemDeleteListener listener;

    public MealItemAdapter(OnMealItemDeleteListener listener) {
        this.listener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setItems(List<MealItem> list) {
        this.items = list != null ? list : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public MealItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_meal_item, parent, false);
        return new MealItemViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MealItemViewHolder holder, int position) {
        MealItem item = items.get(position);
        boolean isTr = holder.isTr;

        String name = item.foodName != null ? item.foodName : "";
        holder.tvName.setText(holder.itemView.getContext()
                .getString(R.string.food_item_name_grams_format, name, String.valueOf(item.grams)));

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
        holder.btnRemove.setOnClickListener(v -> listener.onDeleteItem(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class MealItemViewHolder extends RecyclerView.ViewHolder {
        TextView tvName, tvMacros;
        Button btnRemove;
        final boolean isTr;

        public MealItemViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvFoodItemName);
            tvMacros = itemView.findViewById(R.id.tvFoodItemMacros);
            btnRemove = itemView.findViewById(R.id.btnRemoveFoodItem);
            isTr = itemView.getContext().getResources().getConfiguration()
                    .getLocales().get(0).getLanguage().startsWith("tr");
        }
    }
}
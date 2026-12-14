package com.example.jestra.ui;

import android.annotation.SuppressLint;
import android.content.Context;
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

/**
 * Bir öğün planının içindeki besin malzemelerini gramaj ve makro değerleriyle
 * listeleyen ve silme eylemini yöneten RecyclerView adaptörü.
 */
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
        Context ctx = holder.itemView.getContext();

        String name = item.foodName != null ? item.foodName : "";
        holder.tvName.setText(ctx.getString(
                R.string.food_item_name_grams_format,
                name,
                String.valueOf(item.grams)
        ));

        if (item.carbs > 0.05 || item.fat > 0.05) {
            holder.tvMacros.setText(ctx.getString(
                    R.string.log_macros_full_format,
                    item.calories,
                    item.protein,
                    item.carbs,
                    item.fat
            ));
        } else {
            holder.tvMacros.setText(ctx.getString(
                    R.string.log_macros_simple_format,
                    item.calories,
                    item.protein
            ));
        }

        holder.btnRemove.setOnClickListener(v -> {
            if (listener != null) listener.onDeleteItem(item);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class MealItemViewHolder extends RecyclerView.ViewHolder {
        TextView tvName, tvMacros;
        Button btnRemove;

        public MealItemViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvFoodItemName);
            tvMacros = itemView.findViewById(R.id.tvFoodItemMacros);
            btnRemove = itemView.findViewById(R.id.btnRemoveFoodItem);
        }
    }
}
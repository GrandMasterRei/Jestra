package com.example.jestra.data;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "meal_items",
        indices = {
                @Index(value = {"mealPlanId"})
        }
)
public class MealItem {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public int mealPlanId;
    public String foodName;
    public int grams;
    public int calories;
    public double protein;

    @ColumnInfo(defaultValue = "0.0")
    public double carbs;

    @ColumnInfo(defaultValue = "0.0")
    public double fat;

    public MealItem(
            int mealPlanId,
            String foodName,
            int grams,
            int calories,
            double protein,
            double carbs,
            double fat
    ) {
        this.mealPlanId = mealPlanId;
        this.foodName = foodName;
        this.grams = grams;
        this.calories = calories;
        this.protein = protein;
        this.carbs = carbs;
        this.fat = fat;
    }

    @Ignore
    public MealItem(int mealPlanId, String foodName, int grams, int calories, double protein) {
        this(mealPlanId, foodName, grams, calories, protein, 0.0, 0.0);
    }
}
package com.example.jestra.data;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "daily_logs",
        indices = {
                @Index(value = {"userId", "dateString"}),
                @Index(value = {"userId", "category", "title"})
        }
)
public class DailyLog {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public int userId;
    public int mealPlanId;
    public String title;
    public String category;
    public int calories;
    public double protein;

    @ColumnInfo(defaultValue = "0.0")
    public double carbs;

    @ColumnInfo(defaultValue = "0.0")
    public double fat;

    public int waterMl;
    public long timestamp;
    public String dateString;

    public DailyLog(
            int userId,
            int mealPlanId,
            String title,
            String category,
            int calories,
            double protein,
            double carbs,
            double fat,
            int waterMl,
            long timestamp,
            String dateString
    ) {
        this.userId = userId;
        this.mealPlanId = mealPlanId;
        this.title = title;
        this.category = category;
        this.calories = calories;
        this.protein = protein;
        this.carbs = carbs;
        this.fat = fat;
        this.waterMl = waterMl;
        this.timestamp = timestamp;
        this.dateString = dateString;
    }

    @Ignore
    public DailyLog(
            int userId,
            int mealPlanId,
            String title,
            String category,
            int calories,
            double protein,
            int waterMl,
            long timestamp,
            String dateString
    ) {
        this(userId, mealPlanId, title, category, calories, protein, 0.0, 0.0, waterMl, timestamp, dateString);
    }
}
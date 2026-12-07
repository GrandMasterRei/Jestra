package com.example.jestra.data;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(tableName = "meal_plans")
public class MealPlan {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public int userId;
    public String mealName;    // Örn: "Kahvaltı", "Öğle Yemeği", "Akşam Yemeği"
    public String gestureType; // Varsayılan: "TRIANGLE"
    public int startHour;      // Başlangıç saati (Örn: 7)
    public int endHour;        // Bitiş saati (Örn: 11)
    public int mealOrder;      // Sıra (1, 2, 3...)
    public int totalCalories;  // İçindeki malzemelerin toplam kalorisi
    public double totalProtein;// İçindeki malzemelerin toplam proteini

    public MealPlan() {}

    @Ignore
    public MealPlan(int userId, String mealName, String gestureType,
                    int startHour, int endHour, int mealOrder) {
        this.userId = userId;
        this.mealName = mealName;
        this.gestureType = gestureType;
        this.startHour = startHour;
        this.endHour = endHour;
        this.mealOrder = mealOrder;
        this.totalCalories = 0;
        this.totalProtein = 0.0;
    }
}
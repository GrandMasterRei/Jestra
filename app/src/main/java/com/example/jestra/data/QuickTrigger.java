package com.example.jestra.data;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(tableName = "quick_triggers")
public class QuickTrigger {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public int userId;
    public String category;    // "WATER" veya "SLEEP" (Otomatik kilitli)
    public String title;       // Örn: "1 Bardak Su" veya "Uyandım / Yattım"
    public String gestureType; // "CIRCLE", "TRIANGLE", "SQUARE"
    public int waterMl;        // Sadece WATER için geçerli (Örn: 250)

    public QuickTrigger() {}

    @Ignore
    public QuickTrigger(int userId, String category, String title, String gestureType, int waterMl) {
        this.userId = userId;
        this.category = category;
        this.title = title;
        this.gestureType = gestureType;
        this.waterMl = waterMl;
    }
}
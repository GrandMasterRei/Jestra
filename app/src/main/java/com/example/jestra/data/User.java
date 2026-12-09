package com.example.jestra.data;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.example.jestra.util.PasswordHasher;

@Entity(
        tableName = "users",
        indices = {
                @Index(value = {"email"}, unique = true)
        }
)
public class User {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public String fullName;
    public String email;

    /** Düz metin DEĞİL. PasswordHasher.hash() çıktısı: "iter:saltB64:hashB64" */
    public String password;

    public int dailyCalorieGoal;
    public int dailyProteinGoal;
    public int dailyWaterGoalMl;

    public String gender;
    public int age;
    public int heightCm;
    public float weightKg;
    public float targetWeightKg;
    public String goalType;
    public float bodyFatPercent;
    public float waistCm;

    public User() {}

    @Ignore
    public User(String fullName, String email, String plainPassword,
                int dailyCalorieGoal, int dailyProteinGoal, int dailyWaterGoalMl) {
        this.fullName = fullName;
        this.email = email;
        this.password = PasswordHasher.hash(plainPassword);
        this.dailyCalorieGoal = dailyCalorieGoal;
        this.dailyProteinGoal = dailyProteinGoal;
        this.dailyWaterGoalMl = dailyWaterGoalMl;
        this.gender = "MALE";
        this.age = 22;
        this.heightCm = 175;
        this.weightKg = 70f;
        this.targetWeightKg = 70f;
        this.goalType = "MAINTAIN";
    }
}
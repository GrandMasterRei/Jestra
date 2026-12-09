package com.example.jestra.service;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class SoundHelper {

    private static final String TAG = "SoundHelper";
    private static final String PREF = "JestraAudioPref";
    private static final String KEY_SOUND_ENABLED = "sound_enabled";
    private static final int SAMPLE_RATE = 44100;

    private static SoundPool soundPool;
    private static int idWater = 0;
    private static int idMeal = 0;
    private static int idGoal = 0;
    private static int idUndo = 0;
    private static boolean initialized = false;
    private static boolean initFailed = false; // Başarısız başlatmayı bir kez denemek için
    private static volatile long lastPlayedMs = 0L;

    public static boolean isSoundEnabled(Context context) {
        if (context == null) {
            return true;
        }
        try {
            return context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .getBoolean(KEY_SOUND_ENABLED, true);
        } catch (IllegalStateException e) {
            // Direct Boot: kullanıcı cihazı açmadan önce credential-protected depolama erişilemez
            return true;
        }
    }

    public static void setSoundEnabled(Context context, boolean enabled) {
        if (context == null) {
            return;
        }
        try {
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply();
        } catch (IllegalStateException e) {
            // Direct Boot sırasında yazma yapılamaz, sessizce geç
        }
    }

    private static synchronized void ensureInitialized(Context context) {
        if (context == null) return;
        if (initialized && soundPool != null) return;
        // Önceki deneme başarısızsa tekrar SoundPool oluşturup sızıntı yapma
        if (initFailed) return;

        Context appCtx = context.getApplicationContext();
        if (appCtx == null) appCtx = context;

        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

            soundPool = new SoundPool.Builder()
                    .setMaxStreams(3)
                    .setAudioAttributes(attrs)
                    .build();

            File dir = appCtx.getCacheDir();
            // 1. Su damlası: Yumuşak yükselen berrak su tonu
            File fWater = ensureWavFile(new File(dir, "jestra_sfx_water_v1.wav"),
                    new double[]{587.33, 880.00}, new int[]{65, 110}, 15, 0.32);
            // 2. Besin / Öğün: Kadifemsi marimba çift sesi
            File fMeal = ensureWavFile(new File(dir, "jestra_sfx_meal_v1.wav"),
                    new double[]{523.25, 659.25}, new int[]{75, 130}, 15, 0.34);
            // 3. Hedef tamamlandı: Sıcak 3 notalı akor
            File fGoal = ensureWavFile(new File(dir, "jestra_sfx_goal_v1.wav"),
                    new double[]{523.25, 659.25, 783.99}, new int[]{75, 75, 160}, 12, 0.36);
            // 4. Geri alma: Hafif yumuşak iniş tonu
            File fUndo = ensureWavFile(new File(dir, "jestra_sfx_undo_v1.wav"),
                    new double[]{392.00, 293.66}, new int[]{55, 75}, 12, 0.24);

            idWater = soundPool.load(fWater.getAbsolutePath(), 1);
            idMeal = soundPool.load(fMeal.getAbsolutePath(), 1);
            idGoal = soundPool.load(fGoal.getAbsolutePath(), 1);
            idUndo = soundPool.load(fUndo.getAbsolutePath(), 1);
            initialized = true;

        } catch (Exception e) {
            Log.w(TAG, "SoundPool başlatılamadı, ses devre dışı", e);
            initFailed = true;
            if (soundPool != null) {
                soundPool.release();
                soundPool = null;
            }
        }
    }

    public static void playCompletionChime(Context context) {
        playCategorySound(context, "MEAL");
    }

    public static void playCategorySound(Context context, String category) {
        if (context == null || !isSoundEnabled(context)) return;

        long now = System.currentTimeMillis();
        if (now - lastPlayedMs < 380L) return;
        lastPlayedMs = now;

        ensureInitialized(context);
        if (soundPool == null) return;

        int targetId;
        if ("WATER".equals(category)) {
            targetId = idWater;
        } else if ("GOAL_REACHED".equals(category)) {
            targetId = idGoal;
        } else {
            targetId = idMeal;
        }

        if (targetId != 0) {
            soundPool.play(targetId, 0.85f, 0.85f, 1, 0, 1.0f);
        }
    }

    public static void playUnrecognizedHint(Context context) {
        if (context == null || !isSoundEnabled(context)) return;

        long now = System.currentTimeMillis();
        if (now - lastPlayedMs < 320L) return;
        lastPlayedMs = now;

        ensureInitialized(context);
        if (soundPool != null && idUndo != 0) {
            soundPool.play(idUndo, 0.70f, 0.70f, 1, 0, 1.0f);
        }
    }

    private static File ensureWavFile(File file, double[] freqs, int[] durationsMs, int gapMs, double volume) throws IOException {
        if (file.exists() && file.length() > 44) return file;

        int gapSamples = (SAMPLE_RATE * gapMs) / 1000;
        int totalSamples = 0;
        for (int i = 0; i < freqs.length; i++) {
            totalSamples += (SAMPLE_RATE * durationsMs[i]) / 1000;
            if (i < freqs.length - 1) totalSamples += gapSamples;
        }

        short[] pcm = new short[totalSamples];
        int pos = 0;

        for (int n = 0; n < freqs.length; n++) {
            int len = (SAMPLE_RATE * durationsMs[n]) / 1000;
            double freq = freqs[n];

            for (int i = 0; i < len; i++) {
                double t = (double) i / len;
                // Kosinüs yumuşatmalı zarf: sıfır tıklama ve sıfır cızırtı
                double attack = 0.5 * (1.0 - Math.cos(Math.PI * Math.min(1.0, i / (SAMPLE_RATE * 0.015))));
                double release = Math.pow(1.0 - t, 2.2);
                double env = attack * release;

                double wave = Math.sin(2.0 * Math.PI * i * freq / SAMPLE_RATE);
                pcm[pos++] = (short) Math.round(wave * env * volume * 32767.0);
            }

            if (n < freqs.length - 1) {
                for (int g = 0; g < gapSamples; g++) {
                    pcm[pos++] = 0;
                }
            }
        }

        int dataBytes = pcm.length * 2;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[]{'R', 'I', 'F', 'F'});
        header.putInt(36 + dataBytes);
        header.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        header.putInt(16);
        header.putShort((short) 1); // PCM
        header.putShort((short) 1); // Mono
        header.putInt(SAMPLE_RATE);
        header.putInt(SAMPLE_RATE * 2);
        header.putShort((short) 2);
        header.putShort((short) 16);
        header.put(new byte[]{'d', 'a', 't', 'a'});
        header.putInt(dataBytes);

        ByteBuffer body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        for (short s : pcm) {
            body.putShort(s);
        }

        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(header.array());
            fos.write(body.array());
        }
        return file;
    }
}
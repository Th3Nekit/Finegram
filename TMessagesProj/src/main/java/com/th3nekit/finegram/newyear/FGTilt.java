/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

public final class FGTilt implements SensorEventListener {

    private static final FGTilt INSTANCE = new FGTilt();
    private static volatile float wind;
    private static volatile long gustAt;
    private static long lastUse;
    private static boolean registered;
    private final float[] gravity = new float[3];
    private boolean primed;

    private FGTilt() {
    }

    public static float wind() {
        return wind;
    }

    public static float gust() {
        long since = SystemClock.uptimeMillis() - gustAt;
        if (gustAt == 0 || since > 2600) return 0f;
        return 1f - since / 2600f;
    }

    public static void use() {
        lastUse = SystemClock.uptimeMillis();
        if (registered) return;
        try {
            SensorManager manager = (SensorManager) ApplicationLoader.applicationContext.getSystemService(Context.SENSOR_SERVICE);
            Sensor sensor = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (sensor == null) return;
            registered = manager.registerListener(INSTANCE, sensor, SensorManager.SENSOR_DELAY_UI);
            if (registered) AndroidUtilities.runOnUIThread(FGTilt::checkIdle, 3000);
        } catch (Throwable ignored) {
        }
    }

    private static void checkIdle() {
        if (!registered) return;
        if (SystemClock.uptimeMillis() - lastUse > 2500) {
            try {
                SensorManager manager = (SensorManager) ApplicationLoader.applicationContext.getSystemService(Context.SENSOR_SERVICE);
                if (manager != null) manager.unregisterListener(INSTANCE);
            } catch (Throwable ignored) {
            }
            registered = false;
            INSTANCE.primed = false;
            wind = 0f;
        } else {
            AndroidUtilities.runOnUIThread(FGTilt::checkIdle, 3000);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1], z = event.values[2];
        if (!primed) {
            gravity[0] = x;
            gravity[1] = y;
            gravity[2] = z;
            primed = true;
        }
        gravity[0] = gravity[0] * 0.85f + x * 0.15f;
        gravity[1] = gravity[1] * 0.85f + y * 0.15f;
        gravity[2] = gravity[2] * 0.85f + z * 0.15f;
        float lx = x - gravity[0], ly = y - gravity[1], lz = z - gravity[2];
        if (lx * lx + ly * ly + lz * lz > 13f * 13f) gustAt = SystemClock.uptimeMillis();
        wind = Math.max(-1f, Math.min(1f, -gravity[0] / 6.5f));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}

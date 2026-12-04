package org.telegram.messenger.utils;

import android.content.Context;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.SystemClock;
import android.view.Surface;
import android.view.WindowManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;


public class CompassHeading implements SensorEventListener {

    public interface Callback {
        void onHeadingChanged(float heading);
    }


    private static final float SMOOTHING_TIME = 0.12f;

    private static final float MIN_REPORTED_CHANGE = 0.3f;

    private final Callback callback;

    private SensorManager sensorManager;
    private Sensor rotationVectorSensor;
    private Sensor accelerometerSensor;
    private Sensor magneticSensor;
    private boolean started;

    private final float[] rotationMatrix = new float[9];
    private final float[] remappedMatrix = new float[9];
    private final float[] truncatedRotationVector = new float[4];

    private final float[] gravityValues = new float[3];
    private final float[] magneticValues = new float[3];
    private boolean hasGravity;
    private boolean hasMagnetic;

    private float declination;

    private float heading;
    private boolean hasHeading;
    private float reportedHeading;
    private boolean hasReportedHeading;
    private long lastEventTime;

    public CompassHeading(Callback callback) {
        this.callback = callback;
    }

    public static boolean isSupported() {
        try {
            SensorManager sensorManager = (SensorManager) ApplicationLoader.applicationContext.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager == null) {
                return false;
            }
            return sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
                sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null && sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public boolean hasHeading() {
        return hasReportedHeading;
    }

    public float getHeading() {
        return reportedHeading;
    }

    public void start() {
        if (started) {
            return;
        }
        try {
            if (sensorManager == null) {
                sensorManager = (SensorManager) ApplicationLoader.applicationContext.getSystemService(Context.SENSOR_SERVICE);
                if (sensorManager == null) {
                    return;
                }
                rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                if (rotationVectorSensor == null) {
                    accelerometerSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                    magneticSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
                }
            }
            if (rotationVectorSensor != null) {
                sensorManager.registerListener(this, rotationVectorSensor, SensorManager.SENSOR_DELAY_GAME);
            } else if (accelerometerSensor != null && magneticSensor != null) {
                sensorManager.registerListener(this, accelerometerSensor, SensorManager.SENSOR_DELAY_GAME);
                sensorManager.registerListener(this, magneticSensor, SensorManager.SENSOR_DELAY_GAME);
            } else {
                return;
            }
            started = true;
            lastEventTime = 0;
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public void stop() {
        if (!started) {
            return;
        }
        started = false;
        hasGravity = false;
        hasMagnetic = false;
        try {
            sensorManager.unregisterListener(this);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }


    public void setLocation(Location location) {
        if (location == null) {
            return;
        }
        try {
            GeomagneticField field = new GeomagneticField(
                (float) location.getLatitude(),
                (float) location.getLongitude(),
                (float) location.getAltitude(),
                System.currentTimeMillis()
            );
            declination = field.getDeclination();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!started) {
            return;
        }
        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            try {
                if (event.values.length > 4) {

                    System.arraycopy(event.values, 0, truncatedRotationVector, 0, 4);
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, truncatedRotationVector);
                } else {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
                }
            } catch (Exception e) {
                return;
            }
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravityValues, 0, 3);
            hasGravity = true;
            return;
        } else if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, magneticValues, 0, 3);
            hasMagnetic = true;
            if (!hasGravity || !SensorManager.getRotationMatrix(rotationMatrix, null, gravityValues, magneticValues)) {
                return;
            }
        } else {
            return;
        }

        final int axisX, axisY;
        switch (getDisplayRotation()) {
            case Surface.ROTATION_90:
                axisX = SensorManager.AXIS_Y;
                axisY = SensorManager.AXIS_MINUS_X;
                break;
            case Surface.ROTATION_180:
                axisX = SensorManager.AXIS_MINUS_X;
                axisY = SensorManager.AXIS_MINUS_Y;
                break;
            case Surface.ROTATION_270:
                axisX = SensorManager.AXIS_MINUS_Y;
                axisY = SensorManager.AXIS_X;
                break;
            case Surface.ROTATION_0:
            default:
                axisX = SensorManager.AXIS_X;
                axisY = SensorManager.AXIS_Y;
                break;
        }
        if (!SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)) {
            return;
        }


        final float east = remappedMatrix[1] - remappedMatrix[2];
        final float north = remappedMatrix[4] - remappedMatrix[5];
        if (east == 0 && north == 0) {
            return;
        }

        final float rawHeading = normalize((float) Math.toDegrees(Math.atan2(east, north)) + declination);
        final long time = SystemClock.elapsedRealtime();
        if (!hasHeading) {
            heading = rawHeading;
            hasHeading = true;
        } else {
            final float dt = lastEventTime == 0 ? 0.02f : Math.min(0.25f, (time - lastEventTime) / 1000.0f);
            final float alpha = 1.0f - (float) Math.exp(-dt / SMOOTHING_TIME);
            heading = normalize(heading + difference(heading, rawHeading) * alpha);
        }
        lastEventTime = time;

        if (!hasReportedHeading || Math.abs(difference(reportedHeading, heading)) >= MIN_REPORTED_CHANGE) {
            reportedHeading = heading;
            hasReportedHeading = true;
            if (callback != null) {
                callback.onHeadingChanged(heading);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {

    }

    private int getDisplayRotation() {
        try {
            WindowManager manager = (WindowManager) ApplicationLoader.applicationContext.getSystemService(Context.WINDOW_SERVICE);
            if (manager != null && manager.getDefaultDisplay() != null) {
                return manager.getDefaultDisplay().getRotation();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return Surface.ROTATION_0;
    }

    private static float normalize(float degrees) {
        degrees %= 360.0f;
        if (degrees < 0) {
            degrees += 360.0f;
        }
        return degrees;
    }


    private static float difference(float from, float to) {
        float delta = (to - from) % 360.0f;
        if (delta > 180.0f) {
            delta -= 360.0f;
        } else if (delta <= -180.0f) {
            delta += 360.0f;
        }
        return delta;
    }
}

package com.winlator.cmod.inputcontrols;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.winhandler.WinHandler;

import java.util.List;

public class MotionControls implements SensorEventListener {
    private static MotionControls INSTANCE;

    public static MotionControls getInstance(Context ctx) {
        if (INSTANCE == null) INSTANCE = new MotionControls(ctx.getApplicationContext());
        return INSTANCE;
    }

    public static final int MODE_GYRO_FPS = 0;
    public static final int MODE_STEERING_WHEEL = 1;
    public static final int MODE_FLIGHT_3AXIS = 2;

    private final Context appCtx;
    private final SensorManager sensorManager;
    private final Sensor gyroSensor;
    private final Sensor gravitySensor;
    private final SharedPreferences prefs;

    private WinHandler winHandler;
    private boolean registered = false;

    private final WindowManager windowManager;
    private final android.hardware.display.DisplayManager displayManager;

    private int sensorControlMode = MODE_STEERING_WHEEL;
    private boolean alwaysActive = true;
    private boolean horizonLock = false;
    private float horizonSens = 1.0f;
    private int wheelTurnsMode = 0;
    private int fullTurnsCount = 0;
    private float prevWheelAngleRad = 0f;
    private boolean hasPrevWheelAngle = false;
    private boolean ambilightEnabled = false;
    private com.winlator.cmod.renderer.GLRenderer targetRenderer;
    private float sensorScale = 1.0f;
    private float curvePower = 1.0f;

    // ПД-компенсатор (Boost при ускорении поворота, Damping при замедлении)
    private float gyroBoost = 0.40f;
    private float gyroDamping = 0.30f;
    private float prevGyroRate = 0f;
    private long lastGyroTimestampNs = 0L;

    // Бинды кнопок на калибровку и сброс
    private int calibKeyCode = 0;
    private int resetKeyCode = 0;

    private boolean flightGyroYaw = false;
    private boolean flightGyroPitch = false;
    private boolean flightGyroOnTrigger = true;

    private float zeroRollOffset = 0f;
    private float zeroPitchOffset = 0f;
    private float lastRawRoll = 0f;
    private float lastRawPitch = 0f;
    private float lastGyroYaw = 0f;
    private float lastGyroPitch = 0f;

    private com.winlator.cmod.widget.SteeringWheelOverlayView liveTesterView;
    private com.winlator.cmod.widget.SteeringWheelOverlayView gameOverlayView;

    private MotionControls(Context appCtx) {
        this.appCtx = appCtx;
        this.sensorManager = (SensorManager) appCtx.getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            this.gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
            Sensor grav = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if (grav == null) grav = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            this.gravitySensor = grav;
        } else {
            this.gyroSensor = null;
            this.gravitySensor = null;
        }
        this.prefs = PreferenceManager.getDefaultSharedPreferences(appCtx);
        this.windowManager = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
        this.displayManager = (android.hardware.display.DisplayManager) appCtx.getSystemService(Context.DISPLAY_SERVICE);
        reloadPrefs();
    }

    private void reloadPrefs() {
        this.sensorControlMode = prefs.getInt("sensor_control_mode", MODE_STEERING_WHEEL);
        this.alwaysActive = prefs.getBoolean("sensor_always_active", true);
        this.horizonLock = prefs.getBoolean("wheel_horizon_lock", false);
        this.ambilightEnabled = prefs.getBoolean("wheel_ambilight", false);
        this.horizonSens = prefs.getFloat("wheel_horizon_sens", 1.0f);
        this.wheelTurnsMode = prefs.getInt("wheel_turns_mode", 0);
        this.sensorScale = prefs.getFloat("sensor_scale", 1.0f);
        this.curvePower = prefs.getFloat("sensor_curve", 1.0f);
        this.gyroBoost = prefs.getFloat("wheel_gyro_boost", 0.40f);
        this.gyroDamping = prefs.getFloat("wheel_gyro_damping", 0.30f);
        this.calibKeyCode = prefs.getInt("wheel_calib_button", 0);
        this.resetKeyCode = prefs.getInt("wheel_reset_button", 0);
        this.flightGyroYaw = prefs.getBoolean("flight_gyro_yaw", false);
        this.flightGyroPitch = prefs.getBoolean("flight_gyro_pitch", false);
        this.flightGyroOnTrigger = prefs.getBoolean("flight_gyro_trigger", true);
        this.zeroRollOffset = prefs.getFloat("sensor_zero_roll", 0f);
        this.zeroPitchOffset = prefs.getFloat("sensor_zero_pitch", 0f);
    }

    public MotionControls attach(WinHandler handler) {
        this.winHandler = handler;
        reloadPrefs();
        if (handler != null) {
            boolean enabled = prefs.getBoolean("gyro_enabled", false);
            handler.setGyroToLeftStick(prefs.getBoolean("gyro_to_left_stick", true));
            handler.setGyroEnabled(enabled);
            applyPrefsToHandler(handler);
            handler.setGyroTriggerButton(prefs.getInt("gyro_trigger_button", KeyEvent.KEYCODE_BUTTON_L1));
            handler.setGyroToggleMode(prefs.getInt("gyro_mode", 0) == 1);
            handler.setGyroActive(enabled && alwaysActive);
        }
        refreshRegistration();
        return this;
    }

    public void detach() {
        unregister();
    }

    public boolean onKeyEvent(int keyCode, boolean pressed) {
        if (!pressed || keyCode == 0) return false;
        if (keyCode == calibKeyCode) {
            zeroRollOffset = lastRawRoll;
            zeroPitchOffset = lastRawPitch;
            fullTurnsCount = 0;
            hasPrevWheelAngle = false;
            prefs.edit().putFloat("sensor_zero_roll", zeroRollOffset).putFloat("sensor_zero_pitch", zeroPitchOffset).apply();
            return true;
        }
        if (keyCode == resetKeyCode) {
            zeroRollOffset = 0f;
            zeroPitchOffset = 0f;
            fullTurnsCount = 0;
            hasPrevWheelAngle = false;
            prefs.edit().putFloat("sensor_zero_roll", 0f).putFloat("sensor_zero_pitch", 0f).apply();
            return true;
        }
        return false;
    }

    private void refreshRegistration() {
        boolean enabled = prefs.getBoolean("gyro_enabled", false);
        if (sensorManager == null || winHandler == null || (gyroSensor == null && gravitySensor == null)) {
            unregister();
            return;
        }
        if (enabled) {
            unregister();
            register();
        } else {
            unregister();
        }
    }

    private void register() {
        if (registered) return;
        int delay = SensorManager.SENSOR_DELAY_FASTEST;
        if (sensorControlMode == MODE_GYRO_FPS) {
            if (gyroSensor != null) sensorManager.registerListener(this, gyroSensor, delay);
        } else if (sensorControlMode == MODE_STEERING_WHEEL) {
            if (gravitySensor != null) sensorManager.registerListener(this, gravitySensor, delay);
            if (gyroSensor != null) sensorManager.registerListener(this, gyroSensor, delay);
        } else if (sensorControlMode == MODE_FLIGHT_3AXIS) {
            if (gravitySensor != null) sensorManager.registerListener(this, gravitySensor, delay);
            if (gyroSensor != null) sensorManager.registerListener(this, gyroSensor, delay);
        }
        registered = true;
    }

    private void unregister() {
        if (!registered) return;
        sensorManager.unregisterListener(this);
        registered = false;
        fullTurnsCount = 0;
        hasPrevWheelAngle = false;
        lastGyroYaw = 0f;
        lastGyroPitch = 0f;
        prevGyroRate = 0f;
        lastGyroTimestampNs = 0L;
        if (winHandler != null) winHandler.updateGyroData(0f, 0f);
        updateVisuals(0f, 0f, 0f, 0f);
        if (targetRenderer != null) targetRenderer.setHorizonRotation(0f, false);
    }
    private float applyCurve(float val, float power) {
        if (Math.abs(power - 1.0f) < 0.02f) return val;
        float sign = Math.signum(val);
        float abs = Math.min(1f, Math.abs(val));
        return sign * (float) Math.pow(abs, power);
    }

    private void updateVisuals(float rawX, float rawY, float outX, float outY) {
        if (liveTesterView != null) {
            liveTesterView.updateValues(rawX, rawY, outX, outY);
        }
        if (gameOverlayView != null && gameOverlayView.getVisibility() == View.VISIBLE) {
            gameOverlayView.updateValues(rawX, rawY, outX, outY);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (winHandler == null) return;
        if (alwaysActive) winHandler.setGyroActive(true);

        int type = event.sensor.getType();
        int rotation = getScreenRotationSafe();

        if (sensorControlMode == MODE_GYRO_FPS) {
            if (type != Sensor.TYPE_GYROSCOPE) return;
            float gx = event.values[0];
            float gy = event.values[1];
            float gz = event.values[2];
            float screenYaw, screenPitch;
            switch (rotation) {
                case android.view.Surface.ROTATION_0: screenYaw = gz; screenPitch = gx; break;
                case android.view.Surface.ROTATION_90: screenYaw = gz; screenPitch = gy; break;
                case android.view.Surface.ROTATION_180: screenYaw = -gz; screenPitch = -gx; break;
                default: screenYaw = gz; screenPitch = -gy; break;
            }
            float cx = applyCurve(Mathf.clamp(screenYaw * sensorScale, -1f, 1f), curvePower);
            float cy = applyCurve(Mathf.clamp(screenPitch * sensorScale, -1f, 1f), curvePower);
            winHandler.updateGyroData(cx, cy);
            updateVisuals(screenYaw, screenPitch, cx * prefs.getFloat("gyro_x_sensitivity", 1f) * 0.6f, cy * prefs.getFloat("gyro_y_sensitivity", 1f) * 0.45f);
            return;
        }

        if (type == Sensor.TYPE_GYROSCOPE) {
            float gx = event.values[0];
            float gy = event.values[1];
            float gz = event.values[2];
            switch (rotation) {
                case android.view.Surface.ROTATION_0: lastGyroYaw = gz; lastGyroPitch = gx; break;
                case android.view.Surface.ROTATION_90: lastGyroYaw = gz; lastGyroPitch = gy; break;
                case android.view.Surface.ROTATION_180: lastGyroYaw = -gz; lastGyroPitch = -gx; break;
                default: lastGyroYaw = gz; lastGyroPitch = -gy; break;
            }
            if (sensorControlMode == MODE_STEERING_WHEEL) {
                float dt = (lastGyroTimestampNs > 0L) ? ((event.timestamp - lastGyroTimestampNs) * 1e-9f) : 0.01f;
                lastGyroTimestampNs = event.timestamp;
                if (dt > 0.0005f && dt < 0.1f) {
                    float angularAccel = (lastGyroYaw - prevGyroRate) / dt;
                    prevGyroRate = lastGyroYaw;
                    // ПД-компенсатор: при разгоне (Boost) упреждаем угол, при торможении (Damping) гасим инерцию
                    float leadRad = (-lastGyroYaw * gyroBoost * 0.14f) - (angularAccel * gyroDamping * 0.012f);
                    pushWheelOutput(lastRawRoll + leadRad);
                }
            }
            return;
        }

        if (type == Sensor.TYPE_GRAVITY || type == Sensor.TYPE_ACCELEROMETER) {
            float ax = event.values[0];
            float ay = event.values[1];
            float az = event.values[2];
            float upAxis, rightAxis;
            switch (rotation) {
                case android.view.Surface.ROTATION_90: upAxis = ax; rightAxis = ay; break;
                case android.view.Surface.ROTATION_270: upAxis = -ax; rightAxis = -ay; break;
                case android.view.Surface.ROTATION_180: upAxis = -ay; rightAxis = -ax; break;
                default: upAxis = ay; rightAxis = ax; break;
            }

            float wheelAngleRad = (float) Math.atan2(rightAxis, upAxis);
            if (!hasPrevWheelAngle) {
                prevWheelAngleRad = wheelAngleRad;
                hasPrevWheelAngle = true;
            } else {
                float delta = wheelAngleRad - prevWheelAngleRad;
                if (delta > Math.PI) fullTurnsCount--;
                else if (delta < -Math.PI) fullTurnsCount++;
                prevWheelAngleRad = wheelAngleRad;
            }

            lastRawRoll = (float) Math.atan2(rightAxis, Math.hypot(upAxis, az));
            lastRawPitch = (float) Math.atan2(upAxis, az);

            if (sensorControlMode == MODE_STEERING_WHEEL) {
                float leadRad = (-lastGyroYaw * gyroBoost * 0.14f);
                pushWheelOutput(lastRawRoll + leadRad);
            } else if (sensorControlMode == MODE_FLIGHT_3AXIS) {
                float roll = lastRawRoll - zeroRollOffset;
                float pitch = lastRawPitch - zeroPitchOffset;
                float normRawX = Mathf.clamp(roll / (float) (Math.PI / 3.0), -1f, 1f);
                float normRawY = Mathf.clamp(pitch / (float) (Math.PI / 3.0), -1f, 1f);

                float sensX = prefs.getFloat("gyro_x_sensitivity", 1.0f);
                float sensY = prefs.getFloat("gyro_y_sensitivity", 1.0f);
                float dead = prefs.getFloat("gyro_deadzone", 0.05f);
                boolean invX = prefs.getBoolean("invert_gyro_x", false);
                boolean invY = prefs.getBoolean("invert_gyro_y", false);

                boolean assistOk = !flightGyroOnTrigger || winHandler.isGyroActive;
                float addYaw = (flightGyroYaw && assistOk) ? (lastGyroYaw * 0.35f) : 0f;
                float addPitch = (flightGyroPitch && assistOk) ? (lastGyroPitch * 0.35f) : 0f;

                float curvedX = applyCurve(normRawX, curvePower);
                float curvedY = applyCurve(normRawY, curvePower);

                float bankOut = (curvedX * 1.667f + addYaw) * sensorScale;
                float pitchOut = (curvedY * 1.667f + addPitch) * sensorScale;
                winHandler.updateGyroData(bankOut, pitchOut);

                float visX = Math.abs(bankOut) < dead ? 0f : bankOut * 0.60f * sensX;
                float visY = Math.abs(pitchOut) < dead ? 0f : pitchOut * 0.45f * sensY;
                if (invX) visX = -visX;
                if (invY) visY = -visY;
                updateVisuals(normRawX, normRawY, visX, visY);
            }
        }
    }

    private void pushWheelOutput(float effectiveRollRad) {
        if (winHandler == null) return;
        float roll = effectiveRollRad - zeroRollOffset;
        float normRawX;
        if (wheelTurnsMode > 0) {
            float totalAngle = (fullTurnsCount * (float) (Math.PI * 2.0)) + prevWheelAngleRad - zeroRollOffset;
            float maxHalfAngle = (float) Math.toRadians(wheelTurnsMode == 1 ? 450.0 : (wheelTurnsMode == 2 ? 630.0 : 810.0));
            normRawX = Mathf.clamp(totalAngle / maxHalfAngle, -1f, 1f);
        } else {
            normRawX = Mathf.clamp(roll / (float) (Math.PI / 3.0), -1f, 1f);
        }

        float sensX = prefs.getFloat("gyro_x_sensitivity", 1.0f);
        float dead = prefs.getFloat("gyro_deadzone", 0.05f);
        boolean invX = prefs.getBoolean("invert_gyro_x", false);

        float curvedX = applyCurve(normRawX, curvePower);
        // Множитель 1.667f делает 100% чувствительности равным честным 1:1 (60 градусов)
        float steerOut = curvedX * 1.667f * sensorScale;
        winHandler.updateGyroData(steerOut, 0f);

        float visX = Math.abs(steerOut) < dead ? 0f : steerOut * 0.60f * sensX;
        if (invX) visX = -visX;
        updateVisuals(normRawX, 0f, visX, 0f);

        if (targetRenderer != null) {
            if (horizonLock) {
                float baseRad = (wheelTurnsMode > 0) ? ((fullTurnsCount * (float) (Math.PI * 2.0)) + prevWheelAngleRad - zeroRollOffset) : effectiveRollRad;
                float horizonDeg = (float) Math.toDegrees(baseRad) * horizonSens;
                if (invX) horizonDeg = -horizonDeg;
                targetRenderer.setHorizonRotation(-horizonDeg, ambilightEnabled);
            } else {
                targetRenderer.setHorizonRotation(0f, ambilightEnabled);
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private int getScreenRotationSafe() {
        if (windowManager != null) {
            try {
                android.view.Display d = windowManager.getDefaultDisplay();
                if (d != null) return d.getRotation();
            } catch (Throwable ignored) {}
        }
        if (displayManager != null) {
            try {
                android.view.Display d = displayManager.getDisplay(android.view.Display.DEFAULT_DISPLAY);
                if (d != null) return d.getRotation();
            } catch (Throwable ignored) {}
        }
        return android.view.Surface.ROTATION_0;
    }

    private android.view.View previewOverlayView;
    private final android.os.Handler previewHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable hidePreviewRunnable = this::hidePreviewOverlay;

    private int resolveArrowColor(int idx) {
        switch (idx) {
            case 1: return android.graphics.Color.GREEN;
            case 2: return android.graphics.Color.BLUE;
            case 3: return android.graphics.Color.CYAN;
            case 4: return android.graphics.Color.YELLOW;
            case 5: return 0xFFFF8800;
            case 6: return android.graphics.Color.MAGENTA;
            case 7: return android.graphics.Color.WHITE;
            default: return android.graphics.Color.RED;
        }
    }

    private int resolveTrackColor(int idx) {
        switch (idx) {
            case 1: return android.graphics.Color.BLACK;
            case 2: return android.graphics.Color.CYAN;
            case 3: return android.graphics.Color.YELLOW;
            case 4: return android.graphics.Color.RED;
            case 5: return android.graphics.Color.GREEN;
            case 6: return 0xFFFF8800;
            case 7: return android.graphics.Color.BLUE;
            default: return android.graphics.Color.WHITE;
        }
    }
    private void applyStyleToOverlay(com.winlator.cmod.widget.SteeringWheelOverlayView view) {
        boolean bottom = prefs.getBoolean("wheel_overlay_bottom", false);
        int arrowCol = resolveArrowColor(prefs.getInt("wheel_overlay_arrow_color", 0));
        int trackCol = resolveTrackColor(prefs.getInt("wheel_overlay_track_color", 0));
        int alpha = prefs.getInt("wheel_overlay_alpha", 80);
        float arrowSize = prefs.getInt("wheel_overlay_arrow_size", 100) / 100f;
        float trackWidth = prefs.getInt("wheel_overlay_track_width", 100) / 100f;
        float ticksSize = prefs.getInt("wheel_overlay_ticks_size", 100) / 100f;
        view.setOverlayStyle(bottom, arrowCol, trackCol, alpha, arrowSize, trackWidth, ticksSize);
    }
    public void applyScreenOrientation(Context ctx) {
        android.app.Activity act = (ctx instanceof android.app.Activity) ? (android.app.Activity) ctx : null;
        if (act == null) return;
        int mode = prefs.getInt("wheel_screen_orientation", 0);
        int req;
        switch (mode) {
            case 1: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; break;
            case 2: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE; break;
            case 3: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; break;
            case 4: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT; break;
            default: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; break;
        }
        if (act.getRequestedOrientation() != req) {
            act.setRequestedOrientation(req);
        }
    }
    public void updateGameOverlay(Context ctx) {
        android.app.Activity act = (ctx instanceof android.app.Activity) ? (android.app.Activity) ctx : null;
        if (act == null) return;
        applyScreenOrientation(act);
        if (act instanceof com.winlator.cmod.XServerDisplayActivity) {
            com.winlator.cmod.widget.XServerView xsv = ((com.winlator.cmod.XServerDisplayActivity) act).getXServerView();
            if (xsv != null) this.targetRenderer = xsv.getRenderer();
        }
        FrameLayout root = act.findViewById(R.id.FLXServerDisplay);
        if (root == null) return;
        boolean show = prefs.getBoolean("wheel_overlay_show", false) && prefs.getBoolean("gyro_enabled", false);
        if (!show) {
            if (gameOverlayView != null) gameOverlayView.setVisibility(View.GONE);
            return;
        }
        if (gameOverlayView == null || gameOverlayView.getParent() != root) {
            if (gameOverlayView != null && gameOverlayView.getParent() instanceof ViewGroup) {
                ((ViewGroup) gameOverlayView.getParent()).removeView(gameOverlayView);
            }
            gameOverlayView = new com.winlator.cmod.widget.SteeringWheelOverlayView(act);
            gameOverlayView.setTesterMode(false);
            root.addView(gameOverlayView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (60 * act.getResources().getDisplayMetrics().density)));
        }
        applyStyleToOverlay(gameOverlayView);
        gameOverlayView.setVisibility(View.VISIBLE);
        boolean bottom = prefs.getBoolean("wheel_overlay_bottom", false);
        int marginPct = prefs.getInt("wheel_overlay_margin", 0);
        root.post(() -> {
            if (gameOverlayView == null || root.getHeight() <= 0) return;
            float maxOffset = root.getHeight() * 0.5f;
            float offsetPx = maxOffset * (marginPct / 50f);
            if (bottom) {
                gameOverlayView.setTranslationY(root.getHeight() - gameOverlayView.getHeight() - offsetPx);
            } else {
                gameOverlayView.setTranslationY(offsetPx);
            }
            gameOverlayView.setTranslationX(0f);
        });
    }
    private void showPreviewOverlay(Context ctx) {
        android.app.Activity act = (ctx instanceof android.app.Activity) ? (android.app.Activity) ctx : null;
        if (act == null || windowManager == null) return;
        boolean bottom = prefs.getBoolean("wheel_overlay_bottom", false);
        int marginPct = prefs.getInt("wheel_overlay_margin", 0);
        int h = act.getResources().getDisplayMetrics().heightPixels;
        int viewH = (int) (60 * act.getResources().getDisplayMetrics().density);
        float maxOffset = h * 0.5f;
        int offsetPx = Math.round(maxOffset * (marginPct / 50f));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                viewH,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.token = act.getWindow().getDecorView().getWindowToken();
        lp.gravity = bottom ? (Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) : (Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.y = offsetPx;
        com.winlator.cmod.widget.SteeringWheelOverlayView pv;
        if (previewOverlayView instanceof com.winlator.cmod.widget.SteeringWheelOverlayView) {
            pv = (com.winlator.cmod.widget.SteeringWheelOverlayView) previewOverlayView;
            applyStyleToOverlay(pv);
            try { windowManager.updateViewLayout(pv, lp); } catch (Throwable ignored) {}
        } else {
            pv = new com.winlator.cmod.widget.SteeringWheelOverlayView(act);
            pv.setTesterMode(false);
            applyStyleToOverlay(pv);
            previewOverlayView = pv;
            try { windowManager.addView(pv, lp); } catch (Throwable ignored) {}
        }
        previewHandler.removeCallbacks(hidePreviewRunnable);
        previewHandler.postDelayed(hidePreviewRunnable, 1800);
    }
    private void hidePreviewOverlay() {
        previewHandler.removeCallbacks(hidePreviewRunnable);
        if (previewOverlayView != null && windowManager != null) {
            try { windowManager.removeViewImmediate(previewOverlayView); } catch (Throwable ignored) {}
            previewOverlayView = null;
        }
    }
    private void attachNumberPicker(Context ctx, TextView label, SeekBar sb, int minVal, int maxVal, String suffix, boolean isFloatScale, Runnable onApplied) {
        label.setOnClickListener(view -> {
            EditText input = new EditText(ctx);
            input.setInputType(InputType.TYPE_CLASS_NUMBER);
            input.setText(String.valueOf(sb.getProgress() + minVal));
            input.selectAll();
            new AlertDialog.Builder(ctx)
                    .setTitle("Ввод значения (" + minVal + " .. " + (maxVal + minVal) + suffix + ")")
                    .setView(input)
                    .setPositiveButton("OK", (d, w) -> {
                        try {
                            int val = Integer.parseInt(input.getText().toString().trim());
                            val = Math.max(minVal, Math.min(maxVal + minVal, val));
                            sb.setProgress(val - minVal);
                            if (isFloatScale) {
                                label.setText(String.format(java.util.Locale.US, "%.1fx", val / 100f));
                            } else {
                                label.setText(val + suffix);
                            }
                            onApplied.run();
                        } catch (NumberFormatException ignored) {}
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
    }

    public void showContentDialog(Context ctx, @Nullable ContentDialog toClose) {
        if (toClose != null) toClose.dismiss();
        if (ctx instanceof com.winlator.cmod.XServerDisplayActivity) {
            com.winlator.cmod.widget.XServerView xsv = ((com.winlator.cmod.XServerDisplayActivity) ctx).getXServerView();
            if (xsv != null) this.targetRenderer = xsv.getRenderer();
        }

        ContentDialog cd = new ContentDialog(ctx, 0);
        cd.setTitle(R.string.gyro_settings);

        boolean dark = PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean("dark_mode", false);
        ContextThemeWrapper wrap = new ContextThemeWrapper(cd.getContext(), dark ? R.style.ContentDialog : R.style.AppTheme);

        if (dark) {
            View root = cd.getContentView();
            if (root instanceof ViewGroup) setTextColorForDialog((ViewGroup) root, 0xFFFFFFFF);
        }

        FrameLayout frame = cd.getContentView().findViewById(R.id.FrameLayout);
        frame.setVisibility(View.VISIBLE);
        View v = LayoutInflater.from(wrap).inflate(R.layout.motion_controls_dialog, frame, false);
        frame.addView(v);

        liveTesterView = v.findViewById(R.id.sensorLiveTester);
        if (liveTesterView != null) liveTesterView.setTesterMode(true);

        CheckBox cbEnabled = v.findViewById(R.id.cbGyroEnabled);
        RadioGroup rgTarget = v.findViewById(R.id.rgGyroTarget);
        RadioGroup rgSensorTypeMode = v.findViewById(R.id.rgSensorTypeMode);
        android.widget.Button btnCalibrateCenter = v.findViewById(R.id.btnCalibrateCenter);
        android.widget.Button btnResetCenter = v.findViewById(R.id.btnResetCenter);
        CheckBox cbAlwaysActive = v.findViewById(R.id.cbAlwaysActiveSensor);
        CheckBox cbHorizonLock = v.findViewById(R.id.cbHorizonLock);
        CheckBox cbAmbilight = v.findViewById(R.id.cbAmbilight);

        SeekBar sbHorizonSens = v.findViewById(R.id.sbHorizonSens);
        TextView tvHorizonSens = v.findViewById(R.id.tvHorizonSens);
        SeekBar sbBoost = v.findViewById(R.id.sbGyroBoost);
        TextView tvBoost = v.findViewById(R.id.tvGyroBoost);
        SeekBar sbDamping = v.findViewById(R.id.sbGyroDamping);
        TextView tvDamping = v.findViewById(R.id.tvGyroDamping);

        RadioGroup rgWheelTurns = v.findViewById(R.id.rgWheelTurns);
        RadioGroup rgScale = v.findViewById(R.id.rgSensorScale);
        RadioGroup rgScreenOrient = v.findViewById(R.id.rgScreenOrientation);

        CheckBox cbFlightYaw = v.findViewById(R.id.cbFlightGyroYaw);
        CheckBox cbFlightPitch = v.findViewById(R.id.cbFlightGyroPitch);
        CheckBox cbFlightTrigger = v.findViewById(R.id.cbFlightGyroTrigger);

        CheckBox cbShowOverlay = v.findViewById(R.id.cbShowWheelOverlay);
        RadioGroup rgOverlayEdge = v.findViewById(R.id.rgOverlayEdge);
        SeekBar sbOverlayMargin = v.findViewById(R.id.sbOverlayMargin);
        TextView tvOverlayMargin = v.findViewById(R.id.tvOverlayMargin);

        RadioGroup rgArrowColor1 = v.findViewById(R.id.rgArrowColor1);
        RadioGroup rgArrowColor2 = v.findViewById(R.id.rgArrowColor2);
        SeekBar sbArrowSize = v.findViewById(R.id.sbArrowSize);
        TextView tvArrowSize = v.findViewById(R.id.tvArrowSize);

        RadioGroup rgTrackColor1 = v.findViewById(R.id.rgTrackColor1);
        RadioGroup rgTrackColor2 = v.findViewById(R.id.rgTrackColor2);
        SeekBar sbTrackWidth = v.findViewById(R.id.sbTrackWidth);
        TextView tvTrackWidth = v.findViewById(R.id.tvTrackWidth);
        SeekBar sbTicksSize = v.findViewById(R.id.sbTicksSize);
        TextView tvTicksSize = v.findViewById(R.id.tvTicksSize);

        SeekBar sbOverlayAlpha = v.findViewById(R.id.sbOverlayAlpha);
        TextView tvOverlayAlpha = v.findViewById(R.id.tvOverlayAlpha);

        SeekBar sbXSens = v.findViewById(R.id.sbGyroXSensitivity);
        SeekBar sbYSens = v.findViewById(R.id.sbGyroYSensitivity);
        SeekBar sbCurve = v.findViewById(R.id.sbGyroCurve);
        SeekBar sbSmooth = v.findViewById(R.id.sbGyroSmoothing);
        SeekBar sbDead = v.findViewById(R.id.sbGyroDeadzone);

        TextView tvXSens = v.findViewById(R.id.tvGyroXSensitivity);
        TextView tvYSens = v.findViewById(R.id.tvGyroYSensitivity);
        TextView tvCurve = v.findViewById(R.id.tvGyroCurve);
        TextView tvSmooth = v.findViewById(R.id.tvGyroSmoothing);
        TextView tvDead = v.findViewById(R.id.tvGyroDeadzone);

        CheckBox cbInvX = v.findViewById(R.id.cbInvertGyroX);
        CheckBox cbInvY = v.findViewById(R.id.cbInvertGyroY);
        Spinner spActivator = v.findViewById(R.id.spGyroTriggerButton);
        Spinner spCalibBtn = v.findViewById(R.id.spCalibButton);
        Spinner spResetBtn = v.findViewById(R.id.spResetButton);
        RadioGroup rgMode = v.findViewById(R.id.rgGyroMode);
        View rbHold = v.findViewById(R.id.rbHoldMode);
        View rbToggle = v.findViewById(R.id.rbToggleMode);

        boolean enabled = prefs.getBoolean("gyro_enabled", false);
        boolean toLeft = prefs.getBoolean("gyro_to_left_stick", true);
        int savedSensorMode = prefs.getInt("sensor_control_mode", MODE_STEERING_WHEEL);
        boolean savedAlwaysActive = prefs.getBoolean("sensor_always_active", true);
        float savedScale = prefs.getFloat("sensor_scale", 1.0f);

        cbEnabled.setChecked(enabled);
        rgTarget.check(toLeft ? R.id.rbTargetLeft : R.id.rbTargetRight);
        if (savedSensorMode == MODE_STEERING_WHEEL) rgSensorTypeMode.check(R.id.rbSensorWheel);
        else if (savedSensorMode == MODE_FLIGHT_3AXIS) rgSensorTypeMode.check(R.id.rbSensorFlight);
        else rgSensorTypeMode.check(R.id.rbSensorGyro);

        cbAlwaysActive.setChecked(savedAlwaysActive);
        cbHorizonLock.setChecked(prefs.getBoolean("wheel_horizon_lock", false));
        cbAmbilight.setChecked(prefs.getBoolean("wheel_ambilight", false));

        int savedHSens = Math.round(prefs.getFloat("wheel_horizon_sens", 1.0f) * 100f);
        sbHorizonSens.setProgress(savedHSens);
        tvHorizonSens.setText(savedHSens + "%");

        int savedBoost = Math.round(prefs.getFloat("wheel_gyro_boost", 0.40f) * 100f);
        sbBoost.setProgress(savedBoost);
        tvBoost.setText(savedBoost + "%");

        int savedDamping = Math.round(prefs.getFloat("wheel_gyro_damping", 0.30f) * 100f);
        sbDamping.setProgress(savedDamping);
        tvDamping.setText(savedDamping + "%");

        int savedTurns = prefs.getInt("wheel_turns_mode", 0);
        rgWheelTurns.check(savedTurns == 1 ? R.id.rbTurns25 : (savedTurns == 2 ? R.id.rbTurns35 : (savedTurns == 3 ? R.id.rbTurns45 : R.id.rbTurnsWrc)));

        int savedOrient = prefs.getInt("wheel_screen_orientation", 0);
        rgScreenOrient.check(savedOrient == 1 ? R.id.rbOrientLand : (savedOrient == 2 ? R.id.rbOrientRevLand : (savedOrient == 3 ? R.id.rbOrientPort : (savedOrient == 4 ? R.id.rbOrientRevPort : R.id.rbOrientAuto))));

        if (savedScale < 0.7f) rgScale.check(R.id.rbScale05);
        else if (savedScale > 1.5f) rgScale.check(R.id.rbScale20);
        else rgScale.check(R.id.rbScale10);

        cbFlightYaw.setChecked(prefs.getBoolean("flight_gyro_yaw", false));
        cbFlightPitch.setChecked(prefs.getBoolean("flight_gyro_pitch", false));
        cbFlightTrigger.setChecked(prefs.getBoolean("flight_gyro_trigger", true));

        cbShowOverlay.setChecked(prefs.getBoolean("wheel_overlay_show", false));
        rgOverlayEdge.check(prefs.getBoolean("wheel_overlay_bottom", false) ? R.id.rbEdgeBottom : R.id.rbEdgeTop);
        sbOverlayMargin.setProgress(prefs.getInt("wheel_overlay_margin", 0));
        tvOverlayMargin.setText(sbOverlayMargin.getProgress() + "%");

        int[] arrowRbs = {R.id.rbArrowRed, R.id.rbArrowGreen, R.id.rbArrowBlue, R.id.rbArrowCyan,
                R.id.rbArrowYellow, R.id.rbArrowOrange, R.id.rbArrowMagenta, R.id.rbArrowWhite};
        int acSaved = Math.max(0, Math.min(7, prefs.getInt("wheel_overlay_arrow_color", 0)));
        if (acSaved < 4) rgArrowColor1.check(arrowRbs[acSaved]);
        else rgArrowColor2.check(arrowRbs[acSaved]);

        sbArrowSize.setProgress(prefs.getInt("wheel_overlay_arrow_size", 100));
        tvArrowSize.setText(sbArrowSize.getProgress() + "%");

        int[] trackRbs = {R.id.rbTrackWhite, R.id.rbTrackBlack, R.id.rbTrackCyan, R.id.rbTrackYellow,
                R.id.rbTrackRed, R.id.rbTrackGreen, R.id.rbTrackOrange, R.id.rbTrackBlue};
        int tcSaved = Math.max(0, Math.min(7, prefs.getInt("wheel_overlay_track_color", 0)));
        if (tcSaved < 4) rgTrackColor1.check(trackRbs[tcSaved]);
        else rgTrackColor2.check(trackRbs[tcSaved]);

        sbTrackWidth.setProgress(prefs.getInt("wheel_overlay_track_width", 100));
        tvTrackWidth.setText(sbTrackWidth.getProgress() + "%");
        sbTicksSize.setProgress(prefs.getInt("wheel_overlay_ticks_size", 100));
        tvTicksSize.setText(sbTicksSize.getProgress() + "%");
        sbOverlayAlpha.setProgress(prefs.getInt("wheel_overlay_alpha", 80));
        tvOverlayAlpha.setText(sbOverlayAlpha.getProgress() + "%");
        sbXSens.setProgress(Math.round(prefs.getFloat("gyro_x_sensitivity", 1.0f) * 100f));
        sbYSens.setProgress(Math.round(prefs.getFloat("gyro_y_sensitivity", 1.0f) * 100f));
        sbCurve.setProgress(Math.round((prefs.getFloat("sensor_curve", 1.0f) - 1.0f) * 100f));
        sbSmooth.setProgress(Math.round(prefs.getFloat("gyro_smoothing", 0.0f) * 100f));
        sbDead.setProgress(Math.round(prefs.getFloat("gyro_deadzone", 0.05f) * 100f));
        tvXSens.setText(sbXSens.getProgress() + "%");
        tvYSens.setText(sbYSens.getProgress() + "%");
        tvCurve.setText(String.format(java.util.Locale.US, "%.1fx", 1.0f + sbCurve.getProgress() / 100f));
        tvSmooth.setText(sbSmooth.getProgress() + "%");
        tvDead.setText(sbDead.getProgress() + "%");
        cbInvX.setChecked(prefs.getBoolean("invert_gyro_x", false));
        cbInvY.setChecked(prefs.getBoolean("invert_gyro_y", false));
        int savedKey = prefs.getInt("gyro_trigger_button", KeyEvent.KEYCODE_BUTTON_L1);
        ArrayAdapter<MotionControlsUiUtils.KeyEntry> adapter = MotionControlsUiUtils.buildKeycodeAdapter(ctx, wrap, dark);
        spActivator.setAdapter(adapter);
        MotionControlsUiUtils.selectKeycodeInSpinner(ctx, spActivator, savedKey);
        ArrayAdapter<MotionControlsUiUtils.KeyEntry> bindAdapter = MotionControlsUiUtils.buildBindableKeycodeAdapter(ctx, wrap, dark);
        spCalibBtn.setAdapter(bindAdapter);
        spResetBtn.setAdapter(bindAdapter);
        MotionControlsUiUtils.selectBindKeycodeInSpinner(ctx, spCalibBtn, prefs.getInt("wheel_calib_button", 0));
        MotionControlsUiUtils.selectBindKeycodeInSpinner(ctx, spResetBtn, prefs.getInt("wheel_reset_button", 0));
        rgMode.check(prefs.getInt("gyro_mode", 0) == 0 ? R.id.rbHoldMode : R.id.rbToggleMode);
// Блокируем кнопку активатора и Hold/Toggle, если включён Always On
        Runnable updateActivatorUiState = () -> {
            boolean manualTrigger = !cbAlwaysActive.isChecked();
            spActivator.setEnabled(manualTrigger);
            spActivator.setAlpha(manualTrigger ? 1.0f : 0.45f);
            rbHold.setEnabled(manualTrigger);
            rbToggle.setEnabled(manualTrigger);
            rgMode.setAlpha(manualTrigger ? 1.0f : 0.45f);
        };
        updateActivatorUiState.run();
        btnCalibrateCenter.setOnClickListener(view -> {
            zeroRollOffset = lastRawRoll;
            zeroPitchOffset = lastRawPitch;
            fullTurnsCount = 0;
            hasPrevWheelAngle = false;
            prefs.edit().putFloat("sensor_zero_roll", zeroRollOffset).putFloat("sensor_zero_pitch", zeroPitchOffset).apply();
            Toast.makeText(ctx, "Центр откалиброван (0°)!", Toast.LENGTH_SHORT).show();
        });
        btnResetCenter.setOnClickListener(btn -> {
            zeroRollOffset = 0f;
            zeroPitchOffset = 0f;
            fullTurnsCount = 0;
            hasPrevWheelAngle = false;
            prefs.edit().putFloat("sensor_zero_roll", 0f).putFloat("sensor_zero_pitch", 0f).apply();
            Toast.makeText(ctx, "Калибровка сброшена в 0°!", Toast.LENGTH_SHORT).show();
        });
        final int[] selectedArrowCol = {acSaved};
        final int[] selectedTrackCol = {tcSaved};
        final boolean[] updatingGroups = {false};
        java.util.function.Consumer<Boolean> pushAll = (showPreview) -> {
            int cType = rgSensorTypeMode.getCheckedRadioButtonId();
            int newMode = (cType == R.id.rbSensorWheel) ? MODE_STEERING_WHEEL : (cType == R.id.rbSensorFlight ? MODE_FLIGHT_3AXIS : MODE_GYRO_FPS);
            boolean modeChanged = (newMode != sensorControlMode);
            sensorControlMode = newMode;
            int sId = rgScale.getCheckedRadioButtonId();
            sensorScale = (sId == R.id.rbScale05) ? 0.5f : (sId == R.id.rbScale20) ? 2.0f : 1.0f;
            curvePower = 1.0f + sbCurve.getProgress() / 100f;
            alwaysActive = cbAlwaysActive.isChecked();
            updateActivatorUiState.run();
            horizonLock = cbHorizonLock.isChecked();
            ambilightEnabled = cbAmbilight.isChecked();
            horizonSens = sbHorizonSens.getProgress() / 100f;
            gyroBoost = sbBoost.getProgress() / 100f;
            gyroDamping = sbDamping.getProgress() / 100f;
            calibKeyCode = MotionControlsUiUtils.getSelectedBindKeycodeFromSpinner(ctx, spCalibBtn);
            resetKeyCode = MotionControlsUiUtils.getSelectedBindKeycodeFromSpinner(ctx, spResetBtn);
            int tId = rgWheelTurns.getCheckedRadioButtonId();
            int newTurnsMode = (tId == R.id.rbTurns25) ? 1 : (tId == R.id.rbTurns35) ? 2 : (tId == R.id.rbTurns45) ? 3 : 0;
            if (newTurnsMode != wheelTurnsMode) {
                wheelTurnsMode = newTurnsMode;
                fullTurnsCount = 0;
                hasPrevWheelAngle = false;
            }
            if (targetRenderer != null) {
                if (!horizonLock || sensorControlMode != MODE_STEERING_WHEEL) {
                    targetRenderer.setHorizonRotation(0f, ambilightEnabled);
                }
            }
            flightGyroYaw = cbFlightYaw.isChecked();
            flightGyroPitch = cbFlightPitch.isChecked();
            flightGyroOnTrigger = cbFlightTrigger.isChecked();
            boolean en = cbEnabled.isChecked();
            prefs.edit()
                    .putBoolean("gyro_enabled", en)
                    .putBoolean("gyro_to_left_stick", rgTarget.getCheckedRadioButtonId() == R.id.rbTargetLeft)
                    .putInt("sensor_control_mode", sensorControlMode)
                    .putBoolean("sensor_always_active", alwaysActive)
                    .putBoolean("wheel_horizon_lock", horizonLock)
                    .putBoolean("wheel_ambilight", ambilightEnabled)
                    .putFloat("wheel_horizon_sens", horizonSens)
                    .putFloat("wheel_gyro_boost", gyroBoost)
                    .putFloat("wheel_gyro_damping", gyroDamping)
                    .putInt("wheel_calib_button", calibKeyCode)
                    .putInt("wheel_reset_button", resetKeyCode)
                    .putInt("wheel_turns_mode", wheelTurnsMode)
                    .putInt("wheel_screen_orientation", rgScreenOrient.getCheckedRadioButtonId() == R.id.rbOrientLand ? 1 : (rgScreenOrient.getCheckedRadioButtonId() == R.id.rbOrientRevLand ? 2 : (rgScreenOrient.getCheckedRadioButtonId() == R.id.rbOrientPort ? 3 : (rgScreenOrient.getCheckedRadioButtonId() == R.id.rbOrientRevPort ? 4 : 0))))
                    .putFloat("sensor_scale", sensorScale)
                    .putFloat("sensor_curve", curvePower)
                    .putBoolean("flight_gyro_yaw", flightGyroYaw)
                    .putBoolean("flight_gyro_pitch", flightGyroPitch)
                    .putBoolean("flight_gyro_trigger", flightGyroOnTrigger)
                    .putBoolean("wheel_overlay_show", cbShowOverlay.isChecked())
                    .putBoolean("wheel_overlay_bottom", rgOverlayEdge.getCheckedRadioButtonId() == R.id.rbEdgeBottom)
                    .putInt("wheel_overlay_margin", sbOverlayMargin.getProgress())
                    .putInt("wheel_overlay_arrow_color", selectedArrowCol[0])
                    .putInt("wheel_overlay_arrow_size", sbArrowSize.getProgress())
                    .putInt("wheel_overlay_track_color", selectedTrackCol[0])
                    .putInt("wheel_overlay_track_width", sbTrackWidth.getProgress())
                    .putInt("wheel_overlay_ticks_size", sbTicksSize.getProgress())
                    .putInt("wheel_overlay_alpha", sbOverlayAlpha.getProgress())
                    .putFloat("gyro_x_sensitivity", sbXSens.getProgress() / 100f)
                    .putFloat("gyro_y_sensitivity", sbYSens.getProgress() / 100f)
                    .putFloat("gyro_smoothing", sbSmooth.getProgress() / 100f)
                    .putFloat("gyro_deadzone", sbDead.getProgress() / 100f)
                    .putBoolean("invert_gyro_x", cbInvX.isChecked())
                    .putBoolean("invert_gyro_y", cbInvY.isChecked())
                    .putInt("gyro_trigger_button", MotionControlsUiUtils.getSelectedKeycodeFromSpinner(ctx, spActivator))
                    .putInt("gyro_mode", rgMode.getCheckedRadioButtonId() == R.id.rbHoldMode ? 0 : 1)
                    .apply();
            updateGameOverlay(ctx);
            if (showPreview) showPreviewOverlay(ctx);
            if (winHandler == null) return;
            winHandler.setGyroToLeftStick(rgTarget.getCheckedRadioButtonId() == R.id.rbTargetLeft);
            winHandler.setGyroEnabled(en);
            winHandler.setGyroActive(en && alwaysActive);
            winHandler.setGyroSensitivityX(sbXSens.getProgress() / 100f);
            winHandler.setGyroSensitivityY(sbYSens.getProgress() / 100f);
            winHandler.setSmoothingFactor(sbSmooth.getProgress() / 100f);
            winHandler.setGyroDeadzone(sbDead.getProgress() / 100f);
            winHandler.setInvertGyroX(cbInvX.isChecked());
            winHandler.setInvertGyroY(cbInvY.isChecked());
            winHandler.setGyroTriggerButton(MotionControlsUiUtils.getSelectedKeycodeFromSpinner(ctx, spActivator));
            winHandler.setGyroToggleMode(rgMode.getCheckedRadioButtonId() == R.id.rbToggleMode);
            if (!en) {
                unregister();
            } else if (!registered || modeChanged) {
                unregister();
                register();
            }
        };
// Ввод точных чисел по нажатию на цифры справа от любого ползунка
        attachNumberPicker(ctx, tvXSens, sbXSens, 0, 300, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvYSens, sbYSens, 0, 300, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvHorizonSens, sbHorizonSens, 0, 200, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvBoost, sbBoost, 0, 200, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvDamping, sbDamping, 0, 150, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvCurve, sbCurve, 100, 200, "x", true, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvSmooth, sbSmooth, 0, 100, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvDead, sbDead, 0, 100, "%", false, () -> pushAll.accept(false));
        attachNumberPicker(ctx, tvOverlayMargin, sbOverlayMargin, 0, 50, "%", false, () -> pushAll.accept(true));
        attachNumberPicker(ctx, tvArrowSize, sbArrowSize, 0, 250, "%", false, () -> pushAll.accept(true));
        attachNumberPicker(ctx, tvTrackWidth, sbTrackWidth, 0, 220, "%", false, () -> pushAll.accept(true));
        attachNumberPicker(ctx, tvTicksSize, sbTicksSize, 0, 300, "%", false, () -> pushAll.accept(true));
        attachNumberPicker(ctx, tvOverlayAlpha, sbOverlayAlpha, 0, 100, "%", false, () -> pushAll.accept(true));
        rgArrowColor1.setOnCheckedChangeListener((g, id) -> {
            if (updatingGroups[0] || id == -1) return;
            updatingGroups[0] = true; rgArrowColor2.clearCheck(); updatingGroups[0] = false;
            for (int i = 0; i < 4; i++) if (arrowRbs[i] == id) selectedArrowCol[0] = i;
            pushAll.accept(true);
        });
        rgArrowColor2.setOnCheckedChangeListener((g, id) -> {
            if (updatingGroups[0] || id == -1) return;
            updatingGroups[0] = true; rgArrowColor1.clearCheck(); updatingGroups[0] = false;
            for (int i = 4; i < 8; i++) if (arrowRbs[i] == id) selectedArrowCol[0] = i;
            pushAll.accept(true);
        });
        rgTrackColor1.setOnCheckedChangeListener((g, id) -> {
            if (updatingGroups[0] || id == -1) return;
            updatingGroups[0] = true; rgTrackColor2.clearCheck(); updatingGroups[0] = false;
            for (int i = 0; i < 4; i++) if (trackRbs[i] == id) selectedTrackCol[0] = i;
            pushAll.accept(true);
        });
        rgTrackColor2.setOnCheckedChangeListener((g, id) -> {
            if (updatingGroups[0] || id == -1) return;
            updatingGroups[0] = true; rgTrackColor1.clearCheck(); updatingGroups[0] = false;
            for (int i = 4; i < 8; i++) if (trackRbs[i] == id) selectedTrackCol[0] = i;
            pushAll.accept(true);
        });
        cbEnabled.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        rgTarget.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        rgSensorTypeMode.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        cbAlwaysActive.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbHorizonLock.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbAmbilight.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        sbHorizonSens.setOnSeekBarChangeListener(simple(p -> { tvHorizonSens.setText(p + "%"); pushAll.accept(false); }));
        sbBoost.setOnSeekBarChangeListener(simple(p -> { tvBoost.setText(p + "%"); pushAll.accept(false); }));
        sbDamping.setOnSeekBarChangeListener(simple(p -> { tvDamping.setText(p + "%"); pushAll.accept(false); }));
        rgWheelTurns.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        rgScale.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        rgScreenOrient.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        cbFlightYaw.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbFlightPitch.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbFlightTrigger.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbShowOverlay.setOnCheckedChangeListener((b, c) -> pushAll.accept(c));
        rgOverlayEdge.setOnCheckedChangeListener((g, id) -> pushAll.accept(true));
        sbOverlayMargin.setOnSeekBarChangeListener(simple(p -> { tvOverlayMargin.setText(p + "%"); pushAll.accept(true); }));
        sbArrowSize.setOnSeekBarChangeListener(simple(p -> { tvArrowSize.setText(p + "%"); pushAll.accept(true); }));
        sbTrackWidth.setOnSeekBarChangeListener(simple(p -> { tvTrackWidth.setText(p + "%"); pushAll.accept(true); }));
        sbTicksSize.setOnSeekBarChangeListener(simple(p -> { tvTicksSize.setText(p + "%"); pushAll.accept(true); }));
        sbOverlayAlpha.setOnSeekBarChangeListener(simple(p -> { tvOverlayAlpha.setText(p + "%"); pushAll.accept(true); }));
        sbXSens.setOnSeekBarChangeListener(simple(p -> { tvXSens.setText(p + "%"); pushAll.accept(false); }));
        sbYSens.setOnSeekBarChangeListener(simple(p -> { tvYSens.setText(p + "%"); pushAll.accept(false); }));
        sbCurve.setOnSeekBarChangeListener(simple(p -> { tvCurve.setText(String.format(java.util.Locale.US, "%.1fx", 1.0f + p / 100f)); pushAll.accept(false); }));
        sbSmooth.setOnSeekBarChangeListener(simple(p -> { tvSmooth.setText(p + "%"); pushAll.accept(false); }));
        sbDead.setOnSeekBarChangeListener(simple(p -> { tvDead.setText(p + "%"); pushAll.accept(false); }));
        cbInvX.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        cbInvY.setOnCheckedChangeListener((b, c) -> pushAll.accept(false));
        android.widget.AdapterView.OnItemSelectedListener itemSel = new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { pushAll.accept(false); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        };
        spActivator.setOnItemSelectedListener(itemSel);
        spCalibBtn.setOnItemSelectedListener(itemSel);
        spResetBtn.setOnItemSelectedListener(itemSel);
        rgMode.setOnCheckedChangeListener((g, id) -> pushAll.accept(false));
        cd.setOnDismissListener(d -> {
            liveTesterView = null;
            hidePreviewOverlay();
        });
        cd.setOnConfirmCallback(() -> {
            hidePreviewOverlay();
            pushAll.accept(false);
        });
        cd.show();
    }
    private void setTextColorForDialog(ViewGroup viewGroup, int color) {
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof ViewGroup) setTextColorForDialog((ViewGroup) child, color);
            else if (child instanceof TextView) ((TextView) child).setTextColor(color);
        }
    }
    private void applyPrefsToHandler(WinHandler h) {
        h.setGyroSensitivityX(prefs.getFloat("gyro_x_sensitivity", 1.0f));
        h.setGyroSensitivityY(prefs.getFloat("gyro_y_sensitivity", 1.0f));
        h.setSmoothingFactor(prefs.getFloat("gyro_smoothing", 0.0f));
        h.setInvertGyroX(prefs.getBoolean("invert_gyro_x", false));
        h.setInvertGyroY(prefs.getBoolean("invert_gyro_y", false));
        h.setGyroDeadzone(prefs.getFloat("gyro_deadzone", 0.05f));
    }
    private static SeekBar.OnSeekBarChangeListener simple(java.util.function.IntConsumer onChange) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) { onChange.accept(progress); }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
    }
    public static class MotionControlsUiUtils {
        public static final class KeyEntry {
            public final int code;
            public final String label;
            public KeyEntry(int code, String label) { this.code = code; this.label = label; }
            @Override public String toString() { return label; }
        }
        public static ArrayAdapter buildKeycodeAdapter(Context appCtx, Context themedCtx, boolean dark) {
            int[] codes = KeycodeArrays.loadButtonKeycodes(appCtx);
            List items = new java.util.ArrayList<>(codes.length);
            for (int c : codes) items.add(new KeyEntry(c, prettyLabelFor(c)));
            return createStyledAdapter(appCtx, themedCtx, dark, items);
        }
        public static ArrayAdapter buildBindableKeycodeAdapter(Context appCtx, Context themedCtx, boolean dark) {
            int[] codes = KeycodeArrays.loadButtonKeycodes(appCtx);
            List items = new java.util.ArrayList<>(codes.length + 1);
            items.add(new KeyEntry(0, "None (Выкл)"));
            for (int c : codes) items.add(new KeyEntry(c, prettyLabelFor(c)));
            return createStyledAdapter(appCtx, themedCtx, dark, items);
        }
        private static ArrayAdapter createStyledAdapter(Context appCtx, Context themedCtx, boolean dark, List items) {
            final int collapsedColor = ContextCompat.getColor(appCtx, dark ? android.R.color.white : android.R.color.black);
            final int dropdownColor = ContextCompat.getColor(appCtx, android.R.color.black);
            ArrayAdapter ad = new ArrayAdapter(themedCtx, android.R.layout.simple_spinner_item, items) {
                @NonNull @Override
                public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                    View v = super.getView(position, convertView, parent);
                    TextView tv = (v instanceof TextView) ? (TextView) v : v.findViewById(android.R.id.text1);
                    if (tv != null) tv.setTextColor(collapsedColor);
                    return v;
                }
                @Override
                public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
                    View v = super.getDropDownView(position, convertView, parent);
                    TextView tv = (v instanceof TextView) ? (TextView) v : v.findViewById(android.R.id.text1);
                    if (tv != null) tv.setTextColor(dropdownColor);
                    return v;
                }
            };
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            return ad;
        }
        public static void selectKeycodeInSpinner(Context ctx, Spinner spinner, int keycode) {
            int[] keycodes = KeycodeArrays.loadButtonKeycodes(ctx);
            int idx = 0;
            for (int i = 0; i < keycodes.length; i++) {
                if (keycodes[i] == keycode) { idx = i; break; }
            }
            spinner.setSelection(idx);
        }
        public static int getSelectedKeycodeFromSpinner(Context ctx, Spinner spinner) {
            int[] keycodes = KeycodeArrays.loadButtonKeycodes(ctx);
            int pos = spinner.getSelectedItemPosition();
            return (pos >= 0 && pos < keycodes.length) ? keycodes[pos] : keycodes[0];
        }
        public static void selectBindKeycodeInSpinner(Context ctx, Spinner spinner, int keycode) {
            if (keycode == 0) { spinner.setSelection(0); return; }
            int[] keycodes = KeycodeArrays.loadButtonKeycodes(ctx);
            int idx = 0;
            for (int i = 0; i < keycodes.length; i++) {
                if (keycodes[i] == keycode) { idx = i + 1; break; }
            }
            spinner.setSelection(idx);
        }
        public static int getSelectedBindKeycodeFromSpinner(Context ctx, Spinner spinner) {
            int pos = spinner.getSelectedItemPosition();
            if (pos <= 0) return 0;
            int[] keycodes = KeycodeArrays.loadButtonKeycodes(ctx);
            return (pos - 1 < keycodes.length) ? keycodes[pos - 1] : 0;
        }
        private static String prettyLabelFor(int keycode) {
            String raw = android.view.KeyEvent.keyCodeToString(keycode);
            if (raw == null) return "Key " + keycode;
            raw = raw.replace("KEYCODE_BUTTON_", "").replace("KEYCODE_", "");
            switch (keycode) {
                case KeyEvent.KEYCODE_BUTTON_L1: return "L1";
                case KeyEvent.KEYCODE_BUTTON_R1: return "R1";
                case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
                case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
                case KeyEvent.KEYCODE_BUTTON_START: return "Start";
                case KeyEvent.KEYCODE_BUTTON_SELECT: return "Select";
                case KeyEvent.KEYCODE_BUTTON_THUMBL: return "L3";
                case KeyEvent.KEYCODE_BUTTON_THUMBR: return "R3";
            }
            return raw.replace('_', ' ');
        }
    }
}
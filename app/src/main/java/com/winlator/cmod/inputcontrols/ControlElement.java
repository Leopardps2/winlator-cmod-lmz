package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.core.graphics.ColorUtils;

import com.winlator.cmod.core.CubicBezierInterpolator;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ControlElement {
    public static final float STICK_DEAD_ZONE = 0.15f;
    public static final float DPAD_DEAD_ZONE = 0.3f;
    public static final float STICK_SENSITIVITY = 3.0f;
    public static final float TRACKPAD_MIN_SPEED = 0.8f;
    public static final float TRACKPAD_MAX_SPEED = 20.0f;
    public static final byte TRACKPAD_ACCELERATION_THRESHOLD = 4;
    public static final short BUTTON_MIN_TIME_TO_KEEP_PRESSED = 300;

    public static class DependencyLink {
        public int targetIndex;
        public int mode;

        public DependencyLink(int targetIndex, int mode) {
            this.targetIndex = targetIndex;
            this.mode = mode;
        }
    }

    public enum Type {
        BUTTON, D_PAD, RANGE_BUTTON, STICK, TRACKPAD,
        RAMP_BUTTON, TOUCH_STRIP, SLIDER_AXIS, ROTARY_DRUM,
        GEAR_DRUM, RATCHET_WHEEL;

        public static String[] names() {
            Type[] types = values();
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = types[i].name().replace("_", "-");
            return names;
        }
    }

    public enum Shape {
        CIRCLE, RECT, ROUND_RECT, SQUARE;

        public static String[] names() {
            Shape[] shapes = values();
            String[] names = new String[shapes.length];
            for (int i = 0; i < shapes.length; i++) names[i] = shapes[i].name().replace("_", " ");
            return names;
        }
    }

    public enum Range {
        FROM_A_TO_Z(26), FROM_0_TO_9(10), FROM_F1_TO_F12(12), FROM_NP0_TO_NP9(10);
        public final byte max;

        Range(int max) {
            this.max = (byte) max;
        }

        public static String[] names() {
            Range[] ranges = values();
            String[] names = new String[ranges.length];
            for (int i = 0; i < ranges.length; i++) names[i] = ranges[i].name().replace("_", " ");
            return names;
        }
    }

    private final InputControlsView inputControlsView;
    private Type type = Type.BUTTON;
    private Shape shape = Shape.CIRCLE;
    private Binding[] bindings = {Binding.NONE, Binding.NONE, Binding.NONE, Binding.NONE, Binding.NONE};
    private float scale = 1.0f;
    private float scaleX = 1.0f;
    private float scaleY = 1.0f;
    private short x;
    private short y;
    private boolean selected = false;
    private boolean toggleSwitch = false;
    private int currentPointerId = -1;
    private final Rect boundingBox = new Rect();
    private boolean[] states = new boolean[5];
    private boolean boundingBoxNeedsUpdate = true;
    private String text = "";
    private byte iconId;
    private Range range;
    private byte orientation;
    private PointF currentPosition;
    private RangeScroller scroller;
    private CubicBezierInterpolator interpolator;
    private Object touchTime;
    private final PointF touchDownOrigin = new PointF();

    private float rotationAngle = 0f;
    private boolean axisBipolar = false;
    private boolean holdValue = false;
    private boolean doubleTapReset = false;
    private float targetForce = 1.0f;
    private int riseTimeMs = 400;
    private int decayTimeMs = 400;
    private int colorMode = 1;
    private int depTargetIndex = -1;
    private int depMode = 0;
    private final List<DependencyLink> dependencies = new ArrayList<>();
    private boolean depsExplicitlyCleared = false;
    private int depSmoothingMs = 0;
    private boolean depSmoothAxis = false;

    private float drumWaist = 0f;
    private float cornerRadius = 0.8f;
    private float stripDeadzone = 0.12f;
    private float stripCenterDeadzone = 0.08f;

    private int lampOffColor = Color.rgb(60, 45, 30);
    private int lampOnColor = Color.rgb(255, 175, 55);
    private int lampOffAlpha = 45;
    private int lampOnAlpha = 220;
    private float lampIntensity = 1.0f;
    private boolean incandescentEffect = true;
    private boolean lampBlinkAtMax = false;
    private int lampBlinkMs = 250;

    private float gearTurns = 3.0f;
    private int numberPos = 0;
    private long lastDoubleTapMs = 0L;

    private int ratchetSteps = 8;
    private boolean ratchetSound = true;
    private boolean ratchetVibrate = true;
    private boolean ratchetShowSpring = true;
    private boolean ratchetSideGestures = false;
    private float ratchetSideZone = 0.45f;
    private float ratchetAngle = 0f;
    private float ratchetDeflection = 0f;
    private int ratchetLastStep = 0;
    private int activeSideDir = 0;

    private static ToneGenerator clickToneGen;

    private float axisValue = 0f;
    private float visualAxisValue = 0f;
    private long lastActivatedMs = 0L;
    private boolean temporaryMuted = false;
    private boolean rampTargetActive = false;
    private long lastRampStepMs = 0L;
    private long lastServoStepMs = 0L;
    private float drumSwipeStartPosX = 0f;
    private float drumSwipeStartPosY = 0f;
    private float drumSwipeStartVal = 0f;

    private float ratchetRawSteps = 0f;

    private final Runnable servoTicker = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.uptimeMillis();
            float dt = (lastServoStepMs > 0L) ? Math.min(100f, now - lastServoStepMs) : 16f;
            lastServoStepMs = now;

            if (depSmoothingMs <= 5) {
                visualAxisValue = axisValue;
            } else {
                float alpha = Mathf.clamp(dt / (float) depSmoothingMs, 0.02f, 1.0f);
                visualAxisValue += (axisValue - visualAxisValue) * alpha;
            }

            if (Math.abs(axisValue - visualAxisValue) <= 0.002f) {
                visualAxisValue = axisValue;
                lastServoStepMs = 0L;
                notifyBusChanged();
                inputControlsView.invalidate();
            } else {
                if (depSmoothAxis) notifyBusChanged();
                inputControlsView.invalidate();
                inputControlsView.postDelayed(this, 16);
            }
        }
    };

    private final Runnable ratchetSettleTicker = new Runnable() {
        @Override
        public void run() {
            if (type != Type.RATCHET_WHEEL || currentPointerId != -1) return;
            float targetStep = Math.round(ratchetRawSteps);
            float diff = targetStep - ratchetRawSteps;
            if (Math.abs(diff) <= 0.015f) {
                ratchetRawSteps = targetStep;
                updateRatchetPhysicsFromRaw(ratchetRawSteps, false);
                inputControlsView.invalidate();
            } else {
                ratchetRawSteps += diff * 0.35f;
                updateRatchetPhysicsFromRaw(ratchetRawSteps, false);
                inputControlsView.invalidate();
                inputControlsView.postDelayed(this, 16);
            }
        }
    };

    private void updateRatchetPhysicsFromRaw(float rawSteps, boolean allowClick) {
        int nearestNotch = Math.round(rawSteps);
        float u = rawSteps - nearestNotch; // -0.5 .. +0.5 симметрично от впадины к вершинам!
        float climb = Math.min(1.0f, Math.abs(u) * 2.0f); // 0 во впадине, 1 на вершине

        // Упругое проскальзывание в начале подъёма (0.55x) и ускорение при скатывании после вершины (1.45x)
        float warpedU = (u >= 0f)
                ? (float) Math.pow(u * 2f, 1.35) * 0.5f
                : -(float) Math.pow(-u * 2f, 1.35) * 0.5f;

        ratchetAngle = nearestNotch + warpedU;
        ratchetDeflection = u * 2.0f; // -1.0 .. +1.0 с сохранением знака и симметрии

        if (allowClick && nearestNotch != ratchetLastStep) {
            int diffSteps = nearestNotch - ratchetLastStep;
            ratchetLastStep = nearestNotch;
            triggerRatchetFeedback();
            Binding clickBind = (diffSteps > 0) ? getBindingAt(0) : getBindingAt(1);
            fireRatchetClickPulse(clickBind);
            inputControlsView.applyRatchetTrim(this, diffSteps);
        }
    }

    private final Runnable rampTicker = new Runnable() {
        @Override
        public void run() {
            if (type != Type.RAMP_BUTTON) return;
            long now = SystemClock.uptimeMillis();
            float dt = (lastRampStepMs > 0L) ? Math.min(100f, now - lastRampStepMs) : 16f;
            lastRampStepMs = now;

            float goal = rampTargetActive ? targetForce : 0f;
            boolean changed = false;
            if (axisValue < goal) {
                float step = (riseTimeMs <= 5) ? 1f : (targetForce * (dt / riseTimeMs));
                axisValue = Math.min(goal, axisValue + step);
                changed = true;
            } else if (axisValue > goal) {
                float step = (decayTimeMs <= 5) ? 1f : (targetForce * (dt / decayTimeMs));
                axisValue = Math.max(goal, axisValue - step);
                changed = true;
            }

            if (changed) {
                visualAxisValue = axisValue;
                notifyBusChanged();
                if (rampTargetActive) {
                    inputControlsView.applyElementDependency(ControlElement.this, true);
                }
                inputControlsView.invalidate();
            }

            if (Math.abs(axisValue - goal) > 0.001f || rampTargetActive) {
                inputControlsView.postDelayed(this, 16);
            } else {
                lastRampStepMs = 0L;
            }
        }
    };

    public ControlElement(InputControlsView inputControlsView) {
        this.inputControlsView = inputControlsView;
    }

    private void reset() {
        setBinding(Binding.NONE);
        scroller = null;
        axisValue = 0f;
        visualAxisValue = 0f;
        lastActivatedMs = 0L;
        ratchetAngle = 0f;
        ratchetDeflection = 0f;
        ratchetLastStep = 0;
        activeSideDir = 0;
        rampTargetActive = false;
        temporaryMuted = false;

        if (type == Type.D_PAD || type == Type.STICK) {
            bindings[0] = Binding.KEY_W;
            bindings[1] = Binding.KEY_D;
            bindings[2] = Binding.KEY_S;
            bindings[3] = Binding.KEY_A;
        } else if (type == Type.TRACKPAD) {
            bindings[0] = Binding.MOUSE_MOVE_UP;
            bindings[1] = Binding.MOUSE_MOVE_RIGHT;
            bindings[2] = Binding.MOUSE_MOVE_DOWN;
            bindings[3] = Binding.MOUSE_MOVE_LEFT;
        } else if (type == Type.RANGE_BUTTON) {
            scroller = new RangeScroller(inputControlsView, this);
        } else if (type == Type.RATCHET_WHEEL) {
            bindings[0] = Binding.MOUSE_SCROLL_UP;
            bindings[1] = Binding.MOUSE_SCROLL_DOWN;
            bindings[2] = Binding.MOUSE_MIDDLE_BUTTON;
            bindings[3] = Binding.NONE;
            bindings[4] = Binding.NONE;
            holdValue = true;
        } else if (isAnalogElement()) {
            bindings[0] = Binding.GAMEPAD_BUTTON_R2;
            bindings[1] = Binding.GAMEPAD_BUTTON_L2;
            if (type == Type.GEAR_DRUM) {
                holdValue = true;
            }
        }
        text = "";
        iconId = 0;
        range = null;
        boundingBoxNeedsUpdate = true;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
        reset();
    }

    public int getBindingCount() {
        return bindings.length;
    }

    public void setBindingCount(int bindingCount) {
        bindings = new Binding[bindingCount];
        setBinding(Binding.NONE);
        states = new boolean[bindingCount];
        boundingBoxNeedsUpdate = true;
    }

    public Shape getShape() {
        return shape;
    }

    public void setShape(Shape shape) {
        this.shape = shape;
        boundingBoxNeedsUpdate = true;
    }

    public Range getRange() {
        return range != null ? range : Range.FROM_A_TO_Z;
    }

    public void setRange(Range range) {
        this.range = range;
    }

    public byte getOrientation() {
        return orientation;
    }

    public void setOrientation(byte orientation) {
        this.orientation = orientation;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isToggleSwitch() {
        return toggleSwitch;
    }

    public void setToggleSwitch(boolean toggleSwitch) {
        this.toggleSwitch = toggleSwitch;
    }

    public float getRotationAngle() {
        return rotationAngle;
    }

    public void setRotationAngle(float rotationAngle) {
        this.rotationAngle = rotationAngle;
    }

    public boolean isAxisBipolar() {
        return axisBipolar;
    }

    public void setAxisBipolar(boolean axisBipolar) {
        this.axisBipolar = axisBipolar;
        axisValue = 0f;
        visualAxisValue = 0f;
    }

    public boolean isHoldValue() {
        return holdValue;
    }

    public void setHoldValue(boolean holdValue) {
        this.holdValue = holdValue;
    }

    public boolean isDoubleTapReset() {
        return doubleTapReset;
    }

    public void setDoubleTapReset(boolean doubleTapReset) {
        this.doubleTapReset = doubleTapReset;
    }

    public float getTargetForce() {
        return targetForce;
    }

    public void setTargetForce(float targetForce) {
        this.targetForce = Mathf.clamp(targetForce, 0.05f, 1.0f);
    }

    public int getRiseTimeMs() {
        return riseTimeMs;
    }

    public void setRiseTimeMs(int riseTimeMs) {
        this.riseTimeMs = Math.max(0, riseTimeMs);
    }

    public int getDecayTimeMs() {
        return decayTimeMs;
    }

    public void setDecayTimeMs(int decayTimeMs) {
        this.decayTimeMs = Math.max(0, decayTimeMs);
    }

    public int getColorMode() {
        return colorMode;
    }

    public void setColorMode(int colorMode) {
        this.colorMode = colorMode;
    }

    public int getDepTargetIndex() {
        return depTargetIndex;
    }

    public void setDepTargetIndex(int depTargetIndex) {
        this.depTargetIndex = depTargetIndex;
    }

    public int getDepMode() {
        return depMode;
    }

    public void setDepMode(int depMode) {
        this.depMode = depMode;
    }

    public List<DependencyLink> getDependencies() {
        if (!depsExplicitlyCleared && dependencies.isEmpty() && depMode > 0 && depTargetIndex >= 0) {
            dependencies.add(new DependencyLink(depTargetIndex, depMode));
        }
        return dependencies;
    }

    public void addDependency(int targetIndex, int mode) {
        depsExplicitlyCleared = false;
        dependencies.add(new DependencyLink(targetIndex, mode));
    }

    public void removeDependency(DependencyLink link) {
        dependencies.remove(link);
        if (dependencies.isEmpty()) {
            depsExplicitlyCleared = true;
            depTargetIndex = -1;
            depMode = 0;
        }
    }

    public void clearDependencies() {
        dependencies.clear();
        depsExplicitlyCleared = true;
        depTargetIndex = -1;
        depMode = 0;
    }

    public int getDepSmoothingMs() {
        return depSmoothingMs;
    }

    public void setDepSmoothingMs(int depSmoothingMs) {
        this.depSmoothingMs = Math.max(0, depSmoothingMs);
    }

    public boolean isDepSmoothAxis() {
        return depSmoothAxis;
    }

    public void setDepSmoothAxis(boolean depSmoothAxis) {
        this.depSmoothAxis = depSmoothAxis;
    }

    public float getScaleX() {
        return scaleX;
    }

    public void setScaleX(float scaleX) {
        this.scaleX = Mathf.clamp(scaleX, 0.4f, 3.0f);
        boundingBoxNeedsUpdate = true;
    }

    public float getScaleY() {
        return scaleY;
    }

    public void setScaleY(float scaleY) {
        this.scaleY = Mathf.clamp(scaleY, 0.4f, 3.0f);
        boundingBoxNeedsUpdate = true;
    }

    public float getDrumWaist() {
        return drumWaist;
    }

    public void setDrumWaist(float drumWaist) {
        this.drumWaist = Mathf.clamp(drumWaist, -1.0f, 1.0f);
    }

    public float getCornerRadius() {
        return cornerRadius;
    }

    public void setCornerRadius(float cornerRadius) {
        this.cornerRadius = Mathf.clamp(cornerRadius, 0.0f, 1.5f);
    }

    public float getStripDeadzone() {
        return stripDeadzone;
    }

    public void setStripDeadzone(float stripDeadzone) {
        this.stripDeadzone = Mathf.clamp(stripDeadzone, 0.0f, 0.4f);
    }

    public float getStripCenterDeadzone() {
        return stripCenterDeadzone;
    }

    public void setStripCenterDeadzone(float stripCenterDeadzone) {
        this.stripCenterDeadzone = Mathf.clamp(stripCenterDeadzone, 0.0f, 0.3f);
    }

    public int getLampOffColor() {
        return lampOffColor;
    }

    public void setLampOffColor(int lampOffColor) {
        this.lampOffColor = lampOffColor;
    }

    public int getLampOnColor() {
        return lampOnColor;
    }

    public void setLampOnColor(int lampOnColor) {
        this.lampOnColor = lampOnColor;
    }

    public int getLampOffAlpha() {
        return lampOffAlpha;
    }

    public void setLampOffAlpha(int lampOffAlpha) {
        this.lampOffAlpha = Mathf.clamp(lampOffAlpha, 0, 255);
    }

    public int getLampOnAlpha() {
        return lampOnAlpha;
    }

    public void setLampOnAlpha(int lampOnAlpha) {
        this.lampOnAlpha = Mathf.clamp(lampOnAlpha, 0, 255);
    }

    public float getLampIntensity() {
        return lampIntensity;
    }

    public void setLampIntensity(float lampIntensity) {
        this.lampIntensity = Mathf.clamp(lampIntensity, 0.2f, 2.5f);
    }

    public boolean isIncandescentEffect() {
        return incandescentEffect;
    }

    public void setIncandescentEffect(boolean incandescentEffect) {
        this.incandescentEffect = incandescentEffect;
    }

    public boolean isLampBlinkAtMax() {
        return lampBlinkAtMax;
    }

    public void setLampBlinkAtMax(boolean lampBlinkAtMax) {
        this.lampBlinkAtMax = lampBlinkAtMax;
    }

    public int getLampBlinkMs() {
        return lampBlinkMs;
    }

    public void setLampBlinkMs(int lampBlinkMs) {
        this.lampBlinkMs = Mathf.clamp(lampBlinkMs, 60, 1500);
    }

    public float getGearTurns() {
        return gearTurns;
    }

    public void setGearTurns(float gearTurns) {
        this.gearTurns = Mathf.clamp(gearTurns, 0.5f, 10.0f);
    }

    public int getNumberPos() {
        return numberPos;
    }

    public void setNumberPos(int numberPos) {
        this.numberPos = numberPos;
    }

    public int getRatchetSteps() {
        return ratchetSteps;
    }

    public void setRatchetSteps(int ratchetSteps) {
        this.ratchetSteps = Mathf.clamp(ratchetSteps, 2, 24);
    }

    public boolean isRatchetSound() {
        return ratchetSound;
    }

    public void setRatchetSound(boolean ratchetSound) {
        this.ratchetSound = ratchetSound;
    }

    public boolean isRatchetVibrate() {
        return ratchetVibrate;
    }

    public void setRatchetVibrate(boolean ratchetVibrate) {
        this.ratchetVibrate = ratchetVibrate;
    }

    public boolean isRatchetShowSpring() {
        return ratchetShowSpring;
    }

    public void setRatchetShowSpring(boolean ratchetShowSpring) {
        this.ratchetShowSpring = ratchetShowSpring;
    }

    public boolean isRatchetSideGestures() {
        return ratchetSideGestures;
    }

    public void setRatchetSideGestures(boolean ratchetSideGestures) {
        this.ratchetSideGestures = ratchetSideGestures;
    }

    public float getRatchetSideZone() {
        return ratchetSideZone;
    }

    public void setRatchetSideZone(float ratchetSideZone) {
        this.ratchetSideZone = Mathf.clamp(ratchetSideZone, 0.15f, 1.5f);
    }

    public long getLastActivatedMs() {
        return lastActivatedMs;
    }

    public boolean isActivelyControlled() {
        return currentPointerId != -1 || rampTargetActive || (isDrumType() && holdValue && Math.abs(axisValue) > 0.005f)
                || ((type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS) && holdValue && Math.abs(axisValue) > 0.005f)
                || ((type == Type.BUTTON || type == Type.RANGE_BUTTON) && isEngaged());
    }

    public boolean isAnalogElement() {
        return type == Type.RAMP_BUTTON || type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS
                || type == Type.ROTARY_DRUM || type == Type.GEAR_DRUM;
    }

    public boolean isDrumType() {
        return type == Type.ROTARY_DRUM || type == Type.GEAR_DRUM || type == Type.RATCHET_WHEEL;
    }

    public float getCurrentOutputValue() {
        if (temporaryMuted) return 0f;
        if (isAnalogElement()) {
            return depSmoothAxis ? visualAxisValue : axisValue;
        }
        return isEngaged() ? 1.0f : 0.0f;
    }

    public float getContributionForBinding(Binding target) {
        if (target == null || target == Binding.NONE || temporaryMuted) return 0f;
        if (isAnalogElement()) {
            float val = depSmoothAxis ? visualAxisValue : axisValue;
            Binding posBind = getBindingAt(0);
            Binding negBind = getBindingAt(1);
            if (!axisBipolar) {
                return (posBind == target) ? Math.max(0f, val) : 0f;
            } else {
                if (val > 0.005f && posBind == target) return val;
                if (val < -0.005f) {
                    Binding activeNeg = (negBind != null && negBind != Binding.NONE) ? negBind : posBind;
                    if (activeNeg == target) return Math.abs(val);
                }
                return 0f;
            }
        }
        if (type == Type.BUTTON || type == Type.RANGE_BUTTON) {
            if (getBindingAt(0) == target && isEngaged()) return 1.0f;
        } else if (type == Type.D_PAD) {
            for (int i = 0; i < 4; i++) {
                if (getBindingAt(i) == target && states[i]) return 1.0f;
            }
        }
        return 0f;
    }

    public void followServoValue(float newVal, int smoothingMs, boolean smoothAxis) {
        this.depSmoothingMs = smoothingMs;
        this.depSmoothAxis = smoothAxis;
        this.lastActivatedMs = SystemClock.uptimeMillis();
        float clamped = axisBipolar ? Mathf.clamp(newVal, -1f, 1f) : Mathf.clamp(newVal, 0f, 1f);
        if (type == Type.RAMP_BUTTON) {
            this.axisValue = Mathf.clamp(clamped, 0f, targetForce);
            this.rampTargetActive = this.axisValue > 0.01f;
            this.selected = this.rampTargetActive && toggleSwitch;
        } else {
            this.axisValue = clamped;
        }
        lastServoStepMs = SystemClock.uptimeMillis();
        inputControlsView.removeCallbacks(servoTicker);
        inputControlsView.post(servoTicker);
        if (!smoothAxis) notifyBusChanged();
    }

    public void applyTrimDelta(float delta, int smoothingMs, boolean smoothAxis) {
        followServoValue(this.axisValue + delta, smoothingMs, smoothAxis);
    }

    public float getRawAxisValue() {
        return axisValue;
    }

    public void resetAxisPermanent() {
        inputControlsView.removeCallbacks(rampTicker);
        inputControlsView.removeCallbacks(servoTicker);
        rampTargetActive = false;
        selected = false;
        axisValue = 0f;
        visualAxisValue = 0f;
        ratchetDeflection = 0f;
        notifyBusChanged();
    }

    public void setTemporaryMuted(boolean muted) {
        if (this.temporaryMuted != muted) {
            this.temporaryMuted = muted;
            notifyBusChanged();
        }
    }

    private void notifyBusChanged() {
        Binding b0 = getBindingAt(0);
        Binding b1 = getBindingAt(1);
        if (b0 != null && b0 != Binding.NONE) inputControlsView.recomputeSharedBinding(b0);
        if (b1 != null && b1 != Binding.NONE && b1 != b0)
            inputControlsView.recomputeSharedBinding(b1);
    }

    public Binding getBindingAt(int index) {
        return index < bindings.length ? bindings[index] : Binding.NONE;
    }

    public void setBindingAt(int index, Binding binding) {
        if (index >= bindings.length) {
            int oldLength = bindings.length;
            bindings = Arrays.copyOf(bindings, index + 1);
            Arrays.fill(bindings, oldLength, bindings.length, Binding.NONE);
            states = new boolean[bindings.length];
            boundingBoxNeedsUpdate = true;
        }
        bindings[index] = binding;
    }

    public void setBinding(Binding binding) {
        Arrays.fill(bindings, binding);
    }

    public float getScale() {
        return scale;
    }

    public void setScale(float scale) {
        this.scale = scale;
        boundingBoxNeedsUpdate = true;
    }

    public short getX() {
        return x;
    }

    public void setX(int x) {
        this.x = (short) x;
        boundingBoxNeedsUpdate = true;
    }

    public short getY() {
        return y;
    }

    public void setY(int y) {
        this.y = (short) y;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text != null ? text : "";
    }

    public byte getIconId() {
        return iconId;
    }

    public void setIconId(int iconId) {
        this.iconId = (byte) iconId;
    }

    public Rect getBoundingBox() {
        if (boundingBoxNeedsUpdate) computeBoundingBox();
        return boundingBox;
    }

    private Rect computeBoundingBox() {
        int snappingSize = inputControlsView.getSnappingSize();
        int halfWidth = 0;
        int halfHeight = 0;
        switch (type) {
            case BUTTON:
            case RAMP_BUTTON:
                switch (shape) {
                    case RECT:
                    case ROUND_RECT:
                        halfWidth = snappingSize * 4;
                        halfHeight = snappingSize * 2;
                        break;
                    case SQUARE:
                        halfWidth = (int) (snappingSize * 2.5f);
                        halfHeight = (int) (snappingSize * 2.5f);
                        break;
                    case CIRCLE:
                        halfWidth = snappingSize * 3;
                        halfHeight = snappingSize * 3;
                        break;
                }
                break;
            case TOUCH_STRIP:
            case SLIDER_AXIS:
                halfWidth = snappingSize * 8;
                halfHeight = (int) (snappingSize * 1.8f);
                break;
            case ROTARY_DRUM:
            case GEAR_DRUM:
            case RATCHET_WHEEL:
                halfWidth = snappingSize * 5;
                halfHeight = (int) (snappingSize * 2.4f);
                break;
            case D_PAD:
                halfWidth = snappingSize * 7;
                halfHeight = snappingSize * 7;
                break;
            case TRACKPAD:
            case STICK:
                halfWidth = snappingSize * 6;
                halfHeight = snappingSize * 6;
                break;
            case RANGE_BUTTON:
                halfWidth = snappingSize * ((bindings.length * 4) / 2);
                halfHeight = snappingSize * 2;
                if (orientation == 1) {
                    int tmp = halfWidth;
                    halfWidth = halfHeight;
                    halfHeight = tmp;
                }
                break;
        }
        halfWidth *= scale * scaleX;
        halfHeight *= scale * scaleY;
        boundingBox.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        boundingBoxNeedsUpdate = false;
        return boundingBox;
    }

    private PointF toLocalPoint(float worldX, float worldY) {
        if (Math.abs(rotationAngle) < 0.01f) return new PointF(worldX, worldY);
        Rect bb = getBoundingBox();
        float cx = bb.centerX();
        float cy = bb.centerY();
        double rad = Math.toRadians(-rotationAngle);
        float dx = worldX - cx;
        float dy = worldY - cy;
        float lx = (float) (dx * Math.cos(rad) - dy * Math.sin(rad)) + cx;
        float ly = (float) (dx * Math.sin(rad) + dy * Math.cos(rad)) + cy;
        return new PointF(lx, ly);
    }

    public boolean containsPoint(float px, float py) {
        PointF lp = toLocalPoint(px, py);
        return getBoundingBox().contains((int) (lp.x + 0.5f), (int) (lp.y + 0.5f));
    }

    private String getDisplayText() {
        if (text != null && !text.isEmpty()) {
            return text;
        } else {
            Binding binding = getBindingAt(0);
            String text = binding.toString().replace("NUMPAD ", "NP").replace("BUTTON ", "");
            if (text.length() > 7) {
                String[] parts = text.split(" ");
                StringBuilder sb = new StringBuilder();
                for (String part : parts) sb.append(part.charAt(0));
                return (binding.isMouse() ? "M" : "") + sb;
            } else return text;
        }
    }

    private static float getTextSizeForWidth(Paint paint, String text, float desiredWidth) {
        final byte testTextSize = 48;
        paint.setTextSize(testTextSize);
        return testTextSize * desiredWidth / paint.measureText(text);
    }

    private static String getRangeTextForIndex(Range range, int index) {
        switch (range) {
            case FROM_A_TO_Z:
                return String.valueOf((char) (65 + index));
            case FROM_0_TO_9:
                return String.valueOf((index + 1) % 10);
            case FROM_F1_TO_F12:
                return "F" + (index + 1);
            case FROM_NP0_TO_NP9:
                return "NP" + ((index + 1) % 10);
            default:
                return "";
        }
    }

    private int computeRampGradientColor(float norm01, int alpha) {
        float t = Mathf.clamp(norm01, 0f, 1f);
        int r, g;
        if (t < 0.5f) {
            r = Math.round(255 * (t * 2f));
            g = 255;
        } else {
            r = 255;
            g = Math.round(255 * (1f - (t - 0.5f) * 2f));
        }
        return Color.argb(alpha, r, g, 0);
    }

    private void triggerRatchetFeedback() {
        if (ratchetSound) {
            try {
                if (clickToneGen == null) {
                    clickToneGen = new ToneGenerator(AudioManager.STREAM_SYSTEM, 75);
                }
                clickToneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 16);
            } catch (Exception ignored) {
            }
        }
        if (ratchetVibrate) {
            try {
                Vibrator vib = (Vibrator) inputControlsView.getContext().getSystemService(Context.VIBRATOR_SERVICE);
                if (vib != null && vib.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(VibrationEffect.createOneShot(18, 180));
                    } else {
                        vib.vibrate(18);
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void fireRatchetClickPulse(Binding b) {
        if (b == null || b == Binding.NONE) return;
        inputControlsView.handleInputEvent(b, true, 1.0f);
        inputControlsView.postDelayed(() -> {
            inputControlsView.handleInputEvent(b, false, 0f);
            inputControlsView.invalidate();
        }, 35);
    }

    public void draw(Canvas canvas) {
        int snappingSize = inputControlsView.getSnappingSize();
        Paint paint = inputControlsView.getPaint();
        int primaryColor = inputControlsView.getPrimaryColor();
        int fillColor = ColorUtils.setAlphaComponent(primaryColor, 70);
        paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
        paint.setStyle(Paint.Style.STROKE);
        float strokeWidth = snappingSize * 0.25f;
        paint.setStrokeWidth(strokeWidth);
        Rect boundingBox = getBoundingBox();
        boolean hasRotation = Math.abs(rotationAngle) >= 0.01f;
        if (hasRotation) {
            canvas.save();
            canvas.rotate(rotationAngle, boundingBox.centerX(), boundingBox.centerY());
        }
        switch (type) {
            case BUTTON:
            case RAMP_BUTTON: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float busVal = (type == Type.RAMP_BUTTON)
                        ? Math.max(visualAxisValue, inputControlsView.getSharedBindingValue(getBindingAt(0)))
                        : 0f;
                boolean active = (type == Type.RAMP_BUTTON) ? (busVal > 0.005f || rampTargetActive) : isEngaged();
                if (type == Type.RAMP_BUTTON) {
                    float ratio = (colorMode == 2 && targetForce > 0.01f) ? Mathf.clamp(busVal / targetForce, 0f, 1f) : Mathf.clamp(busVal, 0f, 1f);
                    if (lampBlinkAtMax && busVal >= 0.985f) {
                        long period = Math.max(60, lampBlinkMs);
                        boolean blinkOn = ((SystemClock.uptimeMillis() / period) % 2L) == 0L;
                        if (!blinkOn) ratio = 0.08f;
                        inputControlsView.postInvalidateDelayed(40);
                    }
                    // Лампа накаливания: нелинейный разогрев спирали + тёплый сдвиг спектра на малом накале
                    float glow = incandescentEffect ? (float) Math.pow(ratio, 0.58) : ratio;
                    int baseColor;
                    if (colorMode == 0) {
                        int r = Math.round(Color.red(lampOffColor) + (Color.red(lampOnColor) - Color.red(lampOffColor)) * glow);
                        int g = Math.round(Color.green(lampOffColor) + (Color.green(lampOnColor) - Color.green(lampOffColor)) * glow);
                        int b = Math.round(Color.blue(lampOffColor) + (Color.blue(lampOnColor) - Color.blue(lampOffColor)) * glow);
                        if (incandescentEffect && ratio > 0.02f && ratio < 0.85f) {
                            float warmth = (1f - ratio) * 0.45f;
                            r = Mathf.clamp(Math.round(r + 55 * warmth), 0, 255);
                            g = Mathf.clamp(Math.round(g * (1f - 0.18f * warmth)), 0, 255);
                            b = Mathf.clamp(Math.round(b * (1f - 0.55f * warmth)), 0, 255);
                        }
                        r = Mathf.clamp(Math.round(r * (1f + glow * (lampIntensity - 1f))), 0, 255);
                        g = Mathf.clamp(Math.round(g * (1f + glow * (lampIntensity - 1f))), 0, 255);
                        b = Mathf.clamp(Math.round(b * (1f + glow * (lampIntensity - 1f))), 0, 255);
                        int a = Mathf.clamp(Math.round(lampOffAlpha + (lampOnAlpha - lampOffAlpha) * glow), 0, 255);
                        baseColor = Color.argb(a, r, g, b);
                    } else {
                        int grad = computeRampGradientColor(ratio, 255);
                        int a = Mathf.clamp(Math.round(lampOffAlpha + (lampOnAlpha - lampOffAlpha) * glow), 0, 255);
                        baseColor = ColorUtils.setAlphaComponent(grad, a);
                    }

                    paint.setStyle(Paint.Style.FILL);
                    if (incandescentEffect && glow > 0.03f) {
                        // Яркое раскалённое ядро спирали в центре с мягким затуханием к краям
                        int hotWhite = Mathf.clamp(Math.round(165 * glow * Math.min(1.4f, lampIntensity)), 0, 220);
                        int coreColor = Color.argb(
                                Mathf.clamp(Math.round(Color.alpha(baseColor) * Math.min(1.45f, lampIntensity + 0.25f)), 0, 255),
                                Mathf.clamp(Color.red(baseColor) + hotWhite, 0, 255),
                                Mathf.clamp(Color.green(baseColor) + Math.round(hotWhite * 0.85f), 0, 255),
                                Mathf.clamp(Color.blue(baseColor) + Math.round(hotWhite * 0.55f), 0, 255)
                        );
                        int edgeColor = ColorUtils.setAlphaComponent(baseColor, Math.round(Color.alpha(baseColor) * 0.45f));
                        float rad = Math.max(boundingBox.width(), boundingBox.height()) * 0.52f;
                        paint.setShader(new RadialGradient(cx, cy, Math.max(4f, rad),
                                new int[]{coreColor, baseColor, edgeColor},
                                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                        drawShapeFillOrStroke(canvas, cx, cy, boundingBox, snappingSize, paint);
                        paint.setShader(null);
                    } else {
                        // Холодный светодиодный режим: равномерная ровная заливка всей площади кнопки
                        paint.setColor(baseColor);
                        drawShapeFillOrStroke(canvas, cx, cy, boundingBox, snappingSize, paint);
                    }
                } else if (active) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    drawShapeFillOrStroke(canvas, cx, cy, boundingBox, snappingSize, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                if (type == Type.RAMP_BUTTON && busVal > 0.005f) {
                    float ratio = (colorMode == 2 && targetForce > 0.01f) ? (busVal / targetForce) : busVal;
                    paint.setColor(colorMode == 0 ? ColorUtils.setAlphaComponent(lampOnColor, 235) : computeRampGradientColor(ratio, 230));
                } else {
                    paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
                }
                paint.setStrokeWidth(strokeWidth);
                drawShapeFillOrStroke(canvas, cx, cy, boundingBox, snappingSize, paint);
                if (iconId > 0) {
                    drawIcon(canvas, cx, cy, boundingBox.width(), boundingBox.height(), iconId);
                } else {
                    String label = getDisplayText();
                    if (type == Type.RAMP_BUTTON && busVal > 0.005f) {
                        label = Math.round(busVal * 100) + "%";
                    }
                    paint.setTextSize(Math.min(getTextSizeForWidth(paint, label, boundingBox.width() - strokeWidth * 2), snappingSize * 2 * scale));
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(primaryColor);
                    canvas.drawText(label, x, (y - ((paint.descent() + paint.ascent()) * 0.5f)), paint);
                }
                break;
            }
            case TOUCH_STRIP:
            case SLIDER_AXIS: {
                float r = boundingBox.height() * 0.35f * cornerRadius;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ColorUtils.setAlphaComponent(primaryColor, 30));
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, r, r, paint);
                paint.setColor(ColorUtils.setAlphaComponent(Color.YELLOW, 48));
                if (!axisBipolar && stripDeadzone > 0.005f) {
                    float dzW = boundingBox.width() * stripDeadzone;
                    canvas.drawRect(boundingBox.right - dzW, boundingBox.top + strokeWidth, boundingBox.right - strokeWidth, boundingBox.bottom - strokeWidth, paint);
                } else if (axisBipolar) {
                    if (stripDeadzone > 0.005f) {
                        float dzW = boundingBox.width() * 0.5f * stripDeadzone;
                        canvas.drawRect(boundingBox.left + strokeWidth, boundingBox.top + strokeWidth, boundingBox.left + dzW, boundingBox.bottom - strokeWidth, paint);
                        canvas.drawRect(boundingBox.right - dzW, boundingBox.top + strokeWidth, boundingBox.right - strokeWidth, boundingBox.bottom - strokeWidth, paint);
                    }
                    if (stripCenterDeadzone > 0.005f) {
                        float cdzW = boundingBox.width() * 0.5f * stripCenterDeadzone;
                        canvas.drawRect(boundingBox.centerX() - cdzW, boundingBox.top + strokeWidth, boundingBox.centerX() + cdzW, boundingBox.bottom - strokeWidth, paint);
                    }
                }
                float dispVal = visualAxisValue;
                float normPos = axisBipolar ? ((dispVal + 1f) * 0.5f) : dispVal;
                normPos = Mathf.clamp(normPos, 0f, 1f);
                float curX = boundingBox.left + normPos * boundingBox.width();
                paint.setColor(ColorUtils.setAlphaComponent(primaryColor, holdValue && Math.abs(dispVal) > 0.01f ? 115 : 80));
                if (axisBipolar) {
                    float midX = boundingBox.centerX();
                    canvas.drawRect(Math.min(midX, curX), boundingBox.top + strokeWidth, Math.max(midX, curX), boundingBox.bottom - strokeWidth, paint);
                } else {
                    canvas.drawRect(boundingBox.left + strokeWidth, boundingBox.top + strokeWidth, curX, boundingBox.bottom - strokeWidth, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(ColorUtils.setAlphaComponent(primaryColor, 140));
                paint.setStrokeWidth(strokeWidth * 0.6f);
                for (int i = 1; i <= 3; i++) {
                    float tx = boundingBox.left + boundingBox.width() * (i * 0.25f);
                    float tickH = (i == 2 && axisBipolar) ? boundingBox.height() * 0.45f : boundingBox.height() * 0.25f;
                    canvas.drawLine(tx, boundingBox.centerY() - tickH, tx, boundingBox.centerY() + tickH, paint);
                }
                paint.setStrokeWidth(strokeWidth);
                paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, r, r, paint);
                if (type == Type.SLIDER_AXIS) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(holdValue && Math.abs(dispVal) > 0.01f ? Color.CYAN : primaryColor);
                    canvas.drawCircle(curX, boundingBox.centerY(), boundingBox.height() * 0.48f, paint);
                } else if (holdValue && Math.abs(dispVal) > 0.01f) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.CYAN);
                    canvas.drawRect(curX - strokeWidth, boundingBox.top, curX + strokeWidth, boundingBox.bottom, paint);
                }
                break;
            }
            case ROTARY_DRUM:
            case GEAR_DRUM:
            case RATCHET_WHEEL: {
                float r = Math.min(boundingBox.height() * 0.5f, snappingSize * 0.8f * scale * cornerRadius);
                float topY = boundingBox.top;
                float botY = boundingBox.bottom;
                float midY = boundingBox.centerY();
                float halfW = Math.max(1f, boundingBox.width() * 0.5f);
                float halfH = Math.max(1f, boundingBox.height() * 0.5f);
                float centerX = boundingBox.centerX();
                float roundFactor = Mathf.clamp(cornerRadius, 0f, 1.5f) * 0.48f;

                // Мягкая подложка цилиндра
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ColorUtils.setAlphaComponent(primaryColor, 35));
                canvas.drawRoundRect(boundingBox.left, topY, boundingBox.right, botY, r, r, paint);

                // 3D-проекция полосок цилиндра: к краям частота сгущается, полоски изгибаются (drumWaist)
                // и плавно закругляются по высоте к центру (cornerRadius)
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(strokeWidth * 0.8f);

                int ribsCount = (type == Type.RATCHET_WHEEL) ? Math.max(6, ratchetSteps) : 14;
                double dTheta = Math.PI / ribsCount;

                double rotAngleRad;
                if (type == Type.RATCHET_WHEEL) {
                    rotAngleRad = (ratchetAngle * dTheta);
                } else {
                    float turnsMult = (type == Type.GEAR_DRUM) ? (2.5f * gearTurns) : 2.5f;
                    rotAngleRad = visualAxisValue * turnsMult * Math.PI;
                }
                double phaseTheta = rotAngleRad % dTheta;
                if (phaseTheta < 0) phaseTheta += dTheta;

                Path notchPath = inputControlsView.getPath();
                float stepApprox = boundingBox.width() / (float) ribsCount;

                for (double theta = -Math.PI * 0.5 + phaseTheta; theta < Math.PI * 0.5; theta += dTheta) {
                    float sinT = (float) Math.sin(theta);
                    float lx = centerX + sinT * halfW;
                    float bow = sinT * drumWaist * stepApprox * 1.8f;

                    // Геометрическое скругление концов полоски к краям барабана
                    float taper = (sinT * sinT) * roundFactor * halfH;
                    float localTop = topY + taper;
                    float localBot = botY - taper;

                    int alpha = Math.round(70 + 170 * (float) Math.cos(theta));
                    paint.setColor(ColorUtils.setAlphaComponent(primaryColor, alpha));

                    if (Math.abs(bow) < 0.5f) {
                        canvas.drawLine(lx, localTop, lx, localBot, paint);
                    } else {
                        notchPath.reset();
                        notchPath.moveTo(lx, localTop);
                        notchPath.quadTo(lx + bow, midY, lx, localBot);
                        canvas.drawPath(notchPath, paint);
                    }
                }

                if (type != Type.RATCHET_WHEEL) {
                    float normPos = axisBipolar ? ((visualAxisValue + 1f) * 0.5f) : visualAxisValue;
                    float clampedPos = Mathf.clamp(normPos, 0f, 1f);
                    float indSin = clampedPos * 2f - 1f;
                    float indTaper = (indSin * indSin) * roundFactor * halfH;
                    float indX = boundingBox.left + clampedPos * boundingBox.width();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(type == Type.GEAR_DRUM ? Color.GREEN : (holdValue && Math.abs(visualAxisValue) > 0.01f ? Color.CYAN : Color.YELLOW));
                    canvas.drawRect(indX - strokeWidth * 0.9f, topY + indTaper, indX + strokeWidth * 0.9f, botY - indTaper, paint);
                } else if (ratchetShowSpring) {
                    // 1. Зубчатая пила вдоль верхнего края в той же 3D-геометрии цилиндра (sin + скругление краёв)
                    float maxSawDepth = Math.min(boundingBox.height() * 0.24f, snappingSize * 1.1f * scale);

                    Path sawPath = inputControlsView.getPath();
                    sawPath.reset();
                    boolean firstTooth = true;

                    for (double theta = -Math.PI * 0.5 - dTheta + phaseTheta; theta < Math.PI * 0.5 + dTheta; theta += dTheta) {
                        double t0 = Math.max(-Math.PI * 0.5, Math.min(Math.PI * 0.5, theta));
                        double tMid = Math.max(-Math.PI * 0.5, Math.min(Math.PI * 0.5, theta + dTheta * 0.5));
                        double t1 = Math.max(-Math.PI * 0.5, Math.min(Math.PI * 0.5, theta + dTheta));

                        float s0 = (float) Math.sin(t0);
                        float sMid = (float) Math.sin(tMid);
                        float s1 = (float) Math.sin(t1);

                        float x0 = centerX + s0 * halfW;
                        float y0 = topY + (s0 * s0) * roundFactor * halfH + strokeWidth * 0.2f;

                        float xMid = centerX + sMid * halfW;
                        float yMidBase = topY + (sMid * sMid) * roundFactor * halfH + strokeWidth * 0.2f;
                        float localDepth = maxSawDepth * (0.45f + 0.55f * (float) Math.cos(tMid));

                        float x1 = centerX + s1 * halfW;
                        float y1 = topY + (s1 * s1) * roundFactor * halfH + strokeWidth * 0.2f;

                        if (firstTooth) {
                            sawPath.moveTo(x0, y0);
                            firstTooth = false;
                        }
                        sawPath.lineTo(xMid, yMidBase + localDepth);
                        sawPath.lineTo(x1, y1);
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(strokeWidth * 0.75f);
                    paint.setColor(ColorUtils.setAlphaComponent(primaryColor, 220));
                    canvas.drawPath(sawPath, paint);

                    // 2. Длинная поперечная рессора на всю ширину колеса, выгибающаяся буквой S под нагрузкой
                    // и с щелчком распрямляющаяся после прохождения вершины зубца
                    float springHalfLen = halfW * 0.90f;
                    float leftAnchorX = centerX - springHalfLen;
                    float rightAnchorX = centerX + springHalfLen;

                    float absDefl = Math.abs(ratchetDeflection);
                    float signedDefl = ratchetDeflection;
                    float springLift = absDefl * maxSawDepth * 0.85f;
                    float baseSpringY = topY + maxSawDepth + snappingSize * 0.65f * scale;
                    float centerSpringY = baseSpringY + springLift;

                    float centerToothW = halfW * (float) dTheta;
                    float triShiftX = signedDefl * centerToothW * 0.32f;
                    float triCenterX = centerX + triShiftX;
                    float triTipY = topY + maxSawDepth * 0.30f + springLift;
                    float triHalfW = Math.min(centerToothW * 0.28f, snappingSize * 0.55f * scale);

                    float sWave = signedDefl * maxSawDepth * 0.95f;
                    float cp1X = leftAnchorX + springHalfLen * 0.52f;
                    float cp1Y = baseSpringY - sWave + springLift * 0.45f;
                    float cp2X = rightAnchorX - springHalfLen * 0.52f;
                    float cp2Y = baseSpringY + sWave + springLift * 0.45f;

                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(strokeWidth * 0.85f);
                    paint.setColor(absDefl > 0.45f ? Color.YELLOW : Color.CYAN);

                    Path springPath = inputControlsView.getPath();
                    springPath.reset();
                    springPath.moveTo(leftAnchorX, baseSpringY);
                    springPath.cubicTo(cp1X, cp1Y, cp2X, cp2Y, rightAnchorX, baseSpringY);
                    canvas.drawPath(springPath, paint);

                    Path triPath = inputControlsView.getPath();
                    triPath.reset();
                    triPath.moveTo(triCenterX - triHalfW, centerSpringY);
                    triPath.lineTo(triCenterX, triTipY);
                    triPath.lineTo(triCenterX + triHalfW, centerSpringY);
                    triPath.close();
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawPath(triPath, paint);
                }

                if (selected) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(strokeWidth * 0.8f);
                    paint.setColor(inputControlsView.getSecondaryColor());
                    canvas.drawRoundRect(boundingBox.left, topY, boundingBox.right, botY, r, r, paint);
                }
                break;
            }
            case D_PAD: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float offsetX = snappingSize * 2 * scale;
                float offsetY = snappingSize * 3 * scale;
                float start = snappingSize * scale;
                Path path = inputControlsView.getPath();
                path.reset();
                path.moveTo(cx, cy - start);
                path.lineTo(cx - offsetX, cy - offsetY);
                path.lineTo(cx - offsetX, boundingBox.top);
                path.lineTo(cx + offsetX, boundingBox.top);
                path.lineTo(cx + offsetX, cy - offsetY);
                path.close();
                path.moveTo(cx - start, cy);
                path.lineTo(cx - offsetY, cy - offsetX);
                path.lineTo(boundingBox.left, cy - offsetX);
                path.lineTo(boundingBox.left, cy + offsetX);
                path.lineTo(cx - offsetY, cy + offsetX);
                path.close();
                path.moveTo(cx, cy + start);
                path.lineTo(cx - offsetX, cy + offsetY);
                path.lineTo(cx - offsetX, boundingBox.bottom);
                path.lineTo(cx + offsetX, boundingBox.bottom);
                path.lineTo(cx + offsetX, cy + offsetY);
                path.close();
                path.moveTo(cx + start, cy);
                path.lineTo(cx + offsetY, cy - offsetX);
                path.lineTo(boundingBox.right, cy - offsetX);
                path.lineTo(boundingBox.right, cy + offsetX);
                path.lineTo(cx + offsetY, cy + offsetX);
                path.close();
                if (isEngaged()) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    canvas.drawPath(path, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
                paint.setStrokeWidth(strokeWidth);
                canvas.drawPath(path, paint);
                break;
            }
            case RANGE_BUTTON: {
                Range range = getRange();
                int oldColor = paint.getColor();
                float radius = snappingSize * 0.75f * scale;
                if (isEngaged()) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(oldColor);
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, paint);
                float elementSize = scroller.getElementSize();
                float minTextSize = snappingSize * 2 * scale;
                float scrollOffset = scroller.getScrollOffset();
                byte[] rangeIndex = scroller.getRangeIndex();
                Path path = inputControlsView.getPath();
                path.reset();
                if (orientation == 0) {
                    float lineTop = boundingBox.top + strokeWidth * 0.5f;
                    float lineBottom = boundingBox.bottom - strokeWidth * 0.5f;
                    float startX = boundingBox.left;
                    canvas.save();
                    path.addRoundRect(startX, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, Path.Direction.CW);
                    canvas.clipPath(path);
                    startX -= scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        int index = i % range.max;
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setColor(oldColor);
                        if (startX > boundingBox.left && startX < boundingBox.right)
                            canvas.drawLine(startX, lineTop, startX, lineBottom, paint);
                        String text = getRangeTextForIndex(range, index);
                        if (startX < boundingBox.right && startX + elementSize > boundingBox.left) {
                            paint.setStyle(Paint.Style.FILL);
                            paint.setColor(primaryColor);
                            paint.setTextSize(Math.min(getTextSizeForWidth(paint, text, elementSize - strokeWidth * 2), minTextSize));
                            paint.setTextAlign(Paint.Align.CENTER);
                            canvas.drawText(text, startX + elementSize * 0.5f, (y - ((paint.descent() + paint.ascent()) * 0.5f)), paint);
                        }
                        startX += elementSize;
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(oldColor);
                    canvas.restore();
                } else {
                    float lineLeft = boundingBox.left + strokeWidth * 0.5f;
                    float lineRight = boundingBox.right - strokeWidth * 0.5f;
                    float startY = boundingBox.top;
                    canvas.save();
                    path.addRoundRect(boundingBox.left, startY, boundingBox.right, boundingBox.bottom, radius, radius, Path.Direction.CW);
                    canvas.clipPath(inputControlsView.getPath());
                    startY -= scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setColor(oldColor);
                        if (startY > boundingBox.top && startY < boundingBox.bottom)
                            canvas.drawLine(lineLeft, startY, lineRight, startY, paint);
                        String text = getRangeTextForIndex(range, i);
                        if (startY < boundingBox.bottom && startY + elementSize > boundingBox.top) {
                            paint.setStyle(Paint.Style.FILL);
                            paint.setColor(primaryColor);
                            paint.setTextSize(Math.min(getTextSizeForWidth(paint, text, boundingBox.width() - strokeWidth * 2), minTextSize));
                            paint.setTextAlign(Paint.Align.CENTER);
                            canvas.drawText(text, x, startY + elementSize * 0.5f - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                        }
                        startY += elementSize;
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(oldColor);
                    canvas.restore();
                }
                break;
            }
            case STICK: {
                int cx = boundingBox.centerX();
                int cy = boundingBox.centerY();
                int oldColor = paint.getColor();
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
                canvas.drawCircle(cx, cy, boundingBox.height() * 0.5f, paint);
                float thumbstickX = getCurrentPosition().x;
                float thumbstickY = getCurrentPosition().y;
                short thumbRadius = (short) (snappingSize * 3.5f * scale);
                int engagedAlpha = isEngaged() ? 120 : 50;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ColorUtils.setAlphaComponent(primaryColor, engagedAlpha));
                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(oldColor);
                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius + strokeWidth * 0.5f, paint);
                break;
            }
            case TRACKPAD: {
                float radius = boundingBox.height() * 0.15f;
                if (isEngaged()) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(selected ? inputControlsView.getSecondaryColor() : primaryColor);
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, paint);
                float offset = strokeWidth * 2.5f;
                float innerStrokeWidth = strokeWidth * 2;
                float innerHeight = boundingBox.height() - offset * 2;
                radius = (innerHeight / boundingBox.height()) * radius - (innerStrokeWidth * 0.5f + strokeWidth * 0.5f);
                paint.setStrokeWidth(innerStrokeWidth);
                canvas.drawRoundRect(boundingBox.left + offset, boundingBox.top + offset, boundingBox.right - offset, boundingBox.bottom - offset, radius, radius, paint);
                break;
            }
        }
        if (hasRotation) canvas.restore();
        if (type == Type.GEAR_DRUM && numberPos > 0) {
            String numText = Math.round(visualAxisValue * 100) + "%";
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(primaryColor);
            paint.setTextSize(snappingSize * 1.8f * scale);
            float textCenterY = boundingBox.centerY() - ((paint.descent() + paint.ascent()) * 0.5f);
            boolean isRotated90 = Math.abs(Math.sin(Math.toRadians(rotationAngle))) > 0.7f;
            float effHalfW = isRotated90 ? (boundingBox.height() * 0.5f) : (boundingBox.width() * 0.5f);
            float effHalfH = isRotated90 ? (boundingBox.width() * 0.5f) : (boundingBox.height() * 0.5f);
            float pad = snappingSize * 0.9f;
            switch (numberPos) {
                case 1:
                    paint.setTextAlign(Paint.Align.RIGHT);
                    canvas.drawText(numText, boundingBox.centerX() - effHalfW - pad, textCenterY, paint);
                    break;
                case 2:
                    paint.setTextAlign(Paint.Align.LEFT);
                    canvas.drawText(numText, boundingBox.centerX() + effHalfW + pad, textCenterY, paint);
                    break;
                case 3:
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(numText, boundingBox.centerX(), textCenterY, paint);
                    break;
                case 4:
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(numText, boundingBox.centerX(), boundingBox.centerY() - effHalfH - pad, paint);
                    break;
                case 5:
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(numText, boundingBox.centerX(), boundingBox.centerY() + effHalfH + pad + snappingSize * 1.4f * scale, paint);
                    break;
            }
        }
    }

    private void drawShapeFillOrStroke(Canvas canvas, float cx, float cy, Rect boundingBox, int snappingSize, Paint paint) {
        switch (shape) {
            case CIRCLE:
                canvas.drawCircle(cx, cy, boundingBox.width() * 0.5f, paint);
                break;
            case RECT:
                canvas.drawRect(boundingBox, paint);
                break;
            case ROUND_RECT: {
                float r = boundingBox.height() * 0.5f;
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, r, r, paint);
                break;
            }
            case SQUARE: {
                float r = snappingSize * 0.75f * scale;
                canvas.drawRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, r, r, paint);
                break;
            }
        }
    }

    private void drawIcon(Canvas canvas, float cx, float cy, float width, float height, int iconId) {
        Bitmap icon = inputControlsView.getIcon((byte) iconId);
        if (icon == null || icon.isRecycled()) return;
        Paint paint = inputControlsView.getPaint();
        paint.setColorFilter(inputControlsView.getColorFilter());
        int margin = (int) (inputControlsView.getSnappingSize() * (shape == Shape.CIRCLE || shape == Shape.SQUARE ? 2.0f : 1.0f) * scale);
        int halfSize = Math.max(4, (int) ((Math.min(width, height) - margin) * 0.5f));
        Rect srcRect = new Rect(0, 0, icon.getWidth(), icon.getHeight());
        Rect dstRect = new Rect((int) (cx - halfSize), (int) (cy - halfSize), (int) (cx + halfSize), (int) (cy + halfSize));
        canvas.drawBitmap(icon, srcRect, dstRect, paint);
        paint.setColorFilter(null);
    }

    public JSONObject toJSONObject() {
        try {
            JSONObject elementJSONObject = new JSONObject();
            elementJSONObject.put("type", type.name());
            elementJSONObject.put("shape", shape.name());
            JSONArray bindingsJSONArray = new JSONArray();
            for (Binding binding : bindings) bindingsJSONArray.put(binding.name());
            elementJSONObject.put("bindings", bindingsJSONArray);
            elementJSONObject.put("scale", Float.valueOf(scale));
            elementJSONObject.put("scaleX", Float.valueOf(scaleX));
            elementJSONObject.put("scaleY", Float.valueOf(scaleY));
            elementJSONObject.put("x", (float) x / inputControlsView.getMaxWidth());
            elementJSONObject.put("y", (float) y / inputControlsView.getMaxHeight());
            elementJSONObject.put("toggleSwitch", toggleSwitch);
            elementJSONObject.put("text", text);
            elementJSONObject.put("iconId", iconId);
            elementJSONObject.put("rotationAngle", rotationAngle);
            elementJSONObject.put("axisBipolar", axisBipolar);
            elementJSONObject.put("holdValue", holdValue);
            elementJSONObject.put("doubleTapReset", doubleTapReset);
            elementJSONObject.put("targetForce", targetForce);
            elementJSONObject.put("riseTimeMs", riseTimeMs);
            elementJSONObject.put("decayTimeMs", decayTimeMs);
            elementJSONObject.put("colorMode", colorMode);
            elementJSONObject.put("depTargetIndex", depTargetIndex);
            elementJSONObject.put("depMode", depMode);
            JSONArray depsArray = new JSONArray();
            for (DependencyLink link : getDependencies()) {
                JSONObject dObj = new JSONObject();
                dObj.put("target", link.targetIndex);
                dObj.put("mode", link.mode);
                depsArray.put(dObj);
            }
            elementJSONObject.put("dependencies", depsArray);
            elementJSONObject.put("depSmoothingMs", depSmoothingMs);
            elementJSONObject.put("depSmoothAxis", depSmoothAxis);
            elementJSONObject.put("drumWaist", drumWaist);
            elementJSONObject.put("cornerRadius", cornerRadius);
            elementJSONObject.put("stripDeadzone", stripDeadzone);
            elementJSONObject.put("stripCenterDeadzone", stripCenterDeadzone);
            elementJSONObject.put("lampOffColor", lampOffColor);
            elementJSONObject.put("lampOnColor", lampOnColor);
            elementJSONObject.put("lampOffAlpha", lampOffAlpha);
            elementJSONObject.put("lampOnAlpha", lampOnAlpha);
            elementJSONObject.put("lampIntensity", lampIntensity);
            elementJSONObject.put("incandescentEffect", incandescentEffect);
            elementJSONObject.put("lampBlinkAtMax", lampBlinkAtMax);
            elementJSONObject.put("lampBlinkMs", lampBlinkMs);
            elementJSONObject.put("gearTurns", gearTurns);
            elementJSONObject.put("numberPos", numberPos);
            elementJSONObject.put("ratchetSteps", ratchetSteps);
            elementJSONObject.put("ratchetSound", ratchetSound);
            elementJSONObject.put("ratchetVibrate", ratchetVibrate);
            elementJSONObject.put("ratchetShowSpring", ratchetShowSpring);
            elementJSONObject.put("ratchetSideGestures", ratchetSideGestures);
            elementJSONObject.put("ratchetSideZone", ratchetSideZone);
            if (type == Type.RANGE_BUTTON && range != null) {
                elementJSONObject.put("range", range.name());
                if (orientation != 0) elementJSONObject.put("orientation", orientation);
            }
            return elementJSONObject;
        } catch (JSONException e) {
            return null;
        }
    }

    private boolean isKeepButtonPressedAfterMinTime() {
        Binding binding = getBindingAt(0);
        return !toggleSwitch && (binding == Binding.GAMEPAD_BUTTON_L3 || binding == Binding.GAMEPAD_BUTTON_R3);
    }

    public boolean handleTouchDown(int pointerId, float x, float y) {
        if (currentPointerId != -1 || !containsPoint(x, y)) return false;
        currentPointerId = pointerId;
        lastActivatedMs = SystemClock.uptimeMillis();
        if (type == Type.RAMP_BUTTON) {
            if (toggleSwitch) {
                rampTargetActive = !rampTargetActive;
                selected = rampTargetActive;
            } else {
                rampTargetActive = true;
            }
            inputControlsView.applyElementDependency(this, rampTargetActive);
            lastRampStepMs = SystemClock.uptimeMillis();
            inputControlsView.removeCallbacks(rampTicker);
            inputControlsView.post(rampTicker);
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS || isDrumType()) {
            PointF lp = toLocalPoint(x, y);
            long now = SystemClock.uptimeMillis();
            boolean isDoubleTap = (now - lastDoubleTapMs < 320L);
            lastDoubleTapMs = isDoubleTap ? 0L : now;
            if (isDoubleTap) {
                if (doubleTapReset && isAnalogElement()) {
                    axisValue = 0f;
                    visualAxisValue = 0f;
                    notifyBusChanged();
                }
                if (type == Type.RATCHET_WHEEL && ratchetSideGestures) {
                    fireRatchetClickPulse(getBindingAt(2));
                }
            }
            if (isDrumType()) {
                inputControlsView.removeCallbacks(ratchetSettleTicker);
                drumSwipeStartPosX = lp.x;
                drumSwipeStartPosY = lp.y;
                drumSwipeStartVal = (type == Type.RATCHET_WHEEL) ? ratchetRawSteps : axisValue;
                activeSideDir = 0;
            } else {
                updateStripValueFromLocalX(lp.x);
            }
            inputControlsView.applyElementDependency(this, true);
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.BUTTON || type == Type.RANGE_BUTTON) {
            if (isKeepButtonPressedAfterMinTime()) touchTime = System.currentTimeMillis();
            boolean nextEngaged = !toggleSwitch || !selected;
            if (type == Type.RANGE_BUTTON) scroller.handleTouchDown(x, y);
            inputControlsView.applyElementDependency(this, nextEngaged);
            notifyBusChanged();
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.STICK) {
            touchDownOrigin.set(x, y);
            handleTouchMove(pointerId, x, y);
            Rect bb = getBoundingBox();
            setCurrentPosition(bb.centerX(), bb.centerY());
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.TRACKPAD) {
            if (currentPosition == null) currentPosition = new PointF();
            currentPosition.set(x, y);
        }
        return handleTouchMove(pointerId, x, y);
    }

    private void updateStripValueFromLocalX(float localX) {
        Rect bb = getBoundingBox();
        float norm = Mathf.clamp((localX - bb.left) / Math.max(1f, bb.width()), 0f, 1f);
        if (type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS) {
            if (!axisBipolar) {
                float maxActive = Math.max(0.05f, 1f - stripDeadzone);
                axisValue = Mathf.clamp(norm / maxActive, 0f, 1f);
            } else {
                float bi = norm * 2f - 1f;
                float absBi = Math.abs(bi);
                float cDz = Math.min(0.45f, stripCenterDeadzone);
                float eDz = Math.min(0.45f, stripDeadzone);
                if (absBi <= cDz) {
                    axisValue = 0f;
                } else {
                    float activeSpan = Math.max(0.05f, (1f - eDz) - cDz);
                    float scaled = Mathf.clamp((absBi - cDz) / activeSpan, 0f, 1f);
                    axisValue = scaled * Mathf.sign(bi);
                }
            }
        } else {
            axisValue = axisBipolar ? (norm * 2f - 1f) : norm;
        }
        visualAxisValue = axisValue;
        notifyBusChanged();
    }

    public boolean handleTouchMove(int pointerId, float x, float y) {
        if (pointerId == currentPointerId && (type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS || isDrumType())) {
            PointF lp = toLocalPoint(x, y);
            Rect bb = getBoundingBox();
            if (type == Type.RATCHET_WHEEL) {
                if (ratchetSideGestures) {
                    float sideDelta = lp.y - drumSwipeStartPosY;
                    float sideThreshold = Math.max(12f, bb.height() * ratchetSideZone);
                    int nextSideDir = 0;
                    if (sideDelta > sideThreshold) nextSideDir = 1;
                    else if (sideDelta < -sideThreshold) nextSideDir = -1;
                    if (nextSideDir != activeSideDir) {
                        if (activeSideDir == 1)
                            inputControlsView.handleInputEvent(getBindingAt(3), false, 0f);
                        if (activeSideDir == -1)
                            inputControlsView.handleInputEvent(getBindingAt(4), false, 0f);
                        activeSideDir = nextSideDir;
                        if (activeSideDir == 1)
                            inputControlsView.handleInputEvent(getBindingAt(3), true, 1.0f);
                        if (activeSideDir == -1)
                            inputControlsView.handleInputEvent(getBindingAt(4), true, 1.0f);
                    }
                }

                float stepPx = Math.max(14f, bb.width() / (float) Math.max(2, ratchetSteps));
                ratchetRawSteps = drumSwipeStartVal + (lp.x - drumSwipeStartPosX) / stepPx;
                updateRatchetPhysicsFromRaw(ratchetRawSteps, true);
            } else if (isDrumType()) {
                float turnsDiv = (type == Type.GEAR_DRUM) ? Math.max(0.5f, gearTurns) : 1.0f;
                float deltaNorm = (lp.x - drumSwipeStartPosX) / Math.max(1f, bb.width() * 0.75f * turnsDiv);
                float rawTarget = axisBipolar
                        ? Mathf.clamp(drumSwipeStartVal + deltaNorm * 2f, -1f, 1f)
                        : Mathf.clamp(drumSwipeStartVal + deltaNorm, 0f, 1f);
                axisValue = rawTarget;
                visualAxisValue = axisValue;
                notifyBusChanged();
            } else {
                updateStripValueFromLocalX(lp.x);
            }
            inputControlsView.applyElementDependency(this, true);
            inputControlsView.invalidate();
            return true;
        }
        if (pointerId == currentPointerId && (type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD)) {
            float deltaX, deltaY;
            Rect boundingBox = getBoundingBox();
            float radius = boundingBox.width() * 0.5f;
            TouchpadView touchpadView = inputControlsView.getTouchpadView();
            if (type == Type.TRACKPAD) {
                if (currentPosition == null) currentPosition = new PointF();
                float[] deltaPoint = touchpadView.computeDeltaPoint(currentPosition.x, currentPosition.y, x, y);
                deltaX = deltaPoint[0];
                deltaY = deltaPoint[1];
                currentPosition.set(x, y);
            } else {
                float localX = x - boundingBox.left;
                float localY = y - boundingBox.top;
                float offsetX = localX - radius;
                float offsetY = localY - radius;
                float distance = Mathf.lengthSq(radius - localX, radius - localY);
                if (distance > radius * radius) {
                    float angle = (float) Math.atan2(offsetY, offsetX);
                    offsetX = (float) (Math.cos(angle) * radius);
                    offsetY = (float) (Math.sin(angle) * radius);
                }
                deltaX = Mathf.clamp(offsetX / radius, -1, 1);
                deltaY = Mathf.clamp(offsetY / radius, -1, 1);
                float magnitude = (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);
                if (magnitude > 1.0f) {
                    deltaX /= magnitude;
                    deltaY /= magnitude;
                }
            }
            if (type == Type.STICK) {
                float offsetX = x - touchDownOrigin.x;
                float offsetY = y - touchDownOrigin.y;
                float distanceSq = offsetX * offsetX + offsetY * offsetY;
                if (distanceSq > radius * radius) {
                    float magnitude = (float) Math.sqrt(distanceSq);
                    offsetX = (offsetX / magnitude) * radius;
                    offsetY = (offsetY / magnitude) * radius;
                }
                if (currentPosition == null) currentPosition = new PointF();
                currentPosition.x = boundingBox.centerX() + offsetX;
                currentPosition.y = boundingBox.centerY() + offsetY;
                deltaX = offsetX / radius;
                deltaY = offsetY / radius;
                final boolean[] states = {deltaY <= -STICK_DEAD_ZONE, deltaX >= STICK_DEAD_ZONE, deltaY >= STICK_DEAD_ZONE, deltaX <= -STICK_DEAD_ZONE};
                for (byte i = 0; i < 4; i++) {
                    float value = (i == 1 || i == 3) ? deltaX : deltaY;
                    Binding binding = getBindingAt(i);
                    if (binding.isGamepad()) {
                        value = Mathf.clamp(Math.max(0, Math.abs(value) - 0.01f) * Mathf.sign(value) * STICK_SENSITIVITY, -1, 1);
                        inputControlsView.handleStickAxisEvent(binding, true, value);
                        this.states[i] = true;
                    } else {
                        boolean state = binding.isMouseMove() ? (states[i] || states[(i + 2) % 4]) : states[i];
                        inputControlsView.handleInputEvent(binding, state, value);
                        this.states[i] = state;
                    }
                }
                inputControlsView.invalidate();
            } else if (type == Type.TRACKPAD) {
                final boolean[] states = {deltaY <= -TRACKPAD_MIN_SPEED, deltaX >= TRACKPAD_MIN_SPEED, deltaY >= TRACKPAD_MIN_SPEED, deltaX <= -TRACKPAD_MIN_SPEED};
                int cursorDx = 0;
                int cursorDy = 0;
                for (byte idx = 0; idx < 4; idx++) {
                    float axisVal = (idx == 1 || idx == 3) ? deltaX : deltaY;
                    Binding b = getBindingAt(idx);
                    if (b.isGamepad()) {
                        if (interpolator == null) interpolator = new CubicBezierInterpolator();
                        float scaled = (Math.abs(axisVal) > TRACKPAD_ACCELERATION_THRESHOLD) ? (axisVal * STICK_SENSITIVITY) : axisVal;
                        interpolator.set(0.075f, 0.95f, 0.45f, 0.95f);
                        float norm = interpolator.getInterpolation(Math.min(1.0f, Math.abs(scaled / TRACKPAD_MAX_SPEED)));
                        inputControlsView.handleStickAxisEvent(b, true, Mathf.clamp(norm * Mathf.sign(scaled), -1f, 1f));
                        this.states[idx] = true;
                    } else {
                        float v = (Math.abs(axisVal) > TouchpadView.CURSOR_ACCELERATION_THRESHOLD) ? (axisVal * TouchpadView.CURSOR_ACCELERATION) : axisVal;
                        if (b == Binding.MOUSE_MOVE_LEFT || b == Binding.MOUSE_MOVE_RIGHT)
                            cursorDx = Mathf.roundPoint(v);
                        else if (b == Binding.MOUSE_MOVE_UP || b == Binding.MOUSE_MOVE_DOWN)
                            cursorDy = Mathf.roundPoint(v);
                        else {
                            inputControlsView.handleInputEvent(b, states[idx], v);
                            this.states[idx] = states[idx];
                        }
                    }
                }
                if (cursorDx != 0 || cursorDy != 0) {
                    XServer xs = inputControlsView.getXServer();
                    if (xs.isRelativeMouseMovement())
                        xs.getWinHandler().mouseEvent(MouseEventFlags.MOVE, cursorDx, cursorDy, 0);
                    else xs.injectPointerMoveDelta(cursorDx, cursorDy);
                }
            } else {
                final boolean[] dpadStates = {deltaY <= -DPAD_DEAD_ZONE, deltaX >= DPAD_DEAD_ZONE, deltaY >= DPAD_DEAD_ZONE, deltaX <= -DPAD_DEAD_ZONE};
                for (byte idx = 0; idx < 4; idx++) {
                    float axisVal = (idx == 1 || idx == 3) ? deltaX : deltaY;
                    Binding b = getBindingAt(idx);
                    boolean active = b.isMouseMove() ? (dpadStates[idx] || dpadStates[(idx + 2) % 4]) : dpadStates[idx];
                    this.states[idx] = active;
                    if (b.isGamepad()) {
                        inputControlsView.recomputeSharedBinding(b);
                    } else {
                        inputControlsView.handleInputEvent(b, active, axisVal);
                    }
                }
            }
            inputControlsView.invalidate();
            return true;
        } else if (pointerId == currentPointerId && type == Type.RANGE_BUTTON) {
            scroller.handleTouchMove(x, y);
            return true;
        }
        return false;
    }

    public boolean handleTouchUp(int pointerId) {
        if (pointerId != currentPointerId) return false;
        ratchetDeflection = 0f;
        if (type == Type.RATCHET_WHEEL) {
            if (activeSideDir == 1) inputControlsView.handleInputEvent(getBindingAt(3), false, 0f);
            if (activeSideDir == -1) inputControlsView.handleInputEvent(getBindingAt(4), false, 0f);
            activeSideDir = 0;
            inputControlsView.applyElementDependency(this, false);
            currentPointerId = -1;
            inputControlsView.removeCallbacks(ratchetSettleTicker);
            inputControlsView.post(ratchetSettleTicker);
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.RAMP_BUTTON) {
            if (!toggleSwitch) {
                rampTargetActive = false;
                inputControlsView.applyElementDependency(this, false);
                lastRampStepMs = SystemClock.uptimeMillis();
                inputControlsView.removeCallbacks(rampTicker);
                inputControlsView.post(rampTicker);
            } else {
                inputControlsView.applyElementDependency(this, rampTargetActive);
            }
            currentPointerId = -1;
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.TOUCH_STRIP || type == Type.SLIDER_AXIS || isDrumType()) {
            inputControlsView.applyElementDependency(this, false);
            if (!holdValue) {
                axisValue = 0f;
                visualAxisValue = 0f;
                notifyBusChanged();
            }
            currentPointerId = -1;
            inputControlsView.invalidate();
            return true;
        }
        if (type == Type.BUTTON || type == Type.RANGE_BUTTON) {
            final long now = System.currentTimeMillis();
            if (toggleSwitch) selected = !selected;
            if (type == Type.RANGE_BUTTON) scroller.handleTouchUp();
            currentPointerId = -1;
            inputControlsView.applyElementDependency(this, isEngaged());
            if (isKeepButtonPressedAfterMinTime() && touchTime != null) {
                long held = now - (long) touchTime;
                long delay = Math.max(0, BUTTON_MIN_TIME_TO_KEEP_PRESSED - held);
                touchTime = null;
                inputControlsView.postDelayed(() -> {
                    notifyBusChanged();
                    inputControlsView.invalidate();
                }, delay);
            } else {
                notifyBusChanged();
            }
            inputControlsView.invalidate();
            return true;
        } else if (type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD) {
            for (byte i = 0; i < states.length; i++) {
                Binding b = getBindingAt(i);
                boolean wasActive = states[i];
                states[i] = false;
                if (wasActive) {
                    if (type == Type.STICK || type == Type.TRACKPAD) {
                        if (b.isGamepad()) inputControlsView.handleStickAxisEvent(b, false, 0f);
                        else inputControlsView.handleInputEvent(b, false);
                    } else {
                        if (b.isGamepad()) inputControlsView.recomputeSharedBinding(b);
                        else inputControlsView.handleInputEvent(b, false);
                    }
                }
            }
            if (currentPosition != null) currentPosition = null;
        }
        currentPointerId = -1;
        inputControlsView.invalidate();
        return true;
    }

    public PointF getCurrentPosition() {
        if (currentPosition == null) currentPosition = new PointF(x, y);
        return currentPosition;
    }

    public void setCurrentPosition(float x, float y) {
        if (currentPosition == null) currentPosition = new PointF();
        currentPosition.set(x, y);
        inputControlsView.invalidate();
    }

    private boolean anyStateActive() {
        for (boolean b : states) if (b) return true;
        return false;
    }

    public boolean isEngaged() {
        if (type == Type.BUTTON || type == Type.RANGE_BUTTON) {
            return currentPointerId != -1 || selected;
        }
        return currentPointerId != -1 || anyStateActive();
    }
}
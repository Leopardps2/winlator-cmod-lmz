package com.winlator.cmod.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.os.Handler;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.ExternalControllerBinding;
import com.winlator.cmod.inputcontrols.GamepadState;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XServer;

import java.io.IOException;
import java.io.InputStream;
import java.util.Timer;
import java.util.TimerTask;

public class InputControlsView extends View {
    public static final float DEFAULT_OVERLAY_OPACITY = 0.4f;
    private static final byte MOUSE_WHEEL_DELTA = 120;
    private boolean editMode = false;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final ColorFilter colorFilter = new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_IN);
    private final Point cursor = new Point();
    private boolean readyToDraw = false;
    private boolean moveCursor = false;
    private int snappingSize;
    private float offsetX;
    private float offsetY;
    private ControlElement selectedElement;

    public interface OnGroupSelectionChangedListener {
        void onGroupSelectionChanged(java.util.List<ControlElement> selectedGroup);
    }

    private OnGroupSelectionChangedListener groupListener;
    private final java.util.List<ControlElement> groupSelection = new java.util.ArrayList<>();
    private boolean areaSelectMode = false;
    private boolean isDraggingLasso = false;
    private final PointF lassoStart = new PointF();
    private final PointF lassoEnd = new PointF();

    // 0=нет, 1=центр(перенос), 2=TL, 3=T, 4=TR, 5=R, 6=BR, 7=B, 8=BL, 9=L
    private int activeGroupHandle = 0;
    private final android.graphics.RectF groupBounds = new android.graphics.RectF();
    private final android.graphics.RectF initialGroupBounds = new android.graphics.RectF();
    private final java.util.List<float[]> initialElementStates = new java.util.ArrayList<>();
    private final PointF dragStartPoint = new PointF();

    private boolean virtualCursorMode = false;
    private final PointF virtualCursorPos = new PointF(300f, 300f);
    private final PointF virtualTouchLast = new PointF();
    private boolean virtualCursorButtonPressed = false;
    private long virtualLastTapMs = 0L;
    private final android.graphics.RectF virtualClickBtnRect = new android.graphics.RectF();

    private ControlsProfile profile;
    private float overlayOpacity = DEFAULT_OVERLAY_OPACITY;
    private TouchpadView touchpadView;
    private XServer xServer;
    private final Bitmap[] icons = new Bitmap[128];
    private Timer mouseMoveTimer;
    private final PointF mouseMoveOffset = new PointF();
    private boolean showTouchscreenControls = true;

    private Handler timeoutHandler; // Reference to the activity's timeout handler
    private Runnable hideControlsRunnable; // Runnable to hide the controls

    private SharedPreferences preferences;

    private ControlElement stickElement;

    private boolean focusOnStick = false; // A flag to determine if we are focusing on the stick

    public boolean isFocusedOnStick() {
        return focusOnStick;
    }

    public void setFocusOnStick(boolean focus) {
        this.focusOnStick = focus;
        invalidate(); // Redraw the view with the new focus setting
    }


    @SuppressLint("ResourceType")
    public InputControlsView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
    }

    @SuppressLint("ResourceType")
    public InputControlsView(Context context, Handler timeoutHandler, Runnable hideControlsRunnable) {
        super(context);
        this.timeoutHandler = timeoutHandler; // Store the reference to timeout handler
        this.hideControlsRunnable = hideControlsRunnable; // Store the reference to the hide controls runnable
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
    }

    @SuppressLint("ResourceType")
    public InputControlsView(Context context, boolean focusOnStick) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));

        // If focusOnStick is true, adjust the layout params to match the stick element size
        if (focusOnStick) {
            setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
    }


    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
    }

    public void setOverlayOpacity(float overlayOpacity) {
        this.overlayOpacity = overlayOpacity;
    }

    public int getSnappingSize() {
        return snappingSize;
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        int width, height;

        if (stickElement != null && isFocusedOnStick()) {
            // If focusing on the stick, set width and height to the stick's bounding box size
            Rect boundingBox = stickElement.getBoundingBox();
            width = boundingBox.width();
            height = boundingBox.height();
        } else {
            // Default behavior for full screen
            width = getWidth();
            height = getHeight();
        }

        if (width == 0 || height == 0) {
            readyToDraw = false;
            return;
        }

        snappingSize = width / 100;
        readyToDraw = true;

        if (editMode) {
            drawGrid(canvas);
            drawCursor(canvas);
        }

        if (stickElement != null) {
            // Draw only the stick element if focus mode is active
            stickElement.draw(canvas);
        }

        if (profile != null && showTouchscreenControls && !isFocusedOnStick()) {
            if (!profile.isElementsLoaded()) profile.loadElements(this);
            for (ControlElement element : profile.getElements()) {
                element.draw(canvas);
            }
        }
        if (editMode && readyToDraw) {
            drawGroupSelectionOverlay(canvas);
            if (virtualCursorMode) {
                drawVirtualMouseOverlay(canvas);
            }
        }
        super.onDraw(canvas);
    }


    public void resetStickPosition() {
        if (stickElement != null) {
            Rect boundingBox = stickElement.getBoundingBox();
            float centerX = boundingBox.centerX();
            float centerY = boundingBox.centerY();

            stickElement.setCurrentPosition(centerX, centerY); // Reset to the center of the bounding box
            invalidate(); // Redraw the stick in the centered position
        }
    }


    public void initializeStickElement(float x, float y, float scale) {
        stickElement = new ControlElement(this);
        stickElement.setType(ControlElement.Type.STICK); // Set type to STICK
        stickElement.setX((int) x);
        stickElement.setY((int) y);
        stickElement.setScale(scale);
        invalidate(); // Force the view to redraw with the stick
    }


    public void updateStickPosition(float x, float y) {
        if (stickElement != null) {
            stickElement.getCurrentPosition().x = x;  // Update the thumbstick's position
            stickElement.getCurrentPosition().y = y;  // Update the thumbstick's position
            invalidate(); // Redraw the view
        }
    }


    public ControlElement getStickElement() {
        return stickElement;
    }

    private void drawGrid(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(snappingSize * 0.0625f);
        paint.setColor(0xff000000);
        canvas.drawColor(Color.BLACK);

        paint.setAntiAlias(false);
        paint.setColor(0xff303030);

        int width = getMaxWidth();
        int height = getMaxHeight();

        for (int i = 0; i < width; i += snappingSize) {
            canvas.drawLine(i, 0, i, height, paint);
            canvas.drawLine(0, i, width, i, paint);
        }

        float cx = Mathf.roundTo(width * 0.5f, snappingSize);
        float cy = Mathf.roundTo(height * 0.5f, snappingSize);
        paint.setColor(0xff424242);

        for (int i = 0; i < width; i += snappingSize * 2) {
            canvas.drawLine(cx, i, cx, i + snappingSize, paint);
            canvas.drawLine(i, cy, i + snappingSize, cy, paint);
        }

        paint.setAntiAlias(true);
    }

    private void drawCursor(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(snappingSize * 0.0625f);
        paint.setColor(0xffc62828);

        paint.setAntiAlias(false);
        canvas.drawLine(0, cursor.y, getMaxWidth(), cursor.y, paint);
        canvas.drawLine(cursor.x, 0, cursor.x, getMaxHeight(), paint);

        paint.setAntiAlias(true);
    }

    public synchronized boolean addElement() {
        if (editMode && profile != null) {
            ControlElement element = new ControlElement(this);
            element.setX(cursor.x);
            element.setY(cursor.y);
            profile.addElement(element);
            profile.save();
            selectElement(element);
            return true;
        } else return false;
    }

    public synchronized boolean removeElement() {
        if (editMode && selectedElement != null && profile != null) {
            profile.removeElement(selectedElement);
            selectedElement = null;
            profile.save();
            invalidate();
            return true;
        } else return false;
    }

    public ControlElement getSelectedElement() {
        return selectedElement;
    }

    private synchronized void deselectAllElements() {
        selectedElement = null;
        if (profile != null) {
            for (ControlElement element : profile.getElements()) element.setSelected(false);
        }
    }

    private void selectElement(ControlElement element) {
        deselectAllElements();
        if (element != null) {
            selectedElement = element;
            selectedElement.setSelected(true);
        }
        invalidate();
    }

    public synchronized ControlsProfile getProfile() {
        return profile;
    }

    public synchronized void setProfile(ControlsProfile profile) {
        if (profile != null) {
            this.profile = profile;
            deselectAllElements();
        } else this.profile = null;
    }

    public boolean isShowTouchscreenControls() {
        return showTouchscreenControls;
    }

    public void setShowTouchscreenControls(boolean showTouchscreenControls) {
        this.showTouchscreenControls = showTouchscreenControls;
    }

    public int getPrimaryColor() {
        return Color.argb((int) (overlayOpacity * 255), 255, 255, 255);
    }

    public int getSecondaryColor() {
        return Color.argb((int) (overlayOpacity * 255), 2, 119, 189);
    }

    private synchronized ControlElement intersectElement(float x, float y) {
        if (profile != null) {
            for (ControlElement element : profile.getElements()) {
                if (element.containsPoint(x, y)) return element;
            }
        }
        return null;
    }

    public Paint getPaint() {
        return paint;
    }

    public Path getPath() {
        return path;
    }

    public ColorFilter getColorFilter() {
        return colorFilter;
    }

    public TouchpadView getTouchpadView() {
        return touchpadView;
    }

    public void setTouchpadView(TouchpadView touchpadView) {
        this.touchpadView = touchpadView;
    }

    public XServer getXServer() {
        return xServer;
    }

    public void setXServer(XServer xServer) {
        this.xServer = xServer;
        createMouseMoveTimer();
    }

    public int getMaxWidth() {
        return (int) Mathf.roundTo(getWidth(), snappingSize);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mouseMoveTimer != null)
            mouseMoveTimer.cancel();
        super.onDetachedFromWindow();
    }

    public int getMaxHeight() {
        return (int) Mathf.roundTo(getHeight(), snappingSize);
    }

    private void createMouseMoveTimer() {
        WinHandler winHandler = xServer.getWinHandler();
        if (mouseMoveTimer == null && profile != null) {
            final float cursorSpeed = profile.getCursorSpeed();
            mouseMoveTimer = new Timer();
            mouseMoveTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    if (mouseMoveOffset.x != 0 || mouseMoveOffset.y != 0) {// Only move if there's an offsete if there's an offset
                        if (xServer.isRelativeMouseMovement())
                            winHandler.mouseEvent(MouseEventFlags.MOVE, (int) (mouseMoveOffset.x * cursorSpeed * 10), (int) (mouseMoveOffset.y * cursorSpeed * 10), 0);
                        else
                            xServer.injectPointerMoveDelta(
                                    (int) (mouseMoveOffset.x * cursorSpeed * 10),
                                    (int) (mouseMoveOffset.y * cursorSpeed * 10)
                            );
                    }
                }
            }, 0, 1000 / 60); // 60 FPS
        }
    }


//    private void processJoystickInput(ExternalController controller) {
//        ExternalControllerBinding controllerBinding;
//        final int[] axes = {MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y};
//        final float[] values = {controller.state.thumbLX, controller.state.thumbLY, controller.state.thumbRX, controller.state.thumbRY, controller.state.getDPadX(), controller.state.getDPadY()};
//
//        for (byte i = 0; i < axes.length; i++) {
//            if (Math.abs(values[i]) > ControlElement.STICK_DEAD_ZONE) {
//                controllerBinding = controller.getControllerBinding(ExternalControllerBinding.getKeyCodeForAxis(axes[i], Mathf.sign(values[i])));
//                if (controllerBinding != null) handleInputEvent(controllerBinding.getBinding(), true, values[i]);
//            }
//            else {
//                controllerBinding = controller.getControllerBinding(ExternalControllerBinding.getKeyCodeForAxis(axes[i], (byte) 1));
//                if (controllerBinding != null) handleInputEvent(controllerBinding.getBinding(), false, values[i]);
//                controllerBinding = controller.getControllerBinding(ExternalControllerBinding.getKeyCodeForAxis(axes[i], (byte)-1));
//                if (controllerBinding != null) handleInputEvent(controllerBinding.getBinding(), false, values[i]);
//            }
//        }
//    }

    private void processJoystickInput(ExternalController controller) {
        final int[] axes = {
                MotionEvent.AXIS_X, MotionEvent.AXIS_Y,
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
                MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y
        };
        final float[] values = {
                controller.state.thumbLX, controller.state.thumbLY,
                controller.state.thumbRX, controller.state.thumbRY,
                controller.state.getDPadX(), controller.state.getDPadY()
        };

        for (int i = 0; i < axes.length; i++) {
            float value = values[i];
            if (Math.abs(value) > ControlElement.STICK_DEAD_ZONE) {
                byte sign = Mathf.sign(value);
                int keyCode = ExternalControllerBinding.getKeyCodeForAxis(axes[i], sign);
                ExternalControllerBinding controllerBinding = controller.getControllerBinding(keyCode);
                if (controllerBinding != null) {
                    handleInputEvent(controllerBinding.getBinding(), true, value);
                }
            } else {
                // Handle releasing the bindings when the axis returns to deadzone
                for (byte sign = -1; sign <= 1; sign += 2) {
                    int keyCode = ExternalControllerBinding.getKeyCodeForAxis(axes[i], sign);
                    ExternalControllerBinding controllerBinding = controller.getControllerBinding(keyCode);
                    if (controllerBinding != null) {
                        handleInputEvent(controllerBinding.getBinding(), false, value);
                    }
                }
            }
        }
    }


//    @Override
//    public boolean onGenericMotionEvent(MotionEvent event) {
//        if (!editMode && profile != null) {
//            ExternalController controller = profile.getController(event.getDeviceId());
//            if (controller != null && controller.updateStateFromMotionEvent(event)) {
//                ExternalControllerBinding controllerBinding;
//                controllerBinding = controller.getControllerBinding(KeyEvent.KEYCODE_BUTTON_L2);
//                if (controllerBinding != null) handleInputEvent(controllerBinding.getBinding(), controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
//
//                controllerBinding = controller.getControllerBinding(KeyEvent.KEYCODE_BUTTON_R2);
//                if (controllerBinding != null) handleInputEvent(controllerBinding.getBinding(), controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
//
//                processJoystickInput(controller);
//                return true;
//            }
//        }
//        return super.onGenericMotionEvent(event);
//    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        Log.d("InputControlsView", "dispatchGenericMotionEvent called. Source: " + event.getSource());
        return super.dispatchGenericMotionEvent(event);
    }


    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {

        Log.d("InputControlsView", "Motion event received. Source: " + event.getSource());
        Log.d("InputControlsView", "Device ID: " + event.getDeviceId());
        Log.d("InputControlsView", "Profile is " + (profile != null ? "set" : "null"));


        if (!editMode && profile != null) {
            // Retrieve the associated controller for this event
            ExternalController controller = profile.getController(event.getDeviceId());

            if (controller != null && controller.updateStateFromMotionEvent(event)) {
                // Process L2 and R2 button bindings
                ExternalControllerBinding controllerBinding;

                // L2 button
                controllerBinding = controller.getControllerBinding(KeyEvent.KEYCODE_BUTTON_L2);
                if (controllerBinding != null) {
                    handleInputEvent(controllerBinding.getBinding(), controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
                }

                // R2 button
                controllerBinding = controller.getControllerBinding(KeyEvent.KEYCODE_BUTTON_R2);
                if (controllerBinding != null) {
                    handleInputEvent(controllerBinding.getBinding(), controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
                }

                Log.d("InputEvent", "Event source: " + event.getSource());
                Log.d("InputEvent", "Device ID: " + event.getDeviceId());
                Log.d("InputEvent", "Action: " + event.getAction());

                // Process joystick inputs for mouse movement and other bindings
                processJoystickInput(controller);

                // Return true to indicate the motion event was handled
                return true;
            }
        }

        // Pass the event to the super method if not handled
        return super.onGenericMotionEvent(event);
    }


    @Override
    public boolean onTouchEvent(MotionEvent event) {

        boolean hapticsEnabled = preferences.getBoolean("touchscreen_haptics_enabled", true);

        // Reset the timeout when touch events occur within InputControlsView
        resetTouchscreenTimeout();

        if (editMode && readyToDraw) {
            if (virtualCursorMode) {
                handleVirtualCursorTouch(event);
            } else {
                handleEditorPointerAction(event.getActionMasked(), event.getX(), event.getY());
            }
            return true;
        }

        if (!editMode && profile != null) {
            int actionIndex = event.getActionIndex();
            int pointerId = event.getPointerId(actionIndex);
            int actionMasked = event.getActionMasked();
            boolean handled = false;

            switch (actionMasked) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    float x = event.getX(actionIndex);
                    float y = event.getY(actionIndex);

                    touchpadView.setPointerButtonLeftEnabled(true);
                    for (ControlElement element : profile.getElements()) {
                        if (element.handleTouchDown(pointerId, x, y)) {
                            handled = true;

                            // Trigger haptic feedback for input controls
                            if (hapticsEnabled) {
                                Vibrator vibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
                                if (vibrator != null && vibrator.hasVibrator()) {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                        vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE));
                                    } else {
                                        vibrator.vibrate(50); // Legacy method for older Android versions
                                    }

                                }

                            }
                        }
                        if (element.getBindingAt(0) == Binding.MOUSE_LEFT_BUTTON) {
                            touchpadView.setPointerButtonLeftEnabled(false);
                        }
                    }
                    if (!handled) touchpadView.onTouchEvent(event);
                    break;
                }
                case MotionEvent.ACTION_MOVE: {
                    for (byte i = 0, count = (byte) event.getPointerCount(); i < count; i++) {
                        float x = event.getX(i);
                        float y = event.getY(i);

                        handled = false;
                        for (ControlElement element : profile.getElements()) {
                            if (element.handleTouchMove(i, x, y)) handled = true;
                        }
                        if (!handled) touchpadView.onTouchEvent(event);
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_CANCEL:
                    for (ControlElement element : profile.getElements())
                        if (element.handleTouchUp(pointerId)) handled = true;
                    if (!handled) touchpadView.onTouchEvent(event);
                    break;
            }
        }
        return true;
    }


    private void resetTouchscreenTimeout() {
//        Log.d("InputControlsView", "Touch detected, resetting timeout.");
        if (timeoutHandler != null && hideControlsRunnable != null) {
            // Cancel any pending hide requests
            timeoutHandler.removeCallbacks(hideControlsRunnable);
            // Post a new request to hide the controls after 5 seconds
            timeoutHandler.postDelayed(hideControlsRunnable, 5000); // Adjust timeout as necessary
        }
    }

    public boolean onKeyEvent(KeyEvent event) {
        if (profile != null && event.getRepeatCount() == 0) {
            ExternalController controller = profile.getController(event.getDeviceId());
            if (controller != null) {
                ExternalControllerBinding controllerBinding = controller.getControllerBinding(event.getKeyCode());
                if (controllerBinding != null) {
                    int action = event.getAction();

                    if (action == KeyEvent.ACTION_DOWN) {
                        handleInputEvent(controllerBinding.getBinding(), true);
                    } else if (action == KeyEvent.ACTION_UP) {
                        handleInputEvent(controllerBinding.getBinding(), false);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    public void handleInputEvent(Binding binding, boolean isActionDown) {
        handleInputEvent(binding, isActionDown, 0);
    }

    // Специальный вход для двумерного STICK/TRACKPAD (передаёт знаковый deltaX / deltaY)
    public void handleStickAxisEvent(Binding binding, boolean isActionDown, float signedOffset) {
        WinHandler winHandler = xServer != null ? xServer.getWinHandler() : null;
        if (!binding.isGamepad() || profile == null) {
            handleInputEvent(binding, isActionDown, signedOffset);
            return;
        }
        GamepadState state = profile.getGamepadState();
        if (binding == Binding.GAMEPAD_LEFT_THUMB_UP || binding == Binding.GAMEPAD_LEFT_THUMB_DOWN) {
            state.thumbLY = isActionDown ? Mathf.clamp(signedOffset, -1f, 1f) : 0f;
        } else if (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT || binding == Binding.GAMEPAD_LEFT_THUMB_RIGHT) {
            state.thumbLX = isActionDown ? Mathf.clamp(signedOffset, -1f, 1f) : 0f;
        } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_UP || binding == Binding.GAMEPAD_RIGHT_THUMB_DOWN) {
            state.thumbRY = isActionDown ? Mathf.clamp(signedOffset, -1f, 1f) : 0f;
        } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT || binding == Binding.GAMEPAD_RIGHT_THUMB_RIGHT) {
            state.thumbRX = isActionDown ? Mathf.clamp(signedOffset, -1f, 1f) : 0f;
        } else {
            handleInputEvent(binding, isActionDown, signedOffset);
            return;
        }
        pushGamepadStateToHandler(winHandler, state);
    }

    // Считывание актуального значения с общей шины: побеждает элемент, который тронули последним (LTP),
    // пока он активно управляется; когда он отпущен/погас — возвращается значение оставшегося активного элемента
    public float getSharedBindingValue(Binding binding) {
        if (profile == null || binding == null || binding == Binding.NONE) return 0f;
        float latestVal = 0f;
        long latestTime = -1L;
        float fallbackMax = 0f;

        for (ControlElement el : profile.getElements()) {
            float c = el.getContributionForBinding(binding);
            if (c > fallbackMax) fallbackMax = c;
            if (c > 0.005f && el.isActivelyControlled()) {
                long t = el.getLastActivatedMs();
                if (t >= latestTime) {
                    latestTime = t;
                    latestVal = c;
                }
            }
        }
        return Mathf.clamp(latestTime >= 0L ? latestVal : fallbackMax, 0f, 1f);
    }

    public void recomputeSharedBinding(Binding binding) {
        if (profile == null || binding == null || binding == Binding.NONE) return;
        float val = getSharedBindingValue(binding);
        handleInputEvent(binding, val > 0.005f, val);
    }

    public void applyElementDependency(ControlElement source, boolean active) {
        if (profile == null || source == null) return;
        java.util.List<ControlElement> list = profile.getElements();
        for (ControlElement.DependencyLink link : source.getDependencies()) {
            int targetIdx = link.targetIndex;
            int depMode = link.mode;
            if (depMode == 0 || targetIdx < 0 || targetIdx >= list.size()) continue;
            ControlElement target = list.get(targetIdx);
            if (target == null || target == source) continue;

            if (depMode == 1 && active) {
                // 1: Сброс в 0
                target.resetAxisPermanent();
            } else if (depMode == 2) {
                // 2: Временно в 0 (пока нажата)
                target.setTemporaryMuted(active);
            } else if (depMode == 3 && active) {
                // 3: Копирование (Повторение с фиксацией)
                target.followServoValue(source.getCurrentOutputValue(), source.getDepSmoothingMs(), source.isDepSmoothAxis());
            } else if (depMode == 4 && active) {
                // 4: Триммер (Сдвиг +/-) для кнопок и полос
                if (source.getType() != ControlElement.Type.RATCHET_WHEEL) {
                    float step = (source.getType() == ControlElement.Type.RAMP_BUTTON)
                            ? (source.getTargetForce() * 0.05f)
                            : (source.getCurrentOutputValue() * 0.05f);
                    if (source.isAxisBipolar() && source.getRawAxisValue() < 0f)
                        step = -Math.abs(step);
                    target.applyTrimDelta(step, source.getDepSmoothingMs(), source.isDepSmoothAxis());
                }
            }
        }
        invalidate();
    }

    public void applyRatchetTrim(ControlElement source, int diffSteps) {

        if (profile == null || source == null || diffSteps == 0) return;
        java.util.List<ControlElement> list = profile.getElements();
        float turns = Math.max(0.5f, source.getGearTurns());
        float stepDelta = diffSteps / (Math.max(2, source.getRatchetSteps()) * turns);
        for (ControlElement.DependencyLink link : source.getDependencies()) {
            if (link.mode == 4 && link.targetIndex >= 0 && link.targetIndex < list.size()) {
                ControlElement target = list.get(link.targetIndex);
                if (target != null && target != source) {
                    target.applyTrimDelta(stepDelta, source.getDepSmoothingMs(), source.isDepSmoothAxis());
                }
            }
        }
    }

    public void handleInputEvent(Binding binding, boolean isActionDown, float offset) {
        WinHandler winHandler = xServer != null ? xServer.getWinHandler() : null;
        if (binding.isGamepad()) {
            GamepadState state = profile.getGamepadState();

            int buttonIdx = binding.ordinal() - Binding.GAMEPAD_BUTTON_A.ordinal();
            if (buttonIdx <= ExternalController.IDX_BUTTON_R2) {
                float analogVal = (offset != 0f) ? Mathf.clamp(Math.abs(offset), 0f, 1f) : (isActionDown ? 1.0f : 0f);
                if (buttonIdx == ExternalController.IDX_BUTTON_L2)
                    state.triggerL = isActionDown ? analogVal : 0f;
                else if (buttonIdx == ExternalController.IDX_BUTTON_R2)
                    state.triggerR = isActionDown ? analogVal : 0f;
                else
                    state.setPressed(buttonIdx, isActionDown);
            } else if (binding == Binding.GAMEPAD_LEFT_THUMB_UP || binding == Binding.GAMEPAD_LEFT_THUMB_DOWN) {
                float sign = (binding == Binding.GAMEPAD_LEFT_THUMB_UP) ? -1f : 1f;
                float mag = (offset != 0f) ? Mathf.clamp(Math.abs(offset), 0f, 1f) : 1f;
                float upVal = getSharedBindingValue(Binding.GAMEPAD_LEFT_THUMB_UP);
                float downVal = getSharedBindingValue(Binding.GAMEPAD_LEFT_THUMB_DOWN);
                if (upVal > 0.005f || downVal > 0.005f) {
                    state.thumbLY = Mathf.clamp(downVal - upVal, -1f, 1f);
                } else {
                    state.thumbLY = isActionDown ? (sign * mag) : 0f;
                }
            } else if (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT || binding == Binding.GAMEPAD_LEFT_THUMB_RIGHT) {
                float sign = (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT) ? -1f : 1f;
                float mag = (offset != 0f) ? Mathf.clamp(Math.abs(offset), 0f, 1f) : 1f;
                float leftVal = getSharedBindingValue(Binding.GAMEPAD_LEFT_THUMB_LEFT);
                float rightVal = getSharedBindingValue(Binding.GAMEPAD_LEFT_THUMB_RIGHT);
                if (leftVal > 0.005f || rightVal > 0.005f) {
                    state.thumbLX = Mathf.clamp(rightVal - leftVal, -1f, 1f);
                } else {
                    state.thumbLX = isActionDown ? (sign * mag) : 0f;
                }
            } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_UP || binding == Binding.GAMEPAD_RIGHT_THUMB_DOWN) {
                float sign = (binding == Binding.GAMEPAD_RIGHT_THUMB_UP) ? -1f : 1f;
                float mag = (offset != 0f) ? Mathf.clamp(Math.abs(offset), 0f, 1f) : 1f;
                float upVal = getSharedBindingValue(Binding.GAMEPAD_RIGHT_THUMB_UP);
                float downVal = getSharedBindingValue(Binding.GAMEPAD_RIGHT_THUMB_DOWN);
                if (upVal > 0.005f || downVal > 0.005f) {
                    state.thumbRY = Mathf.clamp(downVal - upVal, -1f, 1f);
                } else {
                    state.thumbRY = isActionDown ? (sign * mag) : 0f;
                }
            } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT || binding == Binding.GAMEPAD_RIGHT_THUMB_RIGHT) {
                float sign = (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT) ? -1f : 1f;
                float mag = (offset != 0f) ? Mathf.clamp(Math.abs(offset), 0f, 1f) : 1f;
                float leftVal = getSharedBindingValue(Binding.GAMEPAD_RIGHT_THUMB_LEFT);
                float rightVal = getSharedBindingValue(Binding.GAMEPAD_RIGHT_THUMB_RIGHT);
                if (leftVal > 0.005f || rightVal > 0.005f) {
                    state.thumbRX = Mathf.clamp(rightVal - leftVal, -1f, 1f);
                } else {
                    state.thumbRX = isActionDown ? (sign * mag) : 0f;
                }
            } else if (binding == Binding.GAMEPAD_DPAD_UP || binding == Binding.GAMEPAD_DPAD_RIGHT ||
                    binding == Binding.GAMEPAD_DPAD_DOWN || binding == Binding.GAMEPAD_DPAD_LEFT) {
                state.dpad[binding.ordinal() - Binding.GAMEPAD_DPAD_UP.ordinal()] = isActionDown;
            }

            pushGamepadStateToHandler(winHandler, state);
        } else {
            if (binding == Binding.MOUSE_MOVE_LEFT || binding == Binding.MOUSE_MOVE_RIGHT) {
                mouseMoveOffset.x = isActionDown ? (offset != 0 ? offset : (binding == Binding.MOUSE_MOVE_LEFT ? -1 : 1)) : 0;
                if (isActionDown) createMouseMoveTimer();
            } else if (binding == Binding.MOUSE_MOVE_DOWN || binding == Binding.MOUSE_MOVE_UP) {
                mouseMoveOffset.y = isActionDown ? (offset != 0 ? offset : (binding == Binding.MOUSE_MOVE_UP ? -1 : 1)) : 0;
                if (isActionDown) createMouseMoveTimer();
            } else {
                Pointer.Button pointerButton = binding.getPointerButton();
                if (isActionDown) {
                    if (pointerButton != null) {
                        if (xServer.isRelativeMouseMovement()) {
                            int wheelDelta = pointerButton == Pointer.Button.BUTTON_SCROLL_UP ? MOUSE_WHEEL_DELTA : (pointerButton == Pointer.Button.BUTTON_SCROLL_DOWN ? -MOUSE_WHEEL_DELTA : 0);
                            winHandler.mouseEvent(MouseEventFlags.getFlagFor(pointerButton, true), 0, 0, wheelDelta);
                        } else {
                            xServer.injectPointerButtonPress(pointerButton);
                        }
                    } else xServer.injectKeyPress(binding.keycode);
                } else {
                    if (pointerButton != null) {
                        if (xServer.isRelativeMouseMovement()) {
                            winHandler.mouseEvent(MouseEventFlags.getFlagFor(pointerButton, false), 0, 0, 0);
                        } else {
                            xServer.injectPointerButtonRelease(pointerButton);
                        }
                    } else xServer.injectKeyRelease(binding.keycode);
                }
            }
        }
    }

    private void pushGamepadStateToHandler(WinHandler winHandler, GamepadState state) {
        if (winHandler != null) {
            ExternalController controller = winHandler.getCurrentController();
            if (controller != null) controller.state.copy(state);
            winHandler.sendGamepadState();
            winHandler.sendVirtualGamepadState(state);
        }
    }

    public Bitmap getIcon(byte id) {
        int idx = id & 0xFF;
        if (idx >= icons.length) return null;
        if (icons[idx] == null) {
            Context context = getContext();
            try (InputStream is = context.getAssets().open("inputcontrols/icons/" + idx + ".png")) {
                icons[idx] = BitmapFactory.decodeStream(is);
            } catch (IOException e) {
            }
        }
        return icons[idx];
    }

    public void setOnGroupSelectionChangedListener(OnGroupSelectionChangedListener listener) {
        this.groupListener = listener;
    }

    public boolean isAreaSelectMode() {
        return areaSelectMode;
    }

    public void setAreaSelectMode(boolean enabled) {
        this.areaSelectMode = enabled;
        isDraggingLasso = false;
        if (!enabled && groupSelection.isEmpty()) {
            notifyGroupChanged();
        }
        invalidate();
    }

    public boolean isVirtualCursorMode() {
        return virtualCursorMode;
    }

    public void setVirtualCursorMode(boolean enabled) {
        this.virtualCursorMode = enabled;
        if (enabled && getWidth() > 0 && getHeight() > 0) {
            virtualCursorPos.set(getWidth() * 0.5f, getHeight() * 0.5f);
        }
        virtualCursorButtonPressed = false;
        invalidate();
    }

    public void onEditorScreenRotated() {
        post(() -> {
            if (profile != null && getWidth() > 0 && getHeight() > 0) {
                snappingSize = getWidth() / 100;
                profile.loadElements(this);
                recomputeGroupBounds();
                invalidate();
            }
        });
    }

    public void clearGroupSelection() {
        groupSelection.clear();
        activeGroupHandle = 0;
        isDraggingLasso = false;
        notifyGroupChanged();
        invalidate();
    }

    private void notifyGroupChanged() {
        if (groupListener != null) {
            groupListener.onGroupSelectionChanged(groupSelection);
        }
    }

    private void recomputeGroupBounds() {
        if (groupSelection.isEmpty()) {
            groupBounds.setEmpty();
            return;
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (ControlElement el : groupSelection) {
            Rect bb = el.getBoundingBox();
            if (bb.left < minX) minX = bb.left;
            if (bb.top < minY) minY = bb.top;
            if (bb.right > maxX) maxX = bb.right;
            if (bb.bottom > maxY) maxY = bb.bottom;
        }
        float pad = Math.max(8f, snappingSize * 0.6f);
        groupBounds.set(minX - pad, minY - pad, maxX + pad, maxY + pad);
    }

    private boolean groupPivotMode = false;

    public boolean isGroupPivotMode() {
        return groupPivotMode;
    }

    public void setGroupPivotMode(boolean groupPivotMode) {
        this.groupPivotMode = groupPivotMode;
    }

    public void scaleSelectedGroup(float factorX, float factorY, float factorScale) {
        if (groupSelection.isEmpty() || profile == null) return;
        recomputeGroupBounds();
        float cx = groupBounds.centerX();
        float cy = groupBounds.centerY();
        for (ControlElement el : groupSelection) {
            if (groupPivotMode) {
                float dx = el.getX() - cx;
                float dy = el.getY() - cy;
                el.setX(Math.round(cx + dx * factorX * factorScale));
                el.setY(Math.round(cy + dy * factorY * factorScale));
            }
            if (factorX != 1.0f) el.setScaleX(el.getScaleX() * factorX);
            if (factorY != 1.0f) el.setScaleY(el.getScaleY() * factorY);
            if (factorScale != 1.0f) {
                el.setScale(Mathf.clamp(el.getScale() * factorScale, 0.35f, 3.0f));
            }
        }
        recomputeGroupBounds();
        profile.save();
        invalidate();
    }
    public void applyGroupButtonShape(ControlElement.Shape shape) {
        if (groupSelection.isEmpty() || profile == null) return;
        for (ControlElement el : groupSelection) {
            if (el.getType() == ControlElement.Type.BUTTON || el.getType() == ControlElement.Type.RAMP_BUTTON) {
                el.setShape(shape);
            }
        }
        recomputeGroupBounds();
        profile.save();
        invalidate();
    }

    public void toggleGroupButtonSwitch() {
        if (groupSelection.isEmpty() || profile == null) return;
        boolean targetState = false;
        for (ControlElement el : groupSelection) {
            if (el.getType() == ControlElement.Type.BUTTON || el.getType() == ControlElement.Type.RAMP_BUTTON) {
                if (!el.isToggleSwitch()) {
                    targetState = true;
                    break;
                }
            }
        }
        for (ControlElement el : groupSelection) {
            if (el.getType() == ControlElement.Type.BUTTON || el.getType() == ControlElement.Type.RAMP_BUTTON) {
                el.setToggleSwitch(targetState);
            }
        }
        profile.save();
        invalidate();
    }

    private int hitTestGroupHandle(float x, float y) {
        if (groupSelection.isEmpty()) return 0;
        recomputeGroupBounds();
        float r = Math.max(26f, snappingSize * 1.8f);
        float l = groupBounds.left, t = groupBounds.top, ri = groupBounds.right, b = groupBounds.bottom;
        float mx = groupBounds.centerX(), my = groupBounds.centerY();

        if (Math.hypot(x - l, y - t) <= r) return 2;   // TL
        if (Math.hypot(x - mx, y - t) <= r) return 3;  // T
        if (Math.hypot(x - ri, y - t) <= r) return 4;  // TR
        if (Math.hypot(x - ri, y - my) <= r) return 5; // R
        if (Math.hypot(x - ri, y - b) <= r) return 6;  // BR
        if (Math.hypot(x - mx, y - b) <= r) return 7;  // B
        if (Math.hypot(x - l, y - b) <= r) return 8;   // BL
        if (Math.hypot(x - l, y - my) <= r) return 9;  // L
        if (groupBounds.contains(x, y)) return 1;      // Center move
        return 0;
    }

    private void captureInitialGroupState() {
        recomputeGroupBounds();
        initialGroupBounds.set(groupBounds);
        initialElementStates.clear();
        for (ControlElement el : groupSelection) {
            initialElementStates.add(new float[]{el.getX(), el.getY(), el.getScaleX(), el.getScaleY(), el.getScale()});
        }
    }

    private void handleVirtualCursorTouch(MotionEvent event) {
        int action = event.getActionMasked();
        float tx = event.getX();
        float ty = event.getY();

        float btnW = Math.max(150f, snappingSize * 9f);
        float btnH = Math.max(64f, snappingSize * 3.8f);
        virtualClickBtnRect.set(24f, getHeight() - btnH - 24f, 24f + btnW, getHeight() - 24f);

        if (action == MotionEvent.ACTION_DOWN) {
            if (virtualClickBtnRect.contains(tx, ty)) {
                // Кнопка-триггер: переключает зажатие ЛКМ при каждом нажатии
                virtualCursorButtonPressed = !virtualCursorButtonPressed;
                if (virtualCursorButtonPressed) {
                    handleEditorPointerAction(MotionEvent.ACTION_DOWN, virtualCursorPos.x, virtualCursorPos.y);
                } else {
                    handleEditorPointerAction(MotionEvent.ACTION_UP, virtualCursorPos.x, virtualCursorPos.y);
                }
            } else {
                virtualTouchLast.set(tx, ty);
                virtualLastTapMs = android.os.SystemClock.uptimeMillis();
            }
            invalidate();
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (!virtualClickBtnRect.contains(tx, ty)) {
                float dx = (tx - virtualTouchLast.x) * 1.15f;
                float dy = (ty - virtualTouchLast.y) * 1.15f;
                virtualTouchLast.set(tx, ty);
                virtualCursorPos.x = Mathf.clamp(virtualCursorPos.x + dx, 0f, getWidth());
                virtualCursorPos.y = Mathf.clamp(virtualCursorPos.y + dy, 0f, getHeight());
                if (virtualCursorButtonPressed) {
                    handleEditorPointerAction(MotionEvent.ACTION_MOVE, virtualCursorPos.x, virtualCursorPos.y);
                }
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (!virtualClickBtnRect.contains(tx, ty) && !virtualCursorButtonPressed) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - virtualLastTapMs < 200L) {
                    handleEditorPointerAction(MotionEvent.ACTION_DOWN, virtualCursorPos.x, virtualCursorPos.y);
                    handleEditorPointerAction(MotionEvent.ACTION_UP, virtualCursorPos.x, virtualCursorPos.y);
                    invalidate();
                }
            }
        }
    }
    private void handleEditorPointerAction(int action, float x, float y) {
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                int handle = hitTestGroupHandle(x, y);
                if (handle > 0) {
                    activeGroupHandle = handle;
                    dragStartPoint.set(x, y);
                    captureInitialGroupState();
                    return;
                }

                if (areaSelectMode) {
                    clearGroupSelection();
                    isDraggingLasso = true;
                    lassoStart.set(x, y);
                    lassoEnd.set(x, y);
                    invalidate();
                    return;
                }

                if (!groupSelection.isEmpty()) {
                    clearGroupSelection();
                }

                ControlElement element = intersectElement(x, y);
                moveCursor = true;
                if (element != null) {
                    offsetX = x - element.getX();
                    offsetY = y - element.getY();
                    moveCursor = false;
                }
                selectElement(element);
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (activeGroupHandle > 0 && !groupSelection.isEmpty()) {
                    float dx = x - dragStartPoint.x;
                    float dy = y - dragStartPoint.y;
                    if (activeGroupHandle == 1) {
                        for (int i = 0; i < groupSelection.size(); i++) {
                            float[] st = initialElementStates.get(i);
                            ControlElement el = groupSelection.get(i);
                            el.setX((int) Mathf.roundTo(st[0] + dx, Math.max(1, snappingSize / 2)));
                            el.setY((int) Mathf.roundTo(st[1] + dy, Math.max(1, snappingSize / 2)));
                        }
                    } else {
                        float oldW = Math.max(20f, initialGroupBounds.width());
                        float oldH = Math.max(20f, initialGroupBounds.height());
                        float newL = initialGroupBounds.left, newT = initialGroupBounds.top;
                        float newR = initialGroupBounds.right, newB = initialGroupBounds.bottom;

                        if (activeGroupHandle == 2 || activeGroupHandle == 8 || activeGroupHandle == 9)
                            newL += dx;
                        if (activeGroupHandle == 4 || activeGroupHandle == 5 || activeGroupHandle == 6)
                            newR += dx;
                        if (activeGroupHandle == 2 || activeGroupHandle == 3 || activeGroupHandle == 4)
                            newT += dy;
                        if (activeGroupHandle == 6 || activeGroupHandle == 7 || activeGroupHandle == 8)
                            newB += dy;
                        float sx = Mathf.clamp((newR - newL) / oldW, 0.25f, 3.0f);
                        float sy = Mathf.clamp((newB - newT) / oldH, 0.25f, 3.0f);
                        float anchorX = (activeGroupHandle == 2 || activeGroupHandle == 8 || activeGroupHandle == 9) ? initialGroupBounds.right : initialGroupBounds.left;
                        float anchorY = (activeGroupHandle == 2 || activeGroupHandle == 3 || activeGroupHandle == 4) ? initialGroupBounds.bottom : initialGroupBounds.top;
                        for (int i = 0; i < groupSelection.size(); i++) {
                            float[] st = initialElementStates.get(i);
                            ControlElement el = groupSelection.get(i);
                            el.setX(Math.round(anchorX + (st[0] - anchorX) * sx));
                            el.setY(Math.round(anchorY + (st[1] - anchorY) * sy));
                            el.setScaleX(st[2] * sx);
                            el.setScaleY(st[3] * sy);
                        }
                    }
                    recomputeGroupBounds();
                    invalidate();
                    return;
                }
                if (isDraggingLasso) {
                    lassoEnd.set(x, y);
                    invalidate();
                    return;
                }
                if (selectedElement != null) {
                    int snap = virtualCursorMode ? 1 : snappingSize;
                    selectedElement.setX((int) Mathf.roundTo(x - offsetX, snap));
                    selectedElement.setY((int) Mathf.roundTo(y - offsetY, snap));
                    invalidate();
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                if (activeGroupHandle > 0) {
                    activeGroupHandle = 0;
                    if (profile != null) profile.save();
                    invalidate();
                    return;
                }
                if (isDraggingLasso) {
                    isDraggingLasso = false;
                    android.graphics.RectF selRect = new android.graphics.RectF(
                            Math.min(lassoStart.x, lassoEnd.x), Math.min(lassoStart.y, lassoEnd.y),
                            Math.max(lassoStart.x, lassoEnd.x), Math.max(lassoStart.y, lassoEnd.y)
                    );
                    deselectAllElements();
                    groupSelection.clear();
                    if (profile != null) {
                        for (ControlElement el : profile.getElements()) {
                            Rect bb = el.getBoundingBox();
                            if (android.graphics.RectF.intersects(selRect, new android.graphics.RectF(bb))) {
                                groupSelection.add(el);
                                el.setSelected(true);
                            }
                        }
                    }
                    recomputeGroupBounds();
                    notifyGroupChanged();
                    invalidate();
                    return;
                }
                if (selectedElement != null && profile != null) profile.save();
                if (moveCursor) {
                    int snap = virtualCursorMode ? 1 : snappingSize;
                    cursor.set((int) Mathf.roundTo(x, snap), (int) Mathf.roundTo(y, snap));
                }
                invalidate();
                break;
            }
        }
    }

    private void drawGroupSelectionOverlay(Canvas canvas) {
        if (isDraggingLasso) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(45, 0, 230, 118));
            float l = Math.min(lassoStart.x, lassoEnd.x), t = Math.min(lassoStart.y, lassoEnd.y);
            float r = Math.max(lassoStart.x, lassoEnd.x), b = Math.max(lassoStart.y, lassoEnd.y);
            canvas.drawRect(l, t, r, b, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            paint.setColor(Color.rgb(0, 230, 118));
            canvas.drawRect(l, t, r, b, paint);
        }
        if (!groupSelection.isEmpty()) {
            recomputeGroupBounds();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            paint.setColor(Color.rgb(0, 230, 118));
            canvas.drawRect(groupBounds, paint);
            float hr = Math.max(10f, snappingSize * 0.65f);
            float l = groupBounds.left, t = groupBounds.top, ri = groupBounds.right, b = groupBounds.bottom;
            float mx = groupBounds.centerX(), my = groupBounds.centerY();
            float[][] pts = {{l, t}, {mx, t}, {ri, t}, {ri, my}, {ri, b}, {mx, b}, {l, b}, {l, my}};
            for (float[] p : pts) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(0, 230, 118));
                canvas.drawCircle(p[0], p[1], hr, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                paint.setColor(Color.BLACK);
                canvas.drawCircle(p[0], p[1], hr, paint);
            }
        }
    }

    private void drawVirtualMouseOverlay(Canvas canvas) {
        float btnW = Math.max(150f, snappingSize * 9f);
        float btnH = Math.max(64f, snappingSize * 3.8f);
        virtualClickBtnRect.set(24f, getHeight() - btnH - 24f, 24f + btnW, getHeight() - 24f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(virtualCursorButtonPressed ? Color.rgb(255, 193, 7) : Color.argb(210, 45, 55, 65));
        canvas.drawRoundRect(virtualClickBtnRect, 14f, 14f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(virtualClickBtnRect, 14f, 14f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(virtualCursorButtonPressed ? Color.BLACK : Color.WHITE);
        paint.setTextSize(btnH * 0.34f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(virtualCursorButtonPressed ? "ЗАЖАТО" : "ЛКМ (ЗАЖАТЬ)",
                virtualClickBtnRect.centerX(),
                virtualClickBtnRect.centerY() - (paint.descent() + paint.ascent()) * 0.5f, paint);
// Рисуем стрелку курсора мыши
        float cx = virtualCursorPos.x;
        float cy = virtualCursorPos.y;
        float sz = Math.max(24f, snappingSize * 1.6f);
        Path arrow = path;
        arrow.reset();
        arrow.moveTo(cx, cy);
        arrow.lineTo(cx, cy + sz);
        arrow.lineTo(cx + sz * 0.28f, cy + sz * 0.72f);
        arrow.lineTo(cx + sz * 0.48f, cy + sz * 1.12f);
        arrow.lineTo(cx + sz * 0.64f, cy + sz * 1.04f);
        arrow.lineTo(cx + sz * 0.44f, cy + sz * 0.64f);
        arrow.lineTo(cx + sz * 0.76f, cy + sz * 0.64f);
        arrow.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(virtualCursorButtonPressed ? Color.YELLOW : Color.WHITE);
        canvas.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(Color.BLACK);
        canvas.drawPath(arrow, paint);
    }
}
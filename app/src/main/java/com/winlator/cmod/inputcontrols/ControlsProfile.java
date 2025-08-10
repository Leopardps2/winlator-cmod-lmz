package com.winlator.cmod.inputcontrols;

import android.content.Context;

import androidx.annotation.NonNull;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.widget.InputControlsView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class ControlsProfile implements Comparable<ControlsProfile> {
    public final int id;
    private String name;
    private float cursorSpeed = 1.0f;
    private final ArrayList<ControlElement> elements = new ArrayList<>();
    private final ArrayList<ExternalController> controllers = new ArrayList<>();
    private final List<ControlElement> immutableElements = Collections.unmodifiableList(elements);
    private boolean elementsLoaded = false;
    private boolean controllersLoaded = false;
    private boolean virtualGamepad = false;
    private final Context context;
    private GamepadState gamepadState;

    public ControlsProfile(Context context, int id) {
        this.context = context;
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public float getCursorSpeed() {
        return cursorSpeed;
    }

    public void setCursorSpeed(float cursorSpeed) {
        this.cursorSpeed = cursorSpeed;
    }

    public boolean isVirtualGamepad() {
        return virtualGamepad;
    }

    public GamepadState getGamepadState() {
        if (gamepadState == null) gamepadState = new GamepadState();
        return gamepadState;
    }

    public ExternalController addController(String id) {
        ExternalController controller = getController(id);
        if (controller == null) controllers.add(controller = ExternalController.getController(id));
        controllersLoaded = true;
        return controller;
    }

    public void removeController(ExternalController controller) {
        if (!controllersLoaded) loadControllers();
        controllers.remove(controller);
    }

    public ExternalController getController(String id) {
        if (!controllersLoaded) loadControllers();
        for (ExternalController controller : controllers) if (controller.getId().equals(id)) return controller;
        return null;
    }

    public ExternalController getController(int deviceId) {
        if (!controllersLoaded) loadControllers();
        for (ExternalController controller : controllers) if (controller.getDeviceId() == deviceId) return controller;
        return null;
    }

    @NonNull
    @Override
    public String toString() {
        return name;
    }

    @Override
    public int compareTo(ControlsProfile o) {
        return Integer.compare(id, o.id);
    }

    public boolean isElementsLoaded() {
        return elementsLoaded;
    }

    public void save() {
        File file = getProfileFile(context, id);

        try {
            JSONObject data = new JSONObject();
            data.put("id", id);
            data.put("name", name);
            data.put("cursorSpeed", Float.valueOf(cursorSpeed));

            JSONArray elementsJSONArray = new JSONArray();
            if (!elementsLoaded && file.isFile()) {
                JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
                elementsJSONArray = profileJSONObject.getJSONArray("elements");
            }
            else for (ControlElement element : elements) elementsJSONArray.put(element.toJSONObject());
            data.put("elements", elementsJSONArray);

            JSONArray controllersJSONArray = new JSONArray();
            if (!controllersLoaded && file.isFile()) {
                JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
                if (profileJSONObject.has("controllers")) controllersJSONArray = profileJSONObject.getJSONArray("controllers");
            }
            else {
                for (ExternalController controller : controllers) {
                    JSONObject controllerJSONObject = controller.toJSONObject();
                    if (controllerJSONObject != null) controllersJSONArray.put(controllerJSONObject);
                }
            }
            if (controllersJSONArray.length() > 0) data.put("controllers", controllersJSONArray);

            FileUtils.writeString(file, data.toString());
        }
        catch (JSONException e) {}
    }

    public static File getProfileFile(Context context, int id) {
        return new File(InputControlsManager.getProfilesDir(context), "controls-"+id+".icp");
    }

    public void addElement(ControlElement element) {
        elements.add(element);
        elementsLoaded = true;
    }

    public void removeElement(ControlElement element) {
        elements.remove(element);
        elementsLoaded = true;
    }

    public List<ControlElement> getElements() {
        return immutableElements;
    }

    public boolean isTemplate() {
        return name.toLowerCase(Locale.ENGLISH).contains("template");
    }

    public ArrayList<ExternalController> loadControllers() {
        controllers.clear();
        controllersLoaded = false;

        File file = getProfileFile(context, id);
        if (!file.isFile()) return controllers;

        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            if (!profileJSONObject.has("controllers")) return controllers;
            JSONArray controllersJSONArray = profileJSONObject.getJSONArray("controllers");
            for (int i = 0; i < controllersJSONArray.length(); i++) {
                JSONObject controllerJSONObject = controllersJSONArray.getJSONObject(i);
                String id = controllerJSONObject.getString("id");
                ExternalController controller = new ExternalController();
                controller.setId(id);
                controller.setName(controllerJSONObject.getString("name"));

                JSONArray controllerBindingsJSONArray = controllerJSONObject.getJSONArray("controllerBindings");
                for (int j = 0; j < controllerBindingsJSONArray.length(); j++) {
                    JSONObject controllerBindingJSONObject = controllerBindingsJSONArray.getJSONObject(j);
                    ExternalControllerBinding controllerBinding = new ExternalControllerBinding();
                    controllerBinding.setKeyCode(controllerBindingJSONObject.getInt("keyCode"));
                    controllerBinding.setBinding(Binding.fromString(controllerBindingJSONObject.getString("binding")));
                    controller.addControllerBinding(controllerBinding);
                }
                controllers.add(controller);
            }
            controllersLoaded = true;
        }
        catch (JSONException e) {
            e.printStackTrace();
        }
        return controllers;
    }

    public void loadElements(InputControlsView inputControlsView) {
        elements.clear();
        elementsLoaded = false;
        virtualGamepad = false;


        File file = getProfileFile(context, id);
        if (!file.isFile()) return;

        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            JSONArray elementsJSONArray = profileJSONObject.getJSONArray("elements");
            for (int i = 0; i < elementsJSONArray.length(); i++) {
                JSONObject elementJSONObject = elementsJSONArray.getJSONObject(i);
                ControlElement element = new ControlElement(inputControlsView);
                element.setType(ControlElement.Type.valueOf(elementJSONObject.getString("type")));
                element.setShape(ControlElement.Shape.valueOf(elementJSONObject.getString("shape")));
                element.setToggleSwitch(elementJSONObject.getBoolean("toggleSwitch"));
                element.setX((int)(elementJSONObject.getDouble("x") * inputControlsView.getMaxWidth()));
                element.setY((int)(elementJSONObject.getDouble("y") * inputControlsView.getMaxHeight()));
                element.setScale((float)elementJSONObject.getDouble("scale"));
                element.setText(elementJSONObject.getString("text"));
                element.setIconId(elementJSONObject.getInt("iconId"));
                if (elementJSONObject.has("scaleX")) element.setScaleX((float)elementJSONObject.getDouble("scaleX"));
                if (elementJSONObject.has("scaleY")) element.setScaleY((float)elementJSONObject.getDouble("scaleY"));
                if (elementJSONObject.has("drumWaist")) element.setDrumWaist((float)elementJSONObject.getDouble("drumWaist"));
                if (elementJSONObject.has("cornerRadius")) element.setCornerRadius((float)elementJSONObject.getDouble("cornerRadius"));
                if (elementJSONObject.has("stripDeadzone")) element.setStripDeadzone((float)elementJSONObject.getDouble("stripDeadzone"));
                if (elementJSONObject.has("stripCenterDeadzone")) element.setStripCenterDeadzone((float)elementJSONObject.getDouble("stripCenterDeadzone"));
                if (elementJSONObject.has("lampOffColor")) element.setLampOffColor(elementJSONObject.getInt("lampOffColor"));
                if (elementJSONObject.has("lampOnColor")) element.setLampOnColor(elementJSONObject.getInt("lampOnColor"));
                if (elementJSONObject.has("lampOffAlpha")) element.setLampOffAlpha(elementJSONObject.getInt("lampOffAlpha"));
                if (elementJSONObject.has("lampOnAlpha")) element.setLampOnAlpha(elementJSONObject.getInt("lampOnAlpha"));
                if (elementJSONObject.has("lampIntensity")) element.setLampIntensity((float)elementJSONObject.getDouble("lampIntensity"));
                if (elementJSONObject.has("incandescentEffect")) element.setIncandescentEffect(elementJSONObject.getBoolean("incandescentEffect"));
                if (elementJSONObject.has("lampBlinkAtMax")) element.setLampBlinkAtMax(elementJSONObject.getBoolean("lampBlinkAtMax"));
                if (elementJSONObject.has("lampBlinkMs")) element.setLampBlinkMs(elementJSONObject.getInt("lampBlinkMs"));
                if (elementJSONObject.has("gearTurns")) element.setGearTurns((float)elementJSONObject.getDouble("gearTurns"));
                if (elementJSONObject.has("numberPos")) element.setNumberPos(elementJSONObject.getInt("numberPos"));
                if (elementJSONObject.has("ratchetSteps")) element.setRatchetSteps(elementJSONObject.getInt("ratchetSteps"));
                if (elementJSONObject.has("ratchetSound")) element.setRatchetSound(elementJSONObject.getBoolean("ratchetSound"));
                if (elementJSONObject.has("ratchetVibrate")) element.setRatchetVibrate(elementJSONObject.getBoolean("ratchetVibrate"));
                if (elementJSONObject.has("range")) element.setRange(ControlElement.Range.valueOf(elementJSONObject.getString("range")));
                if (elementJSONObject.has("orientation")) element.setOrientation((byte)elementJSONObject.getInt("orientation"));
                if (elementJSONObject.has("rotationAngle")) element.setRotationAngle((float)elementJSONObject.getDouble("rotationAngle"));
                if (elementJSONObject.has("axisBipolar")) element.setAxisBipolar(elementJSONObject.getBoolean("axisBipolar"));
                if (elementJSONObject.has("holdValue")) element.setHoldValue(elementJSONObject.getBoolean("holdValue"));
                if (elementJSONObject.has("targetForce")) element.setTargetForce((float)elementJSONObject.getDouble("targetForce"));
                if (elementJSONObject.has("riseTimeMs")) element.setRiseTimeMs(elementJSONObject.getInt("riseTimeMs"));
                if (elementJSONObject.has("decayTimeMs")) element.setDecayTimeMs(elementJSONObject.getInt("decayTimeMs"));
                if (elementJSONObject.has("colorMode")) element.setColorMode(elementJSONObject.getInt("colorMode"));
                if (elementJSONObject.has("depTargetIndex")) element.setDepTargetIndex(elementJSONObject.getInt("depTargetIndex"));
                if (elementJSONObject.has("depMode")) element.setDepMode(elementJSONObject.getInt("depMode"));
                if (elementJSONObject.has("depSmoothingMs")) element.setDepSmoothingMs(elementJSONObject.getInt("depSmoothingMs"));
                if (elementJSONObject.has("depSmoothAxis")) element.setDepSmoothAxis(elementJSONObject.getBoolean("depSmoothAxis"));
                if (elementJSONObject.has("doubleTapReset")) element.setDoubleTapReset(elementJSONObject.getBoolean("doubleTapReset"));
                if (elementJSONObject.has("ratchetSideGestures")) element.setRatchetSideGestures(elementJSONObject.getBoolean("ratchetSideGestures"));
                if (elementJSONObject.has("ratchetSideZone")) element.setRatchetSideZone((float)elementJSONObject.getDouble("ratchetSideZone"));
                if (elementJSONObject.has("ratchetShowSpring")) element.setRatchetShowSpring(elementJSONObject.getBoolean("ratchetShowSpring"));
                if (elementJSONObject.has("dependencies")) {
                    JSONArray depsArray = elementJSONObject.getJSONArray("dependencies");
                    for (int d = 0; d < depsArray.length(); d++) {
                        JSONObject depObj = depsArray.getJSONObject(d);
                        element.addDependency(depObj.getInt("target"), depObj.getInt("mode"));
                    }
                }

                boolean hasGamepadBinding = true;
                JSONArray bindingsJSONArray = elementJSONObject.getJSONArray("bindings");
                for (int j = 0; j < bindingsJSONArray.length(); j++) {
                    Binding binding = Binding.fromString(bindingsJSONArray.getString(j));
                    element.setBindingAt(j, Binding.fromString(bindingsJSONArray.getString(j)));
                    if (!binding.isGamepad()) hasGamepadBinding = false;
                }

                if (!virtualGamepad && hasGamepadBinding) virtualGamepad = true;
                elements.add(element);
            }
            elementsLoaded = true;
        }
        catch (JSONException e) {
            e.printStackTrace();
        }
    }
}

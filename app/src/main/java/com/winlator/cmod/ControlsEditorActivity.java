package com.winlator.cmod;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.inputcontrols.LampColorDialog;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.UnitUtils;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.NumberPicker;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ControlsEditorActivity extends AppCompatActivity implements View.OnClickListener {
    private InputControlsView inputControlsView;
    private ControlsProfile profile;
    private boolean isPortraitMode = false;
    private Button btSelectArea;
    private Button btCursorMode;
    private Button btGroupPivot;
    private View hsvGroupToolbar;
    private TextView tvGroupCount;
    private View llGroupButtonPolicy;

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        AppUtils.hideSystemUI(this);
        setContentView(R.layout.controls_editor_activity);

        inputControlsView = new InputControlsView(this);
        inputControlsView.setEditMode(true);
        inputControlsView.setOverlayOpacity(0.6f);

        profile = InputControlsManager.loadProfile(this, ControlsProfile.getProfileFile(this, getIntent().getIntExtra("profile_id", 0)));
        ((TextView) findViewById(R.id.TVProfileName)).setText(profile.getName());
        inputControlsView.setProfile(profile);

        FrameLayout container = findViewById(R.id.FLContainer);
        container.addView(inputControlsView, 0);

        container.findViewById(R.id.BTAddElement).setOnClickListener(this);
        container.findViewById(R.id.BTRemoveElement).setOnClickListener(this);
        container.findViewById(R.id.BTElementSettings).setOnClickListener(this);

        container.findViewById(R.id.BTRotateScreen).setOnClickListener(this);
        btSelectArea = container.findViewById(R.id.BTSelectArea);
        btCursorMode = container.findViewById(R.id.BTCursorMode);
        btSelectArea.setOnClickListener(this);
        btCursorMode.setOnClickListener(this);
        View topToolbar = container.findViewById(R.id.LLTopToolbar);
        attachToolbarDragHandle(container.findViewById(R.id.TVDragTopBar), topToolbar, container);
        attachToolbarDragHandle(container.findViewById(R.id.TVDragBottomBar), hsvGroupToolbar, container);

        btGroupPivot = container.findViewById(R.id.BTGroupPivot);
        btGroupPivot.setOnClickListener(this);

        hsvGroupToolbar = container.findViewById(R.id.HSVGroupToolbar);
        tvGroupCount = container.findViewById(R.id.TVGroupCount);
        llGroupButtonPolicy = container.findViewById(R.id.LLGroupButtonPolicy);

        container.findViewById(R.id.BTGroupWMinus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupWPlus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupHMinus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupHPlus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupSMinus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupSPlus).setOnClickListener(this);
        container.findViewById(R.id.BTGroupShapeRect).setOnClickListener(this);
        container.findViewById(R.id.BTGroupShapeRound).setOnClickListener(this);
        container.findViewById(R.id.BTGroupShapeSquare).setOnClickListener(this);
        container.findViewById(R.id.BTGroupShapeCircle).setOnClickListener(this);
        container.findViewById(R.id.BTGroupToggle).setOnClickListener(this);
        container.findViewById(R.id.BTGroupDone).setOnClickListener(this);

        inputControlsView.setOnGroupSelectionChangedListener(this::updateGroupToolbar);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        AppUtils.hideSystemUI(this);
        View topToolbar = findViewById(R.id.LLTopToolbar);
        if (topToolbar != null) {
            topToolbar.setTranslationX(0f);
            topToolbar.setTranslationY(0f);
        }
        if (hsvGroupToolbar != null) {
            hsvGroupToolbar.setTranslationX(0f);
            hsvGroupToolbar.setTranslationY(0f);
        }
        inputControlsView.onEditorScreenRotated();
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void attachToolbarDragHandle(View handle, View targetPanel, View parentContainer) {
        final float[] dPos = new float[2];
        handle.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    dPos[0] = targetPanel.getX() - event.getRawX();
                    dPos[1] = targetPanel.getY() - event.getRawY();
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    float maxX = Math.max(0f, parentContainer.getWidth() - targetPanel.getWidth());
                    float maxY = Math.max(0f, parentContainer.getHeight() - targetPanel.getHeight());
                    float nx = Mathf.clamp(event.getRawX() + dPos[0], 0f, maxX);
                    float ny = Mathf.clamp(event.getRawY() + dPos[1], 0f, maxY);
                    targetPanel.setX(nx);
                    targetPanel.setY(ny);
                    return true;
            }
            return false;
        });
    }
    private void updateGroupToolbar(List<ControlElement> group) {
        if (group == null || group.isEmpty()) {
            hsvGroupToolbar.setVisibility(View.GONE);
            return;
        }
        hsvGroupToolbar.setVisibility(View.VISIBLE);
        tvGroupCount.setText("Выбрано: " + group.size());
        boolean hasButtons = false;
        for (ControlElement el : group) {
            if (el.getType() == ControlElement.Type.BUTTON || el.getType() == ControlElement.Type.RAMP_BUTTON) {
                hasButtons = true;
                break;
            }
        }
        llGroupButtonPolicy.setVisibility(hasButtons ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.BTAddElement:
                if (!inputControlsView.addElement()) {
                    AppUtils.showToast(this, R.string.no_profile_selected);
                }
                break;
            case R.id.BTRemoveElement:
                if (!inputControlsView.removeElement()) {
                    AppUtils.showToast(this, R.string.no_control_element_selected);
                }
                break;
            case R.id.BTElementSettings:
                ControlElement selectedElement = inputControlsView.getSelectedElement();
                if (selectedElement != null) {
                    showControlElementSettings(v);
                } else AppUtils.showToast(this, R.string.no_control_element_selected);
                break;
            case R.id.BTRotateScreen:
                isPortraitMode = !isPortraitMode;
                setRequestedOrientation(isPortraitMode
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                break;
            case R.id.BTSelectArea: {
                boolean active = !inputControlsView.isAreaSelectMode();
                inputControlsView.setAreaSelectMode(active);
                btSelectArea.setTextColor(active ? Color.CYAN : Color.WHITE);
                break;
            }
            case R.id.BTCursorMode: {
                boolean active = !inputControlsView.isVirtualCursorMode();
                inputControlsView.setVirtualCursorMode(active);
                btCursorMode.setTextColor(active ? Color.YELLOW : Color.WHITE);
                break;
            }
            case R.id.BTGroupPivot: {
                boolean groupPivot = !inputControlsView.isGroupPivotMode();
                inputControlsView.setGroupPivotMode(groupPivot);
                btGroupPivot.setText(groupPivot ? "Опора: Группа" : "Опора: Своя");
                btGroupPivot.setTextColor(groupPivot ? Color.CYAN : Color.rgb(255, 213, 79));
                break;
            }
            case R.id.BTGroupWMinus:
                inputControlsView.scaleSelectedGroup(0.92f, 1.0f, 1.0f);
                break;
            case R.id.BTGroupWPlus:
                inputControlsView.scaleSelectedGroup(1.08f, 1.0f, 1.0f);
                break;
            case R.id.BTGroupHMinus:
                inputControlsView.scaleSelectedGroup(1.0f, 0.92f, 1.0f);
                break;
            case R.id.BTGroupHPlus:
                inputControlsView.scaleSelectedGroup(1.0f, 1.08f, 1.0f);
                break;
            case R.id.BTGroupSMinus:
                inputControlsView.scaleSelectedGroup(1.0f, 1.0f, 0.92f);
                break;
            case R.id.BTGroupSPlus:
                inputControlsView.scaleSelectedGroup(1.0f, 1.0f, 1.08f);
                break;
            case R.id.BTGroupShapeRect:
                inputControlsView.applyGroupButtonShape(ControlElement.Shape.RECT);
                break;
            case R.id.BTGroupShapeRound:
                inputControlsView.applyGroupButtonShape(ControlElement.Shape.ROUND_RECT);
                break;
            case R.id.BTGroupShapeSquare:
                inputControlsView.applyGroupButtonShape(ControlElement.Shape.SQUARE);
                break;
            case R.id.BTGroupShapeCircle:
                inputControlsView.applyGroupButtonShape(ControlElement.Shape.CIRCLE);
                break;
            case R.id.BTGroupToggle:
                inputControlsView.toggleGroupButtonSwitch();
                break;
            case R.id.BTGroupDone:
                inputControlsView.clearGroupSelection();
                inputControlsView.setAreaSelectMode(false);
                btSelectArea.setTextColor(Color.WHITE);
                break;
        }
    }
    private void showControlElementSettings(View anchorView) {
        final ControlElement element = inputControlsView.getSelectedElement();
        View view = LayoutInflater.from(this).inflate(R.layout.control_element_settings, null);

        final Runnable updateLayout = () -> {
            ControlElement.Type type = element.getType();
            view.findViewById(R.id.LLShape).setVisibility(View.GONE);
            view.findViewById(R.id.CBToggleSwitch).setVisibility(View.GONE);
            view.findViewById(R.id.LLCustomTextIcon).setVisibility(View.GONE);
            view.findViewById(R.id.LLRangeOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLAxisOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLStripDeadzoneOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLDrumDesignOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLGearDrumOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLRatchetOptions).setVisibility(View.GONE);
            view.findViewById(R.id.LLRampOptions).setVisibility(View.GONE);

            if (type == ControlElement.Type.BUTTON) {
                view.findViewById(R.id.LLShape).setVisibility(View.VISIBLE);
                view.findViewById(R.id.CBToggleSwitch).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLCustomTextIcon).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.RAMP_BUTTON) {
                view.findViewById(R.id.LLShape).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLRampOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.CBToggleSwitch).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLCustomTextIcon).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.TOUCH_STRIP) {
                view.findViewById(R.id.LLAxisOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLStripDeadzoneOptions).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.SLIDER_AXIS) {
                view.findViewById(R.id.LLAxisOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLStripDeadzoneOptions).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.ROTARY_DRUM) {
                view.findViewById(R.id.LLAxisOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLDrumDesignOptions).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.GEAR_DRUM) {
                view.findViewById(R.id.LLAxisOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLDrumDesignOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLGearDrumOptions).setVisibility(View.VISIBLE);
            } else if (type == ControlElement.Type.RATCHET_WHEEL) {
                view.findViewById(R.id.LLAxisOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLDrumDesignOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLRatchetOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.LLGearDrumOptions).setVisibility(View.VISIBLE);

            } else if (type == ControlElement.Type.RANGE_BUTTON) {
                view.findViewById(R.id.LLRangeOptions).setVisibility(View.VISIBLE);
                view.findViewById(R.id.CBToggleSwitch).setVisibility(View.VISIBLE);
            }

            loadBindingSpinners(element, view);
        };

        loadTypeSpinner(element, view.findViewById(R.id.SType), updateLayout);
        loadShapeSpinner(element, view.findViewById(R.id.SShape));
        loadRangeSpinner(element, view.findViewById(R.id.SRange));

        final TextView tvScale = view.findViewById(R.id.TVScale);
        SeekBar sbScale = view.findViewById(R.id.SBScale);
        sbScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvScale.setText(progress + "%");
                if (fromUser) {
                    progress = (int) Mathf.roundTo(progress, 5);
                    seekBar.setProgress(progress);
                    element.setScale(progress / 100.0f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        sbScale.setProgress((int) (element.getScale() * 100));

        TextView tvScaleX = view.findViewById(R.id.TVScaleX);
        SeekBar sbScaleX = view.findViewById(R.id.SBScaleX);
        int initSX = Math.round(element.getScaleX() * 100f);
        sbScaleX.setProgress(initSX);
        tvScaleX.setText(initSX + "%");
        sbScaleX.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvScaleX.setText(p + "%");
                if (u) {
                    element.setScaleX(p / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        TextView tvScaleY = view.findViewById(R.id.TVScaleY);
        SeekBar sbScaleY = view.findViewById(R.id.SBScaleY);
        int initSY = Math.round(element.getScaleY() * 100f);
        sbScaleY.setProgress(initSY);
        tvScaleY.setText(initSY + "%");
        sbScaleY.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvScaleY.setText(p + "%");
                if (u) {
                    element.setScaleY(p / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        final TextView tvRot = view.findViewById(R.id.TVRotationAngle);
        final SeekBar sbRot = view.findViewById(R.id.SBRotationAngle);
        int initRot = Math.round(element.getRotationAngle()) % 360;
        if (initRot < 0) initRot += 360;
        sbRot.setProgress(initRot);
        tvRot.setText(initRot + "°");
        sbRot.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvRot.setText(progress + "°");
                if (fromUser) {
                    element.setRotationAngle(progress);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        View.OnClickListener rotPreset = btn -> {
            int id = btn.getId();
            int deg = (id == R.id.BTRot180) ? 180 : (id == R.id.BTRot270 ? 270 : (id == R.id.BTRot90 ? 90 : (id == R.id.BTRot45 ? 45 : (id == R.id.BTRot315 ? 315 : 0))));
            sbRot.setProgress(deg);
            element.setRotationAngle(deg);
            profile.save();
            inputControlsView.invalidate();
        };
        view.findViewById(R.id.BTRot0).setOnClickListener(rotPreset);
        view.findViewById(R.id.BTRot180).setOnClickListener(rotPreset);
        view.findViewById(R.id.BTRot45).setOnClickListener(rotPreset);
        view.findViewById(R.id.BTRot90).setOnClickListener(rotPreset);
        view.findViewById(R.id.BTRot270).setOnClickListener(rotPreset);
        view.findViewById(R.id.BTRot315).setOnClickListener(rotPreset);
        RadioGroup rgAxisMode = view.findViewById(R.id.RGAxisRangeMode);
        rgAxisMode.check(element.isAxisBipolar() ? R.id.RBAxis100To0To100 : R.id.RBAxis0To100);
        rgAxisMode.setOnCheckedChangeListener((g, id) -> {
            element.setAxisBipolar(id == R.id.RBAxis100To0To100);
            loadBindingSpinners(element, view);
            profile.save();
            inputControlsView.invalidate();
        });
        CheckBox cbHoldAxis = view.findViewById(R.id.CBHoldAxisValue);
        cbHoldAxis.setChecked(element.isHoldValue());
        cbHoldAxis.setOnCheckedChangeListener((b, c) -> {
            element.setHoldValue(c);
            profile.save();
            inputControlsView.invalidate();
        });
        CheckBox cbDoubleTap = view.findViewById(R.id.CBDoubleTapReset);
        cbDoubleTap.setChecked(element.isDoubleTapReset());
        cbDoubleTap.setOnCheckedChangeListener((b, c) -> {
            element.setDoubleTapReset(c);
            profile.save();
        });
        TextView tvCorner = view.findViewById(R.id.TVCornerRadius);
        SeekBar sbCorner = view.findViewById(R.id.SBCornerRadius);
        int initCorner = Math.round(element.getCornerRadius() * 100f);
        sbCorner.setProgress(initCorner);
        tvCorner.setText(initCorner + "%");
        sbCorner.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvCorner.setText(p + "%");
                if (u) {
                    element.setCornerRadius(p / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        TextView tvDz = view.findViewById(R.id.TVStripDeadzone);
        SeekBar sbDz = view.findViewById(R.id.SBStripDeadzone);
        int initDz = Math.round(element.getStripDeadzone() * 100f);
        sbDz.setProgress(initDz);
        tvDz.setText(initDz + "%");
        sbDz.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvDz.setText(p + "%");
                if (u) {
                    element.setStripDeadzone(p / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        TextView tvCdz = view.findViewById(R.id.TVStripCenterDeadzone);
        SeekBar sbCdz = view.findViewById(R.id.SBStripCenterDeadzone);
        int initCdz = Math.round(element.getStripCenterDeadzone() * 100f);
        sbCdz.setProgress(initCdz);
        tvCdz.setText(initCdz + "%");
        sbCdz.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvCdz.setText(p + "%");
                if (u) {
                    element.setStripCenterDeadzone(p / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        TextView tvWaist = view.findViewById(R.id.TVDrumWaist);
        SeekBar sbWaist = view.findViewById(R.id.SBDrumWaist);
        int initWaist = Math.round(element.getDrumWaist() * 100f);
        sbWaist.setProgress(initWaist + 100);
        tvWaist.setText(initWaist + "%");
        sbWaist.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                int val = p - 100;
                tvWaist.setText(val + "%");
                if (u) {
                    element.setDrumWaist(val / 100f);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        TextView tvTurns = view.findViewById(R.id.TVGearTurns);
        SeekBar sbTurns = view.findViewById(R.id.SBGearTurns);
        int initTurns = Math.round(element.getGearTurns() * 10f);
        sbTurns.setProgress(initTurns);
        tvTurns.setText((initTurns / 10f) + " об.");
        sbTurns.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                float t = p / 10f;
                tvTurns.setText(t + " об.");
                if (u) {
                    element.setGearTurns(t);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        RadioGroup rgNumPos = view.findViewById(R.id.RGNumberPos);
        int np = element.getNumberPos();
        rgNumPos.check(np == 1 ? R.id.RBNumLeft : (np == 2 ? R.id.RBNumRight : (np == 3 ? R.id.RBNumCenter : (np == 4 ? R.id.RBNumTop : (np == 5 ? R.id.RBNumBottom : R.id.RBNumHide)))));
        rgNumPos.setOnCheckedChangeListener((g, id) -> {
            int pos = (id == R.id.RBNumLeft) ? 1 : (id == R.id.RBNumRight ? 2 : (id == R.id.RBNumCenter ? 3 : (id == R.id.RBNumTop ? 4 : (id == R.id.RBNumBottom ? 5 : 0))));
            element.setNumberPos(pos);
            profile.save();
            inputControlsView.invalidate();
        });
        TextView tvRatchetSteps = view.findViewById(R.id.TVRatchetSteps);
        SeekBar sbRatchetSteps = view.findViewById(R.id.SBRatchetSteps);
        sbRatchetSteps.setProgress(element.getRatchetSteps());
        tvRatchetSteps.setText(String.valueOf(element.getRatchetSteps()));
        sbRatchetSteps.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvRatchetSteps.setText(String.valueOf(p));
                if (u) {
                    element.setRatchetSteps(p);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        CheckBox cbRatchetSpring = view.findViewById(R.id.CBRatchetShowSpring);
        cbRatchetSpring.setChecked(element.isRatchetShowSpring());
        cbRatchetSpring.setOnCheckedChangeListener((b, c) -> {
            element.setRatchetShowSpring(c);
            profile.save();
            inputControlsView.invalidate();
        });

        CheckBox cbRatchetSound = view.findViewById(R.id.CBRatchetSound);
        cbRatchetSound.setChecked(element.isRatchetSound());
        cbRatchetSound.setOnCheckedChangeListener((b, c) -> {
            element.setRatchetSound(c);
            profile.save();
        });

        CheckBox cbRatchetVibrate = view.findViewById(R.id.CBRatchetVibrate);
        cbRatchetVibrate.setChecked(element.isRatchetVibrate());
        cbRatchetVibrate.setOnCheckedChangeListener((b, c) -> {
            element.setRatchetVibrate(c);
            profile.save();
        });

        CheckBox cbRatchetGestures = view.findViewById(R.id.CBRatchetSideGestures);
        cbRatchetGestures.setChecked(element.isRatchetSideGestures());
        cbRatchetGestures.setOnCheckedChangeListener((b, c) -> {
            element.setRatchetSideGestures(c);
            loadBindingSpinners(element, view);
            profile.save();
        });

        TextView tvSideZone = view.findViewById(R.id.TVRatchetSideZone);
        SeekBar sbSideZone = view.findViewById(R.id.SBRatchetSideZone);
        int initSz = Math.round(element.getRatchetSideZone() * 100f);
        sbSideZone.setProgress(initSz);
        tvSideZone.setText(initSz + "%");
        sbSideZone.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvSideZone.setText(p + "%");
                if (u) {
                    element.setRatchetSideZone(p / 100f);
                    profile.save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        TextView tvForce = view.findViewById(R.id.TVTargetForce);
        SeekBar sbForce = view.findViewById(R.id.SBTargetForce);
        int initForce = Math.round(element.getTargetForce() * 100f);
        sbForce.setProgress(initForce);
        tvForce.setText(initForce + "%");
        sbForce.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvForce.setText(p + "%");
                if (u) {
                    element.setTargetForce(p / 100f);
                    profile.save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        TextView tvRise = view.findViewById(R.id.TVRiseTime);
        SeekBar sbRise = view.findViewById(R.id.SBRiseTime);
        sbRise.setProgress(element.getRiseTimeMs());
        tvRise.setText(element.getRiseTimeMs() + " мс");
        sbRise.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvRise.setText(p + " мс");
                if (u) {
                    element.setRiseTimeMs(p);
                    profile.save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        TextView tvDecay = view.findViewById(R.id.TVDecayTime);
        SeekBar sbDecay = view.findViewById(R.id.SBDecayTime);
        sbDecay.setProgress(element.getDecayTimeMs());
        tvDecay.setText(element.getDecayTimeMs() + " мс");
        sbDecay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvDecay.setText(p + " мс");
                if (u) {
                    element.setDecayTimeMs(p);
                    profile.save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        RadioGroup rgColorMode = view.findViewById(R.id.RGColorMode);
        int cm = element.getColorMode();
        rgColorMode.check(cm == 0 ? R.id.RBColorCustomRGB : (cm == 2 ? R.id.RBColorRel : R.id.RBColorAbs));
        rgColorMode.setOnCheckedChangeListener((g, id) -> {
            int mode = (id == R.id.RBColorCustomRGB) ? 0 : (id == R.id.RBColorRel ? 2 : 1);
            element.setColorMode(mode);
            profile.save();
            inputControlsView.invalidate();
        });

        view.findViewById(R.id.BTOpenLampDialog).setOnClickListener(v -> {
            LampColorDialog.forElement(this, element, () -> {
                rgColorMode.check(R.id.RBColorCustomRGB);
                profile.save();
                inputControlsView.invalidate();
            }).show();
        });

        LinearLayout llDepsList = view.findViewById(R.id.LLDependenciesList);
        List<ControlElement> allElements = profile.getElements();
        List<String> targetNames = new ArrayList<>();
        for (int i = 0; i < allElements.size(); i++) {
            ControlElement el = allElements.get(i);
            String label = "#" + (i + 1) + " [" + el.getType().name() + "]";
            if (el.getText() != null && !el.getText().isEmpty()) label += " " + el.getText();
            else if (el.getBindingAt(0) != Binding.NONE)
                label += " (" + el.getBindingAt(0).toString() + ")";
            targetNames.add(label);
        }
        String[] modeNames = {"1: Сброс в 0", "2: Временно в 0 (пока нажата)", "3: Копирование (Повторение)", "4: Триммер (Сдвиг +/-)"};
        Runnable rebuildDepsUI = new Runnable() {
            @Override
            public void run() {
                llDepsList.removeAllViews();
                List<ControlElement.DependencyLink> links = element.getDependencies();
                for (int idx = 0; idx < links.size(); idx++) {
                    final ControlElement.DependencyLink link = links.get(idx);
                    LinearLayout row = new LinearLayout(ControlsEditorActivity.this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(0, 6, 0, 6);

                    Spinner spT = new Spinner(ControlsEditorActivity.this);
                    spT.setAdapter(new ArrayAdapter<>(ControlsEditorActivity.this, android.R.layout.simple_spinner_dropdown_item, targetNames));
                    if (link.targetIndex >= 0 && link.targetIndex < targetNames.size())
                        spT.setSelection(link.targetIndex, false);
                    spT.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                            link.targetIndex = pos;
                            profile.save();
                        }

                        @Override
                        public void onNothingSelected(AdapterView<?> p) {
                        }
                    });
                    row.addView(spT);

                    LinearLayout bottomRow = new LinearLayout(ControlsEditorActivity.this);
                    bottomRow.setOrientation(LinearLayout.HORIZONTAL);
                    Spinner spM = new Spinner(ControlsEditorActivity.this);
                    spM.setAdapter(new ArrayAdapter<>(ControlsEditorActivity.this, android.R.layout.simple_spinner_dropdown_item, modeNames));
                    int mSel = Math.max(0, Math.min(3, link.mode - 1));
                    spM.setSelection(mSel, false);
                    spM.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                            link.mode = pos + 1;
                            profile.save();
                        }

                        @Override
                        public void onNothingSelected(AdapterView<?> p) {
                        }
                    });
                    bottomRow.addView(spM, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    Button btnDel = new Button(ControlsEditorActivity.this);
                    btnDel.setText("X");
                    btnDel.setOnClickListener(v -> {
                        element.removeDependency(link);
                        profile.save();
                        run();
                    });
                    bottomRow.addView(btnDel);
                    row.addView(bottomRow);
                    llDepsList.addView(row);
                }
            }
        };
        rebuildDepsUI.run();

        view.findViewById(R.id.BTAddDependency).setOnClickListener(v -> {
            if (!allElements.isEmpty()) {
                element.addDependency(0, 4);
                profile.save();
                rebuildDepsUI.run();
            }
        });

        TextView tvDepSmooth = view.findViewById(R.id.TVDepSmoothing);
        SeekBar sbDepSmooth = view.findViewById(R.id.SBDepSmoothing);
        sbDepSmooth.setProgress(element.getDepSmoothingMs());
        tvDepSmooth.setText(element.getDepSmoothingMs() + " мс");
        sbDepSmooth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tvDepSmooth.setText(p + " мс");
                if (u) {
                    element.setDepSmoothingMs(p);
                    profile.save();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        CheckBox cbDepSmoothAxis = view.findViewById(R.id.CBDepSmoothAxis);
        cbDepSmoothAxis.setChecked(element.isDepSmoothAxis());
        cbDepSmoothAxis.setOnCheckedChangeListener((b, c) -> {
            element.setDepSmoothAxis(c);
            profile.save();
        });
        RadioGroup rgOrientation = view.findViewById(R.id.RGOrientation);
        rgOrientation.check(element.getOrientation() == 1 ? R.id.RBVertical : R.id.RBHorizontal);
        rgOrientation.setOnCheckedChangeListener((group, checkedId) -> {
            element.setOrientation((byte) (checkedId == R.id.RBVertical ? 1 : 0));
            profile.save();
            inputControlsView.invalidate();
        });
        NumberPicker npColumns = view.findViewById(R.id.NPColumns);
        npColumns.setValue(element.getBindingCount());
        npColumns.setOnValueChangeListener((numberPicker, value) -> {
            element.setBindingCount(value);
            profile.save();
            inputControlsView.invalidate();
        });
        CheckBox cbToggleSwitch = view.findViewById(R.id.CBToggleSwitch);
        cbToggleSwitch.setChecked(element.isToggleSwitch());
        cbToggleSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            element.setToggleSwitch(isChecked);
            profile.save();
        });
        final EditText etCustomText = view.findViewById(R.id.ETCustomText);
        etCustomText.setText(element.getText());
        final LinearLayout llIconList = view.findViewById(R.id.LLIconList);
        loadIcons(llIconList, element.getIconId());
        updateLayout.run();
        PopupWindow popupWindow = AppUtils.showPopupWindow(anchorView, view, 340, 0);
        popupWindow.setOnDismissListener(() -> {
            String text = etCustomText.getText().toString().trim();
            byte iconId = 0;
            for (int i = 0; i < llIconList.getChildCount(); i++) {
                View child = llIconList.getChildAt(i);
                if (child.isSelected()) {
                    iconId = (byte) child.getTag();
                    break;
                }
            }
            element.setText(text);
            element.setIconId(iconId);
            profile.save();
            inputControlsView.invalidate();
        });
    }

    private void loadTypeSpinner(final ControlElement element, Spinner spinner, Runnable callback) {
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ControlElement.Type.names()));
        spinner.setSelection(element.getType().ordinal(), false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                element.setType(ControlElement.Type.values()[position]);
                profile.save();
                callback.run();
                inputControlsView.invalidate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void loadShapeSpinner(final ControlElement element, Spinner spinner) {
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ControlElement.Shape.names()));
        spinner.setSelection(element.getShape().ordinal(), false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                element.setShape(ControlElement.Shape.values()[position]);
                profile.save();
                inputControlsView.invalidate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void loadBindingSpinners(ControlElement element, View view) {
        LinearLayout container = view.findViewById(R.id.LLBindings);
        container.removeAllViews();

        ControlElement.Type type = element.getType();
        if (type == ControlElement.Type.BUTTON || type == ControlElement.Type.RAMP_BUTTON) {
            loadBindingSpinner(element, container, 0, R.string.binding);
        } else if (type == ControlElement.Type.RATCHET_WHEEL) {
            loadBindingSpinner(element, container, 0, R.string.binding_up);
            loadBindingSpinner(element, container, 1, R.string.binding_down);
            if (element.isRatchetSideGestures()) {
                loadBindingSpinner(element, container, 2, R.string.binding);
                loadBindingSpinner(element, container, 3, R.string.binding_right);
                loadBindingSpinner(element, container, 4, R.string.binding_left);
            }
        } else if (element.isAnalogElement()) {
            loadBindingSpinner(element, container, 0, element.isAxisBipolar() ? R.string.binding_right : R.string.binding);
            if (element.isAxisBipolar()) {
                loadBindingSpinner(element, container, 1, R.string.binding_left);
            }
        } else if (type == ControlElement.Type.D_PAD || type == ControlElement.Type.STICK || type == ControlElement.Type.TRACKPAD) {
            loadBindingSpinner(element, container, 0, R.string.binding_up);
            loadBindingSpinner(element, container, 1, R.string.binding_right);
            loadBindingSpinner(element, container, 2, R.string.binding_down);
            loadBindingSpinner(element, container, 3, R.string.binding_left);
        }
    }

    private void loadBindingSpinner(final ControlElement element, LinearLayout container, final int index, int titleResId) {
        View view = LayoutInflater.from(this).inflate(R.layout.binding_field, container, false);
        ((TextView) view.findViewById(R.id.TVTitle)).setText(titleResId);
        final Spinner sBindingType = view.findViewById(R.id.SBindingType);
        final Spinner sBinding = view.findViewById(R.id.SBinding);

        Runnable update = () -> {
            String[] bindingEntries = null;
            switch (sBindingType.getSelectedItemPosition()) {
                case 0:
                    bindingEntries = Binding.keyboardBindingLabels();
                    break;
                case 1:
                    bindingEntries = Binding.mouseBindingLabels();
                    break;
                case 2:
                    bindingEntries = Binding.gamepadBindingLabels();
                    break;
            }
            sBinding.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, bindingEntries));
            AppUtils.setSpinnerSelectionFromValue(sBinding, element.getBindingAt(index).toString());
        };

        sBindingType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                update.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        Binding selectedBinding = element.getBindingAt(index);
        if (selectedBinding.isKeyboard()) sBindingType.setSelection(0, false);
        else if (selectedBinding.isMouse()) sBindingType.setSelection(1, false);
        else if (selectedBinding.isGamepad()) sBindingType.setSelection(2, false);

        sBinding.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Binding binding = Binding.NONE;
                switch (sBindingType.getSelectedItemPosition()) {
                    case 0:
                        binding = Binding.keyboardBindingValues()[position];
                        break;
                    case 1:
                        binding = Binding.mouseBindingValues()[position];
                        break;
                    case 2:
                        binding = Binding.gamepadBindingValues()[position];
                        break;
                }
                if (binding != element.getBindingAt(index)) {
                    element.setBindingAt(index, binding);
                    profile.save();
                    inputControlsView.invalidate();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        update.run();
        container.addView(view);
    }

    private void loadRangeSpinner(final ControlElement element, Spinner spinner) {
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ControlElement.Range.names()));
        spinner.setSelection(element.getRange().ordinal(), false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                element.setRange(ControlElement.Range.values()[position]);
                profile.save();
                inputControlsView.invalidate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void loadIcons(final LinearLayout parent, byte selectedId) {
        byte[] iconIds = new byte[0];
        try {
            String[] filenames = getAssets().list("inputcontrols/icons/");
            iconIds = new byte[filenames.length];
            for (int i = 0; i < filenames.length; i++) {
                iconIds[i] = Byte.parseByte(FileUtils.getBasename(filenames[i]));
            }
        } catch (IOException e) {
        }
        Arrays.sort(iconIds);
        int size = (int) UnitUtils.dpToPx(40);
        int margin = (int) UnitUtils.dpToPx(2);
        int padding = (int) UnitUtils.dpToPx(4);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.setMargins(margin, 0, margin, 0);
        for (final byte id : iconIds) {
            ImageView imageView = new ImageView(this);
            imageView.setLayoutParams(params);
            imageView.setPadding(padding, padding, padding, padding);
            imageView.setBackgroundResource(R.drawable.icon_background);
            imageView.setTag(id);
            imageView.setSelected(id == selectedId);
            imageView.setOnClickListener((v) -> {
                for (int i = 0; i < parent.getChildCount(); i++)
                    parent.getChildAt(i).setSelected(false);
                imageView.setSelected(true);
            });
            try (InputStream is = getAssets().open("inputcontrols/icons/" + id + ".png")) {
                imageView.setImageBitmap(BitmapFactory.decodeStream(is));
            } catch (IOException e) {
            }
            parent.addView(imageView);
        }
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        overridePendingTransition(R.anim.slide_in_down, R.anim.slide_out_up);
    }
}
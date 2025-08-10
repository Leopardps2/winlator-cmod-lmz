package com.winlator.cmod.inputcontrols;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.winlator.cmod.core.UnitUtils;
import com.winlator.cmod.math.Mathf;

public class LampColorDialog extends Dialog {

    public interface LampTarget {
        int getOffColor();
        void setOffColor(int color);
        int getOnColor();
        void setOnColor(int color);
        int getOffAlpha();
        void setOffAlpha(int alpha);
        int getOnAlpha();
        void setOnAlpha(int alpha);
        float getIntensity();
        void setIntensity(float intensity);
        boolean isIncandescent();
        void setIncandescent(boolean enabled);
        boolean isBlinkAtMax();
        void setBlinkAtMax(boolean enabled);
        int getBlinkMs();
        void setBlinkMs(int ms);
        void onUpdated();
    }

    public static LampColorDialog forElement(Context context, ControlElement element, Runnable onSaveAndRedraw) {
        return new LampColorDialog(context, new LampTarget() {
            @Override public int getOffColor() { return element.getLampOffColor(); }
            @Override public void setOffColor(int c) { element.setLampOffColor(c); }
            @Override public int getOnColor() { return element.getLampOnColor(); }
            @Override public void setOnColor(int c) { element.setLampOnColor(c); }
            @Override public int getOffAlpha() { return element.getLampOffAlpha(); }
            @Override public void setOffAlpha(int a) { element.setLampOffAlpha(a); }
            @Override public int getOnAlpha() { return element.getLampOnAlpha(); }
            @Override public void setOnAlpha(int a) { element.setLampOnAlpha(a); }
            @Override public float getIntensity() { return element.getLampIntensity(); }
            @Override public void setIntensity(float i) { element.setLampIntensity(i); }
            @Override public boolean isIncandescent() { return element.isIncandescentEffect(); }
            @Override public void setIncandescent(boolean e) { element.setIncandescentEffect(e); }
            @Override public boolean isBlinkAtMax() { return element.isLampBlinkAtMax(); }
            @Override public void setBlinkAtMax(boolean e) { element.setLampBlinkAtMax(e); }
            @Override public int getBlinkMs() { return element.getLampBlinkMs(); }
            @Override public void setBlinkMs(int ms) { element.setLampBlinkMs(ms); }
            @Override public void onUpdated() {
                element.setColorMode(0);
                if (onSaveAndRedraw != null) onSaveAndRedraw.run();
            }
        });
    }

    private final LampTarget target;
    private boolean editingOnState = true;
    private float previewLevel = 1.0f;
    private float currentHue = 35f;
    private float currentSat = 0.85f;
    private float currentVal = 1.0f;

    private TextView btnStateOff;
    private TextView btnStateOn;
    private LampPreviewView previewView;
    private SpectrumPickerView spectrumView;
    private SeekBar sbTest;
    private SeekBar sbBrightness;
    private SeekBar sbAlpha;
    private SeekBar sbIntensity;
    private SeekBar sbBlinkRate;
    private TextView tvTest;
    private TextView tvBrightness;
    private TextView tvAlpha;
    private TextView tvIntensity;
    private TextView tvBlinkRate;

    public LampColorDialog(Context context, LampTarget target) {
        super(context);
        this.target = target;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        buildUI(context);
        loadStateToControls(true);
    }

    private int dp(float dp) {
        return (int) UnitUtils.dpToPx(dp);
    }

    private void buildUI(Context ctx) {
        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(Color.rgb(26, 28, 34));

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(ctx);
        title.setText("Настройка лампы");
        title.setTextColor(Color.WHITE);
        title.setTextSize(15f);
        topBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnStateOff = new TextView(ctx);
        btnStateOff.setText("  0 / ВЫКЛ  ");
        btnStateOff.setTextSize(13f);
        btnStateOff.setPadding(dp(10), dp(6), dp(10), dp(6));
        btnStateOff.setGravity(Gravity.CENTER);
        btnStateOff.setClickable(true);
        btnStateOff.setFocusable(true);
        btnStateOff.setOnClickListener(v -> loadStateToControls(false));
        topBar.addView(btnStateOff);

        btnStateOn = new TextView(ctx);
        btnStateOn.setText("  100% / ВКЛ  ");
        btnStateOn.setTextSize(13f);
        btnStateOn.setPadding(dp(10), dp(6), dp(10), dp(6));
        btnStateOn.setGravity(Gravity.CENTER);
        btnStateOn.setClickable(true);
        btnStateOn.setFocusable(true);
        btnStateOn.setOnClickListener(v -> loadStateToControls(true));
        LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        onLp.leftMargin = dp(8);
        topBar.addView(btnStateOn, onLp);
        root.addView(topBar);

        LinearLayout previewRow = new LinearLayout(ctx);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        previewRow.setPadding(0, dp(4), 0, dp(4));

        previewView = new LampPreviewView(ctx);
        previewRow.addView(previewView, new LinearLayout.LayoutParams(dp(100), dp(42)));

        LinearLayout testCol = new LinearLayout(ctx);
        testCol.setOrientation(LinearLayout.VERTICAL);
        testCol.setPadding(dp(10), 0, 0, 0);
        tvTest = new TextView(ctx);
        tvTest.setText("Проверка накала: 100%");
        tvTest.setTextColor(Color.LTGRAY);
        tvTest.setTextSize(11f);
        testCol.addView(tvTest);

        sbTest = new SeekBar(ctx);
        sbTest.setMax(100);
        sbTest.setProgress(100);
        sbTest.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                previewLevel = p / 100f;
                tvTest.setText("Проверка накала: " + p + "%");
                previewView.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        testCol.addView(sbTest);
        previewRow.addView(testCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(previewRow);

        LinearLayout bottomSplit = new LinearLayout(ctx);
        bottomSplit.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout leftCol = new LinearLayout(ctx);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        spectrumView = new SpectrumPickerView(ctx);
        leftCol.addView(spectrumView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)));

        Button btnTransparent = new Button(ctx);
        btnTransparent.setText("Погасить в альфу (0)");
        btnTransparent.setTextSize(11f);
        btnTransparent.setOnClickListener(v -> {
            sbAlpha.setProgress(0);
            applyColorToTarget();
        });
        leftCol.addView(btnTransparent);
        bottomSplit.addView(leftCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout rightCol = new LinearLayout(ctx);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(dp(12), 0, 0, 0);

        tvBrightness = createSliderLabel(ctx, "Яркость: 100%");
        rightCol.addView(tvBrightness);
        sbBrightness = new SeekBar(ctx);
        sbBrightness.setMax(100);
        rightCol.addView(sbBrightness);

        tvAlpha = createSliderLabel(ctx, "Непрозрачность: 85%");
        rightCol.addView(tvAlpha);
        sbAlpha = new SeekBar(ctx);
        sbAlpha.setMax(255);
        rightCol.addView(sbAlpha);

        tvIntensity = createSliderLabel(ctx, "Интенсивность накала: 100%");
        rightCol.addView(tvIntensity);
        sbIntensity = new SeekBar(ctx);
        sbIntensity.setMax(250);
        sbIntensity.setProgress(Math.round(target.getIntensity() * 100f));
        rightCol.addView(sbIntensity);

        CheckBox cbInc = new CheckBox(ctx);
        cbInc.setText("Лампа накаливания (спираль)");
        cbInc.setTextColor(Color.WHITE);
        cbInc.setTextSize(11f);
        cbInc.setChecked(target.isIncandescent());
        cbInc.setOnCheckedChangeListener((b, c) -> {
            target.setIncandescent(c);
            target.onUpdated();
            previewView.invalidate();
        });
        rightCol.addView(cbInc);

        CheckBox cbBlink = new CheckBox(ctx);
        cbBlink.setText("Мигать при 100% значении");
        cbBlink.setTextColor(Color.WHITE);
        cbBlink.setTextSize(11f);
        cbBlink.setChecked(target.isBlinkAtMax());
        cbBlink.setOnCheckedChangeListener((b, c) -> {
            target.setBlinkAtMax(c);
            target.onUpdated();
            previewView.invalidate();
        });
        rightCol.addView(cbBlink);
        tvBlinkRate = createSliderLabel(ctx, "Период мигания: " + target.getBlinkMs() + " мс");
        rightCol.addView(tvBlinkRate);
        sbBlinkRate = new SeekBar(ctx);
        sbBlinkRate.setMax(1000);
        sbBlinkRate.setProgress(target.getBlinkMs());
        rightCol.addView(sbBlinkRate);
        SeekBar.OnSeekBarChangeListener sliderListener = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (u) {
                    currentVal = Math.max(0.05f, sbBrightness.getProgress() / 100f);
                    target.setIntensity(Math.max(0.2f, sbIntensity.getProgress() / 100f));
                    target.setBlinkMs(Math.max(60, sbBlinkRate.getProgress()));
                    applyColorToTarget();
                }
                updateSliderTexts();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
        sbBrightness.setOnSeekBarChangeListener(sliderListener);
        sbAlpha.setOnSeekBarChangeListener(sliderListener);
        sbIntensity.setOnSeekBarChangeListener(sliderListener);
        sbBlinkRate.setOnSeekBarChangeListener(sliderListener);
        bottomSplit.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f));
        root.addView(bottomSplit);
        Button btnDone = new Button(ctx);
        btnDone.setText("Готово");
        btnDone.setOnClickListener(v -> dismiss());
        root.addView(btnDone);
        scroll.addView(root);
        setContentView(scroll, new ViewGroup.LayoutParams(dp(580), ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    private TextView createSliderLabel(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(11f);
        return tv;
    }
    private void loadStateToControls(boolean isOn) {
        this.editingOnState = isOn;
        this.previewLevel = isOn ? 1.0f : 0.0f;
        if (sbTest != null) sbTest.setProgress(isOn ? 100 : 0);
        int color = isOn ? target.getOnColor() : target.getOffColor();
        int alpha = isOn ? target.getOnAlpha() : target.getOffAlpha();
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        currentHue = hsv[0];
        currentSat = hsv[1];
        currentVal = Math.max(0.08f, hsv[2]);
        sbBrightness.setProgress(Math.round(currentVal * 100f));
        sbAlpha.setProgress(alpha);
        sbIntensity.setProgress(Math.round(target.getIntensity() * 100f));
        sbBlinkRate.setProgress(target.getBlinkMs());
        updateStateButtonsHighlight();
        updateSliderTexts();
        if (spectrumView != null) spectrumView.invalidate();
        previewView.invalidate();
    }
    private void updateStateButtonsHighlight() {
        GradientDrawable offBg = new GradientDrawable();
        offBg.setCornerRadius(dp(6));
        offBg.setColor(ColorUtils.setAlphaComponent(target.getOffColor(), Math.max(110, target.getOffAlpha())));
        offBg.setStroke(dp(!editingOnState ? 3 : 1), !editingOnState ? Color.CYAN : Color.GRAY);
        btnStateOff.setBackground(offBg);
        btnStateOff.setTextColor(Color.WHITE);
        GradientDrawable onBg = new GradientDrawable();
        onBg.setCornerRadius(dp(6));
        onBg.setColor(ColorUtils.setAlphaComponent(target.getOnColor(), Math.max(130, target.getOnAlpha())));
        onBg.setStroke(dp(editingOnState ? 3 : 1), editingOnState ? Color.CYAN : Color.GRAY);
        btnStateOn.setBackground(onBg);
        btnStateOn.setTextColor(Color.WHITE);
    }
    private void updateSliderTexts() {
        tvBrightness.setText("Яркость: " + sbBrightness.getProgress() + "%");
        tvAlpha.setText("Непрозрачность: " + Math.round((sbAlpha.getProgress() / 255f) * 100f) + "%");
        tvIntensity.setText("Интенсивность: " + sbIntensity.getProgress() + "%");
        tvBlinkRate.setText("Период мигания: " + Math.max(60, sbBlinkRate.getProgress()) + " мс");
    }
    private void applyColorToTarget() {
        int rgb = Color.HSVToColor(new float[]{currentHue, currentSat, currentVal});
        int alpha = sbAlpha.getProgress();
        if (editingOnState) {
            target.setOnColor(rgb);
            target.setOnAlpha(alpha);
        } else {
            target.setOffColor(rgb);
            target.setOffAlpha(alpha);
        }
        target.onUpdated();
        updateStateButtonsHighlight();
        previewView.invalidate();
    }
    private class SpectrumPickerView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap cachedSpectrum;
        public SpectrumPickerView(Context context) { super(context); }
        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                cachedSpectrum = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(cachedSpectrum);
                Paint p = new Paint();
                int[] hues = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED};
                p.setShader(new LinearGradient(0, 0, w, 0, hues, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(new LinearGradient(0, 0, 0, h, Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
            }
        }
        @Override
        protected void onDraw(Canvas canvas) {
            if (cachedSpectrum != null && !cachedSpectrum.isRecycled()) {
                canvas.drawBitmap(cachedSpectrum, 0, 0, null);
            }
            float cx = (currentHue / 360f) * getWidth();
            float cy = (1f - currentSat) * getHeight();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, dp(7), paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, dp(5), paint);
        }
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            getParent().requestDisallowInterceptTouchEvent(true);
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                currentHue = Mathf.clamp((event.getX() / Math.max(1f, getWidth())) * 360f, 0f, 360f);
                currentSat = Mathf.clamp(1f - (event.getY() / Math.max(1f, getHeight())), 0f, 1f);
                applyColorToTarget();
                invalidate();
                return true;
            }
            return super.onTouchEvent(event);
        }
    }
    private class LampPreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public LampPreviewView(Context context) { super(context); }
        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = dp(10);
            float lvl = previewLevel;
            if (target.isBlinkAtMax() && previewLevel >= 0.985f) {
                long period = Math.max(60, target.getBlinkMs());
                if (((SystemClock.uptimeMillis() / period) % 2L) != 0L) lvl = 0.08f;
                postInvalidateDelayed(40);
            }
            float glow = target.isIncandescent() ? (float) Math.pow(lvl, 0.72) : lvl;
            int offC = target.getOffColor();
            int onC = target.getOnColor();
            float intens = target.getIntensity();
            int cr = Mathf.clamp(Math.round((Color.red(offC) + (Color.red(onC) - Color.red(offC)) * glow) * (1f + glow * (intens - 1f))), 0, 255);
            int cg = Mathf.clamp(Math.round((Color.green(offC) + (Color.green(onC) - Color.green(offC)) * glow) * (1f + glow * (intens - 1f))), 0, 255);
            int cb = Mathf.clamp(Math.round((Color.blue(offC) + (Color.blue(onC) - Color.blue(offC)) * glow) * (1f + glow * (intens - 1f))), 0, 255);
            int ca = Mathf.clamp(Math.round(target.getOffAlpha() + (target.getOnAlpha() - target.getOffAlpha()) * glow), 0, 255);
            int baseColor = Color.argb(ca, cr, cg, cb);
            paint.setStyle(Paint.Style.FILL);
            if (target.isIncandescent() && glow > 0.02f) {
                int coreColor = Color.argb(
                        Mathf.clamp(Math.round(ca * Math.min(1.35f, intens)), 0, 255),
                        Mathf.clamp(cr + Math.round(70 * glow), 0, 255),
                        Mathf.clamp(cg + Math.round(55 * glow), 0, 255),
                        Mathf.clamp(cb + Math.round(35 * glow), 0, 255)
                );
                paint.setShader(new RadialGradient(cx, cy, Math.max(w, h) * 0.55f, coreColor, baseColor, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(dp(4), dp(4), w - dp(4), h - dp(4), r, r, paint);
                paint.setShader(null);
            } else {
                paint.setColor(baseColor);
                canvas.drawRoundRect(dp(4), dp(4), w - dp(4), h - dp(4), r, r, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(glow > 0.1f ? ColorUtils.setAlphaComponent(onC, 235) : Color.GRAY);
            canvas.drawRoundRect(dp(4), dp(4), w - dp(4), h - dp(4), r, r, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTextSize(dp(13));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(Math.round(previewLevel * 100) + "%", cx, cy + dp(4), paint);
        }
    }
}
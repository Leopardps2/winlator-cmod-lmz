package com.winlator.cmod.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

public class SteeringWheelOverlayView extends View {
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rawCrossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrowPath = new Path();

    private float rawX = 0f;
    private float rawY = 0f;
    private float outX = 0f;
    private float outY = 0f;

    private boolean testerMode = false;
    private boolean bottomEdge = false;
    private int arrowColor = Color.RED;
    private int trackColor = Color.WHITE;
    private int overlayAlpha = 200;
    private float arrowScale = 1.0f;
    private float trackWidthScale = 1.0f;
    private float ticksScale = 1.0f;

    public SteeringWheelOverlayView(Context context) {
        super(context);
        init();
    }

    public SteeringWheelOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setClickable(false);
        setFocusable(false);

        trackPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStyle(Paint.Style.STROKE);
        pointerPaint.setStyle(Paint.Style.FILL);

        rawCrossPaint.setStyle(Paint.Style.STROKE);
        rawCrossPaint.setStrokeWidth(4f);
        rawCrossPaint.setColor(0xFF007AFF);
    }

    public void setTesterMode(boolean testerMode) {
        this.testerMode = testerMode;
        invalidate();
    }

    public void setOverlayStyle(boolean bottomEdge, int arrowColor, int trackColor, int alphaPercent,
                                float arrowScale, float trackWidthScale, float ticksScale) {
        this.bottomEdge = bottomEdge;
        this.arrowColor = arrowColor;
        this.trackColor = trackColor;
        this.overlayAlpha = Math.max(15, Math.min(255, Math.round(alphaPercent * 2.55f)));
        this.arrowScale = Math.max(0.4f, Math.min(2.5f, arrowScale));
        this.trackWidthScale = Math.max(0.3f, Math.min(2.2f, trackWidthScale));
        this.ticksScale = Math.max(0.4f, Math.min(3.0f, ticksScale));
        invalidate();
    }

    public void updateValues(float rawX, float rawY, float outX, float outY) {
        this.rawX = clamp(rawX);
        this.rawY = clamp(rawY);
        this.outX = clamp(outX);
        this.outY = clamp(outY);
        postInvalidateOnAnimation();
    }
    private float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (testerMode) {
            drawTesterBox(canvas, w, h);
        } else {
            drawSteeringBar(canvas, w, h);
        }
    }

    private void drawSteeringBar(Canvas canvas, int w, int h) {
        float barWidth = (w * 0.45f) * trackWidthScale;
        barWidth = Math.min(barWidth, w - 24f);
        float cx = w / 2f;
        float left = cx - barWidth / 2f;
        float right = cx + barWidth / 2f;

        float strokeW = Math.max(2f, 2.5f * ticksScale);
        float tickH = 11f * ticksScale;
        float arrowSize = 11f * arrowScale;

        // Линия шкалы вплотную к краю экрана
        float edgePad = Math.max(strokeW, 2f);
        float yLine = bottomEdge ? (h - edgePad) : edgePad;

        trackPaint.setColor(trackColor);
        trackPaint.setAlpha(Math.round(overlayAlpha * 0.8f));
        trackPaint.setStrokeWidth(strokeW);

        tickPaint.setColor(trackColor);
        tickPaint.setAlpha(overlayAlpha);
        tickPaint.setStrokeWidth(strokeW * 1.4f);

        canvas.drawLine(left, yLine, right, yLine, trackPaint);

        if (bottomEdge) {
            canvas.drawLine(cx, yLine - tickH, cx, yLine, tickPaint);
            canvas.drawLine(left, yLine - tickH * 0.75f, left, yLine, tickPaint);
            canvas.drawLine(right, yLine - tickH * 0.75f, right, yLine, tickPaint);
        } else {
            canvas.drawLine(cx, yLine, cx, yLine + tickH, tickPaint);
            canvas.drawLine(left, yLine, left, yLine + tickH * 0.75f, tickPaint);
            canvas.drawLine(right, yLine, right, yLine + tickH * 0.75f, tickPaint);
        }

        // Стрелка: основание скользит вдоль края/линии, а остриё сужается внутрь экрана
        float arrowX = cx + outX * (barWidth / 2f);
        pointerPaint.setColor(arrowColor);
        pointerPaint.setAlpha(overlayAlpha);

        arrowPath.reset();
        if (bottomEdge) {
            // Снизу: основание на нижней линии, остриё сужается кверху (▲)
            float baseY = yLine - strokeW * 0.5f;
            float tipY = baseY - arrowSize * 1.5f;
            arrowPath.moveTo(arrowX, tipY);
            arrowPath.lineTo(arrowX - arrowSize, baseY);
            arrowPath.lineTo(arrowX + arrowSize, baseY);
        } else {
            // Сверху: основание на верхней линии, остриё сужается книзу (▼)
            float baseY = yLine + strokeW * 0.5f;
            float tipY = baseY + arrowSize * 1.5f;
            arrowPath.moveTo(arrowX, tipY);
            arrowPath.lineTo(arrowX - arrowSize, baseY);
            arrowPath.lineTo(arrowX + arrowSize, baseY);
        }
        arrowPath.close();
        canvas.drawPath(arrowPath, pointerPaint);
    }

    private void drawTesterBox(Canvas canvas, int w, int h) {
        float pad = 16f;
        float left = pad;
        float right = w - pad;
        float top = pad;
        float bottom = h - pad;
        float cx = (left + right) / 2f;
        float cy = (top + bottom) / 2f;
        float halfW = (right - left) / 2f;
        float halfH = (bottom - top) / 2f;

        trackPaint.setColor(Color.GRAY);
        trackPaint.setAlpha(160);
        trackPaint.setStrokeWidth(2f);
        canvas.drawRect(left, top, right, bottom, trackPaint);
        canvas.drawLine(cx, top, cx, bottom, trackPaint);
        canvas.drawLine(left, cy, right, cy, trackPaint);

        float sqX = cx + outX * halfW;
        float sqY = cy + outY * halfH;
        float sqHalf = 11f;
        pointerPaint.setColor(Color.RED);
        pointerPaint.setAlpha(230);
        canvas.drawRect(sqX - sqHalf, sqY - sqHalf, sqX + sqHalf, sqY + sqHalf, pointerPaint);

        float crX = cx + rawX * halfW;
        float crY = cy + rawY * halfH;
        float crSize = 10f;
        rawCrossPaint.setColor(0xFF007AFF);
        rawCrossPaint.setAlpha(255);
        canvas.drawLine(crX - crSize, crY, crX + crSize, crY, rawCrossPaint);
        canvas.drawLine(crX, crY - crSize, crX, crY + crSize, rawCrossPaint);
    }
}

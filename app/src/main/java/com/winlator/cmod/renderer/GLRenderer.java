package com.winlator.cmod.renderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.util.Log;

import com.winlator.cmod.R;
import com.winlator.cmod.XrActivity;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.math.XForm;
import com.winlator.cmod.renderer.material.CursorMaterial;
import com.winlator.cmod.renderer.material.ShaderMaterial;
import com.winlator.cmod.renderer.material.WindowMaterial;
import com.winlator.cmod.widget.XServerView;
import com.winlator.cmod.xserver.Bitmask;
import com.winlator.cmod.xserver.Cursor;
import com.winlator.cmod.xserver.Drawable;
import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.Window;
import com.winlator.cmod.xserver.WindowAttributes;
import com.winlator.cmod.xserver.WindowManager;
import com.winlator.cmod.xserver.XLock;
import com.winlator.cmod.xserver.XServer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class GLRenderer implements GLSurfaceView.Renderer, WindowManager.OnWindowModificationListener, Pointer.OnPointerMotionListener {
    public final XServerView xServerView;
    private final XServer xServer;
    public final VertexAttribute quadVertices = new VertexAttribute("position", 2);
    private final float[] tmpXForm1 = XForm.getInstance();
    private final float[] tmpXForm2 = XForm.getInstance();
    private final CursorMaterial cursorMaterial = new CursorMaterial();
    private final WindowMaterial windowMaterial = new WindowMaterial();
    public final ViewTransformation viewTransformation = new ViewTransformation();
    private final Drawable rootCursorDrawable;
    private final ArrayList<RenderableWindow> renderableWindows = new ArrayList<>();
    private String forceFullscreenWMClass = null;
    private boolean fullscreen = false;
    private boolean toggleFullscreen = false;
    public boolean viewportNeedsUpdate = true;
    private boolean cursorVisible = true;
    private boolean rootWindowDownsized = false;
    private boolean screenOffsetYRelativeToCursor = false;
    private String[] unviewableWMClasses = null;
    private float magnifierZoom = 1.0f;
    private boolean magnifierEnabled = true;
    public int surfaceWidth;
    public int surfaceHeight;
    private final EffectComposer effectComposer;
    private volatile float horizonRotationDeg = 0f;
    private volatile boolean ambilightEnabled = false;

    private int ambilightProgram = 0;
    private int cornerMaskProgram = 0;
    private final FloatBuffer ambilightQuadBuffer;

    public void setHorizonRotation(float degrees, boolean ambilight) {
        if (Math.abs(this.horizonRotationDeg - degrees) > 0.02f || this.ambilightEnabled != ambilight) {
            this.horizonRotationDeg = degrees;
            this.ambilightEnabled = ambilight;
            this.viewportNeedsUpdate = true;
            if (xServerView != null) xServerView.requestRender();
        }
    }

    public GLRenderer(XServerView xServerView, XServer xServer) {
        this.xServerView = xServerView;
        this.xServer = xServer;
        this.effectComposer = new EffectComposer(this);
        rootCursorDrawable = createRootCursorDrawable();

        quadVertices.put(new float[]{
                0.0f, 0.0f,
                0.0f, 1.0f,
                1.0f, 0.0f,
                1.0f, 1.0f
        });

        float[] fullQuad = new float[]{
                -1.0f, -1.0f,
                -1.0f,  1.0f,
                1.0f, -1.0f,
                1.0f,  1.0f
        };
        ambilightQuadBuffer = ByteBuffer.allocateDirect(fullQuad.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
        ambilightQuadBuffer.put(fullQuad).position(0);

        xServer.windowManager.addOnWindowModificationListener(this);
        xServer.pointer.addOnPointerMotionListener(this);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GPUImage.checkIsSupported();

        GLES20.glFrontFace(GLES20.GL_CCW);
        GLES20.glDisable(GLES20.GL_CULL_FACE);

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glClearColor(0.0f, 0.0f, 0.0f, 1.0f);

        initAmbilightShader();
    }

    private void initAmbilightShader() {
        String vertexShaderCode =
                "attribute vec2 aPos;\n" +
                        "varying vec2 vScreenNDC;\n" +
                        "void main() {\n" +
                        "    vScreenNDC = aPos;\n" +
                        "    gl_Position = vec4(aPos, 0.0, 1.0);\n" +
                        "}";

        String fragmentShaderCode =
                "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
                        "precision highp float;\n" +
                        "#else\n" +
                        "precision mediump float;\n" +
                        "#endif\n" +
                        "varying vec2 vScreenNDC;\n" +
                        "uniform sampler2D uTexture;\n" +
                        "uniform vec2 uSurfaceSize;\n" +
                        "uniform vec2 uViewSize;\n" +
                        "uniform vec2 uTexSize;\n" +
                        "uniform float uAngleRad;\n" +
                        "uniform float uEdgePx;\n" +
                        "\n" +
                        "void main() {\n" +
                        "    vec2 p = vec2(vScreenNDC.x, -vScreenNDC.y) * 0.5 * uSurfaceSize;\n" +
                        "    float distFromCenter = length(p);\n" +
                        "\n" +
                        "    float sphereRadius = 0.5 * length(uViewSize);\n" +
                        "    float edgeFadeStart = sphereRadius * 0.96;\n" +
                        "    float edgeFadeEnd   = sphereRadius * 1.12;\n" +
                        "    float sphereAlpha = 1.0 - smoothstep(edgeFadeStart, edgeFadeEnd, distFromCenter);\n" +
                        "    if (sphereAlpha <= 0.002) discard;\n" +
                        "\n" +
                        "    float c = cos(uAngleRad);\n" +
                        "    float s = sin(uAngleRad);\n" +
                        "    vec2 localPx = vec2(p.x * c + p.y * s, -p.x * s + p.y * c);\n" +
                        "\n" +
                        "    vec2 halfView = 0.5 * uViewSize;\n" +
                        "    vec2 norm = localPx / halfView;\n" +
                        "\n" +
                        "    vec2 outside = max(abs(norm) - vec2(1.0), vec2(0.0));\n" +
                        "    float stretchDist = length(outside);\n" +
                        "\n" +
                        "    vec2 uv = norm * 0.5 + 0.5;\n" +
                        "    vec2 borderUV = vec2(uEdgePx) / max(uTexSize, vec2(1.0));\n" +
                        "    vec2 clampedUV = clamp(uv, vec2(0.0), vec2(1.0));\n" +
                        "    vec2 signDir = sign(uv - vec2(0.5));\n" +
                        "    vec2 edgeDepth = clamp(outside * 0.25, vec2(0.0), vec2(1.0)) * borderUV;\n" +
                        "    vec2 baseUV = clamp(clampedUV - signDir * edgeDepth, vec2(0.001), vec2(0.999));\n" +
                        "\n" +
                        "    float blurRadius = 0.012 + stretchDist * 0.085;\n" +
                        "    vec2 radialDir = normalize(localPx + vec2(0.0001));\n" +
                        "    vec2 tangentDir = vec2(-radialDir.y, radialDir.x);\n" +
                        "\n" +
                        "    vec3 sumColor = vec3(0.0);\n" +
                        "    float totalWeight = 0.0;\n" +
                        "    for (int i = -7; i <= 7; i++) {\n" +
                        "        float fi = float(i) / 7.0;\n" +
                        "        float w = exp(-fi * fi * 1.8);\n" +
                        "        vec2 offset = tangentDir * (fi * blurRadius) + radialDir * (abs(fi) * blurRadius * 0.35);\n" +
                        "        vec2 sampleUV = clamp(baseUV + offset, vec2(0.001), vec2(0.999));\n" +
                        "        sumColor += texture2D(uTexture, sampleUV).rgb * w;\n" +
                        "        totalWeight += w;\n" +
                        "    }\n" +
                        "\n" +
                        "    vec3 finalRGB = sumColor / totalWeight;\n" +
                        "    finalRGB = clamp((finalRGB - 0.5) * 1.08 + 0.5, 0.0, 1.0);\n" +
                        "    gl_FragColor = vec4(finalRGB, sphereAlpha * sphereAlpha);\n" +
                        "}";

        String cornerFragCode =
                "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
                        "precision highp float;\n" +
                        "#else\n" +
                        "precision mediump float;\n" +
                        "#endif\n" +
                        "varying vec2 vScreenNDC;\n" +
                        "uniform sampler2D uTexture;\n" +
                        "uniform vec2 uSurfaceSize;\n" +
                        "uniform vec2 uViewSize;\n" +
                        "uniform vec2 uTexSize;\n" +
                        "uniform float uAngleRad;\n" +
                        "uniform float uEdgePx;\n" +
                        "\n" +
                        "float sdRoundBox(vec2 p, vec2 b, float r) {\n" +
                        "    vec2 q = abs(p) - b + r;\n" +
                        "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
                        "}\n" +
                        "\n" +
                        "void main() {\n" +
                        "    vec2 p = vec2(vScreenNDC.x, -vScreenNDC.y) * 0.5 * uSurfaceSize;\n" +
                        "    float c = cos(uAngleRad);\n" +
                        "    float s = sin(uAngleRad);\n" +
                        "    vec2 localPx = vec2(p.x * c + p.y * s, -p.x * s + p.y * c);\n" +
                        "\n" +
                        "    vec2 halfView = 0.5 * uViewSize;\n" +
                        "    float d = sdRoundBox(localPx, halfView, 36.0);\n" +
                        "    float blendMask = smoothstep(-16.0, 4.0, d) * (1.0 - smoothstep(4.0, 28.0, d));\n" +
                        "    if (blendMask <= 0.002) discard;\n" +
                        "\n" +
                        "    vec2 uv = clamp(localPx / halfView * 0.5 + 0.5, vec2(0.002), vec2(0.998));\n" +

                        "    vec2 pxStep = 4.0 / max(uTexSize, vec2(1.0));\n" +
        "    vec3 blur = (\n" +
        "        texture2D(uTexture, uv).rgb +\n" +
        "        texture2D(uTexture, clamp(uv + vec2(pxStep.x, 0.0), 0.001, 0.999)).rgb +\n" +
        "        texture2D(uTexture, clamp(uv - vec2(pxStep.x, 0.0), 0.001, 0.999)).rgb +\n" +
        "        texture2D(uTexture, clamp(uv + vec2(0.0, pxStep.y), 0.001, 0.999)).rgb +\n" +
        "        texture2D(uTexture, clamp(uv - vec2(0.0, pxStep.y), 0.001, 0.999)).rgb\n" +
        "    ) * 0.2;\n" +
        "    gl_FragColor = vec4(blur, blendMask * 0.85);\n" +
        "}";
int vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode);
int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode);
if (vs != 0 && fs != 0) {
ambilightProgram = GLES20.glCreateProgram();
GLES20.glAttachShader(ambilightProgram, vs);
GLES20.glAttachShader(ambilightProgram, fs);
GLES20.glLinkProgram(ambilightProgram);
}
int cfs = compileShader(GLES20.GL_FRAGMENT_SHADER, cornerFragCode);
if (vs != 0 && cfs != 0) {
cornerMaskProgram = GLES20.glCreateProgram();
GLES20.glAttachShader(cornerMaskProgram, vs);
GLES20.glAttachShader(cornerMaskProgram, cfs);
GLES20.glLinkProgram(cornerMaskProgram);
}
        }
private int compileShader(int type, String code) {
    int shader = GLES20.glCreateShader(type);
    GLES20.glShaderSource(shader, code);
    GLES20.glCompileShader(shader);
    int[] compiled = new int[1];
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
    if (compiled[0] == 0) {
        Log.e("GLRenderer", "Ambilight shader compile error: " + GLES20.glGetShaderInfoLog(shader));
        GLES20.glDeleteShader(shader);
        return 0;
    }
    return shader;
}
private void renderAmbilightPass(int programId, float vw, float vh, float rad) {
    if (programId == 0) return;
    Drawable targetDrawable = null;
    int maxArea = 0;
    try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER)) {
        for (RenderableWindow win : renderableWindows) {
            if (win.content != null) {
                int area = win.content.width * win.content.height;
                if (area >= maxArea) {
                    maxArea = area;
                    targetDrawable = win.content;
                }
            }
        }
    }
    if (targetDrawable == null) return;
    synchronized (targetDrawable.renderLock) {
        Texture texture = targetDrawable.getTexture();
        texture.updateFromDrawable(targetDrawable);
        int texId = texture.getTextureId();
        if (texId == 0) return;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUseProgram(programId);
        int posLoc = GLES20.glGetAttribLocation(programId, "aPos");
        GLES20.glEnableVertexAttribArray(posLoc);
        ambilightQuadBuffer.position(0);
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, ambilightQuadBuffer);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTexture"), 0);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programId, "uSurfaceSize"), surfaceWidth, surfaceHeight);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programId, "uViewSize"), vw, vh);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programId, "uTexSize"), targetDrawable.width, targetDrawable.height);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uAngleRad"), rad);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEdgePx"), 10.0f);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(posLoc);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        GLES20.glUseProgram(0);
    }
}
@Override
public void onSurfaceChanged(GL10 gl, int width, int height) {
    if (XrActivity.isEnabled(null)) {
        XrActivity activity = XrActivity.getInstance();
        activity.init();
        width = activity.getWidth();
        height = activity.getHeight();
        GLES20.glViewport(0, 0, width, height);
        magnifierEnabled = false;
    }
    surfaceWidth = width;
    surfaceHeight = height;
    viewTransformation.update(width, height, xServer.screenInfo.width, xServer.screenInfo.height);
    viewportNeedsUpdate = true;
}
@Override
public void onDrawFrame(GL10 gl) {
    if (toggleFullscreen) {
        fullscreen = !fullscreen;
        toggleFullscreen = false;
        viewportNeedsUpdate = true;
    }
    drawFrame();
}
public void drawFrame() {
    boolean xrFrame = false;
    boolean xrImmersive = false;
    if (XrActivity.isEnabled(null)) {
        xrImmersive = XrActivity.getImmersive();
        xrFrame = XrActivity.getInstance().beginFrame(xrImmersive, XrActivity.getSBS());
    }
    boolean useHorizon = Math.abs(horizonRotationDeg) > 0.02f || ambilightEnabled;
    if (viewportNeedsUpdate && (magnifierEnabled || useHorizon)) {
        if (fullscreen || useHorizon) {
            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight);
        } else {
            GLES20.glViewport(viewTransformation.viewOffsetX, viewTransformation.viewOffsetY, viewTransformation.viewWidth, viewTransformation.viewHeight);
        }
        viewportNeedsUpdate = false;
    }
    GLES20.glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
    float vw = fullscreen ? surfaceWidth : viewTransformation.viewWidth;
    float vh = fullscreen ? surfaceHeight : viewTransformation.viewHeight;
    float rad = (float) Math.toRadians(horizonRotationDeg);
    if (useHorizon && surfaceWidth > 0 && surfaceHeight > 0) {
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float scrW = xServer.screenInfo.width;
        float scrH = xServer.screenInfo.height;
        if (ambilightEnabled) {
            renderAmbilightPass(ambilightProgram, vw, vh, rad);
        }
        float sx = vw / scrW;
        float sy = vh / scrH;
        float invSx = scrW / surfaceWidth;
        float invSy = scrH / surfaceHeight;
        float baseA = sx * cos * invSx;
        float baseB = sx * sin * invSy;
        float baseC = -sy * sin * invSx;
        float baseD = sy * cos * invSy;
        float tx = scrW * 0.5f * (1f - baseA) - scrH * 0.5f * baseC;
        float ty = scrH * 0.5f * (1f - baseD) - scrW * 0.5f * baseB;
        XForm.set(tmpXForm2, baseA, baseB, baseC, baseD, tx, ty);
    } else if (magnifierEnabled) {
        float pointerX = 0;
        float pointerY = 0;
        float mz = !screenOffsetYRelativeToCursor ? this.magnifierZoom : 1.0f;
        if (mz != 1.0f)
            pointerX = Mathf.clamp(xServer.pointer.getX() * mz - xServer.screenInfo.width * 0.5f, 0, xServer.screenInfo.width * Math.abs(1.0f - mz));
        if (screenOffsetYRelativeToCursor || mz != 1.0f) {
            float scaleY = mz != 1.0f ? Math.abs(1.0f - mz) : 0.5f;
            float offsetY = xServer.screenInfo.height * (screenOffsetYRelativeToCursor ? 0.25f : 0.5f);
            pointerY = Mathf.clamp(xServer.pointer.getY() * mz - offsetY, 0, xServer.screenInfo.height * scaleY);
        }
        XForm.makeTransform(tmpXForm2, -pointerX, -pointerY, mz, mz, 0);
    } else {
        if (!fullscreen) {
            int pointerY = 0;
            if (screenOffsetYRelativeToCursor) {
                short halfScreenHeight = (short) (xServer.screenInfo.height / 2);
                pointerY = Mathf.clamp(xServer.pointer.getY() - halfScreenHeight / 2, 0, halfScreenHeight);
            }
            XForm.makeTransform(tmpXForm2, viewTransformation.sceneOffsetX, viewTransformation.sceneOffsetY - pointerY, viewTransformation.sceneScaleX, viewTransformation.sceneScaleY, 0);
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
            GLES20.glScissor(viewTransformation.viewOffsetX, viewTransformation.viewOffsetY, viewTransformation.viewWidth, viewTransformation.viewHeight);
        } else {
            XForm.identity(tmpXForm2);
        }
    }
// Render windows without effects
    renderWindows(xrImmersive);
// Скругление и плавное размытие углов основного экрана поверх стыка с подсветкой
    if (useHorizon && ambilightEnabled && surfaceWidth > 0 && surfaceHeight > 0) {
        renderAmbilightPass(cornerMaskProgram, vw, vh, rad);
    }
// Render cursor if enabled
    if (cursorVisible && !rootWindowDownsized) renderCursor();
// Disable scissor test if magnifier is disabled and not in fullscreen mode
    if (!magnifierEnabled && !fullscreen) {
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
    }
// Apply all the effects using EffectComposer
    if (effectComposer.hasEffects()) {
        effectComposer.render();
    }
// Finalize XR frame if supported
    if (xrFrame) {
        XrActivity.getInstance().endFrame();
        XrActivity.updateControllers();
        xServerView.requestRender();
    }
}
@Override
public void onMapWindow(Window window) {
    xServerView.queueEvent(this::updateScene);
    xServerView.requestRender();
}
@Override
public void onUnmapWindow(Window window) {
    xServerView.queueEvent(this::updateScene);
    xServerView.requestRender();
}
@Override
public void onChangeWindowZOrder(Window window) {
    xServerView.queueEvent(this::updateScene);
    xServerView.requestRender();
}
@Override
public void onUpdateWindowContent(Window window) {
    xServerView.requestRender();
}
@Override
public void onUpdateWindowGeometry(final Window window, boolean resized) {
    if (resized) {
        xServerView.queueEvent(this::updateScene);
    } else xServerView.queueEvent(() -> updateWindowPosition(window));
    xServerView.requestRender();
}
@Override
public void onUpdateWindowAttributes(Window window, Bitmask mask) {
    if (mask.isSet(WindowAttributes.FLAG_CURSOR)) xServerView.requestRender();
}
@Override
public void onPointerMove(short x, short y) {
    xServerView.requestRender();
}
private void renderDrawable(Drawable drawable, int x, int y, ShaderMaterial material) {
    renderDrawable(drawable, x, y, material, false);
}
private void renderDrawable(Drawable drawable, int x, int y, ShaderMaterial material, boolean forceFullscreen) {
    if (drawable == null) return;
    synchronized (drawable.renderLock) {
        Texture texture = drawable.getTexture();
        texture.updateFromDrawable(drawable);
        if (forceFullscreen) {
            short newHeight = (short) Math.min(xServer.screenInfo.height, ((float) xServer.screenInfo.width / drawable.width) * drawable.height);
            short newWidth = (short) (((float) newHeight / drawable.height) * drawable.width);
            XForm.set(tmpXForm1, (xServer.screenInfo.width - newWidth) * 0.5f, (xServer.screenInfo.height - newHeight) * 0.5f, newWidth, newHeight);
        } else XForm.set(tmpXForm1, x, y, drawable.width, drawable.height);
        XForm.multiply(tmpXForm1, tmpXForm1, tmpXForm2);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture.getTextureId());
        GLES20.glUniform1i(material.getUniformLocation("texture"), 0);
        GLES20.glUniform1fv(material.getUniformLocation("xform"), tmpXForm1.length, tmpXForm1, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, quadVertices.count());
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }
}
private void renderWindows(boolean forceFullscreen) {
    windowMaterial.use();
    GLES20.glUniform2f(windowMaterial.getUniformLocation("viewSize"), xServer.screenInfo.width, xServer.screenInfo.height);
    quadVertices.bind(windowMaterial.programId);
    boolean singleWindow = forceFullscreen;
    try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER)) {
        rootWindowDownsized = false;
        if (fullscreen && !renderableWindows.isEmpty()) {
            RenderableWindow root = renderableWindows.get(0);
            if ((root.content.width < xServer.screenInfo.width) || (root.content.height < xServer.screenInfo.height)) {
                rootWindowDownsized = true;
                singleWindow = true;
            }
        }
        if (singleWindow && !renderableWindows.isEmpty()) {
            RenderableWindow window = renderableWindows.get(renderableWindows.size() - 1);
            renderDrawable(window.content, window.rootX, window.rootY, windowMaterial, true);
        } else {
            for (RenderableWindow window : renderableWindows) {
                renderDrawable(window.content, window.rootX, window.rootY, windowMaterial, window.forceFullscreen);
            }
        }
    }
    quadVertices.disable();
    int error = GLES20.glGetError();
    if (error != GLES20.GL_NO_ERROR) {
        Log.e("GLRenderer", "OpenGL Error: " + error);
    }
}
private void renderCursor() {
    cursorMaterial.use();
    GLES20.glUniform2f(cursorMaterial.getUniformLocation("viewSize"), xServer.screenInfo.width, xServer.screenInfo.height);
    quadVertices.bind(cursorMaterial.programId);
    try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER)) {
        Window pointWindow = xServer.inputDeviceManager.getPointWindow();
        Cursor cursor = pointWindow != null ? pointWindow.attributes.getCursor() : null;
        short x = xServer.pointer.getClampedX();
        short y = xServer.pointer.getClampedY();
        if (cursor != null) {
            if (cursor.isVisible())
                renderDrawable(cursor.cursorImage, x - cursor.hotSpotX, y - cursor.hotSpotY, cursorMaterial);
        } else renderDrawable(rootCursorDrawable, x, y, cursorMaterial);
    }
    quadVertices.disable();
}
public void toggleFullscreen() {
    toggleFullscreen = true;
    xServerView.requestRender();
}
private Drawable createRootCursorDrawable() {
    Context context = xServerView.getContext();
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inScaled = false;
    Bitmap bitmap = BitmapFactory.decodeResource(context.getResources(), R.drawable.cursor, options);
    return Drawable.fromBitmap(bitmap);
}
private void updateScene() {
    try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
        renderableWindows.clear();
        collectRenderableWindows(xServer.windowManager.rootWindow, xServer.windowManager.rootWindow.getX(), xServer.windowManager.rootWindow.getY());
    }
}
private void collectRenderableWindows(Window window, int x, int y) {
    if (!window.attributes.isMapped()) return;
    if (window != xServer.windowManager.rootWindow) {
        boolean viewable = true;
        if (unviewableWMClasses != null) {
            String wmClass = window.getClassName();
            for (String unviewableWMClass : unviewableWMClasses) {
                if (wmClass.contains(unviewableWMClass)) {
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                    viewable = false;
                    break;
                }
            }
        }
        if (viewable) {
            if (forceFullscreenWMClass != null) {
                short width = window.getWidth();
                short height = window.getHeight();
                boolean forceFullscreen = false;
                if (width >= 320 && height >= 200 && width < xServer.screenInfo.width && height < xServer.screenInfo.height) {
                    Window parent = window.getParent();
                    boolean parentHasWMClass = parent.getClassName().contains(forceFullscreenWMClass);
                    boolean hasWMClass = window.getClassName().contains(forceFullscreenWMClass);
                    if (hasWMClass) {
                        forceFullscreen = !parentHasWMClass && window.getChildCount() == 0;
                    } else {
                        short borderX = (short) (parent.getWidth() - width);
                        short borderY = (short) (parent.getHeight() - height);
                        if (parent.getChildCount() == 1 && borderX > 0 && borderY > 0 && borderX <= 12) {
                            forceFullscreen = true;
                            removeRenderableWindow(parent);
                        }
                    }
                }
                renderableWindows.add(new RenderableWindow(window.getContent(), x, y, forceFullscreen));
            } else renderableWindows.add(new RenderableWindow(window.getContent(), x, y));
        }
    }
    for (Window child : window.getChildren()) {
        collectRenderableWindows(child, child.getX() + x, child.getY() + y);
    }
}
private void removeRenderableWindow(Window window) {
    for (int i = 0; i < renderableWindows.size(); i++) {
        if (renderableWindows.get(i).content == window.getContent()) {
            renderableWindows.remove(i);
            break;
        }
    }
}
private void updateWindowPosition(Window window) {
    for (RenderableWindow renderableWindow : renderableWindows) {
        if (renderableWindow.content == window.getContent()) {
            renderableWindow.rootX = window.getRootX();
            renderableWindow.rootY = window.getRootY();
            break;
        }
    }
}
public void setCursorVisible(boolean cursorVisible) {
    this.cursorVisible = cursorVisible;
    xServerView.requestRender();
}
public boolean isCursorVisible() {
    return cursorVisible;
}
public boolean isScreenOffsetYRelativeToCursor() {
    return screenOffsetYRelativeToCursor;
}
public void setScreenOffsetYRelativeToCursor(boolean screenOffsetYRelativeToCursor) {
    this.screenOffsetYRelativeToCursor = screenOffsetYRelativeToCursor;
    xServerView.requestRender();
}
public String getForceFullscreenWMClass() {
    return forceFullscreenWMClass;
}
public void setForceFullscreenWMClass(String forceFullscreenWMClass) {
    this.forceFullscreenWMClass = forceFullscreenWMClass;
}
public String[] getUnviewableWMClasses() {
    return unviewableWMClasses;
}
public void setUnviewableWMClasses(String... unviewableWMNames) {
    this.unviewableWMClasses = unviewableWMNames;
}
public boolean isFullscreen() {
    return fullscreen;
}
public float getMagnifierZoom() {
    return magnifierZoom;
}
public void setMagnifierZoom(float magnifierZoom) {
    this.magnifierZoom = magnifierZoom;
    xServerView.requestRender();
}
public int getSurfaceWidth() {
    return surfaceWidth;
}
public int getSurfaceHeight() {
    return surfaceHeight;
}
public boolean isViewportNeedsUpdate() {
    return viewportNeedsUpdate;
}
public void setViewportNeedsUpdate(boolean viewportNeedsUpdate) {
    this.viewportNeedsUpdate = viewportNeedsUpdate;
}
public VertexAttribute getQuadVertices() {
    return quadVertices;
}
public EffectComposer getEffectComposer() {
    return effectComposer;
}
private void renderWindowEffect(Drawable drawable, int x, int y, ShaderMaterial material) {
    synchronized (drawable.renderLock) {
        Texture texture = drawable.getTexture();
        texture.updateFromDrawable(drawable);
        XForm.set(tmpXForm1, x, y, drawable.width, drawable.height);
        XForm.multiply(tmpXForm1, tmpXForm1, tmpXForm2);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture.getTextureId());
        if (!GLES20.glIsTexture(texture.getTextureId())) {
            Log.e("GLRenderer", "Invalid texture binding!");
        }
        GLES20.glUniform1i(material.getUniformLocation("texture"), 0);
        GLES20.glUniform1fv(material.getUniformLocation("xform"), tmpXForm1.length, tmpXForm1, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, quadVertices.count());
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }
}
}
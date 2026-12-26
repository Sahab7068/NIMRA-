package com.nimra.ai.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.nimra.ai.NimraState;
import com.nimra.ai.R;

import java.util.Random;

/**
 * Interactive 3D perspective-projected holographic NIMRA AI Avatar.
 * Features:
 * - Generated 3D holographic neural sphere core (`img_holo_avatar`)
 * - Real 3D rotating latitude/longitude wireframe globe with depth attenuation
 * - 3 independently tilted gyroscope orbital rings with orbiting photon nodes
 * - Floating 3D particle cloud reacting to live microphone RMS level
 * - Touch-drag 3D parallax tilt that smoothly springs back
 */
public class OrbView extends View {

    private static final int CYAN = 0xFF00E5FF;
    private static final int VIOLET = 0xFFB24DFF;
    private static final int EMERALD = 0xFF00F5A0;
    private static final int BLUE = 0xFF3D6DFF;
    private static final int PARTICLE_COUNT = 34;

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wirePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coreRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clipPath = new Path();
    private final RectF dstRect = new RectF();

    private final float[] pTheta = new float[PARTICLE_COUNT];
    private final float[] pPhi = new float[PARTICLE_COUNT];
    private final float[] pDist = new float[PARTICLE_COUNT];
    private final float[] pSpeed = new float[PARTICLE_COUNT];
    private final float[] pSize = new float[PARTICLE_COUNT];

    private Bitmap avatarBitmap;
    private AssistantState state = AssistantState.IDLE;
    private boolean active = false;
    private float angle = 0f;
    private float time = 0f;
    private float level = 0f;
    private float tiltX = 0f;
    private float tiltY = 0f;
    private float targetTiltX = 0f;
    private float targetTiltY = 0f;
    private float downX = 0f;
    private float downY = 0f;
    private boolean dragged = false;
    private ValueAnimator animator;

    public OrbView(Context context) {
        this(context, null);
    }

    public OrbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        wirePaint.setStyle(Paint.Style.STROKE);
        wirePaint.setStrokeCap(Paint.Cap.ROUND);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        coreRimPaint.setStyle(Paint.Style.STROKE);
        nodePaint.setStyle(Paint.Style.FILL);
        scanPaint.setStyle(Paint.Style.STROKE);
        scanPaint.setStrokeWidth(1.5f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setShadowLayer(12f, 0f, 0f, CYAN);

        Random rng = new Random(42L);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            pTheta[i] = rng.nextFloat() * (float) (Math.PI * 2.0);
            pPhi[i] = (rng.nextFloat() - 0.5f) * (float) Math.PI;
            pDist[i] = 0.68f + rng.nextFloat() * 0.34f;
            pSpeed[i] = (rng.nextBoolean() ? 1f : -1f) * (0.25f + rng.nextFloat() * 0.65f);
            pSize[i] = 1.6f + rng.nextFloat() * 3.0f;
        }
        try {
            avatarBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.img_holo_avatar);
        } catch (Exception ignored) {
            avatarBitmap = null;
        }
    }

    public void setState(AssistantState newState, boolean isActive) {
        this.state = newState;
        this.active = isActive;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragged = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.hypot(dx, dy) > 18f) {
                    dragged = true;
                }
                targetTiltY = Math.max(-0.55f, Math.min(0.55f, dx / 220f));
                targetTiltX = Math.max(-0.55f, Math.min(0.55f, dy / 220f));
                return true;
            case MotionEvent.ACTION_UP:
                targetTiltX = 0f;
                targetTiltY = 0f;
                if (!dragged) {
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                targetTiltX = 0f;
                targetTiltY = 0f;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float r = Math.min(w, h) / 2f * 0.94f;
        glowPaint.setShader(new RadialGradient(w / 2f, h / 2f, r * 1.05f,
                new int[]{0x8800E5FF, 0x3A7B4DFF, 0x1A0066FF, 0x00000000},
                new float[]{0.18f, 0.48f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        coreRimPaint.setShader(new SweepGradient(w / 2f, h / 2f,
                new int[]{CYAN, VIOLET, EMERALD, BLUE, CYAN}, null));
        textPaint.setTextSize(r * 0.25f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1000);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            float speed;
            switch (state) {
                case LISTENING:
                    speed = 0.024f;
                    break;
                case THINKING:
                    speed = 0.062f;
                    break;
                case SPEAKING:
                    speed = 0.036f;
                    break;
                default:
                    speed = 0.012f;
                    break;
            }
            angle += speed;
            time += 0.055f;
            level += (NimraState.getLevel() - level) * 0.24f;
            tiltX += (targetTiltX - tiltX) * 0.14f;
            tiltY += (targetTiltY - tiltY) * 0.14f;
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f * 0.90f;
        float masterAlpha = active ? 1.0f : 0.72f;

        float pulse = (float) (0.5 + 0.5 * Math.sin(time * (state == AssistantState.SPEAKING ? 3.2f : 1.7f)));
        float voiceBoost = state == AssistantState.LISTENING ? level * 0.16f
                : state == AssistantState.SPEAKING ? (0.06f + 0.08f * pulse)
                : 0.02f * pulse;

        // 1. Volumetric outer aura
        glowPaint.setAlpha((int) (255 * masterAlpha));
        canvas.drawCircle(cx, cy, r * (1.02f + voiceBoost * 0.4f), glowPaint);

        // 2. Holographic base projection ellipse beneath avatar (3D floor illusion)
        drawProjectionBase(canvas, cx, cy + r * 0.78f, r * 0.68f, masterAlpha);

        // 3. Back particles (depth < 0)
        drawParticles3D(canvas, cx, cy, r, false, masterAlpha);

        // 4. Generated 3D holographic core sphere image clipped to circular prism
        float coreR = r * (0.44f + voiceBoost * 0.25f);
        canvas.save();
        clipPath.reset();
        clipPath.addCircle(cx, cy, coreR, Path.Direction.CW);
        canvas.clipPath(clipPath);
        if (avatarBitmap != null) {
            float imgScale = coreR * 2.25f;
            float px = tiltY * 14f;
            float py = tiltX * 14f;
            dstRect.set(cx - imgScale / 2f + px, cy - imgScale / 2f + py,
                    cx + imgScale / 2f + px, cy + imgScale / 2f + py);
            bitmapPaint.setAlpha((int) (235 * masterAlpha));
            canvas.save();
            canvas.rotate((float) Math.toDegrees(angle * 0.35f), cx, cy);
            canvas.drawBitmap(avatarBitmap, null, dstRect, bitmapPaint);
            canvas.restore();
        }
        // Subtle animated horizontal scanlines across hologram core
        float scanOffset = (time * 28f) % 10f;
        scanPaint.setColor(state == AssistantState.THINKING ? VIOLET : CYAN);
        scanPaint.setAlpha((int) (36 * masterAlpha));
        for (float sy = cy - coreR + scanOffset; sy < cy + coreR; sy += 10f) {
            canvas.drawLine(cx - coreR, sy, cx + coreR, sy, scanPaint);
        }
        canvas.restore();

        // 5. Rotating rainbow-cyan prism rim on core
        coreRimPaint.setStrokeWidth(Math.max(2.5f, r * 0.022f));
        coreRimPaint.setAlpha((int) (235 * masterAlpha));
        canvas.save();
        canvas.rotate((float) Math.toDegrees(angle * 1.4f), cx, cy);
        canvas.drawCircle(cx, cy, coreR, coreRimPaint);
        canvas.restore();

        // 6. True 3D wireframe latitude/longitude geodesic globe around core
        drawWireframeGlobe3D(canvas, cx, cy, r * (0.56f + voiceBoost * 0.18f), masterAlpha);

        // 7. Three independently tilted 3D gyroscope rings + photon nodes
        int c1 = state == AssistantState.THINKING ? VIOLET : CYAN;
        int c2 = state == AssistantState.SPEAKING ? EMERALD : VIOLET;
        drawOrbitalRing3D(canvas, cx, cy, r * (0.72f + voiceBoost * 0.12f),
                0.42f + tiltX, angle * 1.15f + tiltY, angle * 0.6f, c1, r * 0.018f, masterAlpha);
        drawOrbitalRing3D(canvas, cx, cy, r * (0.83f + voiceBoost * 0.14f),
                -0.68f + tiltX, -angle * 0.9f + tiltY, -angle * 0.8f, c2, r * 0.015f, masterAlpha);
        drawOrbitalRing3D(canvas, cx, cy, r * (0.94f + voiceBoost * 0.09f),
                1.08f + tiltX * 0.8f, angle * 0.55f + tiltY * 0.8f, angle * 1.25f, BLUE, r * 0.011f, masterAlpha * 0.85f);

        // 8. Front particles (depth >= 0)
        drawParticles3D(canvas, cx, cy, r, true, masterAlpha);

        // 9. Crisp glowing center "N"
        textPaint.setAlpha((int) (255 * masterAlpha));
        float textY = cy - (textPaint.ascent() + textPaint.descent()) / 2f;
        canvas.drawText("N", cx, textY, textPaint);
    }

    private void drawProjectionBase(Canvas canvas, float cx, float cy, float rx, float masterAlpha) {
        float ry = rx * 0.18f;
        ringPaint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 3; i++) {
            float factor = 0.55f + i * 0.24f;
            ringPaint.setColor(i == 1 ? VIOLET : CYAN);
            ringPaint.setStrokeWidth(i == 0 ? 2.6f : 1.3f);
            ringPaint.setAlpha((int) ((110 - i * 32) * masterAlpha));
            dstRect.set(cx - rx * factor, cy - ry * factor, cx + rx * factor, cy + ry * factor);
            canvas.drawOval(dstRect, ringPaint);
        }
    }

    private void drawWireframeGlobe3D(Canvas canvas, float cx, float cy, float radius, float masterAlpha) {
        float rx = 0.35f + tiltX;
        float ry = angle + tiltY;
        wirePaint.setStrokeWidth(1.5f);
        wirePaint.setColor(state == AssistantState.THINKING ? VIOLET : CYAN);
        int segments = 28;
        // 3 longitude meridians
        for (int m = 0; m < 3; m++) {
            float lon = (float) (m * Math.PI / 3.0);
            float prevX = 0f;
            float prevY = 0f;
            boolean hasPrev = false;
            for (int i = 0; i <= segments; i++) {
                float lat = (float) (-Math.PI / 2.0 + Math.PI * i / segments);
                float[] pt = project3D(
                        (float) (Math.cos(lat) * Math.cos(lon)),
                        (float) Math.sin(lat),
                        (float) (Math.cos(lat) * Math.sin(lon)),
                        rx, ry, radius
                );
                if (hasPrev) {
                    float depth = (pt[2] + 1f) * 0.5f;
                    wirePaint.setAlpha((int) ((24 + depth * 110) * masterAlpha));
                    canvas.drawLine(cx + prevX, cy + prevY, cx + pt[0], cy + pt[1], wirePaint);
                }
                prevX = pt[0];
                prevY = pt[1];
                hasPrev = true;
            }
        }
        // Equator + 2 latitude rings
        float[] lats = {-0.55f, 0f, 0.55f};
        for (float lat : lats) {
            float prevX = 0f;
            float prevY = 0f;
            boolean hasPrev = false;
            for (int i = 0; i <= segments; i++) {
                float lon = (float) (Math.PI * 2.0 * i / segments);
                float[] pt = project3D(
                        (float) (Math.cos(lat) * Math.cos(lon)),
                        (float) Math.sin(lat),
                        (float) (Math.cos(lat) * Math.sin(lon)),
                        rx, ry, radius
                );
                if (hasPrev) {
                    float depth = (pt[2] + 1f) * 0.5f;
                    wirePaint.setAlpha((int) ((22 + depth * 95) * masterAlpha));
                    canvas.drawLine(cx + prevX, cy + prevY, cx + pt[0], cy + pt[1], wirePaint);
                }
                prevX = pt[0];
                prevY = pt[1];
                hasPrev = true;
            }
        }
    }

    private void drawOrbitalRing3D(
            Canvas canvas,
            float cx,
            float cy,
            float radius,
            float rotX,
            float rotY,
            float rotZ,
            int color,
            float stroke,
            float masterAlpha
    ) {
        int steps = 56;
        float prevX = 0f;
        float prevY = 0f;
        boolean hasPrev = false;
        ringPaint.setColor(color);
        ringPaint.setStrokeWidth(stroke);
        for (int i = 0; i <= steps; i++) {
            float theta = (float) (Math.PI * 2.0 * i / steps);
            float x = (float) Math.cos(theta);
            float y = 0f;
            float z = (float) Math.sin(theta);

            // Rotate Z -> X -> Y
            float xz = (float) (x * Math.cos(rotZ) - y * Math.sin(rotZ));
            float yz = (float) (x * Math.sin(rotZ) + y * Math.cos(rotZ));
            float[] pt = project3D(xz, yz, z, rotX, rotY, radius);

            if (hasPrev) {
                float depth = (pt[2] + 1f) * 0.5f;
                boolean arcGlow = ((i + (int) (angle * 10)) % 28) < 16;
                float alpha = (arcGlow ? (0.35f + 0.65f * depth) : (0.10f + 0.18f * depth)) * masterAlpha;
                ringPaint.setAlpha((int) (255 * Math.min(1f, alpha)));
                canvas.drawLine(cx + prevX, cy + prevY, cx + pt[0], cy + pt[1], ringPaint);
            }
            prevX = pt[0];
            prevY = pt[1];
            hasPrev = true;
        }
        // Bright orbiting photon node on ring
        float nodeTheta = angle * 2.4f;
        float nx = (float) Math.cos(nodeTheta);
        float ny = 0f;
        float nz = (float) Math.sin(nodeTheta);
        float nxz = (float) (nx * Math.cos(rotZ) - ny * Math.sin(rotZ));
        float nyz = (float) (nx * Math.sin(rotZ) + ny * Math.cos(rotZ));
        float[] npt = project3D(nxz, nyz, nz, rotX, rotY, radius);
        nodePaint.setColor(0xFFFFFFFF);
        nodePaint.setAlpha((int) (255 * masterAlpha));
        canvas.drawCircle(cx + npt[0], cy + npt[1], stroke * 1.9f, nodePaint);
        nodePaint.setColor(color);
        nodePaint.setAlpha((int) (130 * masterAlpha));
        canvas.drawCircle(cx + npt[0], cy + npt[1], stroke * 3.8f, nodePaint);
    }

    private void drawParticles3D(Canvas canvas, float cx, float cy, float r, boolean frontOnly, float masterAlpha) {
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float theta = pTheta[i] + angle * pSpeed[i];
            float phi = pPhi[i] + (float) Math.sin(time * 0.5f + i) * 0.08f;
            float x = (float) (Math.cos(phi) * Math.cos(theta));
            float y = (float) Math.sin(phi);
            float z = (float) (Math.cos(phi) * Math.sin(theta));
            float[] pt = project3D(x, y, z, tiltX, tiltY, r * pDist[i]);
            boolean isFront = pt[2] >= 0f;
            if (isFront != frontOnly) {
                continue;
            }
            float depth = (pt[2] + 1f) * 0.5f;
            nodePaint.setColor(i % 3 == 0 ? VIOLET : (i % 5 == 0 ? EMERALD : CYAN));
            nodePaint.setAlpha((int) ((70 + depth * 175) * masterAlpha));
            canvas.drawCircle(cx + pt[0], cy + pt[1], pSize[i] * (0.7f + 0.55f * depth), nodePaint);
        }
    }

    private static float[] project3D(float x, float y, float z, float rotX, float rotY, float scale) {
        // Rotate around X
        float cosX = (float) Math.cos(rotX);
        float sinX = (float) Math.sin(rotX);
        float y1 = y * cosX - z * sinX;
        float z1 = y * sinX + z * cosX;

        // Rotate around Y
        float cosY = (float) Math.cos(rotY);
        float sinY = (float) Math.sin(rotY);
        float x2 = x * cosY + z1 * sinY;
        float z2 = -x * sinY + z1 * cosY;

        float fov = 3.2f;
        float perspective = fov / (fov - z2);
        return new float[]{x2 * scale * perspective, y1 * scale * perspective, z2};
    }
}

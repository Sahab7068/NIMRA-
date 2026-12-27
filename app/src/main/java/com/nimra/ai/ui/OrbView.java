package com.nimra.ai.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.nimra.ai.NimraState;

import java.util.Random;

/**
 * Full-screen interactive 3-mode holographic NIMRA AI centerpiece matching the sleek dashboard look:
 * 1. NEURAL_ORB — Organic undulating 3D particle cloud + inner neural filaments + radial tick ring.
 * 2. WEB_ORB    — Glowing interconnected 3D web/mesh sphere + bright node dots + radial tick ring.
 * 3. HUMANOID   — Full-screen 3D dotted holographic humanoid bust with fiery neural core & plasma arcs.
 *
 * Dynamically adapts in real time to any of the 7 ThemePreset.AccentColor swatches and live mic RMS.
 */
public class OrbView extends View {

    private static final int NEURAL_PARTICLES = 1100;
    private static final int WEB_NODES = 68;
    private static final int TICKS = 96;

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    // Precomputed unit sphere points for Neural Orb
    private final float[] nX = new float[NEURAL_PARTICLES];
    private final float[] nY = new float[NEURAL_PARTICLES];
    private final float[] nZ = new float[NEURAL_PARTICLES];
    private final float[] nSeed = new float[NEURAL_PARTICLES];

    // Precomputed geodesic points for Web Orb
    private final float[] wX = new float[WEB_NODES];
    private final float[] wY = new float[WEB_NODES];
    private final float[] wZ = new float[WEB_NODES];

    // Precomputed ambient dust for Humanoid
    private final float[] dustX = new float[140];
    private final float[] dustY = new float[140];
    private final float[] dustPhase = new float[140];

    // Projected cache for Web Orb edges
    private final float[] pX = new float[WEB_NODES];
    private final float[] pY = new float[WEB_NODES];
    private final float[] pZ = new float[WEB_NODES];

    private ThemePreset.LookMode lookMode = ThemePreset.LookMode.NEURAL_ORB;
    private ThemePreset.AccentColor accent = ThemePreset.AccentColor.ARC_CYAN;
    private AssistantState state = AssistantState.IDLE;
    private boolean active = false;

    private float rotY = 0f;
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
        dotPaint.setStyle(Paint.Style.FILL);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setStrokeWidth(2.2f);
        corePaint.setStyle(Paint.Style.FILL);

        Random rng = new Random(1337L);
        for (int i = 0; i < NEURAL_PARTICLES; i++) {
            // Fibonacci-biased random shell for smooth organic plasma look
            float u = rng.nextFloat();
            float v = rng.nextFloat();
            float theta = (float) (2.0 * Math.PI * u);
            float phi = (float) Math.acos(2.0 * v - 1.0);
            float rad = 0.72f + 0.28f * (float) Math.pow(rng.nextFloat(), 0.35);
            nX[i] = (float) (rad * Math.sin(phi) * Math.cos(theta));
            nY[i] = (float) (rad * Math.cos(phi));
            nZ[i] = (float) (rad * Math.sin(phi) * Math.sin(theta));
            nSeed[i] = rng.nextFloat() * 100f;
        }

        // Fibonacci lattice for crisp Web Orb
        double golden = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < WEB_NODES; i++) {
            float y = 1f - (i / (float) (WEB_NODES - 1)) * 2f;
            float rad = (float) Math.sqrt(Math.max(0f, 1f - y * y));
            double theta = golden * i;
            float jitter = 0.80f + rng.nextFloat() * 0.28f;
            wX[i] = (float) (Math.cos(theta) * rad) * jitter;
            wY[i] = y * jitter;
            wZ[i] = (float) (Math.sin(theta) * rad) * jitter;
        }

        for (int i = 0; i < dustX.length; i++) {
            dustX[i] = (rng.nextFloat() - 0.5f) * 2f;
            dustY[i] = (rng.nextFloat() - 0.5f) * 2f;
            dustPhase[i] = rng.nextFloat() * 6.28f;
        }
    }

    public void setLookAndAccent(ThemePreset.LookMode mode, ThemePreset.AccentColor color) {
        this.lookMode = mode;
        this.accent = color;
        rebuildShaders(getWidth(), getHeight());
        invalidate();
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
                targetTiltY = Math.max(-0.55f, Math.min(0.55f, dx / 260f));
                targetTiltX = Math.max(-0.45f, Math.min(0.45f, dy / 260f));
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
        rebuildShaders(w, h);
    }

    private void rebuildShaders(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w / 2f;
        float cy = lookMode == ThemePreset.LookMode.HUMANOID ? h * 0.44f : h * 0.46f;
        float r = Math.min(w, h) * 0.52f;
        glowPaint.setShader(new RadialGradient(cx, cy, r,
                new int[]{accent.withAlpha(110), accent.withAlpha(38), Color.TRANSPARENT},
                new float[]{0.0f, 0.52f, 1.0f}, Shader.TileMode.CLAMP));
        corePaint.setShader(new RadialGradient(cx, cy, r * 0.34f,
                new int[]{0xFFFFFFFF, accent.secondaryWithAlpha(220), accent.withAlpha(110), Color.TRANSPARENT},
                new float[]{0.0f, 0.16f, 0.48f, 1.0f}, Shader.TileMode.CLAMP));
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
                    speed = 0.018f;
                    break;
                case THINKING:
                    speed = 0.042f;
                    break;
                case SPEAKING:
                    speed = 0.026f;
                    break;
                default:
                    speed = 0.008f;
                    break;
            }
            rotY += speed;
            time += 0.045f;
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
        float energy = computeEnergy();
        if (lookMode == ThemePreset.LookMode.HUMANOID) {
            drawHumanoid(canvas, w, h, energy);
        } else if (lookMode == ThemePreset.LookMode.WEB_ORB) {
            drawWebOrb(canvas, w, h, energy);
        } else {
            drawNeuralOrb(canvas, w, h, energy);
        }
    }

    private float computeEnergy() {
        float pulse = (float) (0.5 + 0.5 * Math.sin(time * (state == AssistantState.SPEAKING ? 3.8f : 1.7f)));
        if (state == AssistantState.LISTENING) {
            return 0.35f + Math.min(0.65f, level * 1.1f);
        }
        if (state == AssistantState.SPEAKING) {
            return 0.45f + 0.55f * pulse;
        }
        if (state == AssistantState.THINKING) {
            return 0.50f + 0.30f * pulse;
        }
        return active ? 0.28f + 0.14f * pulse : 0.18f + 0.08f * pulse;
    }

    private void drawTickRing(Canvas canvas, float cx, float cy, float ringR, float energy) {
        for (int i = 0; i < TICKS; i++) {
            float a = (float) (2.0 * Math.PI * i / TICKS) + rotY * 0.15f;
            float wave = (float) Math.sin(a * 6f - time * 2.2f) * 0.5f + 0.5f;
            float inner = ringR - (i % 4 == 0 ? 7f : 4f);
            float outer = ringR + (4f + energy * wave * 12f);
            int alpha = (int) (45 + 115 * wave * (0.45f + 0.55f * energy));
            tickPaint.setColor(accent.withAlpha(Math.min(220, alpha)));
            canvas.drawLine(
                    cx + (float) Math.cos(a) * inner,
                    cy + (float) Math.sin(a) * inner,
                    cx + (float) Math.cos(a) * outer,
                    cy + (float) Math.sin(a) * outer,
                    tickPaint
            );
        }
    }

    /** Mode 1: Undulating organic 3D particle cloud + inner neural tendrils (Screenshot 5 style). */
    private void drawNeuralOrb(Canvas canvas, float w, float h, float energy) {
        float cx = w / 2f;
        float cy = h * 0.46f;
        float baseR = Math.min(w, h) * 0.30f;

        // Ambient glow behind orb
        canvas.drawCircle(cx, cy, baseR * 1.65f, glowPaint);

        // Sleek circular radial tick dial
        drawTickRing(canvas, cx, cy, baseR * 1.38f, energy);

        // Inner neural filaments
        linePaint.setStrokeWidth(1.25f);
        for (int k = 0; k < 22; k++) {
            float f1 = time * 0.8f + k * 0.55f;
            path.reset();
            for (int s = 0; s <= 12; s++) {
                float u = s / 12f;
                float ang = f1 + u * 3.14f;
                float rr = baseR * (0.15f + 0.68f * (float) Math.sin(u * Math.PI))
                        * (0.85f + 0.25f * (float) Math.sin(time * 2f + k + u * 5f));
                float px = cx + (float) Math.cos(ang + tiltY) * rr;
                float py = cy + (float) Math.sin(ang * 1.2f + k) * rr * 0.78f;
                if (s == 0) {
                    path.moveTo(px, py);
                } else {
                    path.lineTo(px, py);
                }
            }
            linePaint.setColor(k % 3 == 0 ? accent.secondaryWithAlpha(85) : accent.withAlpha(70));
            canvas.drawPath(path, linePaint);
        }

        // Organic displaced 3D particle shell
        float rx = 0.25f + tiltX;
        float ry = rotY + tiltY;
        float cosX = (float) Math.cos(rx);
        float sinX = (float) Math.sin(rx);
        float cosY = (float) Math.cos(ry);
        float sinY = (float) Math.sin(ry);
        float wobbleAmp = 0.14f + energy * 0.14f;

        for (int i = 0; i < NEURAL_PARTICLES; i++) {
            float ox = nX[i];
            float oy = nY[i];
            float oz = nZ[i];
            float wave = (float) Math.sin(ox * 3.6f + time * 1.5f)
                    * (float) Math.cos(oy * 3.2f - time * 1.2f)
                    + 0.45f * (float) Math.sin(oz * 4.1f + time * 1.8f + nSeed[i] * 0.05f);
            float disp = 1f + wave * wobbleAmp;

            float x = ox * disp;
            float y = oy * disp;
            float z = oz * disp;

            float y1 = y * cosX - z * sinX;
            float z1 = y * sinX + z * cosX;
            float x2 = x * cosY + z1 * sinY;
            float z2 = -x * sinY + z1 * cosY;

            float persp = 3.0f / (3.0f - z2);
            float sx = cx + x2 * baseR * persp;
            float sy = cy + y1 * baseR * persp;

            float rim = (float) Math.abs(x2 * x2 + y1 * y1);
            float depth = (z2 + 1.2f) * 0.45f;
            int alpha = (int) Math.min(255, Math.max(25, (65 + depth * 125 + rim * 70) * (0.75f + 0.35f * energy)));
            dotPaint.setColor(i % 9 == 0 ? accent.secondaryWithAlpha(alpha) : accent.withAlpha(alpha));
            float sz = (1.3f + 1.9f * depth) * (0.9f + energy * 0.25f);
            canvas.drawCircle(sx, sy, sz, dotPaint);
        }
    }

    /** Mode 2: Electric 3D interconnected wireframe web sphere (Screenshot 2 style). */
    private void drawWebOrb(Canvas canvas, float w, float h, float energy) {
        float cx = w / 2f;
        float cy = h * 0.46f;
        float baseR = Math.min(w, h) * 0.33f;

        canvas.drawCircle(cx, cy, baseR * 1.5f, glowPaint);
        drawTickRing(canvas, cx, cy, baseR * 1.28f, energy);

        float rx = 0.22f + tiltX;
        float ry = rotY + tiltY;
        float cosX = (float) Math.cos(rx);
        float sinX = (float) Math.sin(rx);
        float cosY = (float) Math.cos(ry);
        float sinY = (float) Math.sin(ry);

        for (int i = 0; i < WEB_NODES; i++) {
            float wave = 0.86f + 0.22f * (float) Math.sin(time * 2.1f + i * 0.45f) * (0.5f + energy);
            float x = wX[i] * wave;
            float y = wY[i] * wave;
            float z = wZ[i] * wave;

            float y1 = y * cosX - z * sinX;
            float z1 = y * sinX + z * cosX;
            float x2 = x * cosY + z1 * sinY;
            float z2 = -x * sinY + z1 * cosY;

            float persp = 3.2f / (3.2f - z2);
            pX[i] = cx + x2 * baseR * persp;
            pY[i] = cy + y1 * baseR * persp;
            pZ[i] = z2;
        }

        // Draw luminous organic web links
        float maxDist = baseR * 0.68f;
        linePaint.setStrokeWidth(1.8f);
        for (int i = 0; i < WEB_NODES; i++) {
            for (int j = i + 1; j < WEB_NODES; j++) {
                float dx = pX[i] - pX[j];
                float dy = pY[i] - pY[j];
                float d = (float) Math.hypot(dx, dy);
                if (d < maxDist) {
                    float factor = 1f - (d / maxDist);
                    float depth = ((pZ[i] + pZ[j]) * 0.5f + 1.1f) * 0.45f;
                    int alpha = (int) Math.min(230, factor * (75 + depth * 155) * (0.7f + 0.45f * energy));
                    linePaint.setColor((i + j) % 4 == 0
                            ? accent.secondaryWithAlpha(alpha)
                            : accent.withAlpha(alpha));
                    canvas.drawLine(pX[i], pY[i], pX[j], pY[j], linePaint);
                }
            }
        }

        // Bright glowing web intersection nodes
        for (int i = 0; i < WEB_NODES; i++) {
            float depth = (pZ[i] + 1.1f) * 0.45f;
            int alpha = (int) Math.min(255, 95 + depth * 160);
            dotPaint.setColor(accent.withAlpha(alpha));
            canvas.drawCircle(pX[i], pY[i], 2.2f + depth * 2.2f, dotPaint);
            if (i % 4 == 0) {
                dotPaint.setColor(Color.argb(alpha, 255, 255, 255));
                canvas.drawCircle(pX[i], pY[i], 1.6f, dotPaint);
            }
        }

        // Radiant star core in middle
        canvas.drawCircle(cx, cy, baseR * (0.36f + energy * 0.14f), corePaint);
    }

    /** Mode 3: Full-screen dotted 3D holographic humanoid bust + neural spark core (Screenshot 3 style). */
    private void drawHumanoid(Canvas canvas, float w, float h, float energy) {
        float cx = w / 2f + tiltY * 32f;
        float topY = h * 0.08f + tiltX * 22f;
        float headH = h * 0.52f;
        float centerCoreY = topY + headH * 0.46f;

        // Huge atmospheric glow
        canvas.drawCircle(cx, centerCoreY, w * 0.68f, glowPaint);

        // Ambient floating particles
        for (int i = 0; i < dustX.length; i++) {
            float px = w * 0.5f + dustX[i] * w * 0.52f + (float) Math.sin(time * 0.6f + dustPhase[i]) * 8f;
            float py = h * 0.42f + dustY[i] * h * 0.44f + (float) Math.cos(time * 0.5f + dustPhase[i]) * 10f;
            int a = (int) (30 + 60 * (0.5f + 0.5f * Math.sin(time * 1.4f + dustPhase[i])));
            dotPaint.setColor(i % 4 == 0 ? accent.secondaryWithAlpha(a) : accent.withAlpha(a));
            canvas.drawCircle(px, py, 1.5f + (i % 3) * 0.8f, dotPaint);
        }

        // Procedural 3D dotted head + neck + shoulders
        int rows = 44;
        for (int r = 0; r < rows; r++) {
            float t = r / (float) (rows - 1); // 0 crown -> 0.72 chin -> 0.85 neck -> 1.0 shoulders
            float y = topY + t * h * 0.74f;
            float halfW;
            if (t < 0.12f) {
                halfW = w * 0.30f * (float) Math.sqrt(Math.max(0.05f, t / 0.12f));
            } else if (t < 0.50f) {
                float u = (t - 0.12f) / 0.38f;
                halfW = w * (0.30f + 0.025f * (float) Math.sin(u * Math.PI));
            } else if (t < 0.73f) {
                float u = (t - 0.50f) / 0.23f;
                halfW = w * (0.30f - 0.13f * u * u);
            } else if (t < 0.84f) {
                float u = (t - 0.73f) / 0.11f;
                halfW = w * (0.17f + 0.02f * (float) Math.sin(u * Math.PI));
            } else {
                float u = (t - 0.84f) / 0.16f;
                halfW = w * (0.19f + 0.34f * (float) Math.pow(u, 0.8));
            }

            int cols = 28;
            for (int c = 0; c <= cols; c++) {
                float u = (c / (float) cols) * 2f - 1f; // -1..1
                float angle = u * (float) (Math.PI / 2.0);
                float x = cx + (float) Math.sin(angle) * halfW;
                float z = (float) Math.cos(angle);
                float scanPulse = 0.5f + 0.5f * (float) Math.sin(t * 24f - time * 3.0f);
                float rimBoost = 1f - z * 0.55f;
                int alpha = (int) Math.min(255, (45 + 150 * rimBoost + 45 * scanPulse * energy));
                dotPaint.setColor(t > 0.80f && c % 3 == 0
                        ? accent.secondaryWithAlpha(alpha)
                        : accent.withAlpha(alpha));
                float dotSz = (1.5f + rimBoost * 2.1f) * (0.9f + 0.15f * energy);
                canvas.drawCircle(x, y, dotSz, dotPaint);
            }
        }

        // Swirling secondary neural spark burst in the center of the hologram head
        linePaint.setStrokeWidth(1.3f);
        float coreR = w * (0.20f + 0.05f * energy);
        for (int k = 0; k < 24; k++) {
            float baseA = rotY * 1.4f + k * 0.26f;
            path.reset();
            for (int s = 0; s <= 10; s++) {
                float u = s / 10f;
                float rr = coreR * u * (0.7f + 0.45f * (float) Math.sin(time * 2.5f + k + u * 4f));
                float ang = baseA + (float) Math.sin(u * 6f + time * 1.5f + k) * 0.55f;
                float px = cx + (float) Math.cos(ang) * rr;
                float py = centerCoreY + (float) Math.sin(ang) * rr;
                if (s == 0) {
                    path.moveTo(px, py);
                } else {
                    path.lineTo(px, py);
                }
            }
            linePaint.setColor(k % 2 == 0
                    ? accent.secondaryWithAlpha((int) (130 * (0.65f + 0.35f * energy)))
                    : accent.withAlpha((int) (95 * (0.65f + 0.35f * energy))));
            canvas.drawPath(path, linePaint);
        }

        // Sweeping plasma energy arcs along bottom shoulders
        for (int side = -1; side <= 1; side += 2) {
            for (int strand = 0; strand < 4; strand++) {
                path.reset();
                for (int s = 0; s <= 14; s++) {
                    float u = s / 14f;
                    float px = cx + side * (w * 0.14f + u * w * 0.40f);
                    float py = h * 0.72f - u * h * 0.26f
                            + (float) Math.sin(u * 5f + time * 2.2f + strand) * 20f;
                    if (s == 0) {
                        path.moveTo(px, py);
                    } else {
                        path.lineTo(px, py);
                    }
                }
                linePaint.setStrokeWidth(2.0f - strand * 0.35f);
                linePaint.setColor(accent.secondaryWithAlpha(85 - strand * 16));
                canvas.drawPath(path, linePaint);
            }
        }

        // Bright center spark
        canvas.drawCircle(cx, centerCoreY, w * 0.16f, corePaint);
    }
}

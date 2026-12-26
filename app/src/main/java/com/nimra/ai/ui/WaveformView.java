package com.nimra.ai.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.nimra.ai.NimraState;

import java.util.Random;

/** Dual-glow animated cyan/violet/emerald holographic voice waveform reacting to mic level. */
public class WaveformView extends View {

    private static final int BARS = 48;
    private static final float WRAP = (float) (2 * Math.PI * 1000);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] heights = new float[BARS];
    private final Random random = new Random();

    private AssistantState state = AssistantState.IDLE;
    private float phase = 0f;
    private ValueAnimator animator;

    public WaveformView(Context context) {
        this(context, null);
    }

    public WaveformView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setState(AssistantState newState) {
        this.state = newState;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        LinearGradient grad = new LinearGradient(0, 0, w, 0,
                new int[]{0xFFB24DFF, 0xFF00E5FF, 0xFF00F5A0, 0xFF00E5FF, 0xFFB24DFF},
                new float[]{0f, 0.3f, 0.5f, 0.7f, 1f}, Shader.TileMode.CLAMP);
        paint.setShader(grad);
        glowPaint.setShader(grad);
        float stroke = Math.max(2.2f, w / (BARS * 2.2f));
        paint.setStrokeWidth(stroke);
        glowPaint.setStrokeWidth(stroke * 2.6f);
        glowPaint.setAlpha(65);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1000);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase += 0.11f;
            if (phase > WRAP) {
                phase -= WRAP;
            }
            step();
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

    private void step() {
        float lvl = NimraState.getLevel();
        for (int i = 0; i < BARS; i++) {
            float target;
            switch (state) {
                case LISTENING:
                    target = (0.18f + lvl * 0.55f)
                            + 0.48f * Math.abs((float) Math.sin(phase * 1.9f + i * 0.55f))
                            * (0.35f + 0.65f * random.nextFloat());
                    break;
                case THINKING: {
                    float center = (phase * 6.5f) % BARS;
                    float d = Math.abs(i - center);
                    d = Math.min(d, BARS - d);
                    target = 0.08f + 0.85f * (float) Math.exp(-d * d / 16f);
                    break;
                }
                case SPEAKING:
                    target = 0.16f + 0.72f
                            * Math.abs((float) Math.sin(phase * 1.35f + i * 0.34f))
                            * Math.abs((float) Math.sin(phase * 0.58f + i * 0.14f));
                    break;
                default:
                    target = 0.07f + 0.04f * (float) Math.sin(phase * 0.9f + i * 0.35f);
                    break;
            }
            heights[i] += (Math.min(1f, target) - heights[i]) * 0.28f;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float stepX = w / BARS;
        for (int i = 0; i < BARS; i++) {
            float x = stepX * (i + 0.5f);
            float envelope = 0.38f + 0.62f * (float) Math.sin(Math.PI * (i + 0.5f) / BARS);
            float half = Math.max(2f, heights[i] * envelope * h / 2f);
            canvas.drawLine(x, cy - half, x, cy + half, glowPaint);
            canvas.drawLine(x, cy - half, x, cy + half, paint);
        }
    }
}

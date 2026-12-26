package com.nimra.ai.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.nimra.ai.NimraState;

/** The glowing holographic NIMRA orb with rotating rings. */
public class OrbView extends View {

    private static final int CYAN = 0xFF00E5FF;
    private static final int VIOLET = 0xFFB24DFF;
    private static final int BLUE = 0xFF2F7BFF;

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coreEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letter = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private AssistantState state = AssistantState.IDLE;
    private boolean active = false;
    private float rot = 0f;
    private float t = 0f;
    private float level = 0f;
    private float coreBase = 1f;
    private ValueAnimator animator;

    public OrbView(Context context) {
        this(context, null);
    }

    public OrbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        coreEdge.setStyle(Paint.Style.STROKE);
        coreEdge.setColor(CYAN);
        letter.setTextAlign(Paint.Align.CENTER);
        letter.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        letter.setColor(0xFFFFFFFF);
    }

    public void setState(AssistantState newState, boolean isActive) {
        this.state = newState;
        this.active = isActive;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float r = Math.min(w, h) / 2f * 0.95f;
        glowPaint.setShader(new RadialGradient(w / 2f, h / 2f, r,
                new int[]{0x9900B8FF, 0x3300A8FF, 0x00000000},
                new float[]{0.30f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        coreBase = r * 0.40f;
        corePaint.setShader(new RadialGradient(0f, 0f, coreBase,
                new int[]{0xFF38C8FF, 0xFF1457D9, 0xFF071A5E},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        coreEdge.setStrokeWidth(Math.max(2f, r * 0.018f));
        letter.setTextSize(coreBase * 1.15f);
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
                    speed = 1.2f;
                    break;
                case THINKING:
                    speed = 3.5f;
                    break;
                case SPEAKING:
                    speed = 1.8f;
                    break;
                default:
                    speed = 0.4f;
                    break;
            }
            rot = (rot + speed) % 3600f;
            t += 0.05f;
            level += (NimraState.getLevel() - level) * 0.2f;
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
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f * 0.95f;
        int a = (int) (255 * (active ? 1f : 0.45f));

        float pulse = (float) (0.5 + 0.5 * Math.sin(t * (state == AssistantState.SPEAKING ? 3f : 1.5f)));
        float lvl;
        if (state == AssistantState.LISTENING) {
            lvl = level;
        } else if (state == AssistantState.SPEAKING) {
            lvl = 0.35f + 0.3f * pulse;
        } else {
            lvl = 0f;
        }
        float scale = 1f + 0.03f * pulse + 0.14f * lvl;

        glowPaint.setAlpha(a);
        canvas.drawCircle(cx, cy, r, glowPaint);

        // rings
        ring.setStrokeWidth(r * 0.028f);
        ring.setColor(CYAN);
        ring.setAlpha(a);
        float r1 = r * 0.62f;
        rect.set(cx - r1, cy - r1, cx + r1, cy + r1);
        canvas.drawArc(rect, rot, 110f, false, ring);
        canvas.drawArc(rect, rot + 180f, 110f, false, ring);

        ring.setStrokeWidth(r * 0.02f);
        ring.setColor(VIOLET);
        ring.setAlpha(a);
        float r2 = r * 0.78f;
        rect.set(cx - r2, cy - r2, cx + r2, cy + r2);
        for (int i = 0; i < 3; i++) {
            canvas.drawArc(rect, -rot * 1.4f + i * 120f, 70f, false, ring);
        }

        ring.setStrokeWidth(r * 0.012f);
        ring.setColor(BLUE);
        ring.setAlpha((int) (a * 0.35f));
        float r3 = r * 0.93f;
        canvas.drawCircle(cx, cy, r3, ring);
        ring.setAlpha(a);
        rect.set(cx - r3, cy - r3, cx + r3, cy + r3);
        canvas.drawArc(rect, rot * 0.6f, 40f, false, ring);

        // core
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);
        corePaint.setAlpha(a);
        canvas.drawCircle(0f, 0f, coreBase, corePaint);
        coreEdge.setAlpha(a);
        canvas.drawCircle(0f, 0f, coreBase, coreEdge);
        letter.setAlpha(a);
        float y = -(letter.ascent() + letter.descent()) / 2f;
        canvas.drawText("N", 0f, y, letter);
        canvas.restore();
    }
}

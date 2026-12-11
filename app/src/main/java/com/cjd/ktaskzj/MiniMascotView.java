package com.cjd.ktaskzj;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The family mini mascot in K-Task, drawn from her bundled
 * portraits (base smile, shush, proud) with canvas transforms.
 *
 * The scene tells the app's story: noisy little app icons buzz
 * and jitter around her — and she puts them to sleep. While apps
 * are awake the icons shake with tiny warning badges; when
 * everything is quiet she raises a finger to her lips (the shush
 * portrait), a nightcap flops over her hair, the icons calm,
 * tilt and dim, and drawn Z marks drift up.
 *
 * Moods follow the sleeping:
 *   IDLE    icons buzzing, she watches them, gentle bob
 *   WORKING icons buzzing faster, she strains a little
 *   SLEEPY  shush portrait, nightcap, calm icons, floating Z's
 *   DONE    proud portrait, happy jump, icons at rest
 *   ERROR   dizzy wobble, sweat drop
 */
public class MiniMascotView extends View {

    public enum Mood { IDLE, WORKING, SLEEPY, DONE, ERROR }

    private static final int INK = Color.rgb(0x2B, 0x21, 0x18);
    private static final int CAP = Color.rgb(0xFF, 0x9F, 0x0A);
    private static final int SWEAT = Color.rgb(0x64, 0xD2, 0xFF);
    private static final int ZED = Color.rgb(0x0A, 0x84, 0xFF);
    private static final int WARN = Color.rgb(0xFF, 0x9F, 0x0A);
    private static final int[] ICON_COLORS = {
            Color.rgb(0x34, 0xC7, 0x59), Color.rgb(0xFF, 0x59, 0x48),
            Color.rgb(0x00, 0x7A, 0xFF), Color.rgb(0xAF, 0x52, 0xDE),
            Color.rgb(0xFF, 0xCC, 0x00)};
    // Icon anchor points around her, as fractions of the view.
    private static final float[][] ICON_SPOTS = {
            {0.13f, 0.16f}, {0.87f, 0.13f}, {0.06f, 0.46f},
            {0.94f, 0.44f}, {0.80f, 0.66f}};
    private static final float[] ICON_REST_TILT = {-9f, 7f, -6f, 10f, -12f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    private Bitmap bmpBase;
    private Bitmap bmpShush;
    private Bitmap bmpProud;

    private Mood mood = Mood.IDLE;
    private ValueAnimator animator;
    private float t = 0f; // 0..1 loop
    private boolean scrollPaused;
    private boolean lifecyclePaused;

    public MiniMascotView(Context context) {
        super(context);
        init();
    }

    public MiniMascotView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        bmpBase = BitmapFactory.decodeResource(getResources(), R.drawable.mini_base);
        bmpShush = BitmapFactory.decodeResource(getResources(), R.drawable.mini_shush);
        bmpProud = BitmapFactory.decodeResource(getResources(), R.drawable.mini_proud);
    }

    public void setMood(Mood mood) {
        if (this.mood == mood && animator != null) return;
        this.mood = mood;
        startAnimator();
        invalidate();
    }

    public Mood getMood() {
        return mood;
    }

    private void startAnimator() {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(mood == Mood.SLEEPY ? 3200 : 1800);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
        updateAnimatorRunState();
    }

    /**
     * While the user is scrolling, she holds still: a constantly
     * redrawing view steals frames from the scroll on weak phones.
     */
    public void setScrollPaused(boolean paused) {
        if (scrollPaused == paused) return;
        scrollPaused = paused;
        updateAnimatorRunState();
    }

    /**
     * While the owning screen is stopped (the app is in the
     * background), she holds still: the animation loop must never
     * keep redrawing — or keep the choreographer waking — for a
     * window nobody can see.
     */
    public void setLifecyclePaused(boolean paused) {
        if (lifecyclePaused == paused) return;
        lifecyclePaused = paused;
        updateAnimatorRunState();
    }

    private void updateAnimatorRunState() {
        if (animator == null) return;
        if (scrollPaused || lifecyclePaused) {
            animator.pause();
        } else {
            animator.resume();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator == null) startAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    private float wave(float speed) {
        return (float) Math.sin(t * Math.PI * 2 * speed);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0 || bmpBase == null) return;
        float u = Math.min(w, h) / 100f;

        // Motion per mood.
        float bob = 0f;
        float squash = 1f;
        float jumpY = 0f;
        float tilt = 0f;
        switch (mood) {
            case IDLE:
                bob = wave(1) * 1.1f * u;
                break;
            case WORKING:
                float press = (float) Math.abs(Math.sin(t * Math.PI * 2));
                squash = 1f - 0.03f * press;
                bob = wave(2) * 0.5f * u;
                break;
            case SLEEPY:
                bob = wave(0.5f) * 1.2f * u;
                tilt = 1.2f * wave(0.5f);
                break;
            case DONE:
                float jump = (float) Math.abs(Math.sin(t * Math.PI * 2));
                jumpY = -5f * u * jump;
                break;
            case ERROR:
                tilt = 4f * wave(3);
                break;
        }

        float baseY = h * 0.97f + bob + jumpY;

        // Soft ground shadow.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x1A000000);
        rect.set(w * 0.16f, h * 0.955f, w * 0.84f, h * 0.995f);
        canvas.drawOval(rect, paint);

        // The noisy (or sleeping) app icons around her.
        drawIcons(canvas, w, h, u);

        // Her portrait.
        float charH = h * 0.94f;
        float charW = charH * (bmpBase.getWidth() / (float) bmpBase.getHeight());
        if (charW > w * 0.80f) {
            charW = w * 0.80f;
            charH = charW * (bmpBase.getHeight() / (float) bmpBase.getWidth());
        }
        RectF dst = new RectF(w / 2f - charW / 2f, baseY - charH, w / 2f + charW / 2f, baseY);
        Bitmap bmp = mood == Mood.SLEEPY ? bmpShush : (mood == Mood.DONE ? bmpProud : bmpBase);
        if (bmp == null) bmp = bmpBase;
        canvas.save();
        canvas.translate(dst.centerX(), baseY);
        canvas.rotate(tilt);
        canvas.scale(1f, squash);
        canvas.translate(-dst.centerX(), -baseY);
        drawFigure(canvas, bmp, dst);
        canvas.restore();

        if (mood == Mood.SLEEPY) {
            drawNightcap(canvas, dst, u);
            drawZ(canvas, dst.right - 2 * u, dst.top + 16 * u, 5.5f * u, 0.0f);
            drawZ(canvas, dst.right + 6 * u, dst.top + 2 * u, 7.5f * u, 0.35f);
            drawZ(canvas, dst.right + 12 * u, dst.top - 14 * u, 10f * u, 0.7f);
        }
        if (mood == Mood.ERROR || mood == Mood.DONE) drawSweat(canvas, dst);
    }

    /** Two clipped slices so her legs can kick a little; the
     *  upper slice overlaps the seam under her skirt. */
    private void drawFigure(Canvas canvas, Bitmap bmp, RectF dst) {
        float seam = 0.745f;
        float seamY = dst.top + dst.height() * seam;
        float kick = 0f;
        if (mood == Mood.IDLE) kick = (float) Math.sin(t * Math.PI * 4) * 2.2f;
        else if (mood == Mood.DONE) kick = (float) Math.sin(t * Math.PI * 4) * 3.0f;
        Rect src = new Rect(0, 0, bmp.getWidth(), bmp.getHeight());
        if (kick == 0f) {
            canvas.drawBitmap(bmp, src, dst, bitmapPaint);
            return;
        }
        canvas.save();
        canvas.clipRect(dst.left - dst.width() * 0.1f, seamY,
                dst.right + dst.width() * 0.1f, dst.bottom + dst.height() * 0.05f);
        canvas.rotate(kick, dst.centerX(), seamY);
        canvas.drawBitmap(bmp, src, dst, bitmapPaint);
        canvas.restore();
        canvas.save();
        canvas.clipRect(dst.left - dst.width() * 0.1f, dst.top - dst.height() * 0.02f,
                dst.right + dst.width() * 0.1f, seamY + dst.height() * 0.02f);
        canvas.drawBitmap(bmp, src, dst, bitmapPaint);
        canvas.restore();
    }

    /** The little app icons. Awake (IDLE / WORKING) they jitter —
     *  small fast rotations and hops, two of them wearing warning
     *  badges. Asleep (SLEEPY / DONE) they settle at a rest tilt,
     *  sink a touch and dim under a grey veil. */
    private void drawIcons(Canvas canvas, float w, float h, float u) {
        boolean asleep = mood == Mood.SLEEPY || mood == Mood.DONE;
        float size = 12.5f * u;
        for (int i = 0; i < ICON_SPOTS.length; i++) {
            float cx = ICON_SPOTS[i][0] * w;
            float cy = ICON_SPOTS[i][1] * h;
            float rot;
            float dy = 0f;
            if (asleep) {
                rot = ICON_REST_TILT[i];
                dy = 1.6f * u;
            } else {
                float speed = mood == Mood.WORKING ? 7f : 5f;
                float ph = i * 1.37f;
                rot = (float) Math.sin(t * Math.PI * 2 * speed + ph) * 5f;
                dy = (float) Math.sin(t * Math.PI * 2 * (speed + 1.3f) + ph * 2f) * 1.1f * u;
            }
            canvas.save();
            canvas.translate(cx, cy + dy);
            canvas.rotate(rot);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ICON_COLORS[i]);
            rect.set(-size / 2, -size / 2, size / 2, size / 2);
            canvas.drawRoundRect(rect, size * 0.28f, size * 0.28f, paint);
            // A tiny glyph: two white bars, like an app icon's mark.
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(220);
            rect.set(-size * 0.26f, -size * 0.16f, size * 0.26f, -size * 0.02f);
            canvas.drawRoundRect(rect, size * 0.07f, size * 0.07f, paint);
            rect.set(-size * 0.26f, size * 0.08f, size * 0.10f, size * 0.22f);
            canvas.drawRoundRect(rect, size * 0.07f, size * 0.07f, paint);
            paint.setAlpha(255);
            if (asleep) {
                // The grey veil of sleep over the icon.
                paint.setColor(0xFF8E8E93);
                paint.setAlpha(110);
                rect.set(-size / 2, -size / 2, size / 2, size / 2);
                canvas.drawRoundRect(rect, size * 0.28f, size * 0.28f, paint);
                paint.setAlpha(255);
            }
            canvas.restore();
            // A warning badge on two of the awake icons.
            if (!asleep && (i == 1 || i == 3)) {
                float bx = cx + size * 0.42f;
                float by = cy + dy - size * 0.42f;
                float br = size * 0.30f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(WARN);
                canvas.drawCircle(bx, by, br, paint);
                paint.setColor(0xFFFFFFFF);
                rect.set(bx - br * 0.14f, by - br * 0.52f, bx + br * 0.14f, by + br * 0.18f);
                canvas.drawRoundRect(rect, br * 0.14f, br * 0.14f, paint);
                canvas.drawCircle(bx, by + br * 0.48f, br * 0.15f, paint);
            }
        }
    }

    /** The nightcap, drawn over her hair in the SLEEPY mood: an
     *  orange flop with a pompom, the family cue kept from Bo. */
    private void drawNightcap(Canvas canvas, RectF her, float u) {
        float capW = her.width() * 0.52f;
        float capX = her.left + her.width() * 0.26f;
        float capY = her.top + her.height() * 0.015f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CAP);
        path.reset();
        path.moveTo(capX, capY + capW * 0.16f);
        path.lineTo(capX + capW * 0.86f, capY + capW * 0.16f);
        path.lineTo(capX + capW * 1.22f, capY - capW * 0.22f);
        path.lineTo(capX + capW * 0.92f, capY - capW * 0.02f);
        path.lineTo(capX, capY - capW * 0.02f);
        path.close();
        canvas.drawPath(path, paint);
        canvas.drawCircle(capX + capW * 1.24f, capY - capW * 0.24f, capW * 0.075f, paint);
        // The cap's brim.
        paint.setColor(0xFFFFFFFF);
        rect.set(capX - capW * 0.03f, capY + capW * 0.10f, capX + capW * 0.92f, capY + capW * 0.22f);
        canvas.drawRoundRect(rect, capW * 0.06f, capW * 0.06f, paint);
    }

    /** One floating "Z": rises a little and fades as the loop
     *  turns, staggered by its phase. Drawn as three strokes —
     *  a letter, never an emoji. */
    private void drawZ(Canvas canvas, float x, float y, float size, float phase) {
        float p = (t + phase) % 1f;
        float rise = p * 5f * (size / 5f);
        int alpha = (int) (255 * (p < 0.15f ? p / 0.15f : 1f - (p - 0.15f) / 0.85f));
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ZED);
        paint.setAlpha(Math.max(0, Math.min(255, alpha)));
        paint.setStrokeWidth(size * 0.34f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float s = size;
        float yy = y - rise;
        canvas.drawLine(x - s / 2, yy - s / 2, x + s / 2, yy - s / 2, paint);
        canvas.drawLine(x + s / 2, yy - s / 2, x - s / 2, yy + s / 2, paint);
        canvas.drawLine(x - s / 2, yy + s / 2, x + s / 2, yy + s / 2, paint);
        paint.setAlpha(255);
    }

    /** A drawn sweat drop at her temple (ERROR: trouble; DONE:
     *  the happy phew after the run). */
    private void drawSweat(Canvas canvas, RectF her) {
        float u = her.width() / 100f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SWEAT);
        float dx = her.right - 15 * u;
        float dy = her.top + 22 * u + wave(3) * 2 * u;
        path.reset();
        path.moveTo(dx, dy - 6 * u);
        path.quadTo(dx + 4.5f * u, dy + 2 * u, dx, dy + 5 * u);
        path.quadTo(dx - 4.5f * u, dy + 2 * u, dx, dy - 6 * u);
        canvas.drawPath(path, paint);
        paint.setColor(INK);
    }
}

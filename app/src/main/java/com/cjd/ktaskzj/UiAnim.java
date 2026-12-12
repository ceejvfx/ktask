package com.cjd.ktaskzj;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

/**
 * iOS-style motion, framework APIs only.
 *
 * Everything here animates transform or alpha (plus one measured
 * height tween for the details expander), keeps durations in the
 * 150–300 ms range, and steps aside entirely when the system
 * animator scale is off (reduced motion), because every helper
 * checks ValueAnimator.areAnimatorsEnabled() and framework
 * animators already honour the system duration scale.
 */
final class UiAnim {

    /** Smooth iOS-like ease-out used for screens and bars. */
    static final Interpolator EASE_OUT = new PathInterpolator(0.32f, 0.72f, 0.24f, 1f);
    /** Gentle spring for a pressed view coming back up. */
    private static final Interpolator SPRING_BACK = new OvershootInterpolator(1.1f);

    private static final float PRESS_SCALE = 0.97f;

    private UiAnim() {
    }

    static boolean on() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    private static int dp(View v, int value) {
        return (int) (value * v.getResources().getDisplayMetrics().density + 0.5f);
    }

    // ------------------------------------------------------------------
    // Press feedback
    // ------------------------------------------------------------------

    /**
     * Gentle scale-down while pressed, springy release. The listener
     * never consumes the event, so clicks, scrolling and switches
     * all keep working exactly as before.
     */
    static void pressable(final View v) {
        if (v.getTag(R.id.ui_pressable) != null) return;
        v.setTag(R.id.ui_pressable, Boolean.TRUE);
        v.setOnTouchListener((view, e) -> {
            if (!on() || !view.isEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (AppState.haptics(view.getContext())) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    }
                    view.setPivotX(view.getWidth() / 2f);
                    view.setPivotY(view.getHeight() / 2f);
                    view.animate().cancel();
                    view.animate().scaleX(PRESS_SCALE).scaleY(PRESS_SCALE)
                            .setDuration(110).setInterpolator(EASE_OUT).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(260).setInterpolator(SPRING_BACK).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Gives every clickable view in the tree press feedback. */
    static void attachPressables(View v) {
        if (v.isClickable()) pressable(v);
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachPressables(group.getChildAt(i));
            }
        }
    }

    // ------------------------------------------------------------------
    // Reveals and page transitions
    // ------------------------------------------------------------------

    /** Shows a section with a soft fade and a small rise. */
    static void reveal(View v) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (!on()) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(v, 10));
        v.animate().alpha(1f).translationY(0f)
                .setDuration(240).setInterpolator(EASE_OUT).start();
    }

    /** Fades content in (the caller handles visibility). */
    static void fadeIn(View v) {
        v.animate().cancel();
        if (!on()) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(v, 8));
        v.animate().alpha(1f).translationY(0f)
                .setDuration(240).setInterpolator(EASE_OUT).start();
    }

    /** Slides a tab page in from the side the user travelled. */
    static void slideInPage(View page, boolean fromRight) {
        page.animate().cancel();
        if (!on()) {
            page.setAlpha(1f);
            page.setTranslationX(0f);
            return;
        }
        page.setAlpha(0f);
        page.setTranslationX(dp(page, fromRight ? 18 : -18));
        page.animate().alpha(1f).translationX(0f)
                .setDuration(230).setInterpolator(EASE_OUT).start();
    }

    /** Pops the selected tab's highlight pill in. */
    static void popIn(View v) {
        v.animate().cancel();
        if (!on() || v.getWidth() == 0) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setAlpha(0f);
        v.setScaleX(0.75f);
        v.setScaleY(0.9f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(200).setInterpolator(EASE_OUT).start();
    }

    // ------------------------------------------------------------------
    // Expand / collapse (measured height tween)
    // ------------------------------------------------------------------

    /** Expands a view from zero height to its natural height. */
    static void expand(final View v) {
        if (!on()) {
            v.setVisibility(View.VISIBLE);
            return;
        }
        v.setVisibility(View.VISIBLE);
        View parent = (View) v.getParent();
        int parentWidth = parent != null ? parent.getWidth() : 0;
        int widthSpec = parentWidth > 0
                ? View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.AT_MOST)
                : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        v.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int target = v.getMeasuredHeight();
        final ViewGroup.LayoutParams lp = v.getLayoutParams();
        lp.height = 0;
        v.setLayoutParams(lp);
        v.setAlpha(0f);
        ValueAnimator anim = ValueAnimator.ofInt(0, target);
        anim.setDuration(260);
        anim.setInterpolator(EASE_OUT);
        anim.addUpdateListener(a -> {
            lp.height = (Integer) a.getAnimatedValue();
            v.setLayoutParams(lp);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setLayoutParams(lp);
            }
        });
        anim.start();
        v.animate().alpha(1f).setDuration(260).setInterpolator(EASE_OUT).start();
    }

    /** Collapses a view to zero height, then hides it. */
    static void collapse(final View v) {
        if (!on()) {
            v.setVisibility(View.GONE);
            return;
        }
        final ViewGroup.LayoutParams lp = v.getLayoutParams();
        ValueAnimator anim = ValueAnimator.ofInt(v.getHeight(), 0);
        anim.setDuration(220);
        anim.setInterpolator(EASE_OUT);
        anim.addUpdateListener(a -> {
            lp.height = (Integer) a.getAnimatedValue();
            v.setLayoutParams(lp);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                v.setVisibility(View.GONE);
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setLayoutParams(lp);
                v.setAlpha(1f);
            }
        });
        anim.start();
        v.animate().alpha(0f).setDuration(220).setInterpolator(EASE_OUT).start();
    }

    /** Gentle staggered fade/rise for the first rows after a load.
     *  Capped so long lists on weak phones stay smooth. */
    static void staggerIn(ViewGroup group) {
        if (!on()) return;
        int n = Math.min(group.getChildCount(), 14);
        for (int i = 0; i < n; i++) {
            View child = group.getChildAt(i);
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(dp(child, 12));
            child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(i * 28L)
                    .setDuration(260).setInterpolator(EASE_OUT).start();
        }
    }

    // ------------------------------------------------------------------
    // Sleep-run row animation (hibernate / kill)
    // ------------------------------------------------------------------

    /**
     * Gentle breathing pulse on the icon of the app being put
     * to sleep right now. Returns the animator so the caller
     * can stop it the moment that app's real result lands —
     * the pulse never runs on a fake timer. Null when reduced
     * motion is on (the status chip still tells the story).
     */
    static ValueAnimator pulse(View v) {
        v.animate().cancel();
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        if (!on()) return null;
        ValueAnimator anim = ValueAnimator.ofFloat(1f, 1.14f);
        anim.setDuration(420);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(EASE_OUT);
        anim.addUpdateListener(a -> {
            float scale = (Float) a.getAnimatedValue();
            v.setScaleX(scale);
            v.setScaleY(scale);
        });
        anim.start();
        return anim;
    }

    /** Stops a pulse and settles the view back to rest size. */
    static void stopPulse(View v, ValueAnimator anim) {
        if (anim != null) anim.cancel();
        if (!on()) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.animate().scaleX(1f).scaleY(1f)
                .setDuration(180).setInterpolator(EASE_OUT).start();
    }

    /** Small overshoot pop for the Asleep check badge. */
    static void popBadge(View v) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (!on() || v.getWidth() == 0) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setAlpha(0f);
        v.setScaleX(0.4f);
        v.setScaleY(0.4f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(300)
                .setInterpolator(new OvershootInterpolator(2.2f)).start();
    }

    /** Short side-to-side shake: this app is still awake. */
    static void shake(View v) {
        v.animate().cancel();
        if (!on()) {
            v.setTranslationX(0f);
            return;
        }
        int d = dp(v, 6);
        ValueAnimator anim = ValueAnimator.ofFloat(0f, -d, d, -d * 0.6f, d * 0.6f, 0f);
        anim.setDuration(340);
        anim.setInterpolator(EASE_OUT);
        anim.addUpdateListener(a -> v.setTranslationX((Float) a.getAnimatedValue()));
        anim.start();
    }

    /** Fades a row/icon to a resting alpha (queued, asleep). */
    static void dimTo(View v, float alpha) {
        v.animate().cancel();
        if (!on()) {
            v.setAlpha(alpha);
            return;
        }
        v.animate().alpha(alpha).setDuration(260)
                .setInterpolator(EASE_OUT).start();
    }

    /** One happy bounce for the mascot when a run completes. */
    static void celebrate(View v) {
        v.animate().cancel();
        if (!on()) return;
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight());
        v.animate().scaleX(1.06f).scaleY(0.94f).setDuration(130)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(420)
                        .setInterpolator(new OvershootInterpolator(2.6f))
                        .start())
                .start();
    }
}

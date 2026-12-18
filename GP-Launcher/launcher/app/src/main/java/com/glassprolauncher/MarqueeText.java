package com.glassprolauncher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.TextView;

/**
 * One line of text (a song's name and artist) that, when it doesn't fit, slides once from its start to its
 * end so the whole of it can be read, then fades back to its shortened form. It never loops: a moving line
 * that keeps going is a distraction from across the room. While it slides, its edges fade out instead of
 * showing "…", as Apple Music does.
 *
 * The owner gives it two texts: what it rests on (already shortened to fit, e.g. keeping the artist) and the
 * whole thing, for the slide.
 */
public class MarqueeText extends TextView {
    /** Still at the start for this long, so the beginning can be read before it moves. */
    static final long LEAD_MS = 1500;
    /** Still at the end for this long, before it fades back. */
    static final long HOLD_MS = 1000;
    private static final long FADE_MS = 200;
    /** Slow enough to read from the sofa... */
    private static final float SPEED_DP_PER_S = 36;
    /** ...but a very long name goes faster, so the slide is over in this long (the island waits for it). */
    private static final long SLIDE_MAX_MS = 7000;

    private CharSequence rest = "", whole = "";
    private ValueAnimator slide;
    private float fadeTo = -1; // while it fades back: the alpha it ends on; else -1
    private final float density;

    private final Runnable start = this::startSlide;
    private final Runnable back = this::fadeBack;

    public MarqueeText(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(Math.round(18 * density));
    }

    /** What it rests on and the whole of it. The same pair again changes nothing, so a slide carries on. */
    void setTexts(CharSequence shown, CharSequence all) {
        if (TextUtils.equals(shown, rest) && TextUtils.equals(all, whole)) return;
        stop();
        rest = shown;
        whole = all;
        setText(shown);
    }

    /** The whole text's width, in px. */
    float wholeWidth() {
        return getPaint().measureText(whole, 0, whole.length());
    }

    /** How long a slide over this many px of room takes from start to finish, or 0 if the whole text fits. */
    long runTime(int room) {
        float over = wholeWidth() - room;
        return over <= 0 ? 0 : LEAD_MS + slideMs(over) + HOLD_MS + 2 * FADE_MS;
    }

    private long slideMs(float px) {
        return Math.min(SLIDE_MAX_MS, Math.round(px / (SPEED_DP_PER_S * density) * 1000));
    }

    private int room() {
        return getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
    }

    /** Slides once, after a moment at the start, if the whole text doesn't fit; otherwise does nothing. */
    void runOnce() {
        stop();
        postDelayed(start, LEAD_MS);
    }

    private void startSlide() {
        int room = room();
        float over = wholeWidth() - room;
        if (room <= 0 || over <= 0 || !isShown()) return;
        setEllipsize(null);
        setText(whole);
        scrollTo(0, 0);
        slide = ValueAnimator.ofFloat(0, over);
        slide.setDuration(slideMs(over));
        slide.setInterpolator(new AccelerateDecelerateInterpolator());
        slide.addUpdateListener(a -> scrollTo(Math.round((float) a.getAnimatedValue()), 0));
        slide.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (!cancelled) postDelayed(back, HOLD_MS);
            }
        });
        slide.start();
    }

    /** Fades out at the end, comes back on the shortened text at the start. */
    private void fadeBack() {
        fadeTo = getAlpha();
        animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
            showRest();
            animate().alpha(fadeTo).setDuration(FADE_MS).withEndAction(() -> fadeTo = -1).start();
        }).start();
    }

    private void showRest() {
        setEllipsize(TextUtils.TruncateAt.END);
        setText(rest);
        scrollTo(0, 0);
    }

    /** Back to the shortened text at once, nothing pending. */
    void stop() {
        removeCallbacks(start);
        removeCallbacks(back);
        if (slide != null) {
            slide.cancel();
            slide = null;
        }
        if (fadeTo >= 0) { // only its own fade: an owner's fade in (the island's name) carries on
            animate().cancel();
            setAlpha(fadeTo);
            fadeTo = -1;
        }
        if (getEllipsize() == null || getScrollX() != 0) showRest();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}

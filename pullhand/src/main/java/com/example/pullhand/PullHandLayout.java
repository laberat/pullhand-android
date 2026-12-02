package com.example.pullhand;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

/** A pull-to-refresh container for one scrollable content view. */
public final class PullHandLayout extends FrameLayout {
    public enum State { IDLE, PULLING, ARMED, REFRESHING, RELEASING }

    @FunctionalInterface public interface OnRefreshListener {
        void onRefresh(RefreshCompletion completion);
    }

    @FunctionalInterface public interface RefreshCompletion {
        /** Completes this specific refresh. Safe to call from any thread. */
        void complete();
    }

    @FunctionalInterface public interface OnStateChangedListener {
        void onStateChanged(State state);
    }

    @FunctionalInterface public interface CanScrollUpCallback {
        boolean canScrollUp(View content);
    }

    private static final int GRIP_MS = 305;
    private static final int REEL_MS = 245;
    private static final int SETTLE_MS = 320;
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final float density;
    private final int touchSlop;
    private final HandDrawing hand;
    private final PaperDrawing paper;
    private final Paint meshPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private OnRefreshListener onRefresh;
    private OnStateChangedListener onStateChanged;
    private CanScrollUpCallback canScrollUp;
    private State state = State.IDLE;
    private ValueAnimator animator;
    private Bitmap snapshot;
    private boolean reducedMotion;
    private boolean dragging;
    private int activePointer = MotionEvent.INVALID_POINTER_ID;
    private float startX;
    private float startY;
    private float topAnchor;
    private float pull;
    private float swing;
    private float grip;
    private float crease;
    private long refreshId;

    public PullHandLayout(Context context) {
        this(context, null);
    }

    public PullHandLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PullHandLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        topAnchor = 5 * density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        hand = new HandDrawing(density);
        paper = new PaperDrawing(density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setOnRefreshListener(OnRefreshListener listener) {
        onRefresh = listener;
    }

    public void setOnStateChangedListener(OnStateChangedListener listener) {
        onStateChanged = listener;
    }

    /** Use when the direct child wraps the actual scrolling view. */
    public void setCanScrollUpCallback(CanScrollUpCallback callback) {
        canScrollUp = callback;
    }

    public State getState() {
        return state;
    }

    /** Distance from the top of this view to the hand's origin, in pixels. */
    public void setTopAnchor(float insetPixels) {
        topAnchor = Math.max(0, insetPixels);
        invalidate();
    }

    /** Applies the palette of the content surface to the origin and fold shading. */
    public void setArtworkColors(int slotColor, int slotRimColor, boolean darkPaper) {
        hand.setColors(slotColor, slotRimColor);
        paper.setDarkPaper(darkPaper);
        invalidate();
    }

    /** Starts the same refresh as a completed gesture. Call on the UI thread. */
    public boolean refresh() {
        if (!isEnabled() || !isAttachedToWindow() || isBusy() || dragging || onRefresh == null) {
            return false;
        }
        beginRefresh();
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (isEnabled() && onRefresh != null && !isBusy()) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                    R.id.pullhand_refresh_action, getContext().getString(R.string.pullhand_refresh_action_label)));
        }
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == R.id.pullhand_refresh_action) {
            return refresh();
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (isBusy()) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                trackDown(event);
                break;
            case MotionEvent.ACTION_MOVE:
                return detectDrag(event);
            case MotionEvent.ACTION_POINTER_UP:
                changePointer(event);
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                resetTouch();
                break;
        }
        return false;
    }

    // The swipe has its own Refresh accessibility action. A tap has no container action.
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (isBusy()) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                trackDown(event);
                return activePointer != MotionEvent.INVALID_POINTER_ID;
            case MotionEvent.ACTION_MOVE:
                if (detectDrag(event)) {
                    int index = event.findPointerIndex(activePointer);
                    if (index >= 0) {
                        updateDrag(event.getY(index));
                    }
                    return true;
                }
                return activePointer != MotionEvent.INVALID_POINTER_ID;
            case MotionEvent.ACTION_POINTER_UP:
                changePointer(event);
                return true;
            case MotionEvent.ACTION_UP:
                int index = event.findPointerIndex(activePointer);
                if (dragging && index >= 0) {
                    updateDrag(event.getY(index));
                }
                boolean commit = dragging && state == State.ARMED;
                resetTouch();
                if (commit && onRefresh != null && isEnabled()) {
                    beginRefresh();
                } else if (state != State.IDLE) {
                    cancelPull();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                resetTouch();
                if (state != State.IDLE) {
                    cancelPull();
                }
                return true;
            default:
                return true;
        }
    }

    private void trackDown(MotionEvent event) {
        resetTouch();
        View content = getChildAt(0);
        if (!isEnabled() || onRefresh == null || content == null) {
            return;
        }
        boolean contentCanScroll = canScrollUp == null
                ? content.canScrollVertically(-1) : canScrollUp.canScrollUp(content);
        if (!contentCanScroll) {
            activePointer = event.getPointerId(0);
            startX = event.getX();
            startY = event.getY();
        }
    }

    private boolean detectDrag(MotionEvent event) {
        int index = event.findPointerIndex(activePointer);
        if (index < 0 || dragging) {
            return dragging;
        }
        float dx = event.getX(index) - startX;
        float dy = event.getY(index) - startY;
        if ((Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) || dy < -touchSlop) {
            resetTouch();
            return false;
        }
        if (dy > touchSlop && dy > Math.abs(dx)) {
            dragging = true;
            reducedMotion = !ValueAnimator.areAnimatorsEnabled();
            startY += touchSlop;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            updateDrag(event.getY(index));
        }
        return dragging;
    }

    private void changePointer(MotionEvent event) {
        int released = event.getActionIndex();
        if (event.getPointerId(released) != activePointer) {
            return;
        }
        int replacement = released == 0 ? 1 : 0;
        if (replacement >= event.getPointerCount()) {
            return;
        }
        startY += event.getY(replacement) - event.getY(released);
        startX += event.getX(replacement) - event.getX(released);
        activePointer = event.getPointerId(replacement);
    }

    private void resetTouch() {
        activePointer = MotionEvent.INVALID_POINTER_ID;
        dragging = false;
    }

    private void updateDrag(float y) {
        float distance = Math.max(0, y - startY) / density;
        pull = restPull() * (1f - (float) Math.exp(-distance / 102f)) * 1.20f;
        boolean armed = pull >= restPull() * 0.75f;
        if (armed && state != State.ARMED) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        changeState(armed ? State.ARMED : State.PULLING);
        invalidate();
    }

    private void beginRefresh() {
        reducedMotion = !ValueAnimator.areAnimatorsEnabled();
        changeState(State.REFRESHING);
        long id = ++refreshId;
        float startPull = pull;
        if (reducedMotion) {
            pull = 0;
            invalidate();
        } else {
            animate(1400, ValueAnimator.INFINITE, elapsed -> {
                pull = lerp(startPull, restPull(), easeOut(animationTime() / 210f));
                swing = (float) Math.sin(elapsed / 1400f * 2 * Math.PI)
                        * smooth(animationTime() / 320f);
            }, null);
        }
        OnRefreshListener listener = onRefresh;
        if (listener == null) {
            finishRefresh(id);
            return;
        }
        listener.onRefresh(() -> {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                finishRefresh(id);
            } else {
                mainHandler.post(() -> finishRefresh(id));
            }
        });
    }

    private void finishRefresh(long id) {
        if (state != State.REFRESHING || id != refreshId) {
            return;
        }
        stopAnimator();
        if (reducedMotion || !ValueAnimator.areAnimatorsEnabled() || !isShown()) {
            resetVisuals();
            return;
        }

        changeState(State.RELEASING);
        float startPull = pull;
        float startSwing = swing;
        animate(GRIP_MS + REEL_MS + SETTLE_MS, 0, elapsed -> {
            tensedPose(elapsed, startPull, startSwing);
            if (crease > 0.005f && snapshot == null) {
                capturePaper();
            }
        }, this::resetVisuals);
    }

    private void tensedPose(float elapsed, float startPull, float startSwing) {
        if (elapsed < GRIP_MS) {
            float turn = smooth(elapsed / 135f);
            pull = lerp(startPull, restPull(), turn);
            swing = startSwing * (1f - turn);
            grip = smooth((elapsed - 25f) / 155f);
            crease = 0.20f * smooth((elapsed - 125f) / 150f);
        } else if (elapsed < GRIP_MS + REEL_MS) {
            float reel = (elapsed - GRIP_MS) / REEL_MS;
            pull = restPull() * (1f - reel * reel * (2f - reel));
            crease = lerp(0.20f, 1f, smooth(reel));
            grip = 1f;
        } else {
            pull = 0;
            float settle = (elapsed - GRIP_MS - REEL_MS) / SETTLE_MS;
            crease = (1f - easeOut(settle)) * (1f - 0.15f * settle);
        }
    }

    private void cancelPull() {
        if (reducedMotion || !ValueAnimator.areAnimatorsEnabled()) {
            resetVisuals();
            return;
        }
        changeState(State.RELEASING);
        float startPull = pull;
        animate(240, 0, elapsed -> pull = startPull * (1f - easeOut(elapsed / 240f)),
                this::resetVisuals);
    }

    private boolean isBusy() {
        return state == State.REFRESHING || state == State.RELEASING;
    }

    private void changeState(State next) {
        if (state != next) {
            state = next;
            if (onStateChanged != null) {
                onStateChanged.onStateChanged(next);
            }
        }
    }

    private interface Frame {
        void update(float elapsed);
    }

    private void animate(int duration, int repeat, Frame frame, Runnable completion) {
        stopAnimator();
        ValueAnimator running = ValueAnimator.ofFloat(0, duration);
        animator = running;
        running.setInterpolator(LINEAR);
        running.setDuration(duration);
        running.setRepeatCount(repeat);
        running.addUpdateListener(value -> {
            frame.update((float) value.getAnimatedValue());
            invalidate();
        });
        running.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (animator == animation) {
                    animator = null;
                    if (completion != null) {
                        completion.run();
                    }
                }
            }
        });
        running.start();
    }

    private float animationTime() {
        return animator == null ? 0f : animator.getCurrentPlayTime();
    }

    private void stopAnimator() {
        ValueAnimator previous = animator;
        animator = null;
        if (previous != null) {
            previous.cancel();
        }
    }

    private void resetVisuals() {
        stopAnimator();
        pull = 0;
        grip = 0;
        swing = 0;
        crease = 0;
        snapshot = null;
        changeState(State.IDLE);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        ++refreshId;
        resetTouch();
        resetVisuals();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        snapshot = null;
    }

    private void capturePaper() {
        View content = getChildAt(0);
        if (content == null || content.getWidth() == 0 || content.getHeight() == 0) {
            return;
        }
        int height = Math.min(content.getHeight(), Math.round(density * 280));
        snapshot = Bitmap.createBitmap(content.getWidth(), height, Bitmap.Config.ARGB_8888);
        snapshot.eraseColor(Color.TRANSPARENT);
        content.draw(new Canvas(snapshot));
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        View content = getChildAt(0);
        if (content == null) {
            super.dispatchDraw(canvas);
            return;
        }
        float center = getWidth() / 2f;
        boolean drawFold = snapshot != null && crease > 0.005f;
        int layer = canvas.save();
        canvas.translate(0, pull);
        if (drawFold) {
            canvas.clipRect(0, content.getTop() + snapshot.getHeight(), getWidth(), getHeight());
        }
        super.dispatchDraw(canvas);
        canvas.restoreToCount(layer);

        if (drawFold) {
            layer = canvas.save();
            canvas.translate(content.getLeft(), content.getTop() + pull);
            paper.draw(canvas, snapshot, meshPaint, center - content.getLeft(),
                    topAnchor + 5 * density - content.getTop(), pull, crease);
            canvas.restoreToCount(layer);
        }
        hand.draw(canvas, center, topAnchor, pull, swing, grip);
    }

    private float restPull() {
        return Math.min(154 * density, Math.max(85 * density, getHeight() * 0.31f));
    }

    static float lerp(float start, float end, float t) {
        return start + (end - start) * t;
    }

    static float clamp(float t) {
        return Math.max(0, Math.min(1, t));
    }

    static float smooth(float t) {
        t = clamp(t);
        return t * t * (3f - 2f * t);
    }

    private static float easeOut(float t) {
        float left = 1f - clamp(t);
        return 1f - left * left * left;
    }
}

package com.example.pullhand;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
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

    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final float density;
    private final int touchSlop;
    private final PullHandScene scene;

    private OnRefreshListener onRefresh;
    private OnStateChangedListener onStateChanged;
    private CanScrollUpCallback canScrollUp;
    private State state = State.IDLE;
    private ValueAnimator animator;
    private boolean reducedMotion;
    private boolean dragging;
    private int activePointer = MotionEvent.INVALID_POINTER_ID;
    private float startX;
    private float startY;
    private float topAnchor;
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
        scene = new PullHandScene(getResources(), density);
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
        scene.colors(slotColor, slotRimColor, darkPaper);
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
        boolean armed = scene.drag(y - startY, scene.restPull(getHeight()));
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
        float startPull = scene.pull;
        if (reducedMotion) {
            scene.pull = 0;
            invalidate();
        } else {
            animate(HandSearch.DURATION, ValueAnimator.INFINITE, elapsed -> {
                scene.search(animationTime(), elapsed, startPull, scene.restPull(getHeight()));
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
        scene.beginRelease();
        View content = getChildAt(0);
        if (content != null) {
            scene.capture(content.getWidth(), scene.captureHeight(content.getHeight()),
                    getWidth() / 2f - content.getLeft(), topAnchor, content.getTop(),
                    scene.restPull(getHeight()), content::draw);
        }
        animate(PullHandScene.RELEASE_MS, 0,
                elapsed -> scene.release(elapsed, scene.restPull(getHeight())), this::resetVisuals);
    }

    private void cancelPull() {
        if (reducedMotion || !ValueAnimator.areAnimatorsEnabled()) {
            resetVisuals();
            return;
        }
        changeState(State.RELEASING);
        float startPull = scene.pull;
        animate(PullHandScene.CANCEL_MS, 0, elapsed -> scene.cancel(elapsed, startPull),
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
        scene.reset();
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
        scene.discardSnapshot();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        View content = getChildAt(0);
        if (content == null) {
            super.dispatchDraw(canvas);
            return;
        }
        scene.draw(canvas, getWidth(), getHeight(), content.getLeft(), content.getTop(),
                topAnchor, super::dispatchDraw);
    }
}

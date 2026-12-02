package com.example.pullhand;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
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

    private static final int GRIP_MS = 280;
    private static final int REEL_MS = 270;
    private static final int SETTLE_MS = 420;
    private static final LinearInterpolator LINEAR = new LinearInterpolator();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final float density;
    private final int touchSlop;
    private final HandDrawing hand;
    private final HandSearch search = new HandSearch();
    private final PaperDrawing paper;
    private final Paint meshPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private OnRefreshListener onRefresh;
    private OnStateChangedListener onStateChanged;
    private CanScrollUpCallback canScrollUp;
    private State state = State.IDLE;
    private ValueAnimator animator;
    private Bitmap snapshot;
    private int snapshotPadding;
    private boolean reducedMotion;
    private boolean dragging;
    private int activePointer = MotionEvent.INVALID_POINTER_ID;
    private float startX;
    private float startY;
    private float topAnchor;
    private float pull;
    private float swing;
    private float elbow;
    private float wristFlex;
    private float handDip;
    private float grip;
    private float gripLift;
    private float nearTension;
    private float farTension;
    private float clothLag;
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
        paper = new PaperDrawing(getResources(), density);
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
            animate(HandSearch.DURATION, ValueAnimator.INFINITE, elapsed -> {
                float time = animationTime();
                float entrance = smooth(time / 215f);
                search.sample(elapsed);
                pull = lerp(startPull, restPull(), easeOut(time / 260f));
                swing = search.sway * entrance;
                elbow = search.elbow * entrance;
                wristFlex = search.flex * entrance;
                handDip = search.dip * entrance;
                grip = search.curl * entrance;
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
        float startElbow = elbow;
        float startWrist = wristFlex;
        float startDip = handDip;
        float startGrip = grip;
        capturePaper();
        animate(GRIP_MS + REEL_MS + SETTLE_MS, 0, elapsed -> {
            if (elapsed < GRIP_MS) {
                float turn = smooth(elapsed / 154f);
                float fingers = smooth((elapsed - 26f) / 157f);
                pull = lerp(startPull, restPull(), turn);
                swing = startSwing * (1f - turn);
                elbow = startElbow * (1f - smooth(elapsed / 206f));
                wristFlex = lerp(startWrist, -7, turn);
                handDip = startDip * (1 - turn) + 2.8f * fingers * (1 - smooth((elapsed - 138) / 142f));
                grip = lerp(startGrip, 1, fingers);
            }
            drawClothPose(elapsed);
        }, this::resetVisuals);
    }

    private void drawClothPose(float elapsed) {
        if (elapsed < GRIP_MS) {
            nearTension = .47f * smooth((elapsed - 101f) / 175f);
            farTension = .16f * smooth((elapsed - 146f) / 134f);
            gripLift = 9 * density * smooth((elapsed - 120f) / 160f);
            return;
        }
        if (elapsed < GRIP_MS + REEL_MS) {
            float reel = (elapsed - GRIP_MS) / REEL_MS;
            float travel = reel * reel * (3 - 2 * reel);
            pull = restPull() * (1 - travel);
            grip = 1;
            handDip = 0;
            swing = .16f * (float) Math.sin(reel * Math.PI);
            elbow = 0;
            wristFlex = lerp(-7, 6, smooth(reel));
            nearTension = lerp(.47f, 1, smooth(reel * 1.75f));
            farTension = lerp(.16f, 1, smooth((reel - .06f) / .83f));
            gripLift = density * lerp(9, 34, smooth(reel * 1.23f));
            clothLag = 58f * reel * (1 - reel);
            return;
        }
        float settle = clamp((elapsed - GRIP_MS - REEL_MS) / SETTLE_MS);
        pull = 0;
        gripLift = 34 * density * (1 - easeOut(settle));
        nearTension = 1 - easeOut(settle / .76f);
        farTension = (1 - settle) * (1 - settle);
        clothLag = (float) Math.sin(settle * 2 * Math.PI) * 4f * (1 - settle) * (1 - settle);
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
        elbow = 0;
        wristFlex = 0;
        handDip = 0;
        gripLift = 0;
        nearTension = 0;
        farTension = 0;
        clothLag = 0;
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
        int width = content.getWidth();
        int height = Math.min(content.getHeight(), Math.round(density * 292));
        snapshotPadding = Math.round(Math.max(pull, restPull()) + 18 * density);
        snapshot = Bitmap.createBitmap(width, snapshotPadding + height, Bitmap.Config.ARGB_8888);
        Canvas texture = new Canvas(snapshot);
        texture.save();
        texture.translate(0, snapshotPadding);
        content.draw(texture);
        texture.restore();

        // Extend the top edge of the page into the exposed area above the grip.
        int[] firstRow = new int[width];
        snapshot.getPixels(firstRow, 0, width, 0, snapshotPadding, width, 1);
        Bitmap extendedEdge = Bitmap.createBitmap(firstRow, width, 1, Bitmap.Config.ARGB_8888);
        texture.drawBitmap(extendedEdge, null, new Rect(0, 0, width, snapshotPadding), null);
        float gripOffset = Math.max(1 - snapshotPadding / density,
                Math.min(height / density - 1, (topAnchor - content.getTop()) / density - 3.5f));
        paper.prepare(width, snapshot.getHeight(), snapshotPadding, getWidth() / 2f - content.getLeft(),
                gripOffset);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        View content = getChildAt(0);
        if (content == null) {
            super.dispatchDraw(canvas);
            return;
        }
        float center = getWidth() / 2f;
        boolean drawFold = snapshot != null && Math.max(nearTension, farTension) > .005f;
        int layer = canvas.save();
        canvas.translate(0, pull);
        if (drawFold) {
            float join = content.getTop() + snapshot.getHeight() - snapshotPadding - 2 * density;
            canvas.clipRect(0, join, getWidth(), getHeight());
        }
        super.dispatchDraw(canvas);
        canvas.restoreToCount(layer);

        float exposed = pull + handDip * density - gripLift;
        float wristX = hand.wristOffset(exposed, swing);
        if (drawFold) {
            layer = canvas.save();
            canvas.clipRect(0, Math.max(0, topAnchor - 2 * density), getWidth(), getHeight());
            canvas.translate(content.getLeft(), content.getTop() + pull);
            float upperGap = Math.max(0, content.getTop() - topAnchor + 2 * density);
            paper.draw(canvas, snapshot, meshPaint, pull, upperGap, gripLift,
                    nearTension, farTension, clothLag, wristX);
            canvas.restoreToCount(layer);
        }
        hand.draw(canvas, center, topAnchor, exposed,
                wristX, elbow, wristFlex, grip);
    }

    private float restPull() {
        return Math.min(134 * density, Math.max(78 * density, getHeight() * 0.30f));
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

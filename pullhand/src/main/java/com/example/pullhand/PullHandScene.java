package com.example.pullhand;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/** Shared material, poses and timing. Hosts own input, frame scheduling and lifecycle. */
final class PullHandScene {
    interface Painter { void draw(Canvas canvas); }

    static final int GRIP_MS = 340;
    static final int REEL_MS = 270;
    static final int SETTLE_MS = 420;
    static final int RELEASE_MS = GRIP_MS + REEL_MS + SETTLE_MS;
    static final int CANCEL_MS = 240;
    private final float density;
    private final HandDrawing hand;
    private final PaperDrawing paper;
    private final HandSearch search = new HandSearch();
    private final Paint meshPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap snapshot;
    private int snapshotPadding;
    float pull;
    private float swing;
    private float elbow;
    private float wristFlex;
    private float handDip;
    private float grip;
    private float thumb;
    private float gripLift;
    private float nearTension;
    private float farTension;
    private float clothLag;

    private float startPull, startSwing, startElbow, startWrist, startDip, startGrip, startThumb;

    PullHandScene(Resources resources, float density) {
        this.density = density;
        hand = new HandDrawing(density);
        paper = new PaperDrawing(resources, density);
    }

    void colors(int slot, int rim, boolean dark) {
        hand.setColors(slot, rim);
        paper.setDarkPaper(dark);
    }

    float restPull(int height) {
        return Math.min(111 * density, Math.max(75 * density, height * .30f));
    }

    boolean drag(float distancePx, float rest) {
        float distance = Math.max(0, distancePx) / density;
        pull = rest * (1f - (float) Math.exp(-distance / 102f)) * 1.20f;
        return pull >= rest * .75f;
    }

    void search(float time, float searchTime, float startPull, float rest) {
        float entrance = smooth(time / 215f);
        search.sample(searchTime);
        pull = lerp(startPull, rest, easeOut(time / 260f));
        swing = search.sway * entrance;
        elbow = search.elbow * entrance;
        wristFlex = search.flex * entrance;
        handDip = search.dip * entrance;
        grip = search.curl * entrance;
        thumb = search.thumb * entrance;
    }

    void beginRelease() {
        startPull = pull;
        startSwing = swing;
        startElbow = elbow;
        startWrist = wristFlex;
        startDip = handDip;
        startGrip = grip;
        startThumb = thumb;
    }

    void release(float elapsed, float rest) {
        if (elapsed < GRIP_MS) {
            float turn = smooth((elapsed - 18f) / 109f);
            float reach = smooth(elapsed / 82f);
            float close = smooth((elapsed - 96f) / 142f);
            float lock = smooth((elapsed - 149f) / 118f);
            pull = lerp(startPull, rest, turn);
            swing = startSwing * (1f - turn);
            elbow = startElbow * (1f - smooth(elapsed / 165f));
            wristFlex = lerp(startWrist, -7, turn);
            float lift = 9f * smooth(Math.abs(startSwing) / .68f)
                    * smooth(elapsed / 44f) * (1 - smooth((elapsed - 74f) / 74f));
            handDip = startDip * (1 - smooth(elapsed / 75f)) - lift
                    + 2.6f * close * (1 - smooth((elapsed - 270f) / 70f));
            // Leave the exploratory pose, open the hand, then close it once.
            grip = lerp(lerp(startGrip, .03f, reach), 1, close);
            thumb = lerp(lerp(startThumb, .36f, reach), 1, lock);
        }
        drawClothPose(elapsed, rest);
    }

    private void drawClothPose(float elapsed, float rest) {
        if (elapsed < GRIP_MS) {
            nearTension = .47f * smooth((elapsed - 249f) / (GRIP_MS - 249f));
            farTension = .16f * smooth((elapsed - 273f) / (GRIP_MS - 273f));
            gripLift = 9 * density * smooth((elapsed - 267f) / (GRIP_MS - 267f));
            return;
        }
        if (elapsed < GRIP_MS + REEL_MS) {
            float reel = (elapsed - GRIP_MS) / REEL_MS;
            float travel = reel * reel * (3 - 2 * reel);
            pull = rest * (1 - travel);
            grip = 1;
            thumb = 1;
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

    void cancel(float time, float start) {
        pull = start * (1 - easeOut(time / CANCEL_MS));
    }

    void reset() {
        pull = 0;
        grip = 0;
        thumb = 0;
        swing = 0;
        elbow = 0;
        wristFlex = 0;
        handDip = 0;
        gripLift = 0;
        nearTension = 0;
        farTension = 0;
        clothLag = 0;
        snapshot = null;
    }

    void discardSnapshot() { snapshot = null; }

    int captureHeight(int height) { return Math.min(height, Math.round(density * 292)); }

    void capture(int width, int height, float center, float anchor, float contentTop, float rest, Painter painter) {
        snapshot = null;
        if (width <= 0 || height <= 0) return;
        snapshotPadding = Math.round(Math.max(pull, rest) + 18 * density);
        Bitmap page = Bitmap.createBitmap(width, snapshotPadding + height, Bitmap.Config.ARGB_8888);
        Canvas texture = new Canvas(page);
        texture.save();
        texture.translate(0, snapshotPadding);
        try {
            painter.draw(texture);
        } catch (IllegalArgumentException | IllegalStateException unsupportedSoftwareDraw) {
            // A hardware bitmap or RenderNode may be drawable only on the live canvas.
            // Keep that content live throughout release instead of publishing a partial mesh.
            return;
        } finally {
            texture.restore();
        }

        // Extend the top edge of the page into the exposed area above the grip.
        int[] firstRow = new int[width];
        page.getPixels(firstRow, 0, width, 0, snapshotPadding, width, 1);
        Bitmap extendedEdge = Bitmap.createBitmap(firstRow, width, 1, Bitmap.Config.ARGB_8888);
        texture.drawBitmap(extendedEdge, null, new Rect(0, 0, width, snapshotPadding), null);
        float gripOffset = Math.max(1 - snapshotPadding / density,
                Math.min(height / density - 1, (anchor - contentTop) / density - 3.5f));
        paper.prepare(width, page.getHeight(), snapshotPadding, center, gripOffset);
        snapshot = page;
    }

    void draw(Canvas canvas, int width, int height, float contentLeft, float contentTop, float anchor, Painter content) {
        float center = width / 2f;
        boolean drawFold = snapshot != null && Math.max(nearTension, farTension) > .005f;
        int layer = canvas.save();
        canvas.translate(0, pull);
        if (drawFold) {
            float join = contentTop + snapshot.getHeight() - snapshotPadding - 2 * density;
            canvas.clipRect(0, join, width, height);
        }
        content.draw(canvas);
        canvas.restoreToCount(layer);

        float exposed = pull + handDip * density - gripLift;
        float wristX = hand.wristOffset(pull, swing);
        if (drawFold) {
            layer = canvas.save();
            canvas.clipRect(0, Math.max(0, anchor - 2 * density), width, height);
            canvas.translate(contentLeft, contentTop + pull);
            float upperGap = Math.max(0, contentTop - anchor + 2 * density);
            paper.draw(canvas, snapshot, meshPaint, pull, upperGap, gripLift,
                    nearTension, farTension, clothLag, wristX);
            canvas.restoreToCount(layer);
        }
        hand.draw(canvas, center, anchor, exposed,
                wristX, elbow, wristFlex, grip, thumb, smooth((handDip + 1) / 8));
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

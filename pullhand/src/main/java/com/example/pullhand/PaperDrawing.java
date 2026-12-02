package com.example.pullhand;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/** Projects the captured page and its high-resolution cloth lighting through the same surface. */
final class PaperDrawing {
    // Height texels are 1 dp apart. Lighting has four samples per dp on each axis.
    private static final float MATERIAL_TOP = -36;
    private static final int COVERAGE = 384;
    private static final int DEPTH = 248;
    private final float density;
    private final Bitmap light;
    private final int[] heights = new int[COVERAGE * DEPTH];
    private final Paint lightPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Surface page = new Surface(84, 88, false);
    private final Surface folds = new Surface(80, 58, true);
    private float center;
    private int width;
    private int height;
    private int padding;
    private float gripY;
    private boolean darkPaper;

    PaperDrawing(Resources resources, float density) {
        this.density = density;
        light = BitmapFactory.decodeResource(resources, R.drawable.pullhand_cloth_light);
        Bitmap elevation = BitmapFactory.decodeResource(resources, R.drawable.pullhand_cloth_height);
        elevation.getPixels(heights, 0, COVERAGE, 0, 0, COVERAGE, DEPTH);
        elevation.recycle();
    }

    void setDarkPaper(boolean darkPaper) {
        this.darkPaper = darkPaper;
    }

    void prepare(int width, int height, int padding, float center, float gripOffset) {
        if (this.width == width && this.height == height && this.padding == padding
                && this.center == center && gripY == gripOffset) {
            return;
        }
        this.width = width;
        this.height = height;
        this.padding = padding;
        this.center = center;
        gripY = gripOffset;
        page.prepare(-center / density, -padding / density - gripY, width / density, height / density);
        folds.prepare(-COVERAGE / 2f, MATERIAL_TOP, COVERAGE, DEPTH);
    }

    void draw(Canvas canvas, Bitmap bitmap, Paint texturePaint, float pull, float upperGap,
              float lift, float nearTension, float farTension, float lag, float wristX) {
        float gap = Math.max(0, pull + upperGap + gripY * density);
        float liftDp = Math.min(lift, gap) / density;
        float gapScale = gap / Math.max(1f, padding + gripY * density);
        page.project(gapScale, liftDp, nearTension, farTension, lag, wristX);
        folds.project(gapScale, liftDp, nearTension, farTension, lag, wristX);
        canvas.drawBitmapMesh(bitmap, page.columns, page.rows, page.vertices, 0, null, 0, texturePaint);
        lightPaint.setAlpha(darkPaper ? 196 : 255);
        canvas.drawBitmapMesh(light, folds.columns, folds.rows, folds.vertices, 0, folds.opacity, 0, lightPaint);
    }

    private float sampleHeight(float dx, float dy) {
        float x = dx + COVERAGE / 2f - .5f;
        float y = dy - MATERIAL_TOP - .5f;
        if (x < 0 || x >= COVERAGE - 1 || y < 0 || y >= DEPTH - 1) return 0;
        int col = (int) x;
        int row = (int) y;
        int i = row * COVERAGE + col;
        float upper = PullHandLayout.lerp(heights[i] & 255, heights[i + 1] & 255, x - col);
        float lower = PullHandLayout.lerp(heights[i + COVERAGE] & 255,
                heights[i + COVERAGE + 1] & 255, x - col);
        return PullHandLayout.lerp(upper, lower, y - row) * (40 / 255f) - 8;
    }

    private final class Surface {
        final int columns;
        final int rows;
        final float[] vertices;
        final int[] opacity;
        final float[] x, y, gather, slack, relief, local, upperWeight, edge;

        Surface(int columns, int rows, boolean lit) {
            this.columns = columns;
            this.rows = rows;
            int n = (columns + 1) * (rows + 1);
            vertices = new float[n * 2];
            opacity = lit ? new int[n] : null;
            x = new float[n];
            y = new float[n];
            gather = new float[n];
            slack = new float[n];
            relief = new float[n];
            local = new float[n];
            upperWeight = new float[n];
            edge = new float[n];
        }

        void prepare(float left, float top, float spanX, float spanY) {
            for (int row = 0; row <= rows; row++) {
                for (int col = 0; col <= columns; col++) {
                    int i = row * (columns + 1) + col;
                    float dx = left + spanX * col / columns;
                    float dy = top + spanY * row / rows;
                    x[i] = dx;
                    y[i] = dy;
                    float px = center + dx * density;
                    float contentDepth = (height - padding) / density - gripY;
                    float fade = PullHandLayout.smooth(Math.min(px, width - px) / (25 * density))
                            * PullHandLayout.smooth((contentDepth - dy) / 62);
                    // Below the pinch the material can trail. Above it the blank
                    // hem must fit monotonically between the slot and the pinch.
                    float below = Math.max(0, dy);
                    float upper = PullHandLayout.clamp(1 + dy / Math.max(1f, padding / density + gripY));
                    float radius = (float) Math.hypot(dx, below * .85f);
                    gather[i] = (float) Math.exp(-dx * dx / 3200f - below * below / 4200f)
                            * fade * upper;
                    local[i] = 1 - PullHandLayout.smooth((radius - 9) / 85);
                    slack[i] = dy > 0 ? (1 - local[i]) * fade
                            * PullHandLayout.smooth(dy / 26) * (1 - PullHandLayout.smooth((radius - 55) / 145)) : 0;
                    relief[i] = sampleHeight(dx, dy) * fade * PullHandLayout.smooth(dy / 24);
                    upperWeight[i] = PullHandLayout.smooth(-dy / 11);
                    edge[i] = fade;
                }
            }
        }

        void project(float gapScale, float lift, float near, float far, float lag, float wristX) {
            for (int i = 0; i < x.length; i++) {
                float tension = PullHandLayout.lerp(far, near, local[i]);
                float pinch = gather[i];
                float dx = x[i] * (1 - .255f * tension * pinch) + wristX * pinch * near;
                float dy = y[i] < 0 ? y[i] * gapScale : y[i];
                dy += -lift * pinch + lag * slack[i] - .39f * relief[i] * tension;
                vertices[i * 2] = center + dx * density;
                vertices[i * 2 + 1] = (dy + gripY) * density;
                if (opacity != null) {
                    float visible = PullHandLayout.lerp(1, PullHandLayout.smooth((gapScale - .23f) / .52f),
                            upperWeight[i]);
                    opacity[i] = Color.argb(Math.round(255 * tension * visible * edge[i]), 255, 255, 255);
                }
            }
        }
    }
}

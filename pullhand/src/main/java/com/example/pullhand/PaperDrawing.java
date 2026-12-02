package com.example.pullhand;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/** Maps the top of the live page to a mesh and lights folds that radiate from the grip. */
final class PaperDrawing {
    private static final int COLUMNS = 72;
    private static final int ROWS = 40;
    private static final int VERTICES = (COLUMNS + 1) * (ROWS + 1);

    private final float[] coordinates = new float[VERTICES * 2];
    private final int[] tint = new int[VERTICES];
    private final float density;
    private boolean darkPaper;

    PaperDrawing(float density) {
        this.density = density;
    }

    void setDarkPaper(boolean darkPaper) {
        this.darkPaper = darkPaper;
    }

    void draw(Canvas canvas, Bitmap bitmap, Paint paint, float center, float origin,
            float pull, float tension) {
        float width = bitmap.getWidth();
        float height = bitmap.getHeight();
        float reach = Math.min(width * 0.48f, 205 * density);
        float depth = Math.min(height * 0.94f, 239 * density);
        int vertex = 0;

        for (int row = 0; row <= ROWS; row++) {
            float y = height * row / ROWS;
            float depthFade = 1f - PullHandLayout.smooth(y / depth);
            for (int col = 0; col <= COLUMNS; col++) {
                float x = width * col / COLUMNS;
                float dx = x - center;
                float edge = Math.max(reach - Math.abs(dx), 0) / reach;
                float strength = tension * depthFade * edge;
                float vertical = Math.max(0, y - origin + 12 * density);
                float angle = (float) Math.atan2(dx, vertical);
                float fan = (float) Math.sin(angle * 15f + 0.45f + y / (126 * density));
                float narrow = (float) Math.exp(-Math.pow(dx / (39 * density), 2));
                float gathering = 0.15f * strength * (0.75f + 0.25f * depthFade);
                float lift = strength * (7 + 25 * narrow + 6 * fan * (1 - narrow)) * density;
                lift = Math.min(lift, pull + y + 7 * density);

                coordinates[vertex * 2] = x - dx * gathering;
                coordinates[vertex * 2 + 1] = y - lift;
                float fold = Math.max(0, -fan);
                float compression = 0.20f * narrow * (1f - PullHandLayout.clamp(vertical / (67 * density)));
                float shade = (fold * fold * (darkPaper ? 0.42f : 0.64f) + compression) * strength;
                int light = 255 - Math.round(255 * shade);
                tint[vertex] = Color.rgb(light, light, light);
                vertex++;
            }
        }
        canvas.drawBitmapMesh(bitmap, COLUMNS, ROWS, coordinates, 0, tint, 0, paint);
    }
}

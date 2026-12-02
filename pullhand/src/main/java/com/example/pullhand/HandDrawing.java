package com.example.pullhand;

import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Shader;

/** A single silhouette from the slot to the fingertips, in every pose. */
final class HandDrawing {
    // Cubic control points run from the left wrist, over three fingertips
    // and the offset thumb, back to the right wrist. The same knots curl under.
    private static final float[] OPEN = {
            -12, 5, -14.8f, 8, -15, 13,
            -15.3f, 17, -16, 21, -13.5f, 22.4f,
            -11.3f, 23.8f, -9.3f, 22.6f, -8.8f, 19.2f,
            -8.9f, 24, -8.6f, 27.1f, -5.1f, 27.6f,
            -1.8f, 28.1f, -.8f, 25.5f, -.5f, 21.8f,
            .2f, 26.4f, 2.4f, 29, 5.6f, 28.2f,
            9.1f, 27.4f, 8.6f, 23.8f, 7.8f, 20.1f,
            7.1f, 17.2f, 7.8f, 15.3f, 9.5f, 14.1f,
            12.4f, 16.8f, 14.4f, 18.2f, 16.6f, 16.9f,
            19.5f, 15.1f, 17.6f, 12.3f, 15, 9.4f,
            12.5f, 6.4f, 11, 3.7f, 11, 0
    };
    private static final float[] HELD = {
            -12, 4, -14.3f, 7, -14.2f, 10.7f,
            -14.2f, 13.6f, -13.4f, 15.1f, -11.5f, 16.2f,
            -10.4f, 16.8f, -9.1f, 17.1f, -8.1f, 16.9f,
            -6.7f, 18.5f, -5.2f, 19.1f, -3.4f, 19.2f,
            -1.9f, 19.3f, -.8f, 19.1f, .3f, 18.7f,
            2, 19.2f, 3.8f, 18.9f, 5.3f, 18.2f,
            7.5f, 17.3f, 8.6f, 15.6f, 9.1f, 14.5f,
            10.1f, 14.5f, 11.1f, 14.1f, 11.9f, 13.5f,
            13.3f, 12.4f, 14.4f, 10.6f, 14.3f, 8.7f,
            14.3f, 7.1f, 13.4f, 5.4f, 12.3f, 3.8f,
            11.5f, 2.6f, 11, 1.4f, 11, 0
    };
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path outline = new Path();
    private final Path thumbTurn = new Path();
    private final Matrix pose = new Matrix();
    private final Matrix lightDirection = new Matrix();
    private final LinearGradient skin = new LinearGradient(-18, 0, 18, 0,
            new int[] {0xffecaaa7, 0xffffd1bd, 0xfffac4b4, 0xffeaa3a2},
            new float[] {0, .34f, .64f, 1}, Shader.TileMode.CLAMP);
    private final LinearGradient fingertips = new LinearGradient(0, 8, 0, 28.5f,
            0x00df878b, 0x55df878b, Shader.TileMode.CLAMP);
    private final Shader handColor = new ComposeShader(skin, fingertips, PorterDuff.Mode.SRC_OVER);
    private final float[] curve = new float[OPEN.length];
    private int slotColor = 0xff3b262b;
    private int rimColor = 0xffd3b2a6;

    HandDrawing(float density) {
        this.density = density;
    }

    void setColors(int slotColor, int rimColor) {
        this.slotColor = slotColor;
        this.rimColor = rimColor;
    }

    void draw(Canvas canvas, float center, float anchor, float exposed, float wristX,
              float elbow, float wristFlex, float curl) {
        int restore = canvas.save();
        canvas.translate(center, anchor);
        canvas.scale(density, density);
        float reach = exposed / density;
        if (reach > .25f) {
            int clipped = canvas.save();
            canvas.clipRect(-100, 0, 100, reach + 14);
            drawSilhouette(canvas, reach, wristX, elbow, wristFlex, curl);
            canvas.restoreToCount(clipped);
        }
        paint.setColor(rimColor);
        canvas.drawRoundRect(-29, -4, 29, 5, 4.5f, 4.5f, paint);
        paint.setColor(slotColor);
        canvas.drawRoundRect(-27.5f, -3.5f, 27.5f, 2.5f, 3, 3, paint);
        canvas.restoreToCount(restore);
    }

    float wristOffset(float exposed, float sway) {
        return sway * Math.min(44, Math.max(0, exposed / density) * .35f);
    }

    private void drawSilhouette(Canvas canvas, float reach, float wristX, float elbow,
                                float wristFlex, float curl) {
        float wristY = reach - PullHandLayout.lerp(28.4f, 19.2f, curl);
        float length = Math.max(0, wristY + 8);
        float bend = elbow * Math.min(11, length * .15f);
        float angle = (float) Math.toDegrees(Math.atan2(-(wristX * 1.6f - bend * 3),
                Math.max(36, length))) + wristFlex;
        for (int i = 0; i < curve.length; i++) {
            curve[i] = PullHandLayout.lerp(OPEN[i], HELD[i], curl);
        }
        pose.setRotate(angle);
        pose.postTranslate(wristX, wristY);
        outline.rewind();
        outline.moveTo(-12, 0);
        for (int i = 0; i < curve.length; i += 6) {
            outline.cubicTo(curve[i], curve[i + 1], curve[i + 2], curve[i + 3],
                    curve[i + 4], curve[i + 5]);
        }
        outline.transform(pose);
        float radians = (float) Math.toRadians(angle);
        float normalX = (float) Math.cos(radians);
        float normalY = (float) Math.sin(radians);
        float handle = length * .34f;
        float controlX = wristX + normalY * handle;
        float controlY = wristY - normalX * handle;
        float topY = Math.min(-8, wristY - 8);
        float upperX = wristX * .10f + bend;
        outline.cubicTo(controlX + 11 * normalX, controlY + 11 * normalY,
                upperX + 14, topY + length * .30f, 15, topY);
        outline.lineTo(-16, topY);
        outline.cubicTo(upperX - 15, topY + length * .30f,
                controlX - 12 * normalX, controlY - 12 * normalY,
                wristX - 12 * normalX, wristY - 12 * normalY);
        outline.close();

        lightDirection.setRotate((float) Math.toDegrees(Math.atan2(-wristX, Math.max(32, length))));
        lightDirection.postTranslate(wristX, wristY);
        skin.setLocalMatrix(lightDirection);
        paint.setColor(0xffffffff);
        fingertips.setLocalMatrix(pose);
        paint.setShader(handColor);
        canvas.drawPath(outline, paint);
        paint.setShader(null);

        // As the thumb rolls over, only its small inner edge becomes visible.
        float tuck = PullHandLayout.smooth((curl - .24f) / .76f);
        if (tuck > 0) {
            thumbTurn.rewind();
            thumbTurn.moveTo(12.2f, 12);
            thumbTurn.cubicTo(11.7f, 15.2f, 7.7f, 16.5f, 6.1f, 14.8f);
            thumbTurn.cubicTo(5.3f, 13.9f, 5.4f, 12.4f, 5.7f, 11.6f);
            thumbTurn.cubicTo(5.7f, 14.4f, 8.4f, 16.1f, 12.2f, 12);
            thumbTurn.close();
            thumbTurn.transform(pose);
            paint.setColor(((int) (106 * tuck) << 24) | 0x00be747c);
            canvas.drawPath(thumbTurn, paint);
        }
    }
}

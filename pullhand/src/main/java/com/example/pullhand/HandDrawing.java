package com.example.pullhand;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

final class HandDrawing {
    private static final int[] SKIN = {
            0xffa85e6f, 0xffe398a3, 0xffffc8cb, 0xfff9aeb7, 0xffc57886, 0xff9a5264
    };
    private static final float[] SKIN_STOPS = {0f, 0.16f, 0.36f, 0.60f, 0.87f, 1f};
    private static final float[] FINGER_OFFSETS = {-12.5f, -3.8f, 5.3f, 13.6f};
    private static final float[] FINGER_LENGTHS = {11f, 17f, 16f, 12.5f};
    private static final float[] FINGER_WIDTHS = {8f, 10.3f, 10.2f, 8f};

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arm = new Path();
    private final Path castShadow = new Path();
    private final RectF shape = new RectF();
    private final LinearGradient fingerLight = new LinearGradient(-0.5f, 0, 0.5f, 0,
            SKIN, SKIN_STOPS, Shader.TileMode.CLAMP);
    private final RadialGradient contactShadow = new RadialGradient(0, 0, 1f,
            new int[] {0x60603c40, 0x26603c40, Color.TRANSPARENT}, new float[] {0f, 0.42f, 1f},
            Shader.TileMode.CLAMP);
    private int slotColor = 0xff3b262b;
    private int rimColor = 0xffd3b2a6;

    HandDrawing(float density) {
        this.density = density;
    }

    void setColors(int slotColor, int rimColor) {
        this.slotColor = slotColor;
        this.rimColor = rimColor;
    }

    void draw(Canvas canvas, float center, float anchor, float exposed, float swing, float grip) {
        int local = canvas.save();
        canvas.translate(center, anchor);
        canvas.scale(density, density);
        float reach = exposed / density;
        if (reach > 1f) {
            int reveal = canvas.save();
            canvas.clipRect(-canvas.getWidth() / density, 0, canvas.getWidth() / density,
                    canvas.getHeight() / density);
            drawHand(canvas, reach, swing, grip);
            canvas.restoreToCount(reveal);
        }
        drawSlot(canvas);
        canvas.restoreToCount(local);
    }

    private void drawHand(Canvas canvas, float reach, float swing, float grip) {
        float tipX = swing * reach * 0.32f;
        float palmY = Math.max(-8f, reach - 20f + 8f * grip);
        float turn = -swing * 22f;

        int contact = canvas.save();
        canvas.translate(tipX * 0.90f + 4f, reach + 4f);
        canvas.scale(30f + grip * 8f, 11f + grip * 3f);
        paint.setColor(Color.WHITE);
        paint.setShader(contactShadow);
        paint.setAlpha((int) (178 * PullHandLayout.smooth(reach / 58f)));
        canvas.drawCircle(0, 0, 1, paint);
        paint.setAlpha(255);
        canvas.restoreToCount(contact);

        castShadow.rewind();
        castShadow.moveTo(5, -7);
        castShadow.quadTo(tipX * 0.20f + 5, palmY * 0.52f, tipX + 6, palmY + 5);
        shadow.setColor(Color.TRANSPARENT);
        shadow.setStyle(Paint.Style.STROKE);
        shadow.setStrokeCap(Paint.Cap.ROUND);
        shadow.setStrokeWidth(32);
        shadow.setShadowLayer(9, 4, 3, 0x42582d35);
        canvas.drawPath(castShadow, shadow);

        int palm = canvas.save();
        canvas.translate(tipX, palmY);
        canvas.rotate(turn);
        for (int i = 0; i < FINGER_OFFSETS.length; i++) {
            float fingerLength = FINGER_LENGTHS[i];
            float x = FINGER_OFFSETS[i] * (1f - 0.09f * grip);
            float end = 6f + fingerLength * (1f - 0.68f * grip);
            drawDigit(canvas, x, 7f, FINGER_WIDTHS[i], end, (i - 1.5f) * 7f);
        }
        drawDigit(canvas, 14.5f - 3f * grip, 0f + 4f * grip, 9, 12, -49f + 16f * grip);
        canvas.restoreToCount(palm);

        // A single silhouette runs from the sleeve opening through the wrist to the palm.
        float angle = (float) Math.toRadians(turn);
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        float rightPalm = tipX + 19 * cos;
        float rightPalmY = palmY + 19 * sin;
        float leftPalm = tipX - 19 * cos;
        float leftPalmY = palmY - 19 * sin;
        float heelY = palmY + 10f + grip * 2f;

        arm.rewind();
        arm.moveTo(-23, -9);
        arm.lineTo(23, -9);
        arm.cubicTo(21, palmY * 0.20f, tipX * 0.66f + 15, palmY * 0.69f, rightPalm, rightPalmY);
        arm.cubicTo(rightPalm + 2, rightPalmY + 9, tipX + 9 * cos, heelY + 4, tipX, heelY + 4);
        arm.cubicTo(tipX - 9 * cos, heelY + 4, leftPalm - 2, leftPalmY + 9, leftPalm, leftPalmY);
        arm.cubicTo(tipX * 0.64f - 15, palmY * 0.67f, -21, palmY * 0.22f, -23, -9);
        arm.close();
        float axisX = tipX * 0.5f;
        float axisY = palmY * 0.5f;
        paint.setShader(new LinearGradient(axisX - 22 * cos, axisY - 22 * sin,
                axisX + 22 * cos, axisY + 22 * sin, SKIN, SKIN_STOPS, Shader.TileMode.CLAMP));
        canvas.drawPath(arm, paint);

        paint.setShader(new RadialGradient(tipX - 7, palmY - 6, 23,
                new int[] {0x78ffe7e4, 0x18ffd5d9, Color.TRANSPARENT},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(arm, paint);

        paint.setShader(new LinearGradient(0, -1, 0, 26,
                new int[] {0xa0603340, 0x28632a38, Color.TRANSPARENT},
                new float[] {0f, 0.43f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(arm, paint);
        paint.setShader(null);
    }

    private void drawDigit(Canvas canvas, float x, float y, float width, float length, float rotation) {
        int digit = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(rotation);
        canvas.scale(width, length);
        shape.set(-0.5f, -0.50f, 0.5f, 1f);
        paint.setShader(fingerLight);
        canvas.drawRoundRect(shape, 0.5f, 0.34f, paint);
        canvas.restoreToCount(digit);
    }

    private void drawSlot(Canvas canvas) {
        paint.setShader(null);
        paint.setColor(rimColor);
        shape.set(-29, -4, 29, 5);
        canvas.drawRoundRect(shape, 4.5f, 4.5f, paint);
        paint.setColor(slotColor);
        shape.set(-27.5f, -3.5f, 27.5f, 2.5f);
        canvas.drawRoundRect(shape, 3f, 3f, paint);
    }
}

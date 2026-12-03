package com.example.pullhand;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Continuous forearm and palm with an articulated thumb. */
final class HandDrawing {
    private static final float PALM_WIDTH = 1.25f;
    private static final float PALM_HEIGHT = 1.22f;
    private static final float LEFT_WRIST = 12f;
    private static final float RIGHT_WRIST = 11f;
    private static final float LIGHT_X = -.66f;
    private static final float LIGHT_Y = -.75f;
    private static final float SHADOW_SCALE = .72f;

    // Cubic control points run from the left wrist, over the fingertips and back up.
    private static final float[] OPEN = {
            -12, 5, -14.8f, 8, -15, 13,
            -15.3f, 17, -16, 21, -13.5f, 22.4f,
            -11.3f, 23.8f, -9.3f, 22.6f, -8.8f, 19.2f,
            -8.9f, 24, -8.6f, 27.1f, -5.1f, 27.6f,
            -1.8f, 28.1f, -.8f, 25.5f, -.5f, 21.8f,
            .2f, 26.4f, 2.4f, 29, 5.6f, 28.2f,
            9.1f, 27.4f, 8.6f, 23.8f, 7.8f, 20.1f,
            8, 18, 10.7f, 16.4f, 11.5f, 13.5f,
            12.3f, 9.5f, 11, 4.5f, RIGHT_WRIST, 0
    };
    private static final float[] SPLAYED = {
            -12, 5, -14.6f, 8.1f, -15.7f, 13,
            -16.9f, 17.0f, -19.6f, 22.7f, -15.8f, 24,
            -12.7f, 25.1f, -10.7f, 22.2f, -9.1f, 19.4f,
            -10.8f, 26.5f, -11.3f, 30.0f, -7.1f, 30.6f,
            -3f, 31.2f, -2.4f, 26.7f, -1.1f, 21.8f,
            .5f, 27.0f, 3.9f, 31.8f, 7.4f, 30.1f,
            11.2f, 28.3f, 8.8f, 22.6f, 7.2f, 19.8f,
            8, 17.5f, 10.7f, 16.4f, 11.5f, 13.5f,
            12.3f, 9.5f, 11, 4.5f, RIGHT_WRIST, 0
    };
    private static final float[] HELD = {
            -12, 3.6f, -15.4f, 6.8f, -15, 11,
            -15.1f, 14.5f, -13.3f, 17, -11, 17.9f,
            -9.8f, 18.6f, -8.9f, 18.6f, -8, 18,
            -7.2f, 19.5f, -5.4f, 20.2f, -3.3f, 20.2f,
            -1.4f, 20.2f, -.4f, 19.8f, .4f, 19.1f,
            1.8f, 20.1f, 4, 20, 5.8f, 19.3f,
            8.4f, 18.4f, 9.3f, 16.7f, 9.6f, 15.4f,
            12.1f, 14.7f, 13.2f, 12.2f, 13.2f, 9.8f,
            13.2f, 5.6f, 11, 4, RIGHT_WRIST, 0
    };

    // The thumb has the same root in all three poses, but its pad travels around the palm.
    private static final float[] THUMB_REST = {
            12.4f, 8, 14.1f, 10.5f, 16.4f, 12.3f,
            20.5f, 15.5f, 17.6f, 18.3f, 15, 16.7f,
            12.3f, 15.5f, 10.1f, 14.9f, 9.4f, 12.9f,
            8.3f, 11, 8.8f, 8.8f, 10.6f, 7.6f
    };
    private static final float[] THUMB_REACH = {
            14.1f, 7.3f, 15.3f, 10.8f, 17.9f, 11.2f,
            22.7f, 12.3f, 21.6f, 15.9f, 18.7f, 16,
            15.6f, 16.1f, 11.3f, 15.1f, 9.4f, 13.3f,
            8, 11.6f, 8.6f, 8.5f, 10.6f, 7.6f
    };
    private static final float[] THUMB_LOCK = {
            13.9f, 8.3f, 14.3f, 12.6f, 11.1f, 16.8f,
            8.3f, 20.2f, 5.1f, 22.6f, 2.9f, 21.4f,
            -.2f, 19.9f, 4.9f, 16.7f, 6.1f, 13.4f,
            7.1f, 10.5f, 8.3f, 8.8f, 10.6f, 7.6f
    };
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path outline = new Path();
    private final Path thumb = new Path();
    private final Path caster = new Path();
    private final Matrix pose = new Matrix();
    private final Matrix lightDirection = new Matrix();
    private final Matrix spot = new Matrix();
    private final RectF shadowBounds = new RectF(-106, 0, 106, 177);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blurPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap shadow;
    private Canvas shadowCanvas;
    private final LinearGradient skin = new LinearGradient(-23, 0, 23, 0,
            new int[] {0xffb97375, 0xffd38e89, 0xffecaaa0, 0xfff4bcb0,
                    0xffe9aba2, 0xffcf8d8b, 0xffb96d74},
            new float[] {0, .13f, .32f, .47f, .67f, .88f, 1}, Shader.TileMode.CLAMP);
    private final LinearGradient fingertips = new LinearGradient(0, 8, 0, 28.5f,
            0x00bd6a66, 0x45bd6a66, Shader.TileMode.CLAMP);
    private final Shader handColor = new ComposeShader(skin, fingertips, PorterDuff.Mode.SRC_OVER);
    private final RadialGradient softLight = new RadialGradient(0, 0, 1,
            new int[] {0xafffebdb, 0x50ffe5d4, 0x00ffe5d4}, new float[] {0, .48f, 1}, Shader.TileMode.CLAMP);
    private final RadialGradient crease = new RadialGradient(0, 0, 1,
            0x745d2b30, 0x005d2b30, Shader.TileMode.CLAMP);
    private final LinearGradient thumbColor = new LinearGradient(8, 10, 8, 22,
            new int[] {0x00fbcbb9, 0x70ffd9c2, 0x909b5058},
            new float[] {0, .55f, 1}, Shader.TileMode.CLAMP);
    private final float[] curve = new float[OPEN.length];
    private int slotColor = 0xff3b262b;
    private int rimColor = 0xffd3b2a6;

    HandDrawing(float density) {
        this.density = density;
        shadowPaint.setColor(0x74554448);
        shadowPaint.setMaskFilter(new BlurMaskFilter(8.5f, BlurMaskFilter.Blur.NORMAL));
    }

    void setColors(int slotColor, int rimColor) {
        this.slotColor = slotColor;
        this.rimColor = rimColor;
    }

    void draw(Canvas canvas, float center, float anchor, float exposed, float wristX,
              float elbow, float wristFlex, float curl, float thumbMotion, float contact) {
        int restore = canvas.save();
        canvas.translate(center, anchor);
        canvas.scale(density, density);
        float reach = exposed / density;
        if (reach > .25f) {
            int clipped = canvas.save();
            canvas.clipRect(shadowBounds);
            drawSilhouette(canvas, reach, wristX, elbow, wristFlex, curl, thumbMotion, contact);
            canvas.restoreToCount(clipped);
        }
        paint.setColor(rimColor);
        canvas.drawRoundRect(-29, -4, 29, 5, 4.5f, 4.5f, paint);
        paint.setColor(slotColor);
        canvas.drawRoundRect(-27.5f, -3.5f, 27.5f, 2.5f, 3, 3, paint);
        canvas.restoreToCount(restore);
    }

    float wristOffset(float pull, float sway) {
        return sway * Math.min(39, Math.max(0, pull / density) * .35f);
    }

    private void drawSilhouette(Canvas canvas, float reach, float wristX, float elbow,
                                float wristFlex, float curl, float thumbMotion, float contact) {
        // When the thumb reaches across the sheet, the other fingertips actively
        // extend and fan out. As they curl, their spread disappears.
        float thumbOpen = 1 - Math.abs(thumbMotion - .36f) / .36f;
        float spread = PullHandScene.smooth(thumbOpen)
                * (1 - PullHandScene.smooth((curl - .08f) / .54f));
        float wristY = reach - PALM_HEIGHT * (PullHandScene.lerp(28.4f, 21.1f, curl) + 2.2f * spread);
        float length = Math.max(0, wristY + 8);
        float bend = elbow * Math.min(11, length * .15f);
        float angle = (float) Math.toDegrees(Math.atan2(-(wristX * 1.6f - bend * 3),
                Math.max(36, length))) + wristFlex;
        // The outer fingertip leads into the grasp.
        // This offset vanishes at both endpoints so the whole contour still closes cleanly.
        float stagger = 4 * curl * (1 - curl);
        for (int point = 0; point < curve.length / 2; point++) {
            float lead;
            if (point < 9) lead = .16f;
            else if (point < 15) lead = .05f;
            else lead = -.10f;
            float localCurl = curl + lead * stagger;
            int i = point * 2;
            curve[i] = PullHandScene.lerp(PullHandScene.lerp(OPEN[i], SPLAYED[i], spread), HELD[i], localCurl);
            curve[i + 1] = PullHandScene.lerp(PullHandScene.lerp(OPEN[i + 1], SPLAYED[i + 1], spread),
                    HELD[i + 1], localCurl);
        }
        pose.setScale(PALM_WIDTH, PALM_HEIGHT);
        pose.postRotate(angle);
        pose.postTranslate(wristX, wristY);
        outline.rewind();
        outline.moveTo(-LEFT_WRIST, 0);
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
        // Fill out the forearm without widening the slot or the hand at its wrist.
        // As the arm disappears, let the bulge ease away with its visible length.
        float fullness = PullHandScene.smooth(length / 48);
        float right = RIGHT_WRIST * PALM_WIDTH + 3.5f * fullness;
        float left = LEFT_WRIST * PALM_WIDTH + 3.5f * fullness;
        outline.cubicTo(controlX + right * normalX, controlY + right * normalY,
                upperX + 14 + 6f * fullness, topY + length * .30f, 15, topY);
        outline.lineTo(-16, topY);
        outline.cubicTo(upperX - 15 - 6f * fullness, topY + length * .30f,
                controlX - left * normalX, controlY - left * normalY,
                wristX - LEFT_WRIST * PALM_WIDTH * normalX, wristY - LEFT_WRIST * PALM_WIDTH * normalY);
        outline.close();
        float thumbTurn = PullHandScene.smooth((thumbMotion - .36f) / .64f);
        buildThumb(thumbMotion, thumbTurn);
        drawCastShadow(canvas, reach, Math.max(contact, curl * thumbTurn));

        float lightAngle = (float) Math.toDegrees(Math.atan2(-wristX, Math.max(32, length)));
        lightDirection.setRotate(lightAngle);
        lightDirection.postTranslate(wristX * .88f + 3.5f * LIGHT_X, wristY);
        skin.setLocalMatrix(lightDirection);
        paint.setColor(0xffffffff);
        fingertips.setLocalMatrix(pose);
        paint.setShader(handColor);
        canvas.drawPath(outline, paint);

        // A broad reflection follows the bent forearm and fades before the wrist.
        spot.setScale(11.3f, Math.max(12, length * .53f));
        spot.postRotate(lightAngle);
        spot.postTranslate(wristX * .47f + upperX * .31f + 5.8f * LIGHT_X,
                wristY - length * .44f + 4f * LIGHT_Y);
        softLight.setLocalMatrix(spot);
        paint.setShader(softLight);
        paint.setAlpha(Math.round(230 * PullHandScene.smooth(length / 40)));
        canvas.drawPath(outline, paint);
        paint.setAlpha(255);
        float palmLightX = normalX * LIGHT_X + normalY * LIGHT_Y;
        float palmLightY = -normalY * LIGHT_X + normalX * LIGHT_Y;
        drawPalmSpot(canvas, softLight, 5.6f * palmLightX, 11 + 4.7f * palmLightY, 13, 11, 135);
        drawPalmSpot(canvas, crease, -3, 20.8f, 12, 5.2f,
                Math.round(220 * PullHandScene.smooth((curl - .28f) / .72f)));
        drawThumb(canvas, thumbTurn);
        paint.setShader(null);
    }

    private void drawCastShadow(Canvas canvas, float reach, float contact) {
        // Blur one combined silhouette so neither the wrist nor the base of the thumb
        // casts a second, darker shadow. A small software mask works on older Androids.
        float reveal = PullHandScene.smooth(reach / 34);
        if (reveal <= .02f || !caster.op(outline, thumb, Path.Op.UNION)) return;
        if (shadow == null) {
            shadow = Bitmap.createBitmap(Math.round(shadowBounds.width() * SHADOW_SCALE),
                    Math.round(shadowBounds.height() * SHADOW_SCALE), Bitmap.Config.ARGB_8888);
            shadowCanvas = new Canvas(shadow);
        }
        float height = PullHandScene.lerp(11, 6, contact);
        shadow.eraseColor(0);
        int restore = shadowCanvas.save();
        shadowCanvas.scale(shadow.getWidth() / shadowBounds.width(), shadow.getHeight() / shadowBounds.height());
        shadowCanvas.translate(-shadowBounds.left - LIGHT_X * height, -LIGHT_Y * height);
        shadowCanvas.drawPath(caster, shadowPaint);
        shadowCanvas.restoreToCount(restore);
        blurPaint.setAlpha(Math.round(153 * reveal));
        canvas.drawBitmap(shadow, null, shadowBounds, blurPaint);
    }

    private void drawPalmSpot(Canvas canvas, Shader shader, float x, float y, float width,
                              float height, int alpha) {
        spot.setScale(width, height);
        spot.postTranslate(x, y);
        spot.postConcat(pose);
        shader.setLocalMatrix(spot);
        paint.setShader(shader);
        paint.setAlpha(alpha);
        canvas.drawPath(outline, paint);
        paint.setAlpha(255);
    }

    private void buildThumb(float motion, float turn) {
        float[] from = motion < .36f ? THUMB_REST : THUMB_REACH;
        float[] to = motion < .36f ? THUMB_REACH : THUMB_LOCK;
        float blend = motion < .36f ? PullHandScene.smooth(motion / .36f) : turn;
        thumb.rewind();
        thumb.moveTo(10.6f, 7.6f);
        for (int i = 0; i < from.length; i += 6) {
            thumb.cubicTo(PullHandScene.lerp(from[i], to[i], blend),
                    PullHandScene.lerp(from[i + 1], to[i + 1], blend),
                    PullHandScene.lerp(from[i + 2], to[i + 2], blend),
                    PullHandScene.lerp(from[i + 3], to[i + 3], blend),
                    PullHandScene.lerp(from[i + 4], to[i + 4], blend),
                    PullHandScene.lerp(from[i + 5], to[i + 5], blend));
        }
        thumb.close();
        thumb.transform(pose);
    }

    private void drawThumb(Canvas canvas, float turn) {
        if (turn > 0) {
            drawPalmSpot(canvas, crease, 5, 18.5f, 7.5f, 4.4f, Math.round(200 * turn));
        }
        paint.setShader(handColor);
        canvas.drawPath(thumb, paint);
        thumbColor.setLocalMatrix(pose);
        paint.setShader(thumbColor);
        paint.setAlpha(Math.round(PullHandScene.lerp(115, 245, turn)));
        canvas.drawPath(thumb, paint);
        paint.setAlpha(255);
    }
}

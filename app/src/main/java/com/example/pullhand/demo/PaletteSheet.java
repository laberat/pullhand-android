package com.example.pullhand.demo;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Artwork and swatches shown by both demo screens. */
final class PaletteSheet {
    static final Palette[] PALETTES = {
            new Palette("柿子红", "饱满的暖红", 0xffa84437, 0xffe3925e, 0xfff5c58f),
            new Palette("松针绿", "湿润的冷绿", 0xff365a4f, 0xff789376, 0xffccd4aa),
            new Palette("钴蓝", "干净的深蓝", 0xff364d90, 0xff7e92c3, 0xffbbc7e4),
            new Palette("栗壳棕", "带一点红的棕", 0xff765045, 0xffb98167, 0xffe1aa89),
            new Palette("桑葚紫", "偏冷的果实色", 0xff774c72, 0xffaf79a0, 0xffe2afc4),
            new Palette("橄榄黄", "带一点绿的黄", 0xff706025, 0xffaa964c, 0xffe1c975),
            new Palette("灰鸽蓝", "雾一样的蓝灰", 0xff515c69, 0xff869da8, 0xffc1cdd3),
            new Palette("砖粉", "柔和的砖红", 0xff8e4f58, 0xffc08088, 0xffe3abb0)
    };

    static final class Palette {
        final String name;
        final String note;
        final int base;
        final int middle;
        final int light;

        Palette(String name, String note, int base, int middle, int light) {
            this.name = name;
            this.note = note;
            this.base = base;
            this.middle = middle;
            this.light = light;
        }
    }

    static void drawArt(Canvas canvas, int width, int height, Palette palette, Paint paint) {
        float unit = Math.min(height, width * 0.67f) / 190f;
        int restore = canvas.save();
        canvas.translate(width, height * 0.50f);
        canvas.scale(unit, unit);
        canvas.rotate(-24f);
        paint.setColor(0x2853271d);
        canvas.drawRoundRect(-141, -79, -35, 70, 3, 3, paint);
        paint.setColor(palette.middle);
        canvas.drawRoundRect(-145, -86, -39, 63, 3, 3, paint);
        paint.setColor(0xfff9ede0);
        canvas.drawRect(-145, 31, -39, 61, paint);
        canvas.rotate(40f, -47, 8);
        paint.setColor(0x3053271d);
        canvas.drawRoundRect(-112, -59, 4, 93, 3, 3, paint);
        paint.setColor(palette.light);
        canvas.drawRoundRect(-117, -66, -1, 86, 3, 3, paint);
        paint.setColor(0xfffbefe2);
        canvas.drawRect(-117, 50, -1, 84, paint);
        paint.setColor(0x52614c41);
        canvas.drawRoundRect(-108, 62, -75, 63, 0.5f, 0.5f, paint);
        canvas.drawRoundRect(-108, 67, -92, 68, 0.5f, 0.5f, paint);
        canvas.restoreToCount(restore);
    }
}

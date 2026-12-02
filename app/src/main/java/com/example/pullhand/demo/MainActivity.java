package com.example.pullhand.demo;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.example.pullhand.PullHandLayout;

import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int MATCH = FrameLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = FrameLayout.LayoutParams.WRAP_CONTENT;
    private static final int DEMO_LOAD_MS = 1660;

    private static final Palette[] PALETTES = {
            new Palette("柿子红", "饱满的暖红", 0xffa84437, 0xffe3925e, 0xfff5c58f),
            new Palette("松针绿", "湿润的冷绿", 0xff365a4f, 0xff789376, 0xffccd4aa),
            new Palette("钴蓝", "干净的深蓝", 0xff364d90, 0xff7e92c3, 0xffbbc7e4),
            new Palette("栗壳棕", "带一点红的棕", 0xff765045, 0xffb98167, 0xffe1aa89),
            new Palette("桑葚紫", "偏冷的果实色", 0xff774c72, 0xffaf79a0, 0xffe2afc4),
            new Palette("橄榄黄", "带一点绿的黄", 0xff706025, 0xffaa964c, 0xffe1c975),
            new Palette("灰鸽蓝", "雾一样的蓝灰", 0xff515c69, 0xff869da8, 0xffc1cdd3),
            new Palette("砖粉", "柔和的砖红", 0xff8e4f58, 0xffc08088, 0xffe3abb0)
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PullHandLayout pullHand;
    private ScrollView scroll;
    private LinearLayout sheet;
    private LinearLayout rows;
    private FrameLayout feature;
    private TextView message;
    private Button refreshButton;
    private boolean dark;
    private boolean nextPaletteReady;
    private int paletteIndex;
    private int paper, behind, ink, muted, rule, accent, buttonFill;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            paletteIndex = savedInstanceState.getInt("paletteIndex");
        }
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        applyColors();
        configureWindow();
        buildPage();
        displayPalette();
    }

    private void applyColors() {
        paper = dark ? 0xff251f1c : 0xfff9f4eb;
        behind = dark ? 0xff231d1a : 0xfff5eee3;
        ink = dark ? 0xfff9eee3 : 0xff29201d;
        muted = dark ? 0xffd0bdb0 : 0xff6d584e;
        rule = dark ? 0xff53433a : 0xffe1d5c6;
        accent = dark ? 0xffffbfaa : 0xff923a30;
        buttonFill = dark ? 0xff4a302b : 0xfff1ddd1;
    }

    @SuppressWarnings("deprecation")
    private void configureWindow() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!dark) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
    }

    private void buildPage() {
        pullHand = new PullHandLayout(this);
        pullHand.setBackgroundColor(behind);
        pullHand.setArtworkColors(dark ? 0xff0e0b0a : 0xff4d312d,
                dark ? 0xff513935 : 0xffd5bcae, dark);

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(paper);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        pullHand.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));

        sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(24), dp(23), dp(24), dp(24));
        scroll.addView(sheet, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout titleBar = new LinearLayout(this);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        sheet.addView(titleBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView title = label("纸上色谱", 35, ink, Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(-0.035f);
        if (Build.VERSION.SDK_INT >= 28) {
            title.setAccessibilityHeading(true);
        }
        titleBar.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));

        refreshButton = new Button(this);
        refreshButton.setText("刷新");
        refreshButton.setTextSize(14);
        refreshButton.setTextColor(accent);
        refreshButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        refreshButton.setAllCaps(false);
        refreshButton.setStateListAnimator(null);
        refreshButton.setMinWidth(dp(64));
        refreshButton.setMinimumWidth(dp(64));
        refreshButton.setMinHeight(dp(48));
        refreshButton.setMinimumHeight(dp(48));
        refreshButton.setPadding(dp(16), 0, dp(16), 0);
        refreshButton.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x36ffbfaa : 0x28923a30), rounded(buttonFill, 24), null));
        refreshButton.setOnClickListener(view -> pullHand.refresh());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(WRAP, WRAP);
        buttonParams.setMarginStart(dp(12));
        titleBar.addView(refreshButton, buttonParams);

        message = label("下拉纸页，换一组配色", 14, muted, Typeface.DEFAULT);
        addToSheet(message, WRAP, 8);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        feature = new FrameLayout(this);
        feature.setMinimumHeight(dp(190));
        feature.setClipToOutline(true);
        addToSheet(feature, WRAP, 25);

        TextView section = label("色卡收藏", 20, ink, Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 28) {
            section.setAccessibilityHeading(true);
        }
        addToSheet(section, WRAP, 27);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        addToSheet(rows, WRAP, 9);

        pullHand.setOnApplyWindowInsetsListener(this::applyInsets);
        pullHand.setOnStateChangedListener(this::showState);
        pullHand.setOnRefreshListener(completion -> handler.postDelayed(() -> {
            nextPaletteReady = true;
            completion.complete();
        }, DEMO_LOAD_MS));

        setContentView(pullHand);
    }

    @SuppressWarnings("deprecation")
    private WindowInsets applyInsets(View view, WindowInsets insets) {
        int top = insets.getSystemWindowInsetTop();
        int bottom = insets.getSystemWindowInsetBottom();
        int left = insets.getSystemWindowInsetLeft();
        int right = insets.getSystemWindowInsetRight();
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets safe = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = safe.top;
            bottom = safe.bottom;
            left = safe.left;
            right = safe.right;
        }
        pullHand.setTopAnchor(top + dp(9));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) scroll.getLayoutParams();
        params.topMargin = top + dp(16);
        params.leftMargin = left;
        params.rightMargin = right;
        scroll.setLayoutParams(params);
        sheet.setPadding(dp(24), dp(23), dp(24), dp(24) + bottom);
        return insets;
    }

    private void showState(PullHandLayout.State state) {
        switch (state) {
            case IDLE:
                if (nextPaletteReady) {
                    nextPaletteReady = false;
                    paletteIndex = (paletteIndex + 1) % PALETTES.length;
                    displayPalette();
                    message.setText(getString(R.string.palette_changed, PALETTES[paletteIndex].name));
                } else {
                    message.setText("下拉纸页，换一组配色");
                }
                break;
            case PULLING:
                message.setText("继续下拉");
                break;
            case ARMED:
                message.setText("松手换色");
                break;
            case REFRESHING:
                message.setText("正在换色…");
                break;
            case RELEASING:
                message.setText(nextPaletteReady ? "正在收拢纸页…" : "下拉纸页，换一组配色");
                break;
        }
        refreshButton.setEnabled(state == PullHandLayout.State.IDLE);
        refreshButton.setAlpha(refreshButton.isEnabled() ? 1f : 0.62f);
    }

    private void displayPalette() {
        Palette palette = PALETTES[paletteIndex];
        feature.removeAllViews();
        feature.setBackground(rounded(palette.base, 16));
        feature.addView(new PaletteArt(this, palette),
                new FrameLayout.LayoutParams(MATCH, dp(190), Gravity.BOTTOM));

        LinearLayout detail = new LinearLayout(this);
        detail.setOrientation(LinearLayout.VERTICAL);
        detail.setPadding(dp(19), dp(20), dp(10), dp(20));
        detail.setGravity(Gravity.BOTTOM);
        detail.setMinimumHeight(dp(190));
        FrameLayout.LayoutParams detailParams = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        detailParams.setMarginEnd(dp(106));
        feature.addView(detail, detailParams);

        TextView featuredLabel = label("当前主色", 13, 0xfffff5eb, Typeface.DEFAULT);
        detail.addView(featuredLabel);
        TextView name = label(palette.name, 30, 0xfffff7ef, Typeface.DEFAULT_BOLD);
        name.setLetterSpacing(-0.03f);
        if (Build.VERSION.SDK_INT >= 28) {
            name.setAccessibilityHeading(true);
        }
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        nameParams.topMargin = dp(3);
        detail.addView(name, nameParams);
        TextView hex = label(hex(palette.base), 13, 0xfffff5eb, Typeface.MONOSPACE);
        LinearLayout.LayoutParams hexParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        hexParams.topMargin = dp(8);
        detail.addView(hex, hexParams);

        rows.removeAllViews();
        for (int offset = 1; offset < PALETTES.length; offset++) {
            addPaletteRow(PALETTES[(paletteIndex + offset) % PALETTES.length]);
        }
    }

    private void addPaletteRow(Palette palette) {
        View separator = new View(this);
        separator.setBackgroundColor(rule);
        rows.addView(separator, new LinearLayout.LayoutParams(MATCH, dp(1)));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(77));
        row.setPadding(0, dp(10), 0, dp(10));
        rows.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));

        View swatch = new View(this);
        swatch.setBackground(rounded(palette.base, 9));
        row.addView(swatch, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams notesParams = new LinearLayout.LayoutParams(0, WRAP, 1f);
        notesParams.setMarginStart(dp(15));
        row.addView(notes, notesParams);
        notes.addView(label(palette.name, 17, ink, Typeface.DEFAULT_BOLD));
        notes.addView(label(palette.note, 13, muted, Typeface.DEFAULT));

        TextView hex = label(hex(palette.base), 12, muted, Typeface.MONOSPACE);
        hex.setGravity(Gravity.END);
        row.addView(hex, new LinearLayout.LayoutParams(WRAP, WRAP));
    }

    private void addToSheet(View view, int height, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, height);
        params.topMargin = dp(marginDp);
        sheet.addView(view, params);
    }

    private TextView label(String title, int size, int color, Typeface typeface) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(typeface);
        return label;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String hex(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xffffff);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("paletteIndex", paletteIndex);
        super.onSaveInstanceState(outState);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static final class Palette {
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

    private static final class PaletteArt extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Palette palette;

        PaletteArt(Context context, Palette palette) {
            super(context);
            this.palette = palette;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float unit = Math.min(getHeight(), getWidth() * 0.67f) / 190f;
            int restore = canvas.save();
            canvas.translate(getWidth(), getHeight() * 0.50f);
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
}

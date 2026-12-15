package app.myteslaspeed.android;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** 共用的深色介面樣式：顏色、圓角卡片、大按鈕、設定列。 */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0E1116;
    static final int SURFACE = 0xFF181D25;
    static final int SURFACE_2 = 0xFF222934;
    static final int LINE = 0xFF2C3440;
    static final int TEXT = 0xFFF2F4F7;
    static final int MUTED = 0xFF8C97A6;
    static final int RED = 0xFFE82127;
    static final int RED_BG = 0xFF3A1417;
    static final int AMBER = 0xFFF5A623;
    static final int AMBER_BG = 0xFF3A2C10;
    static final int GREEN = 0xFF2FBF71;
    static final int GREEN_BG = 0xFF11301F;
    static final int BLUE = 0xFF4C8DFF;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** 深色背景，內容避開狀態列和導覽列（Android 15 起畫面一律延伸到螢幕邊緣）。 */
    static void setup(Activity a, View root) {
        a.getWindow().getDecorView().setBackgroundColor(BG);
        root.setBackgroundColor(BG);
        final int l = root.getPaddingLeft(), t = root.getPaddingTop(), r = root.getPaddingRight(), b = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int il, it, ir, ib;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                il = i.left; it = i.top; ir = i.right; ib = i.bottom;
            } else {
                il = insets.getSystemWindowInsetLeft(); it = insets.getSystemWindowInsetTop();
                ir = insets.getSystemWindowInsetRight(); ib = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l + il, t + it, r + ir, b + ib);
            return insets;
        });
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** 小標題，例如「提醒方式」。 */
    static TextView sectionTitle(Context c, String s) {
        TextView t = text(c, s, 13, MUTED, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(c, 4), dp(c, 20), 0, dp(c, 8));
        return t;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(c, SURFACE, 20));
        int p = dp(c, 18);
        l.setPadding(p, p, p, p);
        return l;
    }

    /** 可以點的圓角區塊（有點擊漣漪）。 */
    static void clickable(View v, int color, float radiusDp, View.OnClickListener l) {
        Context c = v.getContext();
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(c, color, radiusDp), rounded(c, 0xFFFFFFFF, radiusDp)));
        v.setOnClickListener(l);
        v.setClickable(true);
    }

    /** 大按鈕。 */
    static TextView bigButton(Context c, String label, int color, View.OnClickListener l) {
        TextView b = text(c, label, 20, TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 64));
        clickable(b, color, 18, l);
        return b;
    }

    /** 次要按鈕（深灰底）。 */
    static TextView softButton(Context c, String label, View.OnClickListener l) {
        TextView b = text(c, label, 16, TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 52));
        clickable(b, SURFACE_2, 16, l);
        return b;
    }

    /** 小標籤，例如「提醒中」。 */
    static TextView chip(Context c, String s, int fg, int bg) {
        TextView t = text(c, s, 13, fg, true);
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        t.setBackground(rounded(c, bg, 12));
        return t;
    }

    static void setChip(TextView t, String s, int fg, int bg) {
        t.setText(s);
        t.setTextColor(fg);
        t.setBackground(rounded(t.getContext(), bg, 12));
    }

    /** 設定列：標題、說明，右邊可放開關。整列都可以點。 */
    static final class Row {
        final LinearLayout view;
        final TextView title, subtitle;
        final Switch toggle;

        Row(Context c, String titleText, boolean withSwitch, View.OnClickListener l) {
            view = new LinearLayout(c);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            int p = dp(c, 16);
            view.setPadding(p, dp(c, 14), p, dp(c, 14));
            view.setMinimumHeight(dp(c, 64));
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            title = text(c, titleText, 17, TEXT, false);
            subtitle = text(c, "", 13, MUTED, false);
            subtitle.setPadding(0, dp(c, 4), 0, 0);
            subtitle.setVisibility(View.GONE);
            texts.addView(title);
            texts.addView(subtitle);
            view.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (withSwitch) {
                toggle = new Switch(c);
                toggle.setClickable(false); // 整列點擊處理
                toggle.setFocusable(false);
                toggle.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{TEXT, 0xFFB0B8C4}));
                toggle.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{GREEN, LINE}));
                view.addView(toggle);
            } else toggle = null;
            clickable(view, SURFACE, 0, l);
        }

        void setSubtitle(CharSequence s) {
            subtitle.setText(s);
            subtitle.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
        }

        void setChecked(boolean on) { if (toggle != null) toggle.setChecked(on); }
    }

    /** 把幾列包成一張圓角卡片，列和列之間有分隔線。 */
    static LinearLayout group(Context c, View... rows) {
        LinearLayout g = new LinearLayout(c);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackground(rounded(c, SURFACE, 18));
        g.setClipToOutline(true);
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) {
                View line = new View(c);
                line.setBackgroundColor(LINE);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                lp.leftMargin = dp(c, 16);
                g.addView(line, lp);
            }
            g.addView(rows[i]);
        }
        return g;
    }

    static LinearLayout.LayoutParams fullWidth(Context c, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topMarginDp);
        return lp;
    }
}

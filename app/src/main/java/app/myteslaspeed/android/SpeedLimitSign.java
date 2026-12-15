package app.myteslaspeed.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** 圓形速限標誌：白底、紅框、黑色數字，和路邊的標誌一樣。 */
final class SpeedLimitSign extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int limit;

    SpeedLimitSign(Context c) {
        super(c);
        fill.setColor(0xFFFFFFFF);
        ring.setColor(Ui.RED);
        ring.setStyle(Paint.Style.STROKE);
        number.setColor(0xFF111111);
        number.setTextAlign(Paint.Align.CENTER);
        number.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
    }

    void setLimit(int limit) {
        if (this.limit == limit) return;
        this.limit = limit;
        setContentDescription(limit > 0 ? "速限 " + limit : null);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (limit <= 0) return;
        float size = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float stroke = size * 0.11f;
        canvas.drawCircle(cx, cy, size / 2f, fill);
        ring.setStrokeWidth(stroke);
        canvas.drawCircle(cx, cy, size / 2f - stroke / 2f - size * 0.02f, ring);
        String s = String.valueOf(limit);
        number.setTextSize(size * (s.length() >= 3 ? 0.36f : 0.46f));
        Paint.FontMetrics fm = number.getFontMetrics();
        canvas.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, number);
    }
}

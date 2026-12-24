package venista.app.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Calm, static luxury surface header drawable for SAFSATA ULTRA LUXURY.
 * Eliminates the old continuous 33ms animation loop to save battery and keep the header refined.
 */
public final class GradientHeaderDrawable extends Drawable {
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF strokeRect = new RectF();
    private final float radius;
    private final float strokeWidth;

    public GradientHeaderDrawable(float radiusPx) {
        this(radiusPx, true);
    }

    public GradientHeaderDrawable(float radiusPx, boolean dark) {
        this.radius = radiusPx;
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        bgPaint.setColor(p.card);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokeWidth = 1.5f;
        strokePaint.setStrokeWidth(strokeWidth);
        strokePaint.setColor(p.stroke);
    }

    public void setPaletteColors(int fill, int stroke) {
        bgPaint.setColor(fill);
        strokePaint.setColor(stroke);
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        rect.set(getBounds());
        if (rect.width() <= 0 || rect.height() <= 0) return;

        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        float inset = strokeWidth * 0.5f;
        strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        float innerR = Math.max(0f, radius - inset);
        canvas.drawRoundRect(strokeRect, innerR, innerR, strokePaint);
    }

    @Override public void setAlpha(int alpha) {
        bgPaint.setAlpha(alpha);
        strokePaint.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter cf) {
        bgPaint.setColorFilter(cf);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}

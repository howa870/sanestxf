package venista.app.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * Refined iOS x Instagram ambient header gradient that drifts smoothly without reallocating a
 * LinearGradient every frame.
 */
public final class GradientHeaderDrawable extends Drawable implements Runnable {
    private static final int[] COLORS = {
            0xFF1C1C2E, 0xFF0A84FF, 0xFF5E5CE6, 0xFFBF5AF2, 0xFF5E5CE6, 0xFF0A84FF, 0xFF1C1C2E
    };
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private final float radius;
    private LinearGradient shader;
    private float cachedW = -1f, cachedH = -1f;
    private float phase;
    private long last;
    private boolean scheduled;

    public GradientHeaderDrawable(float radiusPx) {
        this.radius = radiusPx;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.2f);
        strokePaint.setColor(0x28FFFFFF);
    }

    @Override public void draw(Canvas canvas) {
        rect.set(getBounds());
        float w = rect.width(), h = rect.height();
        if (w <= 0 || h <= 0) return;

        if (shader == null || w != cachedW || h != cachedH) {
            cachedW = w;
            cachedH = h;
            float span = w * 1.9f;
            shader = new LinearGradient(0f, 0f, span, h, COLORS, null, Shader.TileMode.MIRROR);
            paint.setShader(shader);
        }

        long now = SystemClock.uptimeMillis();
        if (last != 0) phase += (now - last) / 9000f;
        last = now;
        if (phase > 1f) phase -= 1f;

        float dx = (float) Math.sin(phase * 2.0 * Math.PI) * (w * 0.45f);
        matrix.setTranslate(rect.left + dx, rect.top);
        shader.setLocalMatrix(matrix);

        canvas.drawRoundRect(rect, radius, radius, paint);
        canvas.drawRoundRect(rect, radius, radius, strokePaint);

        if (!scheduled) {
            scheduled = true;
            scheduleSelf(this, now + 33);
        }
    }

    @Override public void run() {
        scheduled = false;
        invalidateSelf();
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

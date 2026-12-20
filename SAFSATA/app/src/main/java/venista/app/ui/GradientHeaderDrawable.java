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
 * Refined iOS 18 x Instagram ambient header gradient with subtle diagonal glass glow and hairline
 * rim stroke. Reuses its shader without per-frame allocations.
 */
public final class GradientHeaderDrawable extends Drawable implements Runnable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private final RectF strokeRect = new RectF();
    private final float radius;
    private static final int[] HERO_GRADIENT = {
            0xFF1E1F3A, 0xFF1F3C88, 0xFF5B3FA3, 0xFF0A84FF, 0xFF1F3C88, 0xFF1E1F3A
    };

    private LinearGradient shader;
    private float cachedW = -1f, cachedH = -1f;
    private float phase;
    private long last;
    private boolean scheduled;

    public GradientHeaderDrawable(float radiusPx) {
        this.radius = radiusPx;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setColor(0x30FFFFFF);
    }

    @Override public void draw(Canvas canvas) {
        rect.set(getBounds());
        float w = rect.width(), h = rect.height();
        if (w <= 0 || h <= 0) return;

        if (shader == null || w != cachedW || h != cachedH) {
            cachedW = w;
            cachedH = h;
            float span = w * 1.95f;
            shader = new LinearGradient(0f, 0f, span, h, HERO_GRADIENT, null, Shader.TileMode.MIRROR);
            paint.setShader(shader);
            sheenPaint.setShader(new LinearGradient(rect.left, rect.top, rect.right * 0.7f, rect.top + h * 0.65f,
                    new int[]{0x2EFFFFFF, 0x0AFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        long now = SystemClock.uptimeMillis();
        if (last != 0) phase += (now - last) / 10000f;
        last = now;
        if (phase > 1f) phase -= 1f;

        float dx = (float) Math.sin(phase * 2.0 * Math.PI) * (w * 0.42f);
        matrix.setTranslate(rect.left + dx, rect.top);
        shader.setLocalMatrix(matrix);

        canvas.drawRoundRect(rect, radius, radius, paint);
        canvas.drawRoundRect(rect, radius, radius, sheenPaint);
        float inset = 0.7f;
        strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        canvas.drawRoundRect(strokeRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), strokePaint);

        if (!scheduled) {
            scheduled = true;
            scheduleSelf(this, now + 33);
        }
    }

    @Override public void run() {
        scheduled = false;
        invalidateSelf();
    }

    @Override public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        sheenPaint.setAlpha(alpha);
        strokePaint.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

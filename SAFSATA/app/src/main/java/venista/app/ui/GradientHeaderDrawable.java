package venista.app.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * The original Venista header gradient: the brand colours (purple -> pink -> gold) in a mirrored
 * linear band that drifts slowly side to side. Drawn as a Drawable so it sizes itself to the view
 * it backs and animates through the Drawable callback while that view is attached.
 */
public final class GradientHeaderDrawable extends Drawable implements Runnable {
    private static final int[] COLORS = {0xFF6D28D9, 0xFFDB2777, 0xFFF59E0B, 0xFFDB2777, 0xFF6D28D9};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private float phase;
    private long last;
    private boolean scheduled;

    public GradientHeaderDrawable(float radiusPx) {
        this.radius = radiusPx;
    }

    @Override public void draw(Canvas canvas) {
        RectF b = new RectF(getBounds());
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.uptimeMillis();
        if (last != 0) phase += (now - last) / 7000f; // ~7s per cycle: slow drift
        last = now;
        if (phase > 1f) phase -= 1f;

        float dx = (float) Math.sin(phase * 2 * Math.PI) * (w * 0.5f);
        float span = w * 1.6f;
        paint.setShader(new LinearGradient(b.left + dx, b.top, b.left + dx + span, b.bottom,
                COLORS, null, Shader.TileMode.MIRROR));
        canvas.drawRoundRect(b, radius, radius, paint);

        if (!scheduled) { scheduled = true; scheduleSelf(this, now + 16); }
    }

    @Override public void run() {
        scheduled = false;
        invalidateSelf();
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

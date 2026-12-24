package venista.app.story;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * A row of font chips that scrolls sideways. It draws only the chips that are on screen and asks
 * for their fonts in the background, so it stays smooth with any number of fonts: ten or ten
 * thousand cost the same per frame. It is a plain View on purpose (no RecyclerView, no TextViews),
 * so nothing else in the app restyles it and it needs nothing Instagram might not ship.
 */
public final class FontStrip extends View {
    public interface Listener {
        void picked(int index, File font);
    }

    private final float density;
    private final float chipW, chipH, gap, radius, pad;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final OverScroller scroller;
    private final int slop, minFling, maxFling;
    private final boolean dark;

    private List<File> fonts = Collections.emptyList();
    private int selected = -1;
    private float scroll;
    private Listener listener;

    private VelocityTracker velocity;
    private float downX, lastX;
    private boolean dragging;

    /** Re-draws once a requested font is ready. One shared instance, so requests stay cheap. */
    private final Runnable redraw = this::invalidate;

    public FontStrip(Context c, boolean dark) {
        super(c);
        this.dark = dark;
        density = c.getResources().getDisplayMetrics().density;
        chipW = 114 * density;
        chipH = 38 * density;
        gap = 7 * density;
        radius = 19 * density;
        pad = 12 * density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, 0.9f * density));
        scroller = new OverScroller(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
        text.setTextAlign(Paint.Align.CENTER);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setFonts(List<File> list) {
        fonts = list == null ? Collections.<File>emptyList() : list;
        if (selected >= fonts.size()) selected = -1;
        scroll = Math.min(scroll, maxScroll());
        invalidate();
    }

    public void setSelected(int index) {
        if (index == selected) return;
        selected = index;
        invalidate();
    }

    public int getSelected() {
        return selected;
    }

    public int preferredHeight() {
        return Math.round(chipH + 8 * density);
    }

    private float pitch() {
        return chipW + gap;
    }

    private float maxScroll() {
        float content = fonts.size() * pitch() - gap + 2 * gap;
        return Math.max(0, content - getWidth());
    }

    @Override protected void onDraw(Canvas canvas) {
        int n = fonts.size();
        if (n == 0) return;
        float top = (getHeight() - chipH) / 2f;
        int first = Math.max(0, (int) ((scroll - gap) / pitch()));
        int last = Math.min(n - 1, (int) ((scroll + getWidth()) / pitch()) + 1);
        float inset = stroke.getStrokeWidth() / 2f;
        for (int i = first; i <= last; i++) {
            float left = gap + i * pitch() - scroll;
            rect.set(left + inset, top + inset, left + chipW - inset, top + chipH - inset);
            boolean on = i == selected;
            if (on) {
                bg.setColor(dark ? 0xFFF7F7FA : 0xFF141418);
                stroke.setColor(dark ? 0x40FFFFFF : 0x33000000);
            } else {
                bg.setColor(dark ? 0xC4141418 : 0xD9F5F5F7);
                stroke.setColor(dark ? 0x2EFFFFFF : 0x22000000);
            }
            canvas.drawRoundRect(rect, radius, radius, bg);
            canvas.drawRoundRect(rect, radius, radius, stroke);
            File f = fonts.get(i);
            StoryFonts.Loaded l = StoryFonts.peek(f);
            int color = on ? (dark ? 0xFF111114 : 0xFFFFFFFF) : (dark ? 0xFFF2F2F5 : 0xFF18181C);
            if (l == null) {
                if (!StoryFonts.isBad(f)) StoryFonts.request(f, redraw);
                // placeholder until the font is open: the name, small and dim
                drawFitted(canvas, StoryFonts.label(f), Typeface.DEFAULT, (color & 0x00FFFFFF) | 0x99000000, rect, 11);
            } else {
                drawFitted(canvas, l.preview, l.typeface, color, rect, 16);
            }
        }
    }

    private void drawFitted(Canvas canvas, String s, Typeface t, int color, RectF r, int sp) {
        text.setTypeface(t);
        text.setColor(color);
        float size = sp * density;
        text.setTextSize(size);
        float w = text.measureText(s);
        float room = r.width() - 2 * pad;
        if (w > room && w > 0) text.setTextSize(Math.max(8 * density, size * room / w));
        Paint.FontMetrics fm = text.getFontMetrics();
        float y = r.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.save();
        canvas.clipRect(r);
        canvas.drawText(s, r.centerX(), y, text);
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scroller.forceFinished(true);
                downX = lastX = e.getX();
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getX() - downX) > slop) dragging = true;
                if (dragging) {
                    scrollBy(lastX - e.getX());
                    lastX = e.getX();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    velocity.computeCurrentVelocity(1000, maxFling);
                    float vx = velocity.getXVelocity();
                    if (Math.abs(vx) > minFling) {
                        scroller.fling((int) scroll, 0, (int) -vx, 0, 0, (int) maxScroll(), 0, 0);
                        postInvalidateOnAnimation();
                    }
                } else {
                    tap(e.getX(), e.getY());
                }
                recycleVelocity();
                return true;
            case MotionEvent.ACTION_CANCEL:
                recycleVelocity();
                return true;
        }
        return true;
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private void scrollBy(float dx) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll + dx));
        invalidate();
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scroll = Math.max(0, Math.min(maxScroll(), scroller.getCurrX()));
            postInvalidateOnAnimation();
        }
    }

    private void tap(float x, float y) {
        float top = (getHeight() - chipH) / 2f;
        if (y < top || y > top + chipH) return;
        float at = x + scroll - gap;
        if (at < 0) return;
        int i = (int) (at / pitch());
        if (at - i * pitch() > chipW || i >= fonts.size()) return;
        playSoundEffect(android.view.SoundEffectConstants.CLICK);
        if (listener != null) listener.picked(i, fonts.get(i));
    }
}

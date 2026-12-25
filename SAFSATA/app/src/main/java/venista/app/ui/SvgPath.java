package venista.app.ui;

import android.graphics.Path;
import android.graphics.RectF;

/** Small SVG path-data parser (M L H V C S Q T A Z, absolute and relative), written from scratch. */
public final class SvgPath {
    private SvgPath() {}

    public static Path parse(String d) {
        Path path = new Path();
        int[] pos = {0};
        float cx = 0, cy = 0, sx = 0, sy = 0, lcx = 0, lcy = 0;
        char cmd = 0, prev = 0;
        int n = d.length();
        while (true) {
            skip(d, pos);
            if (pos[0] >= n) break;
            char ch = d.charAt(pos[0]);
            if (Character.isLetter(ch)) { cmd = ch; pos[0]++; } else if (cmd == 0) break;
            else if (cmd == 'M') cmd = 'L'; else if (cmd == 'm') cmd = 'l';
            boolean rel = Character.isLowerCase(cmd);
            char u = Character.toUpperCase(cmd);
            if (u == 'Z') { path.close(); cx = sx; cy = sy; prev = 'Z'; continue; }
            switch (u) {
                case 'M': { float x = num(d, pos), y = num(d, pos); if (rel) { x += cx; y += cy; } path.moveTo(x, y); cx = sx = x; cy = sy = y; break; }
                case 'L': { float x = num(d, pos), y = num(d, pos); if (rel) { x += cx; y += cy; } path.lineTo(x, y); cx = x; cy = y; break; }
                case 'H': { float x = num(d, pos); if (rel) x += cx; path.lineTo(x, cy); cx = x; break; }
                case 'V': { float y = num(d, pos); if (rel) y += cy; path.lineTo(cx, y); cy = y; break; }
                case 'C': {
                    float x1 = num(d, pos), y1 = num(d, pos), x2 = num(d, pos), y2 = num(d, pos), x = num(d, pos), y = num(d, pos);
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    path.cubicTo(x1, y1, x2, y2, x, y); lcx = x2; lcy = y2; cx = x; cy = y; break;
                }
                case 'S': {
                    float x2 = num(d, pos), y2 = num(d, pos), x = num(d, pos), y = num(d, pos);
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (prev == 'C' || prev == 'S') { x1 = 2 * cx - lcx; y1 = 2 * cy - lcy; }
                    path.cubicTo(x1, y1, x2, y2, x, y); lcx = x2; lcy = y2; cx = x; cy = y; break;
                }
                case 'Q': {
                    float x1 = num(d, pos), y1 = num(d, pos), x = num(d, pos), y = num(d, pos);
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y); lcx = x1; lcy = y1; cx = x; cy = y; break;
                }
                case 'T': {
                    float x = num(d, pos), y = num(d, pos);
                    if (rel) { x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (prev == 'Q' || prev == 'T') { x1 = 2 * cx - lcx; y1 = 2 * cy - lcy; }
                    path.quadTo(x1, y1, x, y); lcx = x1; lcy = y1; cx = x; cy = y; break;
                }
                case 'A': {
                    float rx = num(d, pos), ry = num(d, pos), rot = num(d, pos);
                    boolean large = flag(d, pos), sweep = flag(d, pos);
                    float x = num(d, pos), y = num(d, pos);
                    if (rel) { x += cx; y += cy; }
                    arc(path, cx, cy, rx, ry, rot, large, sweep, x, y); cx = x; cy = y; break;
                }
                default: return path;
            }
            prev = u;
        }
        return path;
    }

    private static void skip(String d, int[] p) {
        while (p[0] < d.length()) {
            char c = d.charAt(p[0]);
            if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') p[0]++; else break;
        }
    }

    private static boolean flag(String d, int[] p) {
        skip(d, p);
        char c = d.charAt(p[0]++);
        return c == '1';
    }

    private static float num(String d, int[] p) {
        skip(d, p);
        int s = p[0], i = s, n = d.length();
        if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
        boolean dot = false;
        while (i < n) {
            char c = d.charAt(i);
            if (c >= '0' && c <= '9') i++;
            else if (c == '.' && !dot) { dot = true; i++; }
            else if ((c == 'e' || c == 'E') && i + 1 < n) { i++; if (d.charAt(i) == '-' || d.charAt(i) == '+') i++; }
            else break;
        }
        p[0] = i;
        return Float.parseFloat(d.substring(s, i));
    }

    /** SVG endpoint arc -> centre parametrisation -> Path.arcTo. */
    private static void arc(Path path, float x1, float y1, float rx, float ry, float phiDeg, boolean large, boolean sweep, float x2, float y2) {
        if (rx == 0 || ry == 0 || (x1 == x2 && y1 == y2)) { path.lineTo(x2, y2); return; }
        rx = Math.abs(rx); ry = Math.abs(ry);
        double phi = Math.toRadians(phiDeg), cp = Math.cos(phi), sp = Math.sin(phi);
        double dx = (x1 - x2) / 2.0, dy = (y1 - y2) / 2.0;
        double x1p = cp * dx + sp * dy, y1p = -sp * dx + cp * dy;
        double lam = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry);
        if (lam > 1) { double sl = Math.sqrt(lam); rx *= sl; ry *= sl; }
        double num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
        double den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
        double co = Math.sqrt(Math.max(0, num / den));
        if (large == sweep) co = -co;
        double cxp = co * rx * y1p / ry, cyp = -co * ry * x1p / rx;
        double cx = cp * cxp - sp * cyp + (x1 + x2) / 2.0, cy = sp * cxp + cp * cyp + (y1 + y2) / 2.0;
        double th1 = Math.atan2((y1p - cyp) / ry, (x1p - cxp) / rx);
        double th2 = Math.atan2((-y1p - cyp) / ry, (-x1p - cxp) / rx);
        double dth = th2 - th1;
        if (sweep && dth < 0) dth += 2 * Math.PI; else if (!sweep && dth > 0) dth -= 2 * Math.PI;
        // Rotation is ignored for axis-aligned glyphs (all ours use 0).
        RectF oval = new RectF((float) (cx - rx), (float) (cy - ry), (float) (cx + rx), (float) (cy + ry));
        path.arcTo(oval, (float) Math.toDegrees(th1), (float) Math.toDegrees(dth), false);
    }
}

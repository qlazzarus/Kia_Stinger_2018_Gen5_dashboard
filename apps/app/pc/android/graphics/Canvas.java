package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.util.*;
public class Canvas {
    public final Graphics2D g; private final ArrayDeque<AffineTransform> st = new ArrayDeque<AffineTransform>();
    public static final class T { public String s; public Rectangle2D r; }
    /** 그린 글자의 자리. 겹침과 넘침을 찾는 데 쓴다. */
    public final ArrayList<T> texts = new ArrayList<T>();
    public Canvas(java.awt.image.BufferedImage b) { g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE); }
    public int save() { st.push(g.getTransform()); return st.size(); } public void restore() { g.setTransform(st.pop()); }
    public void translate(float x, float y) { g.translate(x, y); } public void scale(float x, float y) { g.scale(x, y); }
    private void d(Shape s, Paint p) { g.setColor(new Color(p.col, true)); if (p.st == Paint.Style.FILL) g.fill(s); else { g.setStroke(new BasicStroke(p.sw)); g.draw(s); } }
    public void drawRect(RectF r, Paint p) { d(new Rectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top), p); }
    public void drawRoundRect(RectF r, float a, float b, Paint p) { d(new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, a * 2, b * 2), p); }
    public void drawPath(Path a, Paint p) { d(a.p, p); }
    public void clipPath(Path a) {}
    public void drawColor(int c) { g.setColor(new Color(c, true)); g.fillRect(0, 0, 10000, 10000); }
    public void drawBitmap(Bitmap b, RectF src, RectF dst, Paint p) {}
    public void drawText(String s, float x, float y, Paint p) {
        g.setColor(new Color(p.col, true)); p.each(s, x, y, g); if (p.box == null) return;
        T t = new T(); t.s = s; t.r = g.getTransform().createTransformedShape(p.box).getBounds2D(); texts.add(t);
    }
}

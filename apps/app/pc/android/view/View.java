package android.view;
import android.content.Context;
public class View {
    private final Context c; private final android.os.Handler h = new android.os.Handler(); public int w = 800, hh = 425, inval;
    public View(Context c) { this.c = c; }
    public final Context getContext() { return c; }
    public android.content.res.Resources getResources() { return c.getResources(); }
    public void setBackgroundColor(int k) {} public void setContentDescription(CharSequence s) {}
    public void invalidate() { inval++; } public void postInvalidateDelayed(long ms) {}
    public boolean postDelayed(Runnable r, long ms) { return h.postDelayed(r, ms); } public boolean removeCallbacks(Runnable r) { h.removeCallbacks(r); return true; }
    public final int getWidth() { return w; } public final int getHeight() { return hh; }
    protected void onMeasure(int a, int b) {} protected final void setMeasuredDimension(int a, int b) { w = a; hh = b; }
    protected void onDraw(android.graphics.Canvas c) {} public boolean onTouchEvent(MotionEvent e) { return false; }
    public void show(android.graphics.Canvas c) { onDraw(c); } public void measure() { onMeasure(0, 0); }
}

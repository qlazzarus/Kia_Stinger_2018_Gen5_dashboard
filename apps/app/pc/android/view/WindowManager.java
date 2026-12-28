package android.view;
public interface WindowManager {
    class LayoutParams { public static final int TYPE_PHONE = 2002, FLAG_NOT_FOCUSABLE = 8, FLAG_LAYOUT_IN_SCREEN = 256; public int x, y, gravity, width, height; public LayoutParams(int w, int h, int t, int f, int p) { width = w; height = h; } }
    void addView(View v, LayoutParams p); void updateViewLayout(View v, LayoutParams p); void removeView(View v);
}

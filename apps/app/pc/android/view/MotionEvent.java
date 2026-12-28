package android.view;
public final class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3;
    final int a; final float x, y, rx, ry;
    public MotionEvent(int a, float x, float y, float rx, float ry) { this.a = a; this.x = x; this.y = y; this.rx = rx; this.ry = ry; }
    public int getAction() { return a; } public float getX() { return x; } public float getY() { return y; } public float getRawX() { return rx; } public float getRawY() { return ry; }
}

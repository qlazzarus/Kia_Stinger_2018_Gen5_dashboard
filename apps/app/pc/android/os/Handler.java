package android.os;
public class Handler {
    public Handler() {}
    public Handler(Looper l) {}
    public final boolean post(Runnable r) { Loop.add(this, r, 0); return true; }
    public final boolean postDelayed(Runnable r, long ms) { Loop.add(this, r, ms); return true; }
    public final void removeCallbacks(Runnable r) { Loop.remove(this, r); }
}

package android.os;
public class HandlerThread extends Thread { public HandlerThread(String n, int p) { super(n); } @Override public void start() {} public Looper getLooper() { return Looper.MAIN; } }

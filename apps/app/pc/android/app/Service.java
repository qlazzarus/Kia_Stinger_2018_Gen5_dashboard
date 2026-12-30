package android.app;
import android.content.*;
public abstract class Service extends Context { public static final int START_STICKY = 1; public static final int START_NOT_STICKY = 2; public boolean fore; public void onCreate() {} public void onDestroy() {} public int onStartCommand(Intent i, int f, int id) { return 1; } public abstract android.os.IBinder onBind(Intent i); public final void startForeground(int id, Notification n) { if (id == 0 || n == null) throw new IllegalStateException(); fore = true; } }

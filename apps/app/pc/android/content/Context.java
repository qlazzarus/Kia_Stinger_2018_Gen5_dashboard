package android.content;
import java.io.File;
public class Context {
    public static final String WINDOW_SERVICE = "window", ACTIVITY_SERVICE = "activity", LOCATION_SERVICE = "location";
    public static File dir;
    public interface Sys { void service(Intent i); void activity(Intent i); Object system(String n); }
    public static Sys sys;
    public File getFilesDir() { dir.mkdirs(); return dir; }
    public File getExternalFilesDir(String t) { return null; }
    public Context getApplicationContext() { return this; }
    public Object getSystemService(String n) { return sys.system(n); }
    public ComponentName startService(Intent i) { sys.service(i); return null; }
    public void startActivity(Intent i) { sys.activity(i); }
    public static final java.util.HashMap<String, BroadcastReceiver> on = new java.util.HashMap<String, BroadcastReceiver>();
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { for (String a : f.a) on.put(a, r); return null; }
    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
}

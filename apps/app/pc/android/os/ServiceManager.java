package android.os;
import java.util.*;
public final class ServiceManager { static final HashMap<String, IBinder> m = new HashMap<String, IBinder>(); public static void addService(String n, IBinder b) { m.put(n, b); } public static IBinder getService(String n) { return m.get(n); } }

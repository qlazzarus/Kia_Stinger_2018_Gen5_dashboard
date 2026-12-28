package android.os;
public class Environment { public static final String MEDIA_MOUNTED = "mounted"; public static boolean isExternalStorageRemovable() { return true; } public static String getExternalStorageState() { return MEDIA_MOUNTED; } }

package android.app;
import android.content.*;
public class Activity extends Context { public android.view.View view; public boolean back; protected void onCreate(android.os.Bundle b) {} protected void onResume() {} protected void onPause() {} protected void onDestroy() {} public void finish() {} public void onBackPressed() {} public void setContentView(android.view.View v) { view = v; } public boolean moveTaskToBack(boolean b) { back = true; return true; } }

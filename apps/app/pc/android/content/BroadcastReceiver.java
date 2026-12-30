package android.content;
public abstract class BroadcastReceiver { public void abortBroadcast() {} public void setResultCode(int c) {} public void setResultData(String d) {} public abstract void onReceive(Context c, Intent i); }

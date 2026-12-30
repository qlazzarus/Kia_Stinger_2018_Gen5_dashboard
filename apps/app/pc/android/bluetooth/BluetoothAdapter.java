package android.bluetooth;
public class BluetoothAdapter {
    public static final int STATE_ON = 3;
    public static final String ACTION_DISCOVERY_FINISHED = "android.bluetooth.adapter.action.DISCOVERY_FINISHED";
    public static final String ACTION_STATE_CHANGED = "android.bluetooth.adapter.action.STATE_CHANGED";
    public static final String EXTRA_STATE = "android.bluetooth.adapter.extra.STATE";
    public static BluetoothAdapter getDefaultAdapter() { return null; }
    public boolean isEnabled() { return false; } public boolean enable() { return false; } public boolean disable() { return false; }
    public boolean startDiscovery() { return false; }
    public void cancelDiscovery() {}
    public java.util.Set<BluetoothDevice> getBondedDevices() { return new java.util.HashSet<BluetoothDevice>(); }
    public BluetoothDevice getRemoteDevice(String a) { return new BluetoothDevice(); }
}

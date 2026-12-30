package android.bluetooth;
public class BluetoothDevice {
    public static final int BOND_NONE = 10, BOND_BONDING = 11, BOND_BONDED = 12;
    public static final String ACTION_FOUND = "android.bluetooth.device.action.FOUND";
    public static final String ACTION_BOND_STATE_CHANGED = "android.bluetooth.device.action.BOND_STATE_CHANGED";
    public static final String EXTRA_DEVICE = "android.bluetooth.device.extra.DEVICE";
    public static final String EXTRA_BOND_STATE = "android.bluetooth.device.extra.BOND_STATE";
    public String getAddress() { return ""; }
    public String getName() { return ""; }
    public int getBondState() { return 0; }
    public boolean setPin(byte[] p) { return false; }
    public BluetoothSocket createRfcommSocketToServiceRecord(java.util.UUID u) { return new BluetoothSocket(); }
}

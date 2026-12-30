package android.hardware.usb;
public class UsbManager {
    public static final String ACTION_USB_PERMISSION = "com.android.example.USB_PERMISSION";
    public static final String EXTRA_PERMISSION_GRANTED = "permission_granted";
    public java.util.HashMap<String, UsbDevice> getDeviceList() { return new java.util.HashMap<String, UsbDevice>(); }
    public boolean hasPermission(UsbDevice d) { return false; }
    public void requestPermission(UsbDevice d, android.app.PendingIntent p) {}
    public UsbDeviceConnection openDevice(UsbDevice d) { return null; }
}

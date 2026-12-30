package android.hardware.usb;
public class UsbDevice {
    public int getInterfaceCount() { return 0; }
    public UsbInterface getInterface(int i) { return new UsbInterface(); }
    public java.util.List<UsbInterface> getInterfaces() { return new java.util.ArrayList<UsbInterface>(); }
    public int getVendorId() { return 0; }
    public int getProductId() { return 0; }
    public String getDeviceName() { return ""; }
    public String getSerialNumber() { return ""; }
    public int getDeviceClass() { return 0; }
    public int getDeviceId() { return 0; }
}

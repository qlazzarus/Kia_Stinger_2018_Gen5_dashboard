package android.hardware.usb;
public class UsbInterface {
    public int getEndpointCount() { return 0; }
    public UsbEndpoint getEndpoint(int i) { return new UsbEndpoint(); }
    public java.util.List<UsbEndpoint> getEndpoints() { return new java.util.ArrayList<UsbEndpoint>(); }
    public int getInterfaceClass() { return 0; } public int getId() { return 0; }
    public int getInterfaceSubclass() { return 0; }
}

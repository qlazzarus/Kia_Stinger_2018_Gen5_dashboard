package android.hardware.usb;
public class UsbDeviceConnection {
    public int bulkTransfer(UsbEndpoint e, byte[] b, int len, int timeout) { return -1; }
    public int controlTransfer(int a, int b, int c, int d, byte[] e, int f, int g) { return -1; }
    public boolean claimInterface(UsbInterface i, boolean f) { return true; }
    public void releaseInterface(UsbInterface i) {}
    public void close() {} public byte[] getRawDescriptors() { return new byte[0]; }
}

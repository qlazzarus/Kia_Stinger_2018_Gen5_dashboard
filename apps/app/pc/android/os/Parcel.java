package android.os;
import java.util.*;
/** 쓴 순서와 종류가 다르면 바로 오류를 낸다. */
public final class Parcel {
    final ArrayList<Object> v = new ArrayList<Object>();
    int pos;
    public static Parcel obtain() { return new Parcel(); }
    public void recycle() {}
    private void w(String t, Object o) { v.add(t); v.add(o); }
    private Object r(String t) { if (pos >= v.size() || !v.get(pos).equals(t)) throw new IllegalStateException("parcel: wanted " + t + ", got " + (pos < v.size() ? v.get(pos) : "end")); pos += 2; return v.get(pos - 1); }
    public void writeInterfaceToken(String s) { w("token", s); }
    public void enforceInterface(String s) { if (!s.equals(r("token"))) throw new SecurityException("interface"); }
    public void writeInt(int i) { w("int", i); }
    public int readInt() { return (Integer) r("int"); }
    public void writeString(String s) { w("string", s); }
    public String readString() { return (String) r("string"); }
    public void writeByteArray(byte[] b) { w("bytes", b.clone()); }
    public byte[] createByteArray() { return (byte[]) r("bytes"); }
    public void writeIntArray(int[] b) { w("ints", b.clone()); }
    public int[] createIntArray() { return (int[]) r("ints"); }
    public void writeStrongBinder(IBinder b) { w("binder", b); }
    public IBinder readStrongBinder() { return (IBinder) r("binder"); }
    public void writeNoException() { w("noexception", 0); }
    public void readException() { r("noexception"); }
}

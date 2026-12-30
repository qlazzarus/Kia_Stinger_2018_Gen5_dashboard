package android.os;
public final class Bundle {
    private final java.util.HashMap<String, Object> m = new java.util.HashMap<String, Object>();
    public java.util.Set<String> keySet() { return m.keySet(); }
    public Object get(String k) { return m.get(k); }
    public void putString(String k, String v) { m.put(k, v); }
    public String getString(String k) { return (String) m.get(k); }
    public void putInt(String k, int v) { m.put(k, v); }
    public int getInt(String k) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : 0; }
    public boolean isEmpty() { return m.isEmpty(); }
}

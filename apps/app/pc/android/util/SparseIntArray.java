package android.util;
public class SparseIntArray { final java.util.HashMap<Integer, Integer> m = new java.util.HashMap<Integer, Integer>(); public int get(int k, int d) { return m.containsKey(k) ? m.get(k) : d; } public void put(int k, int v) { m.put(k, v); } }

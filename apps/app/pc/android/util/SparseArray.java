package android.util;
import java.util.*;
public class SparseArray<E> { final TreeMap<Integer, E> m = new TreeMap<Integer, E>(); public E get(int k) { return m.get(k); } public void put(int k, E e) { m.put(k, e); } public int size() { return m.size(); } public E valueAt(int i) { return new ArrayList<E>(m.values()).get(i); } }

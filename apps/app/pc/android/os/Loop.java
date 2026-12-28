package android.os;
import java.util.*;
/** PC 시험용 가짜 안드로이드의 시계와 일감 순서. 모든 스레드 일을 한 줄로 세워 언제나 같은 결과가 나온다. */
public final class Loop {
    public static long now = 5000000;
    private static long n;
    static final class Ev { long at, n; Object h; Runnable r; }
    static final PriorityQueue<Ev> q = new PriorityQueue<Ev>(64, new Comparator<Ev>() {
        public int compare(Ev a, Ev b) { return a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.n, b.n); }
    });
    public static void add(Object h, Runnable r, long delay) { Ev e = new Ev(); e.at = now + Math.max(0, delay); e.n = n++; e.h = h; e.r = r; q.add(e); }
    public static void remove(Object h, Runnable r) { for (Iterator<Ev> i = q.iterator(); i.hasNext();) { Ev e = i.next(); if (e.h == h && e.r == r) i.remove(); } }
    public static void run(long ms) {
        long end = now + ms;
        while (!q.isEmpty() && q.peek().at <= end) { Ev e = q.poll(); now = Math.max(now, e.at); e.r.run(); }
        now = end;
    }
    public static void clear() { q.clear(); }
}

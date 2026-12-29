package com.stinger.dashboard.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 어댑터에 무엇을 언제 물어볼지 정한다. 어댑터는 한 번에 하나씩만 답하므로,
 * 빠른 값을 한 바퀴 돌 때마다 느린 값을 하나 끼워 넣는다.
 * 느린 값이 겹치면 prio가 큰 요청(DPF 온도·차압)을 먼저 고르고, 같은 순위면 오래 기다린 것을 고른다.
 * 답이 없는 것은 점점 드물게 묻고, 차가 모른다고 한 것은 이번 연결 동안 다시 묻지 않는다.
 */
public final class Poll {
    static final long FAST_GAP_MS = 250, BACK_MS = 2000, BACK_MAX_MS = 60000;
    /** 이만큼 잇달아 답이 없으면 차가 조용한 것으로 본다. */
    static final int QUIET = 6;

    private static final class Track {
        long due;
        int fails;
        /** 부정 응답(7F)이 확인된 횟수. 남의 응답이 섞여 한 번 거절된 것과 구분하려고 2번 연속이어야 미지원으로 본다. */
        int refused;
        boolean never;
    }

    private final Map<Integer, Track> tracks = new HashMap<Integer, Track>();
    private int fastIndex, miss;
    private boolean slowTurn;

    private Track of(Obd.Req r) {
        Track t = tracks.get(r.key);
        if (t == null) tracks.put(r.key, t = new Track());
        return t;
    }

    /** 지금 물어볼 것. 없으면 null. */
    public Obd.Req next(Set<Integer> want, long now) {
        ArrayList<Obd.Req> fast = new ArrayList<Obd.Req>();
        Obd.Req slow = null;
        long bestLate = -1;
        int bestPrio = -1;
        for (Obd.Req r : Obd.ALL.values()) {
            if (!want.contains(r.key)) continue;
            Track t = of(r);
            if (t.never) continue;
            if (r.fast()) {
                fast.add(r);
                continue;
            }
            if (t.due > now) continue;
            long late = now - t.due;
            if (r.prio > bestPrio || r.prio == bestPrio && late > bestLate) {
                bestPrio = r.prio;
                bestLate = late;
                slow = r;
            }
        }
        if (fast.isEmpty()) {
            fastIndex = 0;
            slowTurn = false;
            return slow;
        }
        if (fastIndex >= fast.size()) fastIndex = 0;
        // 빠른 값을 한 바퀴 다 돌았으면 느린 값을 하나 끼운다.
        if (slowTurn && slow != null) {
            slowTurn = false;
            fastIndex = 0;
            return slow;
        }
        int start = fastIndex;
        for (int k = 0; k < fast.size(); k++) {
            int i = (fastIndex + k) % fast.size();
            Obd.Req r = fast.get(i);
            Track t = of(r);
            if (t.due > now) continue;
            fastIndex = (i + 1) % fast.size();
            // 마지막 항목이 백오프라 건너뛴 경우에도 한 바퀴를 돈 것으로 본다
            if (i == fast.size() - 1 || i < start) slowTurn = true;
            return r;
        }
        if (slow != null) {
            slowTurn = false;
            fastIndex = 0;
            return slow;
        }
        return null;
    }

    public void done(Obd.Req r, int state, long now) {
        Track t = of(r);
        if (state == Elm.OK) {
            t.fails = t.refused = miss = 0;
            t.due = now + (r.fast() ? FAST_GAP_MS : r.every);
            return;
        }
        if (state == Elm.REFUSED) {
            // 다른 진단기의 7F 응답이 섞였을 수 있어 한 번은 더 물어 보고, 두 번 연속이면 미지원으로 본다.
            miss = 0;
            t.refused++;
            if (t.refused >= 2) {
                t.never = true;
            } else {
                t.fails = 0;
                t.due = now + BACK_MS;
            }
            return;
        }
        t.refused = 0; // 거절은 연속 두 번일 때만 미지원으로 본다
        miss++;
        t.fails++;
        // 한 번 빠진 것은 바로 다시 묻는다
        t.due = now + (t.fails < 2 ? FAST_GAP_MS : Math.min(BACK_MAX_MS, BACK_MS << Math.min(5, t.fails - 2)));
    }

    /** 차가 아무것에도 답하지 않는지. */
    public boolean quiet() {
        return miss >= QUIET;
    }

    /** 엿듣기에서 돌아올 때처럼, 남의 응답과 부딪혀 생긴 무응답 횟수를 지운다. */
    public void resetMiss() {
        miss = 0;
    }

    /** 이번 연결에서 차가 거절한 것의 수. */
    public int refused() {
        int n = 0;
        for (Track t : tracks.values()) if (t.never) n++;
        return n;
    }

    /** 이 요청이 두 번 연속 거절되어 미지원으로 확정됐는지. */
    public boolean never(int key) {
        Track t = tracks.get(key);
        return t != null && t.never;
    }
}

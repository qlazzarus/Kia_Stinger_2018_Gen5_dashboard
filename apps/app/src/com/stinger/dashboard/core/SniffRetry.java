package com.stinger.dashboard.core;

/**
 * 어댑터가 ATMA를 스스로 끝낼 때(BUFFER FULL 등) 다시 시작하는 규칙(v3.0).
 *
 * 30초(GOOD_MS)를 못 버티고 끝난 것만 연속 실패로 센다. 1초, 3초 쉬고 다시 해 보고,
 * 3번째에는 수신 필터를 7E8(ECM 응답만)로 좁힌다. 좁힌 채로 또 3번 실패하면 이 연결에서는 엿듣기를 그만둔다.
 * 그래서 제대로 듣지 못하는 연결에서 ATMA는 많아야 6번 시작한다. 연결을 새로 하면 처음부터 센다.
 */
public final class SniffRetry {
    public static final long GOOD_MS = 30000;
    public static final int MAX = 3;
    static final long[] WAIT_MS = {1000, 3000};

    /** drop()의 답: 같은 필터로 다시 / 7E8로 좁혀 다시 / 그만두기. */
    public static final int AGAIN = 0, NARROW = 1, STOP = 2;

    private int drops, starts;
    private boolean narrow;
    private long startAt, nextAt;

    public void reset() {
        drops = 0;
        starts = 0;
        narrow = false;
        startAt = 0;
        nextAt = Long.MIN_VALUE / 4;
    }

    public SniffRetry() {
        reset();
    }

    /** ECM 응답(7E8)만 받을지. */
    public boolean narrow() {
        return narrow;
    }

    /** 쉬는 시간이 끝나 ATMA를 시작해도 되는지. */
    public boolean ready(long now) {
        return now >= nextAt;
    }

    /** ATMA를 시작했다. filter는 실제로 걸린 필터다. 어댑터가 7EX를 몰라 7E8로 시작했으면 더 좁힐 것이 없다. */
    public void started(long now, String filter) {
        startAt = now;
        starts++;
        if ("7E8".equals(filter)) narrow = true;
    }

    /** 우리가 ATMA를 멈췄다. 오래 잘 들었으면 연속 실패를 지운다. */
    public void stopped(long now) {
        if (now - startAt >= GOOD_MS) drops = 0;
    }

    /** 어댑터가 ATMA를 스스로 끝냈다. 30초를 넘긴 세션이 반복돼도 연결당 시작 횟수는 MAX*2를 넘기지 않는다. */
    public int drop(long now) {
        stopped(now);
        drops++;
        if (drops < MAX && starts < MAX * 2) {
            nextAt = now + WAIT_MS[Math.min(drops, WAIT_MS.length) - 1];
            return AGAIN;
        }
        if (narrow || starts >= MAX * 2) {
            nextAt = Long.MAX_VALUE / 4; // reset() 전까지 다시 시작하지 않는다
            return STOP;
        }
        narrow = true;
        drops = 0;
        nextAt = now + WAIT_MS[0];
        return NARROW;
    }
}

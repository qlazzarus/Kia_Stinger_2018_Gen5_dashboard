package com.stinger.dashboard.core;

/**
 * 시동(IGN)이 새로 켜진 순간을 찾는다. 주행 중 신호가 잠깐 끊긴 것은 새 시동으로 보지 않는다.
 * Android를 쓰지 않아 PC에서 시험한다.
 */
public final class IgnWatch {
    public static final int UNKNOWN = -1, OFF = 0, ON = 1;
    /** 켜져 있다가 신호가 이만큼 끊긴 뒤 다시 켜져 있으면 그 사이에 시동을 껐다 켠 것으로 본다. */
    static final long HOLE_MS = 60000;

    private int last = UNKNOWN, offSeen;
    private long onAt;

    /** 0.25초마다 부른다. 시동이 새로 켜졌으면 true. OFF는 두 표본이 이어져야 인정해 단발 글리치를 무시한다. */
    public boolean started(int state, long now) {
        if (state == UNKNOWN) return false;
        if (state == OFF) {
            offSeen++;
            if (offSeen < 2) return false;
            last = OFF;
            offSeen = 0;
            return false;
        }
        offSeen = 0;
        boolean s = last != ON || now - onAt >= HOLE_MS;
        last = ON;
        onAt = now;
        return s;
    }
}

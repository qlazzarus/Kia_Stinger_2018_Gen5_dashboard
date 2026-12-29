package com.stinger.dashboard.core;

/**
 * 회전수 막대와 숫자의 색(UI 강화). 회전수는 0.7초쯤마다 새로 오므로 그때그때 색을 정하면 깜빡인다.
 * 오름/내림 색은 실제로 오르내릴 때만 켜고, 마지막으로 확인한 뒤 1초 동안 유지한다.
 * Android를 쓰지 않아 PC에서 시험한다.
 */
public final class RpmTone {
    public static final int NONE = 0, UP = 1, DOWN = 2, WARM = 3, HOT = 4;
    /** 색을 유지하는 시간(ms). */
    public static final long HOLD_MS = 1000;
    /** 느린 평균보다 이만큼(rpm) 벗어나야 오름/내림으로 본다. 정속 주행의 ±25 rpm 흔들림은 넘지 못한다. */
    static final double BAND = 50;
    /** 주황·빨강 경계보다 이만큼(rpm) 넘게 내려가면 기다리지 않고 바로 색을 내린다. */
    static final double CLEAR = 100;
    private static final double TAU_MS = 800;
    /** 이만큼 부르지 않았으면(다른 화면에 있었으면) 처음부터 다시 본다. */
    private static final long GAP_MS = 2000;

    private double avg = Double.NaN, last = Double.NaN;
    private long at, dirAt, seenAt, levelAt;
    private int dir = NONE, level = UiFx.CALM;

    private void reset(double rpm) {
        avg = last = rpm;
        dir = NONE;
        level = UiFx.CALM;
    }

    /** 화면을 그릴 때마다 부른다. 돌려주는 값은 보여 줄 색이다. */
    public int update(double rpm, long now) {
        if (Double.isNaN(rpm)) {
            reset(rpm);
            return NONE;
        }
        if (Double.isNaN(avg) || now - at > GAP_MS || now < at) {
            reset(rpm);
            at = now;
        }
        long span = Math.max(0, now - at);
        avg += (last - avg) * (1 - Math.exp(-span / TAU_MS));
        if (rpm != last) {
            // 새 값이 왔을 때만 판정한다
            double d = rpm - avg;
            int t = d > BAND ? UP : d < -BAND ? DOWN : NONE;
            if (t != NONE && (t == dir || dir == NONE || now - dirAt >= HOLD_MS)) {
                if (t != dir) dirAt = now;
                dir = t;
                seenAt = now;
            }
            last = rpm;
        }
        at = now;
        if (dir != NONE && now - seenAt >= HOLD_MS) dir = NONE;

        int lv = UiFx.rpmLevel(rpm);
        double edge = level == UiFx.HOT ? UiFx.RPM_RED : UiFx.RPM_HOT;
        if (lv >= level) {
            level = lv;
            levelAt = now;
        } else if (rpm < edge - CLEAR || now - levelAt >= HOLD_MS) {
            level = lv;
            levelAt = now;
        }
        return level == UiFx.HOT ? HOT : level == UiFx.WARM ? WARM : dir;
    }
}

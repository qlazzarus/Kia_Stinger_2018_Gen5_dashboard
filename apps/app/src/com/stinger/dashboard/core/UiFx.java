package com.stinger.dashboard.core;

/**
 * 화면 강조 효과(UI 강화)의 수치 계산. Android를 쓰지 않아 PC에서 시험한다.
 * 색과 굵기는 Ui가 정하고, 여기서는 막대가 오르는지 내리는지, 얼마나 강조할지(0~1), 숨쉬는 정도만 계산한다.
 */
public final class UiFx {
    public static final int FLAT = 0, UP = 1, DOWN = 2;

    /** 한 프레임(0.1초)에 막대가 이만큼 움직이면 오름/내림으로 본다. 작은 떨림은 무시한다. */
    public static final double RPM_STEP = 6, RPM_FULL = 120;
    public static final double BOOST_STEP = 0.02, BOOST_FULL = 0.25;

    /** 높은 회전수 강조 구간(rpm): 3500부터 시작해 5000(막대 끝)에서 1. */
    public static final double RPM_HOT = 3500, RPM_TOP = 5000;
    /** 부스트 강조 구간(bar): 0.8부터 시작해 1.5(실차 상한 부근)에서 1. */
    public static final double BOOST_WARM = 0.8, BOOST_TOP = 1.5;
    /** DPF 잔량 강조 구간(g): 15부터 시작해 30(막대 끝)에서 1. */
    public static final double SOOT_WARM = 15, SOOT_TOP = 30;
    /** 높은 값일 때 밝은 끝부분이 숨쉬는 주기(ms). */
    public static final long PULSE_MS = 1000;

    /** 막대가 움직인 양(delta)의 부호. eps보다 크면 UP, 작으면 DOWN. */
    public static int trend(double delta, double eps) {
        if (Double.isNaN(delta)) return FLAT;
        if (delta > eps) return UP;
        if (delta < -eps) return DOWN;
        return FLAT;
    }

    /** 움직인 빠르기(0~1). full만큼 움직이면 1. */
    public static double rate(double delta, double full) {
        if (Double.isNaN(delta) || full <= 0) return 0;
        double v = Math.abs(delta) / full;
        return v > 1 ? 1 : v;
    }

    /** 0~1 호흡. now는 elapsedRealtime(ms). 꺼짐→켜짐→꺼짐을 한 주기에 한 번. */
    public static double pulse(long now) {
        long m = now % PULSE_MS;
        if (m < 0) m += PULSE_MS;
        return .5 - .5 * Math.cos(m * (2 * Math.PI / PULSE_MS));
    }

    /** 회전수 강조 정도(0~1): 3500 rpm부터 5000 rpm까지. NaN이면 0. */
    public static double rpmHeat(double rpm) {
        return heat(rpm, RPM_HOT, RPM_TOP);
    }

    /** 부스트 강조 정도(0~1): 0.8 bar부터 1.5 bar까지. 음압·NaN은 0. */
    public static double boostHeat(double bar) {
        return heat(bar, BOOST_WARM, BOOST_TOP);
    }

    /** DPF 잔량 강조 정도(0~1): 15 g부터 30 g까지. NaN은 0. */
    public static double sootHeat(double g) {
        return heat(g, SOOT_WARM, SOOT_TOP);
    }

    private static double heat(double v, double warm, double top) {
        if (Double.isNaN(v) || v <= warm) return 0;
        if (v >= top) return 1;
        return (v - warm) / (top - warm);
    }
}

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

    /** 높은 회전수 강조 구간(rpm, 디젤): 2200부터 시작해 3500에서 1. 색은 rpmLevel이 정한다(2200부터 주황, 3000부터 빨강). */
    public static final double RPM_HOT = 2200, RPM_RED = 3000, RPM_TOP = 3500;
    /** 부스트 강조 정도가 이 값 이상이면 빨강(ACCENT)으로 그린다(1.22 bar). */
    public static final double HOT_AT = .6;
    /** 부스트 강조 구간(bar): 0.8부터 시작해 1.5(실차 상한 부근)에서 1. */
    public static final double BOOST_WARM = 0.8, BOOST_TOP = 1.5;
    /** DPF 잔량 강조 구간(g, 디젤): 12부터 시작해 18에서 1. (재생 시도 16 g부터, 이례적으로 18 g) */
    public static final double SOOT_WARM = 12, SOOT_TOP = 18;
    /** DPF 잔량 막대의 최대 눈금(g)과 재생 시도 기준(g). */
    public static final double SOOT_BAR = 30, SOOT_REGEN = 16;
    /** 색 단계: 평소, 주황, 빨강. */
    public static final int CALM = 0, WARM = 1, HOT = 2;
    /** 냉각수 정상 범위(°C): 85~95. 그 아래는 차가움(예열), 위는 더움, 105 이상은 과열. */
    public static final double COOL_LOW = 85, COOL_HIGH = 95, COOL_DANGER = 105;
    public static final int COOL_NORMAL = 0, COOL_COLD = 1, COOL_WARM = 2, COOL_HOT = 3;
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
        if (Double.isNaN(delta) || Double.isNaN(full) || full <= 0) return 0;
        double v = Math.abs(delta) / full;
        return v > 1 ? 1 : v;
    }

    /** 0~1 호흡. now는 elapsedRealtime(ms). 꺼짐→켜짐→꺼짐을 한 주기에 한 번. */
    public static double pulse(long now) {
        long m = now % PULSE_MS;
        if (m < 0) m += PULSE_MS;
        return .5 - .5 * Math.cos(m * (2 * Math.PI / PULSE_MS));
    }

    /** 회전수 색 단계: 2200부터 주황, 3000부터 빨강. 오르내림과 상관없이 회전수만 본다. */
    public static int rpmLevel(double rpm) {
        return rpm >= RPM_RED ? HOT : rpm >= RPM_HOT ? WARM : CALM;
    }

    /** DPF 잔량 색 단계: 12 g을 넘으면 주황, 재생을 시도하는 16 g부터 빨강. */
    public static int sootLevel(double g) {
        return g >= SOOT_REGEN ? HOT : g > SOOT_WARM ? WARM : CALM;
    }

    /** 회전수 강조 정도(0~1): 2200 rpm에서 3500 rpm까지. NaN이면 0. */
    public static double rpmHeat(double rpm) {
        return heat(rpm, RPM_HOT, RPM_TOP);
    }

    /** 부스트 강조 정도(0~1): 0.8 bar부터 1.5 bar까지. 음압·NaN은 0. */
    public static double boostHeat(double bar) {
        return heat(bar, BOOST_WARM, BOOST_TOP);
    }

    /** DPF 잔량 강조 정도(0~1): 12 g부터 18 g까지. NaN은 0. */
    public static double sootHeat(double g) {
        return heat(g, SOOT_WARM, SOOT_TOP);
    }

    /** 냉각수 상태: 85~95 정상, 그 아래 차가움(예열), 그 위 더움, 105 이상 과열. NaN은 정상으로 둔다. */
    public static int coolLevel(double c) {
        if (Double.isNaN(c)) return COOL_NORMAL;
        if (c < COOL_LOW) return COOL_COLD;
        if (c > COOL_HIGH) return c >= COOL_DANGER ? COOL_HOT : COOL_WARM;
        return COOL_NORMAL;
    }

    /** 에코 화면 막대 등급: 평균의 1.15배 이상 아주 좋음, 1배 이상 좋음, 0.5배 이상 낮음, 그 아래 아주 낮음. */
    public static final double ECO_TOP_AT = 1.15, ECO_POOR_AT = .5;
    public static final int ECO_NONE = -1, ECO_TOP = 0, ECO_GOOD = 1, ECO_LOW = 2, ECO_POOR = 3;

    public static int ecoLevel(double v, double avg) {
        if (Double.isNaN(v) || Double.isNaN(avg) || avg <= 0 || v <= 0) return ECO_NONE;
        double r = v / avg;
        if (r >= ECO_TOP_AT) return ECO_TOP;
        if (r >= 1) return ECO_GOOD;
        if (r >= ECO_POOR_AT) return ECO_LOW;
        return ECO_POOR;
    }

    private static double heat(double v, double warm, double top) {
        if (Double.isNaN(v) || v <= warm) return 0;
        if (v >= top) return 1;
        return (v - warm) / (top - warm);
    }

    /** 두 색을 섞는다(ARGB 정수). t=0이면 a, 1이면 b. 막대 끝 띠(밝게)와 잔상(배경 쪽으로 어둡게)에 쓴다. */
    public static int mix(int a, int b, double t) {
        if (Double.isNaN(t) || t <= 0) return a;
        if (t >= 1) return b;
        int aa = a >>> 24, ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
        int ca = (int) Math.round(aa + (ba - aa) * t);
        int cr = (int) Math.round(ar + (br - ar) * t);
        int cg = (int) Math.round(ag + (bg - ag) * t);
        int cb = (int) Math.round(ab + (bb - ab) * t);
        return (ca & 255) << 24 | (cr & 255) << 16 | (cg & 255) << 8 | cb & 255;
    }
}

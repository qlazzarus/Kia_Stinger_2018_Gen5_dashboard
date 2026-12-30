package com.stinger.dashboard.core;

/** 값을 가져올 곳 하나. */
public final class Src {
    /** 신호의 한 자리를 읽음 / 신호를 정해진 식으로 읽음 / 앱이 계산 / 진단 요청(이 버전에는 없음) / OBD 요청. */
    public static final int BYTE = 0, FIXED = 1, APP = 2, DIAG = 3, OBD = 4;

    /** 읽는 방법 이름. 저장 파일에 이 순서 번호가 들어가므로 순서를 바꾸지 않는다. 뒤에 붙이는 것은 괜찮다. */
    public static final String[][] READ = {
        {"전체", "1바이트"}, {"이어서", "2바이트"}, {"아래", "7비트"}, {"아래", "4비트"}, {"아래", "2비트"}, {"위", "5비트"},
        {"이어서", "2바이트(빅)"}, {"이어서", "3바이트(빅)"}, {"위", "1비트"}, {"위", "상위4비트"},
        {"이어서", "2바이트(빅, 부호)"}
    };
    public static final int U8 = 0, LE16 = 1, LO7 = 2, LO4 = 3, LO2 = 4, HI5 = 5, BE16 = 6, BE24 = 7, BIT4 = 8, HI4 = 9, BE16S = 10;

    // FIXED
    public static final int F_BOOST = 0, F_AVG = 1, F_DTE = 2, F_ODO_5D7 = 3, F_ODO_84ED = 4, F_BV = 5, F_BA = 6, F_BS = 7, F_BT = 8,
        F_REGEN_TEMP = 9;
    // APP
    public static final int A_USED = 0, A_ECO = 1, A_DIST = 2, A_TIME = 3, A_LEFT = 4, A_SINCE = 5;

    public final String key, label, text;
    /** APP: 신호 확인 목록에 원본 대신 보이는 계산 방법. */
    public String how;
    public final int type, can, at, rd, fn;
    public final double mul, add;
    /** 결과에서 대기압을 빼고 bar로 바꾼다. */
    public final boolean gauge;
    /** LEVER: 이곳에서 읽을 때의 P, R, N, D 원본 값. 없으면 Cfg의 기본값을 쓴다. */
    public int[] map;
    /** 뜻이 확인되지 않아, 사용자가 직접 골랐을 때만 쓰고 대체 출처로는 쓰지 않는다. */
    public boolean manual;
    /** OBD 값을 읽은 뒤 곱할 다른 항목 id(예: "rpm"). null이면 곱하지 않는다. */
    public String factor;

    private Src(int type, String key, String label, int can, int at, int rd, int fn, double mul, double add, boolean gauge, String text) {
        this.type = type;
        this.key = key;
        this.label = label;
        this.can = can;
        this.at = at;
        this.rd = rd;
        this.fn = fn;
        this.mul = mul;
        this.add = add;
        this.gauge = gauge;
        this.text = text;
    }

    static String hex(int can) {
        return "0x" + Integer.toHexString(can).toUpperCase(java.util.Locale.US);
    }

    static Src at(int can, int at, int rd, double mul, double add) {
        return new Src(BYTE, hex(can), hex(can) + " 신호", can, at, rd, 0, mul, add, false, null);
    }

    static Src gauge(int can, int at, int rd, double mul, double add, String key, String label) {
        return new Src(BYTE, key, label, can, at, rd, 0, mul, add, true, null);
    }

    static Src fixed(int can, int fn, double mul, double add) {
        return fixed(can, fn, mul, add, hex(can), hex(can) + " 신호", false, "앱 안에 있는 식으로 읽습니다. 결과가 조금 다르면 아래에서 보정합니다.");
    }

    static Src fixed(int can, int fn, double mul, double add, String key, String label, boolean gauge, String text) {
        return new Src(FIXED, key, label, can, 0, 0, fn, mul, add, gauge, text);
    }

    static Src app(int fn, String how, String text) {
        Src s = new Src(APP, "app", "앱이 계산", 0, 0, 0, fn, 1, 0, false, text);
        s.how = how;
        return s;
    }

    static Src diag(String did) {
        return new Src(DIAG, "diag" + did, "진단 " + did, 0, 0, 0, 0, 1, 0, false, null);
    }

    /** OBD 요청의 답에서 한 자리를 읽는다. */
    static Src obd(Obd.Req r, int at, int rd, double mul, double add) {
        return obd(r, at, rd, mul, add, false, null);
    }

    static Src obd(Obd.Req r, int at, int rd, double mul, double add, String text) {
        return obd(r, at, rd, mul, add, false, text);
    }

    /** OBD 값을 읽어 곱하기·더하기 한 뒤 다른 항목(예: rpm)의 현재 값을 곱한다. */
    static Src obdMul(Obd.Req r, int at, int rd, double mul, double add, String factor, String text) {
        Src s = obd(r, at, rd, mul, add, false, text);
        s.factor = factor;
        return s;
    }

    static Src obdGauge(Obd.Req r, int at, int rd, double mul, double add, String text) {
        return obd(r, at, rd, mul, add, true, text);
    }

    private static Src obd(Obd.Req r, int at, int rd, double mul, double add, boolean gauge, String text) {
        String t = text != null ? text : "OBD " + r.cmd + " 답의 " + (at + 1) + "번째 바이트(b" + at + "). 곱하기·더하기로 계산합니다.";
        return new Src(OBD, "obd:" + r.cmd, "OBD " + r.cmd, r.key, at, rd, 0, mul, add, gauge, t);
    }

    /** OBD 응답 전체를 앱 안의 식으로 읽는다. 예: DPF 온도가 550°C를 넘으면 재생 중. */
    static Src obdFixed(Obd.Req r, int fn, String label, String text) {
        return new Src(FIXED, "obd:" + r.cmd, label, r.key, 0, 0, fn, 1, 0, false, text);
    }

    Src map(int... v) {
        this.map = v;
        return this;
    }

    Src manual() {
        this.manual = true;
        return this;
    }

    /** 읽는 자리가 차지하는 바이트 수. */
    public static int width(int rd) {
        return rd == LE16 || rd == BE16 || rd == BE16S ? 2 : rd == BE24 ? 3 : 1;
    }
}

package com.stinger.dashboard.core;

/** 정비 항목 하나와 그 기록. 달은 "연도×12 + 월(0~11)"로 센다. */
public final class Maint {
    /**
     * 처음 주기는 참고용이다. 스팅어 2.2 디젤 취급설명서 표는 찾지 못했다.
     * 2021 스팅어(가솔린) 표: 에어클리너, 에어컨 필터, 미션오일(가혹), 브레이크액, 냉각수. 기아 D2.2 디젤 표: 엔진오일(가혹 거리), 연료필터.
     */
    private static final Object[][] DEF = {
        {"oil", "엔진오일", 10000, 12}, {"air", "에어클리너", 40000, 0}, {"cab", "에어컨 필터", 15000, 0}, {"fuel", "연료필터", 60000, 0},
        {"atf", "미션오일", 100000, 0}, {"brk", "브레이크액", 50000, 0}, {"cool", "냉각수", 200000, 120}};

    public final String id, name;
    public final int defEvery, defMonths;
    /** 교환 주기 km와 개월. 0은 보지 않음. */
    public int every, months;
    /** 마지막 교환 때의 누적 거리와 달. -1은 기록 없음. */
    public int last = -1, at = -1;

    private Maint(String id, String name, int every, int months) {
        this.id = id;
        this.name = name;
        this.every = defEvery = every;
        this.months = defMonths = months;
    }

    public static Maint[] all() {
        Maint[] a = new Maint[DEF.length];
        for (int i = 0; i < a.length; i++) a[i] = new Maint((String) DEF[i][0], (String) DEF[i][1], (Integer) DEF[i][2], (Integer) DEF[i][3]);
        return a;
    }

    public Maint copy() {
        Maint m = new Maint(id, name, defEvery, defMonths);
        m.set(this);
        return m;
    }

    public void set(Maint o) {
        every = o.every;
        months = o.months;
        last = o.last;
        at = o.at;
    }

    /** 남은 양. 거리와 달 가운데 비율로 먼저 닥치는 쪽이 value, 나머지가 other. */
    public static final class Left {
        public int value, other;
        public boolean km, hasOther, soon, late;
        public double part;
    }

    /** odo -1은 누적 거리를 모름, month 0은 시계를 모름. 셀 수 없으면 null. */
    public Left left(int odo, int month) {
        boolean k = every > 0 && last >= 0 && odo >= 0, t = months > 0 && at >= 0 && month > 0;
        if (!k && !t) return null;
        int kv = last + every - odo, tv = at + months - month;
        double kf = k ? kv / (double) every : 0, tf = t ? tv / (double) months : 0;
        Left l = new Left();
        l.km = k && (!t || kf <= tf);
        l.value = l.km ? kv : tv;
        l.other = l.km ? tv : kv;
        l.hasOther = k && t;
        l.part = l.km ? kf : tf;
        l.late = k && kv < 0 || t && tv < 0;
        l.soon = k && (kv <= 1000 || kf <= .1) || t && (tv <= 1 || tf <= .1);
        return l;
    }
}

package com.stinger.dashboard.core;

/** 화면에 나오는 값 하나: 이름, 단위, 나올 수 있는 범위, 가져올 수 있는 곳들. */
public final class Item {
    public static final int NUM = 0, LEVER = 1, SELECT = 2, TIME = 3, LEFT = 4, SINCE = 5;

    public final String id, name, unit;
    public final int dec, kind;
    public final double lo, hi;
    /** 빠른 값은 2.5초, 느린 값은 60초 동안 새 신호가 없으면 "—". */
    public final boolean fast;
    public final Src[] src;
    /** SELECT 항목의 0과 1에 붙는 이름, 그리고 1인 원본 값을 고르는 줄의 이름. */
    public String off, on, ask;

    Item(String id, String name, String unit, int dec, double lo, double hi, boolean fast, int kind, Src... src) {
        this.id = id;
        this.name = name;
        this.unit = unit;
        this.dec = dec;
        this.lo = lo;
        this.hi = hi;
        this.fast = fast;
        this.kind = kind;
        this.src = src;
    }

    Item labels(String off, String on, String ask) {
        this.off = off;
        this.on = on;
        this.ask = ask;
        return this;
    }

    public Src find(String key) {
        for (Src s : src) if (s.key.equals(key)) return s;
        return null;
    }

    /** 차에 물어봐야만 나오는 값. 이 버전은 묻지 않는다. */
    public boolean diagOnly() {
        for (Src s : src) if (s.type != Src.DIAG) return false;
        return true;
    }
}

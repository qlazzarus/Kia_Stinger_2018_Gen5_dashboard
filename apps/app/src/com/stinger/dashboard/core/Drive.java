package com.stinger.dashboard.core;

/** 주행 기록(CSV)의 첫 줄과 한 줄을 만든다. 없는 값은 빈칸이고, 빼기 표시는 엑셀이 읽는 "-"를 쓴다. */
public final class Drive {
    /** GPS가 알려 준 위치. 모르는 것은 NaN. */
    public static final class Fix {
        public double lat, lon, alt = Double.NaN, kmh = Double.NaN, dir = Double.NaN, acc = Double.NaN;
    }

    private Drive() {}

    /** 맨 앞의 표시는 엑셀이 한글을 제대로 읽게 한다. */
    public static String header() {
        StringBuilder b = new StringBuilder("\uFEFF날짜,시각,위도,경도,고도(m),GPS 속도(km/h),방향(°),GPS 오차(m)");
        for (Item i : Items.ALL.values()) {
            if (i.diagOnly()) continue;
            b.append(',').append(i.name);
            if (i.kind == Item.SELECT) b.append("(1=").append(i.on).append(')');
            else if (i.kind == Item.TIME) b.append("(초)");
            else if (i.unit.length() > 0) b.append('(').append(i.unit).append(')');
        }
        return b.append("\r\n").toString();
    }

    /** time은 "날짜,시각" 두 칸이다. 엑셀은 한 칸에 있으면 초를 보여 주지 않는다. f가 null이면 위치 칸을 비운다. */
    public static void row(StringBuilder b, String time, Fix f, Model m) {
        b.append(time).append(',');
        num(b, f == null ? Double.NaN : f.lat, 6);
        num(b.append(','), f == null ? Double.NaN : f.lon, 6);
        num(b.append(','), f == null ? Double.NaN : f.alt, 0);
        num(b.append(','), f == null ? Double.NaN : f.kmh, 1);
        num(b.append(','), f == null ? Double.NaN : f.dir, 0);
        num(b.append(','), f == null ? Double.NaN : f.acc, 0);
        for (Item i : Items.ALL.values()) {
            if (i.diagOnly()) continue;
            b.append(',');
            double v = m.shown(i.id);
            if (i.kind == Item.LEVER) {
                if (!Double.isNaN(v)) b.append(Cfg.LEVERS.charAt((int) v));
            } else if (i.kind == Item.TIME) num(b, v / 1000, 0);
            else num(b, v, 3);
        }
        b.append("\r\n");
    }

    /** 소수 n자리까지. 끝의 0은 뺀다. */
    public static void num(StringBuilder b, double v, int n) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return;
        long k = 1;
        for (int i = 0; i < n; i++) k *= 10;
        long r = Math.round(Math.abs(v) * k);
        if (v < 0 && r != 0) b.append('-');
        b.append(r / k);
        long f = r % k;
        if (f == 0) return;
        b.append('.');
        while (f > 0) {
            k /= 10;
            b.append((char) ('0' + f / k));
            f %= k;
        }
    }
}

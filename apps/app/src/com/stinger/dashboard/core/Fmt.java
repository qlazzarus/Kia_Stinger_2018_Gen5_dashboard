package com.stinger.dashboard.core;

/** 숫자를 화면 글자로. 빼기 표시는 "−"를 쓴다. */
public final class Fmt {
    private Fmt() {}

    /** 소수 n자리. 반올림해서 0이면 빼기 표시를 붙이지 않는다. */
    public static String dec(double v, int n) {
        long k = 1;
        for (int i = 0; i < n; i++) k *= 10;
        long r = Math.round(Math.abs(v) * k);
        StringBuilder b = new StringBuilder(12);
        if (v < 0 && r != 0) b.append('−');
        b.append(r / k);
        if (n > 0) {
            String f = Long.toString(r % k);
            b.append('.');
            for (int i = f.length(); i < n; i++) b.append('0');
            b.append(f);
        }
        return b.toString();
    }

    /** 더하기 표시도 붙인다. */
    public static String signed(double v, int n) {
        String s = dec(v, n);
        return s.charAt(0) == '−' || isZero(s) ? s : "+" + s;
    }

    private static boolean isZero(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= '1' && s.charAt(i) <= '9') return false;
        return true;
    }

    /** 세 자리마다 쉼표. */
    public static String comma(long v) {
        String s = Long.toString(Math.abs(v));
        StringBuilder b = new StringBuilder(s);
        for (int i = s.length() - 3; i > 0; i -= 3) b.insert(i, ',');
        return v < 0 ? "−" + b : b.toString();
    }

    /** 식에 쓰는 수. 소수 다섯 자리까지, 끝의 0은 뺀다. */
    public static String num(double v) {
        String s = dec(v, 5);
        int n = s.length();
        while (s.charAt(n - 1) == '0') n--;
        if (s.charAt(n - 1) == '.') n--;
        return s.substring(0, n);
    }

    public static String hm(double ms) {
        long m = (long) (ms / 60000);
        return m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
    }

    /** 항목의 화면 글자. 값이 없으면 null. */
    public static String item(Item i, double v) {
        if (Double.isNaN(v)) return null;
        if (i.kind == Item.SELECT) return v > .5 ? i.on : i.off;
        if (i.kind == Item.TIME) return hm(v);
        if (i.kind == Item.LEVER) return String.valueOf(Cfg.LEVERS.charAt((int) v));
        return i.id.equals("boost") || i.id.equals("ba") ? signed(v, i.dec) : dec(v, i.dec);
    }

    public static String hex2(int v) {
        String h = Integer.toHexString(v & 255).toUpperCase(java.util.Locale.US);
        return h.length() < 2 ? "0" + h : h;
    }
}

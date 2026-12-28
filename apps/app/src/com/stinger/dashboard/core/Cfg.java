package com.stinger.dashboard.core;

import java.util.Properties;

/** 항목 하나의 설정: 어디서 어떻게 읽는지와, 실차에서 맞는 값인지 확인했는지. */
public final class Cfg {
    public static final String OFF = "off";
    public static final String LEVERS = "PRND";
    private static final int[] MAP_DEF = {0, 7, 6, 5};

    public String src;
    public int at, rd;
    public double mul, add;
    /** SELECT 항목에서 "켜짐"인 원본 값. */
    public int on = 1;
    /** 레버 원본 값. P, R, N, D 순서이고 -1은 정하지 않음. */
    public int[] map = MAP_DEF.clone();
    public boolean ok;

    /** 처음 설정. */
    public static Cfg def(Item i) {
        Cfg c = new Cfg();
        c.use(i, i.src[0].key);
        return c;
    }

    /** 다른 출처의 처음 설정. 값이 없을 때 다음 출처로 넘어갈 때 쓴다. */
    public static Cfg fromSrc(Item i, Src s) {
        Cfg c = new Cfg();
        c.set(s);
        return c;
    }

    private void set(Src s) {
        src = s.key;
        at = s.at;
        rd = s.rd;
        mul = s.mul;
        add = s.add;
        map = s.map != null ? s.map.clone() : MAP_DEF.clone();
    }

    /** 가져올 곳을 바꾸면 읽는 식도 그곳의 처음 식으로 돌아간다. */
    public void use(Item i, String key) {
        Src s = i.find(key);
        if (s == null) {
            src = OFF;
            at = 0;
            rd = 0;
            mul = 1;
            add = 0;
            map = MAP_DEF.clone();
            return;
        }
        set(s);
    }

    public Cfg copy() {
        Cfg c = new Cfg();
        c.src = src;
        c.at = at;
        c.rd = rd;
        c.mul = mul;
        c.add = add;
        c.on = on;
        c.map = map.clone();
        c.ok = ok;
        return c;
    }

    /** 확인 표시를 뺀 나머지가 같은지. */
    public boolean same(Cfg o) {
        return src.equals(o.src) && at == o.at && rd == o.rd && mul == o.mul && add == o.add && on == o.on && java.util.Arrays.equals(map, o.map);
    }

    void save(Properties p, String id) {
        p.setProperty("c." + id, src + "|" + at + "|" + rd + "|" + mul + "|" + add + "|" + on + "|" + map[0] + "," + map[1] + "," + map[2] + "," + map[3] + "|" + (ok ? 1 : 0));
    }

    /** 없거나 못 읽으면 처음 설정. */
    static Cfg load(Properties p, Item i) {
        Cfg c = def(i);
        String v = p.getProperty("c." + i.id);
        if (v == null) return c;
        try {
            String[] a = v.split("\\|");
            Cfg n = new Cfg();
            n.src = a[0];
            Src s = OFF.equals(n.src) ? null : i.find(n.src);
            if (s == null && !OFF.equals(n.src)) return c;
            n.rd = clamp(Integer.parseInt(a[2]), 0, Src.READ.length - 1);
            int maxAt = s != null && (s.type == Src.OBD || Obd.has(s.can)) ? 63 : Math.max(0, 7 - (Src.width(n.rd) - 1));
            n.at = clamp(Integer.parseInt(a[1]), 0, maxAt);
            n.mul = Double.parseDouble(a[3]);
            n.add = Double.parseDouble(a[4]);
            n.on = Integer.parseInt(a[5]);
            String[] m = a[6].split(",");
            for (int k = 0; k < 4; k++) n.map[k] = Integer.parseInt(m[k]);
            n.ok = "1".equals(a[7]);
            if (Double.isNaN(n.mul) || Double.isInfinite(n.mul) || Double.isNaN(n.add) || Double.isInfinite(n.add)) return c;
            return n;
        } catch (RuntimeException e) {
            return c;
        }
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}

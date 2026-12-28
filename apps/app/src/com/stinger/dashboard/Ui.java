package com.stinger.dashboard;

import android.content.Intent;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import com.stinger.dashboard.core.AutoShow;
import com.stinger.dashboard.core.Cfg;
import com.stinger.dashboard.core.Fmt;
import com.stinger.dashboard.core.Item;
import com.stinger.dashboard.core.Items;
import com.stinger.dashboard.core.Maint;
import com.stinger.dashboard.core.Model;
import com.stinger.dashboard.core.Obd;
import com.stinger.dashboard.core.Src;
import com.stinger.dashboard.core.UiFx;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 여섯 화면과 값 수정, 숫자판. 배치는 ui-mockup.html을 따른다(800×480에서 상태표시줄 55를 뺀 800×425).
 * 그릴 때마다 누를 수 있는 자리를 새로 모으고, 누르면 그 자리의 이름으로 act()를 부른다.
 */
final class Ui {
    static final int W = 800, H = 425;
    private static final int DRIVE = 0, DPF = 1, ECO = 2, TYRE = 3, MNT = 4, SIG = 5, LINK = 5;
    private static final int[] TAB_W = {90, 176, 96, 160, 118, 160};
    private static final String[] TAB = {"주행", "DPF", "에코", "타이어·배터리", "정비", "신호 확인"};
    private static final int ON = 1, OFF = 2, GO = 4, BOLD = 8, BIG = 16;
    private static final String NO_ENGINE = "내비가 엔진 신호를 보내지 않아 OBD 어댑터가 필요합니다 (신호 확인 → 연결)";
    private static final String VERSION = "2.4";

    private final Core core;
    private final Model m;
    private final View view;
    private Gx g;
    private String press;

    private int tab, grp;
    private Edit ed;
    private Pad pad;
    private MaintEdit mt;
    private boolean obdView;
    private String saved = "", note = "";
    private double rpmBar, boostBar, rpmGhost, boostGhost;
    /** 막대를 부드럽게 움직일 때 쓰는 지난 그리기 시각(ms). 4fps처럼 간격이 바뀌어도 같은 속도를 유지한다. */
    private long barAt;
    private final AutoShow auto = new AutoShow();

    private static final class Hit {
        final RectF r;
        final String a;

        Hit(RectF r, String a) {
            this.r = r;
            this.a = a;
        }
    }

    private final ArrayList<Hit> hits = new ArrayList<Hit>();

    /** 고치는 중인 항목. left, km, start는 저장할 때만 반영한다. */
    private static final class Edit {
        Item i;
        Cfg c;
        boolean back;
        double left = Double.NaN, start = Double.NaN;
        int km = -1;
    }

    private static final class Pad {
        String f, s;
        /** fresh: 첫 숫자가 원래 값을 지우고 새로 쓴다. neg: 그 전에 부호 단추로 −를 골랐다. */
        boolean fresh = true, neg;
        int tab;
    }

    private static final class MaintEdit {
        Maint c;
        boolean done;
    }

    Ui(Core core, View view) {
        this.core = core;
        this.view = view;
        m = core.model;
    }

    // ---- 누르기

    String hit(float x, float y) {
        for (int i = hits.size() - 1; i >= 0; i--) if (hits.get(i).r.contains(x, y)) return hits.get(i).a;
        return null;
    }

    boolean has(String a) {
        for (Hit h : hits) if (h.a.equals(a)) return true;
        return false;
    }

    static boolean repeats(String a) {
        return a.startsWith("mul:") || a.startsWith("add:") || a.startsWith("mev:") || a.startsWith("mmo:") || a.startsWith("mat:") || a.equals("d:b");
    }

    boolean back() {
        if (pad != null) {
            pad = null;
            return true;
        }
        if (ed != null) {
            act("cancel");
            return true;
        }
        if (mt != null) {
            mt = null;
            return true;
        }
        if (obdView) {
            obdView = false;
            return true;
        }
        return false;
    }

    /** 지금 열려 있는 것. 달라지면 단추 자리가 통째로 바뀐 것이다. */
    int layer() {
        return (ed != null ? 1 : 0) + (mt != null ? 2 : 0) + (pad != null ? 4 : 0) + (obdView ? 8 : 0);
    }

    /** 달리기 시작했거나 다른 화면으로 가면 고치던 것을 저장하지 않고 닫는다. */
    private void guard() {
        boolean can = m.parked();
        if (ed != null && ed.back && tab == SIG && !can) tab = DRIVE;
        if (tab != SIG || !can) ed = null;
        if (tab != MNT || !can) mt = null;
        if (tab != SIG || !can) obdView = false;
        if (pad != null && (!can || pad.tab != tab || ed == null && mt == null && tab != ECO)) pad = null;
        if (tab != SIG && tab != MNT) saved = "";
    }

    void act(String a) {
        guard();
        long aNow = SystemClock.elapsedRealtime();
        // 자동 화면이 도는 중에 사용자가 조작(페이지 선택 등)하면 즉시 자동을 끄고 그 조작을 그대로 처리한다
        if (auto.active() && auto.pick(aNow)) {
            m.s.autoShow = false;
            m.save = true;
            note = "자동 화면을 멈췄습니다";
        } else if (!auto.active()) {
            auto.touch(aNow);
        }
        int n = a.indexOf(':');
        String k = n < 0 ? a : a.substring(0, n), v = n < 0 ? "" : a.substring(n + 1);
        if (k.equals("tab")) {
            int t = Integer.parseInt(v);
            boolean start = auto.leave(tab, t, aNow, SIG);
            if (t != tab) saved = "";
            tab = t;
            if (start && !AutoShow.cycle(tab)) tab = AutoShow.ORDER[0];
            return;
        }
        if (k.equals("grp")) {
            grp = Integer.parseInt(v);
            saved = note = "";
            return;
        }
        if (!m.parked()) return;
        if (k.equals("obd")) {
            obdView = true;
            saved = note = "";
        } else if (k.equals("obdback")) {
            obdView = false;
        } else if (k.equals("obdscan")) {
            core.obd.startDiscovery();
        } else if (k.equals("obdforget")) {
            m.s.obdMac = "";
            m.s.obdUsb = "";
            m.save = true;
        } else if (k.equals("obddev")) {
            String id = v.toUpperCase(java.util.Locale.US);
            if (id.startsWith("USB:")) {
                m.s.obdUsb = id;
                m.s.obdMac = "";
            } else {
                m.s.obdMac = id;
                m.s.obdUsb = "";
            }
            m.save = true;
            core.obd.retry();
        } else if (k.equals("obdset")) {
            try {
                view.getContext().startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                note = "블루투스 설정을 열지 못했습니다";
            }
        } else if (k.equals("fuel")) {
            tab = SIG;
            grp = 1;
            open("left");
            ed.back = true;
        } else if (k.equals("open")) open(v);
        else if (k.equals("price")) pad("price", String.valueOf(m.s.price));
        else if (k.equals("ask")) {
            int c = core.askMissing();
            note = c == 0 ? "요청할 신호가 없거나 연결되지 않았습니다" : "신호 " + c + "종을 요청했습니다. 5초쯤 뒤 목록을 보세요";
        } else if (k.equals("export")) export();
        else if (k.equals("log")) {
            m.s.log = !m.s.log;
            m.save = true;
        } else if (k.equals("fx")) {
            m.s.uiFx = !m.s.uiFx;
            m.save = true;
            note = m.s.uiFx ? "UI 강화 효과를 켰습니다 (RPM·부스트·DPF 바와 숫자 강조)" : "UI 강화 효과를 껐습니다 (기본 화면)";
            saved = "";
        } else if (k.equals("autoshow")) {
            m.s.autoShow = !m.s.autoShow;
            m.save = true;
            auto.set(m.s.autoShow, aNow);
            note = m.s.autoShow ? "자동 화면을 켰습니다 — 설정을 나가거나 10초 뒤 5초마다 순환합니다" : "자동 화면을 껐습니다";
            saved = "";
        }
        else if (k.equals("mopen") || k.equals("mdone")) {
            for (Maint x : m.maint) {
                if (!x.id.equals(v)) continue;
                mt = new MaintEdit();
                mt.c = x.copy();
                mt.done = k.equals("mdone");
                if (mt.done) stamp(mt.c);
            }
            saved = "";
        } else if (k.equals("pad")) openPad(v);
        else if (k.equals("padx")) pad = null;
        else if (k.equals("padok")) padDone();
        else if (k.equals("d")) digit(v);
        else if (mt != null) maintAct(k, v);
        else if (ed != null) editAct(k, v);
    }

    private void export() {
        note = "복사하고 있습니다…";
        core.rec.export(new Recorder.Done() {
            @Override public void onDone(String s) {
                note = s;
                view.invalidate();
            }
        });
    }

    private void open(String id) {
        ed = new Edit();
        ed.i = Items.ALL.get(id);
        ed.c = m.cfg.get(id).copy();
        saved = "";
    }

    private int odo() {
        double o = m.shown("odo");
        return Double.isNaN(o) ? m.s.lastOdo : (int) Math.round(o);
    }

    /** 지금 거리와 이번 달을 넣는다. 모르는 것은 비운다. 예전 기록을 남기면 방금 바꾸고도 지난 것으로 나온다. */
    private void stamp(Maint c) {
        c.last = odo() >= 0 ? odo() : -1;
        c.at = m.month > 0 ? m.month : -1;
    }

    private void maintAct(String k, String v) {
        Maint c = mt.c;
        if (k.equals("cancel")) mt = null;
        else if (k.equals("save")) {
            for (Maint x : m.maint) if (x.id.equals(c.id)) x.set(c);
            m.save = true;
            saved = c.name;
            mt = null;
        } else if (k.equals("mnow")) stamp(c);
        else if (k.equals("reset")) {
            c.every = c.defEvery;
            c.months = c.defMonths;
        } else if (k.equals("mev")) c.every = Math.max(0, Math.min(300000, c.every + Integer.parseInt(v)));
        else if (k.equals("mmo")) c.months = Math.max(0, Math.min(240, c.months + Integer.parseInt(v)));
        else if (k.equals("mat") && m.month > 0) c.at = c.at < 0 ? m.month : Math.max(2000 * 12, Math.min(m.month, c.at + Integer.parseInt(v)));
    }

    private static double lim(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, Math.round(v * 1e5) / 1e5));
    }

    private void editAct(String k, String v) {
        Cfg c = ed.c, was = c.copy();
        if (k.equals("ok")) {
            c.ok = !c.ok;
            return;
        }
        if (k.equals("cancel")) {
            if (ed.back) tab = DRIVE;
            ed = null;
            return;
        }
        if (k.equals("save")) {
            double odo = m.shown("odo");
            m.cfg.put(ed.i.id, c);
            if (ed.i.id.equals("odo")) m.odoEdited(odo);
            if (!Double.isNaN(ed.left)) m.setLeft(ed.left);
            if (!Double.isNaN(ed.start)) m.s.startG = ed.start;
            if (ed.km >= 0) m.setSince(ed.km);
            m.save = true;
            saved = ed.i.name;
            if (ed.back) tab = DRIVE;
            ed = null;
            return;
        }
        if (k.equals("src")) c.use(ed.i, v);
        else if (k.equals("at")) c.at = Math.min(maxAt(c, ed.i.find(c.src)), Integer.parseInt(v));
        else if (k.equals("rd")) {
            c.rd = Integer.parseInt(v);
            c.at = Math.min(maxAt(c, ed.i.find(c.src)), c.at);
        } else if (k.equals("mul")) c.mul = lim(c.mul + Double.parseDouble(v), .001, 1000);
        else if (k.equals("add")) c.add = lim(c.add + Double.parseDouble(v), -1000, 1000);
        else if (k.equals("on")) c.on = Integer.parseInt(v);
        else if (k.equals("lev")) {
            int r = m.calc(ed.i, c).raw, p = Integer.parseInt(v);
            if (r < 0) return;
            for (int j = 0; j < 4; j++) if (c.map[j] == r) c.map[j] = -1;
            c.map[p] = r;
        } else if (k.equals("reset")) {
            Cfg d = Cfg.def(ed.i);
            d.ok = c.ok;
            ed.c = c = d;
        } else if (k.equals("full")) {
            ed.left = Items.TANK;
            c.ok = false;
        }
        // 식이 바뀌면 다시 "확인 전"
        if (!c.same(was)) c.ok = false;
    }

    // ---- 숫자판

    private void pad(String f, String s) {
        pad = new Pad();
        pad.f = f;
        pad.s = s;
        pad.tab = tab;
    }

    private void openPad(String f) {
        String s = "";
        if (ed != null) {
            if (f.equals("mul")) s = plain(ed.c.mul);
            else if (f.equals("add")) s = plain(ed.c.add);
            else if (f.equals("km")) s = Double.isNaN(since()) ? "" : plain(Math.rint(since()));
            else if (f.equals("start")) s = Double.isNaN(start()) ? "" : plain(Math.rint(start() * 10) / 10);
            else if (f.equals("left")) s = Double.isNaN(left()) ? "" : plain(Math.rint(left() * 10) / 10);
            else return;
        } else if (mt != null) {
            if (f.equals("every")) s = "" + mt.c.every;
            else if (f.equals("last")) s = mt.c.last < 0 ? "" : "" + mt.c.last;
            else return;
        } else return;
        pad(f, s);
    }

    private static String plain(double v) {
        return Fmt.num(v).replace('−', '-');
    }

    private double left() {
        return Double.isNaN(ed.left) ? m.shown("left") : ed.left;
    }

    private double start() {
        return Double.isNaN(ed.start) ? m.s.startG : ed.start;
    }

    private double since() {
        return ed != null && ed.km >= 0 ? ed.km : m.shown("km");
    }

    private double padValue() {
        try {
            return Double.parseDouble(pad.s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private boolean whole() {
        return pad.f.equals("km") || pad.f.equals("price") || pad.f.equals("every") || pad.f.equals("last");
    }

    private double padLo() {
        return pad.f.equals("mul") ? .001 : pad.f.equals("add") ? -1000 : pad.f.equals("price") ? 100 : 0;
    }

    private double padHi() {
        if (pad.f.equals("mul") || pad.f.equals("add")) return 1000;
        if (pad.f.equals("km")) return Math.min(9999, Math.max(0, m.s.lastOdo));
        if (pad.f.equals("start")) return 99;
        if (pad.f.equals("left")) return Items.TANK;
        if (pad.f.equals("price")) return 9999;
        if (pad.f.equals("every")) return 300000;
        return odo() < 0 ? 999999 : odo();
    }

    private boolean padOk() {
        double v = padValue();
        return v >= padLo() && v <= padHi();
    }

    private void digit(String v) {
        if (pad == null) return;
        String s = pad.s;
        if (v.equals("b")) {
            if (s.length() > 0) s = s.substring(0, s.length() - 1);
        } else if (v.equals("s")) {
            pad.neg = !s.startsWith("-");
            pad.s = pad.neg ? "-" + s : s.substring(1);
            return;
        } else {
            if (pad.fresh) s = pad.neg ? "-" : "";
            if (!(v.equals(".") && s.contains(".")) && s.length() < 9) s = (s.equals("0") || s.equals("-0")) && !v.equals(".") ? s.replace("0", v) : s + v;
        }
        pad.s = s;
        pad.fresh = false;
    }

    private void padDone() {
        if (pad == null || !padOk()) return;
        double v = whole() ? Math.round(padValue()) : padValue();
        String f = pad.f;
        pad = null;
        if (f.equals("price")) {
            m.s.price = (int) v;
            m.save = true;
        } else if (mt != null) {
            if (f.equals("every")) mt.c.every = (int) v;
            else if (f.equals("last")) mt.c.last = (int) v;
        } else if (ed != null) {
            Cfg was = ed.c.copy();
            if (f.equals("mul")) ed.c.mul = v;
            else if (f.equals("add")) ed.c.add = v;
            else {
                if (f.equals("km")) ed.km = (int) v;
                else if (f.equals("start")) ed.start = v;
                else ed.left = v;
                ed.c.ok = false;
            }
            if (!ed.c.same(was)) ed.c.ok = false;
        }
    }

    // ---- 그리기

    void draw(Gx gx, String pressed) {
        g = gx;
        press = pressed;
        long now = SystemClock.elapsedRealtime();
        if (m.s.autoShow != auto.on()) auto.set(m.s.autoShow, now);
        guard();
        // 자동 화면: 설정을 나갔거나 10초 조용하면 시작하고, 5초마다 주행→DPF→에코→타이어로 넘긴다
        int nt = auto.tick(now, tab, SIG, ed != null || pad != null || mt != null || obdView);
        if (nt != tab) {
            tab = nt;
            saved = "";
            note = "";
            guard();
        }
        hits.clear();
        g.rect(0, 0, W, H, 0, Gx.BG);
        switch (tab) {
            case DRIVE: drive(); break;
            case DPF: dpf(); break;
            case ECO: if (pad != null) padView(); else eco(); break;
            case TYRE: tyre(); break;
            case MNT: if (pad != null) padView(); else if (mt != null) maintEdit(); else maintList(); break;
            default: if (pad != null) padView(); else if (ed != null) edit(); else if (obdView) obdPage(); else signals(); break;
        }
        tabs();
    }

    private void tabs() {
        g.rect(0, 373, W, 1, 0, Gx.LINE);
        boolean rg = m.shown("regen") > .5, late = false;
        for (Maint x : m.maint) {
            Maint.Left l = x.left(odo(), m.month);
            if (l != null && l.late) late = true;
        }
        float x = 0;
        for (int i = 0; i < TAB.length; i++) {
            boolean on = i == tab, alert = i == DPF && rg || i == MNT && late;
            String s = i == DPF && rg ? "▲ DPF 재생 중" : i == MNT && late ? "▲ 정비" : TAB[i];
            if (("tab:" + i).equals(press)) g.rect(x, 374, TAB_W[i], 51, 0, Gx.CARD);
            if (on) g.rect(x, 373, TAB_W[i], 3, 0, Gx.ACCENT);
            g.text(s, x + TAB_W[i] / 2f, 407, 20, alert ? Gx.WARN : on ? Gx.INK : Gx.DIM, on || alert, Gx.CENTER, TAB_W[i] - 10);
            hits.add(new Hit(new RectF(x, 373, x + TAB_W[i], 425), "tab:" + i));
            x += TAB_W[i];
        }
    }

    private void lab(String s, float x, float y, int align) {
        g.text(s, x, y, 17, Gx.DIM, false, align, 420);
    }

    private int ink(String id) {
        return m.dim(id) ? Gx.DIM : Gx.INK;
    }

    private void tile(float x, float y, float w, float h, String label, String id, float size, float base) {
        tile(x, y, w, h, label, id, size, base, ink(id));
    }

    private void tile(float x, float y, float w, float h, String label, String id, float size, float base, int col) {
        g.rect(x, y, w, h, 6, Gx.PANEL);
        lab(label, x + 14, y + 26, Gx.LEFT);
        g.val(m.text(id), Items.ALL.get(id).unit, x + 14, y + base, size, 18, col, Gx.LEFT, w - 24);
    }

    /** 누를 수 있으면 자리를 등록하고 눌린 모양을 돌려준다. */
    private boolean spot(float x, float y, float w, float h, String a) {
        hits.add(new Hit(new RectF(x, y, x + w, y + h), a));
        return a.equals(press);
    }

    private void key(float x, float y, float w, float h, String a, String s, int f) {
        boolean off = (f & OFF) != 0, hot = (f & (ON | GO)) != 0 && !off, down = !off && spot(x, y, w, h, a);
        g.rect(x, y, w, h, 6, off ? Gx.BG : hot ? down ? Gx.FILL : Gx.INK : down ? Gx.EDGE : Gx.KEY);
        if (!hot) g.frame(x, y, w, h, 6, off ? Gx.LINE : Gx.EDGE);
        float size = (f & BIG) != 0 ? 28 : 18;
        g.text(s, x + w / 2, y + h / 2 + size * .36f, size, off ? Gx.MUTE : hot ? Gx.DARK : Gx.INK, hot || (f & BOLD) != 0, Gx.CENTER, w - 10);
    }

    /** 위에 작은 글자, 아래에 값이 있는 단추. */
    private void key2(float x, float y, float w, float h, String a, String small, String s, int f) {
        boolean off = (f & OFF) != 0, hot = (f & ON) != 0 && !off, down = !off && spot(x, y, w, h, a);
        g.rect(x, y, w, h, 6, off ? Gx.BG : hot ? Gx.INK : down ? Gx.EDGE : Gx.KEY);
        if (!hot) g.frame(x, y, w, h, 6, off ? Gx.LINE : Gx.EDGE);
        g.text(small, x + w / 2, y + 20, 15, off ? Gx.MUTE : hot ? 0xff55524c : Gx.DIM, false, Gx.CENTER, w - 6);
        g.text(s, x + w / 2, y + 42, 18, off ? Gx.MUTE : hot ? Gx.DARK : Gx.INK, hot, Gx.CENTER, w - 6);
    }

    /** 왼쪽에 이름, 오른쪽에 값이 있는 단추. */
    private void keyLR(float x, float y, float w, float h, String a, String l, String v, int f) {
        boolean off = (f & OFF) != 0, down = !off && spot(x, y, w, h, a);
        g.rect(x, y, w, h, 6, off ? Gx.BG : down ? Gx.EDGE : Gx.KEY);
        g.frame(x, y, w, h, 6, off ? Gx.LINE : Gx.EDGE);
        float n = g.text(v, x + w - 14, y + h / 2 + 6.5f, 18, off ? Gx.MUTE : Gx.INK, true, Gx.RIGHT, w * .5f);
        g.text(l, x + 14, y + h / 2 + 6, 17, off ? Gx.MUTE : Gx.DIM, false, Gx.LEFT, w - n - 38);
    }

    // ---- 주행

    private void drive() {
        double rpm = m.shown("rpm");
        boolean fx = m.s.uiFx;
        long now = SystemClock.elapsedRealtime();
        long dt = barAt <= 0 ? 100 : Math.max(30, Math.min(500, now - barAt));
        barAt = now;
        double norm = 100.0 / dt;               // 오름/내림 판정은 0.1초 기준으로 환산
        double aBar = 1 - Math.exp(-dt / 144.0);   // 0.1초에 .5만큼 따라가던 속도
        double aGhost = 1 - Math.exp(-dt / 786.0); // 0.1초에 .12만큼 따라가던 속도
        double oldRpm = rpmBar;
        rpmBar = Double.isNaN(rpm) ? 0 : rpmBar + (rpm - rpmBar) * aBar;
        double drpm = (rpmBar - oldRpm) * norm;
        rpmGhost += (rpmBar - rpmGhost) * aGhost;
        int rpmTrend = UiFx.trend(drpm, UiFx.RPM_STEP);
        double rpmRate = UiFx.rate(drpm, UiFx.RPM_FULL);
        double rpmHeat = fx ? UiFx.rpmHeat(rpm) : 0;
        g.rect(16, 12, 768, 22, 4, Gx.TRACK);
        float bw = (float) Math.min(768, rpmBar / 5000 * 768);
        float gw = (float) Math.min(768, rpmGhost / 5000 * 768);
        int col = !fx ? Gx.FILL : rpmHeat >= .66 ? Gx.ACCENT : rpmTrend == UiFx.UP ? Gx.WARN : rpmTrend == UiFx.DOWN ? Gx.VAC : Gx.FILL;
        // UI 강화: 내려갈 때 막대 색을 따라가는 옅은 꼬리를 막대 뒤에 남긴다
        if (fx && gw >= 8 && gw > bw + 3) g.rect(16 + bw - 1, 12, gw - bw + 1, 22, 4, UiFx.mix(col, Gx.BG, .55));
        if (bw >= 8) {
            g.rect(16, 12, bw, 22, 4, col);
            if (fx) {
                // 막대 끝의 밝은 띠: 막대 색을 밝힌 색. 오르내리는 동안 굵어지고, 높은 회전수에서는 숨쉬듯 오르내린다
                float cap = 3 + (rpmTrend != UiFx.FLAT ? 5 * (float) rpmRate : 0)
                    + (rpmHeat > 0 ? 4 * (float) (UiFx.pulse(now) * rpmHeat) : 0);
                cap = Math.min(cap, bw);
                g.rect(16 + bw - cap, 12, cap, 22, 2, UiFx.mix(col, 0xffffffff, .45));
            }
        }
        if (Double.isNaN(rpm) && core.noEngineSignal()) g.text(NO_ENGINE, 400, 28, 16, Gx.DIM, false, Gx.CENTER, 740);
        for (int i = 0; i < 5; i++) g.text("" + i, 16 + i * 153.6f, 54, 16, Gx.DIM, false, i == 0 ? Gx.LEFT : Gx.CENTER, 99);
        g.text("×1000  5", 784, 54, 16, Gx.DIM, false, Gx.RIGHT, 120);

        lab("기어", 16, 116, Gx.LEFT);
        g.val(m.gear(), null, 16, 191, 80, 0, Gx.INK, Gx.LEFT, 114);
        float w = g.text("락업", 16, 224, 17, Gx.DIM, false, Gx.LEFT, 60);
        g.val(m.text("lock"), null, 16 + w + 6, 225, 22, 0, Gx.INK, Gx.LEFT, 60);
        g.val(m.text("spd"), null, 243, 193, 120, 0, Gx.INK, Gx.CENTER, 206);
        g.text("km/h", 243, 224, 20, Gx.DIM, false, Gx.CENTER, 99);
        lab("rpm", 468, 110, Gx.RIGHT);
        int rpmInk = Gx.INK;
        if (fx && !Double.isNaN(rpm)) {
            if (rpmHeat >= .66) rpmInk = Gx.ACCENT;
            else if (rpmTrend == UiFx.UP) rpmInk = Gx.WARN;
            else if (rpmTrend == UiFx.DOWN) rpmInk = Gx.VAC;
        }
        g.val(Double.isNaN(rpm) ? null : Fmt.comma(Math.round(rpm)), null, 468, 146, 34, 0, rpmInk, Gx.RIGHT, 116);
        lab("순간 소모량", 468, 190, Gx.RIGHT);
        g.val(m.text("flow"), "L/h", 468, 224, 34, 18, Gx.INK, Gx.RIGHT, 116);

        g.rect(478, 70, 306, 192, 6, Gx.PANEL);
        lab("시동 후 연비", 492, 98, Gx.LEFT);
        g.val(m.text("eco"), "km/L", 770, 162, 68, 22, Gx.TRIP, Gx.RIGHT, 278);
        g.rect(492, 184, 278, 1, 0, Gx.LINE);
        lab("총소모량", 492, 211, Gx.LEFT);
        g.val(m.text("used"), "L", 492, 243, 26, 16, Gx.TRIP, Gx.LEFT, 84);
        lab("주행거리", 684, 211, Gx.RIGHT);
        g.val(m.text("dist"), "km", 684, 243, 26, 16, Gx.TRIP, Gx.RIGHT, 104);
        lab("주행시간", 770, 211, Gx.RIGHT);
        g.val(m.text("time"), null, 770, 243, 26, 0, Gx.TRIP, Gx.RIGHT, 80);

        boolean dte = Double.isNaN(m.shown("left")) && !Double.isNaN(m.shown("dte"));
        tile(16, 272, 184.5f, 88, dte ? "주행 가능" : "남은 연료", dte ? "dte" : "left", 42, 70);
        if (m.parked()) {
            if (spot(16, 272, 184.5f, 88, "fuel")) g.frame(17, 273, 182.5f, 86, 5, Gx.INK);
            g.frame(16, 272, 184.5f, 88, 6, Gx.EDGE);
        }
        // 디젤 냉각수 정상 범위 85~95°C: UI 강화일 때만 벗어난 값을 색과 테두리로 강조한다
        int coolInk = ink("cool"), coolEdge = 0;
        double cool = m.shown("cool");
        if (fx && !Double.isNaN(cool)) {
            int cs = UiFx.coolLevel(cool);
            if (cs == UiFx.COOL_COLD) { coolInk = Gx.VAC; coolEdge = Gx.VAC; }
            else if (cs == UiFx.COOL_WARM) { coolInk = Gx.WARN; coolEdge = Gx.WARN; }
            else if (cs == UiFx.COOL_HOT) { coolInk = Gx.ACCENT; coolEdge = Gx.ACCENT; }
        }
        tile(210.5f, 272, 184.5f, 88, "냉각수", "cool", 42, 70, coolInk);
        if (coolEdge != 0) g.frame(210.5f, 272, 184.5f, 88, 6, coolEdge);
        tile(405, 272, 184.5f, 88, "미션오일", "atf", 42, 70);
        tile(599.5f, 272, 184.5f, 88, vacuum() ? "부스트 (음압)" : "부스트", "boost", 42, 70);
    }

    private boolean vacuum() {
        double b = m.shown("boost");
        return !Double.isNaN(b) && Math.round(b * 100) <= -5;
    }

    // ---- DPF

    private void dpf() {
        Cfg sc = m.cfg.get("soot");
        double soot = m.shown("soot"), rg = m.shown("regen"), st = m.s.startG;
        boolean fx = m.s.uiFx;
        long now = SystemClock.elapsedRealtime();
        long dt = barAt <= 0 ? 100 : Math.max(30, Math.min(500, now - barAt));
        barAt = now;
        double norm = 100.0 / dt;
        double aBar = 1 - Math.exp(-dt / 144.0);
        double aGhost = 1 - Math.exp(-dt / 786.0);
        g.rect(16, 12, 418, 204, 6, Gx.PANEL);
        lab(sc.ok || sc.src.equals(Cfg.OFF) ? "DPF 잔량" : "DPF 잔량 (확인 전)", 32, 40, Gx.LEFT);
        g.val(m.text("soot"), "g", 32, 116, 84, 18, sc.ok && !m.dim("soot") ? Gx.INK : Gx.DIM, Gx.LEFT, 210);
        if (Double.isNaN(rg)) {
            g.text("재생 상태를", 418, 42, 22, Gx.INK, true, Gx.RIGHT, 180);
            g.text("읽을 수 없음", 418, 71, 22, Gx.INK, true, Gx.RIGHT, 180);
        } else if (rg > .5) {
            g.text("▲ 재생 중", 418, 42, 22, Gx.WARN, true, Gx.RIGHT, 180);
            g.text("가능하면 계속 주행하세요", 418, 66, 16, Gx.DIM, false, Gx.RIGHT, 190);
        } else g.text("재생 안 함", 418, 42, 22, Gx.INK, true, Gx.RIGHT, 180);
        g.rect(32, 152, 386, 18, 4, Gx.TRACK);
        float w = Double.isNaN(soot) ? 0 : (float) (Math.min(UiFx.SOOT_BAR, soot) / UiFx.SOOT_BAR * 386);
        if (w >= 8) {
            double sh = fx ? UiFx.sootHeat(soot) : 0;
            int sootCol = !fx ? Gx.FILL : sh >= .6 ? Gx.ACCENT : sh > 0 ? Gx.WARN : Gx.FILL;
            g.rect(32, 152, w, 18, 4, sootCol);
            if (fx && sh > 0) {
                float cap = 3 + (float) (UiFx.pulse(now) * 4 * sh);
                cap = Math.min(cap, w);
                g.rect(32 + w - cap, 152, cap, 18, 2, UiFx.mix(sootCol, 0xffffffff, .45));
            }
        }
        if (fx) {
            // 디젤 DPF는 16 g을 넘으면 재생을 시도한다(이례적으로 18 g). 그 기준선을 옅게 표시한다
            float rx = 32 + (float) (UiFx.SOOT_REGEN / UiFx.SOOT_BAR * 386);
            g.rect(rx - .75f, 145, 1.5f, 32, 0, Gx.EDGE);
            g.text("재생 시도 16g", rx + 4, 140, 13, Gx.DIM, false, Gx.LEFT, 100);
        }
        if (!Double.isNaN(st)) g.rect(32 + (float) (Math.min(UiFx.SOOT_BAR, st) / UiFx.SOOT_BAR * 386) - 1.5f, 145, 3, 32, 0, Gx.ACCENT);
        g.text("0", 32, 196, 16, Gx.DIM, false, Gx.LEFT, 40);
        g.text(Double.isNaN(st) ? "지난 재생 기록 없음" : "지난 재생 시작 " + Fmt.dec(st, 1) + " g", 418, 196, 16, Gx.DIM, false, Gx.RIGHT, 260);

        tile(444, 12, 165, 97, "DPF 온도", "dt", 38, 70);
        tile(619, 12, 165, 97, "DPF 차압", "dp", 38, 70);
        tile(444, 119, 165, 97, "재생 후 주행", "km", 38, 70);
        tile(619, 119, 165, 97, "흡기 온도", "iat", 38, 70);

        double b = m.shown("boost");
        double oldBoost = boostBar;
        boostBar = Double.isNaN(b) ? 0 : boostBar + (b - boostBar) * aBar;
        double db = (boostBar - oldBoost) * norm;
        boostGhost += (boostBar - boostGhost) * aGhost;
        double bh = fx ? UiFx.boostHeat(b) : 0;
        g.rect(16, 226, 768, 135, 6, Gx.PANEL);
        lab("부스트", 30, 268, Gx.LEFT);
        if (vacuum()) g.text("음압", 90, 268, 17, Gx.VAC, true, Gx.LEFT, 60);
        int bInk = Gx.INK;
        if (fx && !Double.isNaN(b)) {
            if (boostBar < 0) bInk = Gx.VAC;
            else if (bh >= .6) bInk = Gx.ACCENT;
            else if (bh > 0) bInk = Gx.WARN;
        }
        g.val(m.text("boost"), "bar", 768, 271, 38, 18, bInk, Gx.RIGHT, 220);
        g.rect(30, 285, 738, 14, 0, Gx.TRACK);
        // 실차 최대 부스트 1.53 bar(010B MAP 1바이트 255 kPa 상한), 최저 -0.44 bar → 눈금을 −0.8~+1.6 bar로 맞춘다.
        float zero = 30 + 246, bx = 30 + (float) ((Math.max(-0.8, Math.min(1.6, boostBar)) + 0.8) / 2.4 * 738);
        int bCol = Gx.FILL;
        if (!Double.isNaN(b)) {
            bCol = !fx ? (boostBar < 0 ? Gx.VAC : Gx.FILL) : boostBar < 0 ? Gx.VAC : bh >= .6 ? Gx.ACCENT : bh > 0 ? Gx.WARN : Gx.FILL;
        }
        if (fx) {
            // 잔상은 막대 색을 배경 쪽으로 어둡게 섞은 색
            float gx2 = 30 + (float) ((Math.max(-0.8, Math.min(1.6, boostGhost)) + 0.8) / 2.4 * 738);
            if (Math.abs(gx2 - bx) > 3) g.rect(Math.min(bx, gx2), 285, Math.abs(gx2 - bx), 14, 0, UiFx.mix(bCol, Gx.BG, .55));
        }
        if (!Double.isNaN(b)) {
            g.rect(Math.min(zero, bx), 285, Math.abs(bx - zero), 14, 0, bCol);
            if (fx) {
                int bTrend = UiFx.trend(db, UiFx.BOOST_STEP);
                double bRate = UiFx.rate(db, UiFx.BOOST_FULL);
                float span = Math.abs(bx - zero);
                if (span >= 4) {
                    float cap = 3 + (bTrend != UiFx.FLAT ? 5 * (float) bRate : 0)
                        + (bh > 0 ? 4 * (float) (UiFx.pulse(now) * bh) : 0);
                    cap = Math.min(cap, span);
                    g.rect(boostBar < 0 ? bx : bx - cap, 285, cap, 14, 0, UiFx.mix(bCol, 0xffffffff, .45));
                }
            }
        }
        g.rect(zero - 1, 280, 2, 24, 0, Gx.INK);
        g.text("공기량", 30, 321, 15, Gx.DIM, false, Gx.LEFT, 70);
        g.val(m.text("maf"), "g/s", 108, 321, 18, 15, Gx.INK, Gx.LEFT, 140);
        g.text("−0.8", 30, 346, 16, Gx.DIM, false, Gx.LEFT, 50);
        g.text("0 (대기압)", zero, 346, 16, Gx.DIM, false, Gx.CENTER, 100);
        g.text("+0.8", 30 + 492, 346, 16, Gx.DIM, false, Gx.CENTER, 50);
        g.text("+1.6", 768, 346, 16, Gx.DIM, false, Gx.RIGHT, 50);
    }

    // ---- 에코

    private static int ecoColor(int lv) {
        if (lv == UiFx.ECO_TOP) return UiFx.mix(Gx.TRIP, 0xffffffff, .35);
        if (lv == UiFx.ECO_GOOD) return Gx.TRIP;
        if (lv == UiFx.ECO_LOW) return Gx.WARN;
        if (lv == UiFx.ECO_POOR) return Gx.ACCENT;
        return Gx.MUTE;
    }

    private void eco() {
        double flow = m.shown("flow"), spd = m.shown("spd"), avg = m.shown("eco"), cost = m.cost(), dist = m.shown("dist");
        boolean fx = m.s.uiFx, none = Double.isNaN(flow) || Double.isNaN(spd), idle = !none && spd < .5, cut = !none && !idle && flow < .05, rg = m.shown("regen") > .5, can = m.parked();
        double v = none || idle || cut ? Double.NaN : Math.min(99.9, spd / flow);
        boolean good = !Double.isNaN(v) && !Double.isNaN(avg) && v >= avg;
        int ecoLv = fx && !Double.isNaN(v) ? UiFx.ecoLevel(v, avg) : UiFx.ECO_NONE;
        int ecoCol = ecoColor(ecoLv);
        int ecoEdge = ecoLv == UiFx.ECO_TOP || ecoLv == UiFx.ECO_GOOD ? Gx.TRIP : ecoLv == UiFx.ECO_LOW ? Gx.WARN : ecoLv == UiFx.ECO_POOR ? Gx.ACCENT : 0;
        g.rect(16, 12, 452, 166, 6, Gx.PANEL);
        if (ecoEdge != 0) g.frame(16, 12, 452, 166, 6, ecoEdge);
        lab(idle ? "지금 소모량" : "지금 연비", 30, 38, Gx.LEFT);
        if (cut) g.text("연료 차단", 30, 108, 56, Gx.TRIP, true, Gx.LEFT, 240);
        else if (none) g.val(null, null, 30, 110, 60, 0, Gx.INK, Gx.LEFT, 240);
        else g.val(idle ? m.text("flow") : Fmt.dec(v, 1), idle ? "L/h" : "km/L", 30, 114, 84, 18, idle || ecoLv == UiFx.ECO_NONE ? Gx.INK : ecoCol, Gx.LEFT, 240);
        if (none) right2("연료 신호를", "받지 못함", Gx.INK);
        else if (rg) {
            g.text("▲ DPF 재생 중", 454, 42, 22, Gx.WARN, true, Gx.RIGHT, 180);
            g.text("연비가 낮게 나옵니다", 454, 66, 16, Gx.DIM, false, Gx.RIGHT, 180);
        } else if (idle) g.text("정차 중", 454, 42, 22, Gx.INK, true, Gx.RIGHT, 180);
        else if (cut) right2("기름을", "쓰지 않음", Gx.TRIP);
        else if (!Double.isNaN(avg)) g.text(good ? "평균보다 좋음" : "평균보다 낮음", 454, 42, 22, good ? Gx.TRIP : ecoEdge != 0 ? ecoEdge : Gx.INK, true, Gx.RIGHT, 180);
        float w = g.text("시동 후 평균", 30, 163, 17, Gx.DIM, false, Gx.LEFT, 200);
        g.val(m.text("eco"), "km/L", 30 + w + 8, 163, 22, 16, Gx.INK, Gx.LEFT, 200);

        boolean down = can && spot(478, 12, 306, 166, "price");
        g.rect(478, 12, 306, 166, 6, down ? Gx.KEY : Gx.PANEL);
        if (can) g.frame(478, 12, 306, 166, 6, Gx.EDGE);
        lab("이번 주행 기름값", 492, 38, Gx.LEFT);
        g.val(Double.isNaN(cost) ? null : Fmt.comma(Math.round(cost / 10) * 10), "원", 770, 97, Double.isNaN(cost) ? 44 : 60, 22, Gx.TRIP, Gx.RIGHT, 278);
        g.rect(492, 112, 278, 1, 0, Gx.LINE);
        lab("1 km에", 492, 136, Gx.LEFT);
        g.val(Double.isNaN(cost) || !(dist >= .1) ? null : Fmt.comma(Math.round(cost / dist)), "원", 492, 166, 26, 16, Gx.TRIP, Gx.LEFT, 130);
        lab(can ? "경유 1 L · 고치기" : "경유 1 L", 770, 136, Gx.RIGHT);
        g.val(Fmt.comma(m.s.price), "원", 770, 166, 26, 16, Gx.TRIP, Gx.RIGHT, 140);

        graph(avg);
    }

    private void right2(String a, String b, int col) {
        g.text(a, 454, 42, 22, col, true, Gx.RIGHT, 180);
        g.text(b, 454, 71, 22, col, true, Gx.RIGHT, 180);
    }

    private void graph(double avg) {
        boolean fx = m.s.uiFx;
        long now = SystemClock.elapsedRealtime();
        g.rect(16, 188, 768, 173, 6, Gx.PANEL);
        lab("최근 2분 연비 (km/L)", 30, 214, Gx.LEFT);
        boolean any = false, rg = false;
        for (int i = 0; i < Model.BINS; i++) {
            any |= !Float.isNaN(m.bins[i]);
            rg |= m.binRegen[i];
        }
        float x = 770;
        if (fx) {
            if (rg) x = legend(x, "DPF 재생", Gx.WARN, false);
            x = legend(x, "아주 낮음", Gx.ACCENT, false);
            x = legend(x, "평균 미만", Gx.WARN, false);
            x = legend(x, "평균 이상", Gx.TRIP, false);
            x = legend(x, "아주 좋음", UiFx.mix(Gx.TRIP, 0xffffffff, .35), false);
            legend(x, "시동 후 평균", Gx.INK, true);
        } else {
            if (rg) x = legend(x, "DPF 재생", Gx.WARN, false);
            x = legend(x, "낮음", Gx.MUTE, false);
            x = legend(x, "평균보다 좋음", Gx.TRIP, false);
            legend(x, "시동 후 평균", Gx.INK, true);
        }
        float x0 = 72, bw = 698 / 60f, top = 220, zero = top + 100;
        g.rect(x0, top + 10, 698, 1, 0, Gx.LINE);
        g.rect(x0, top + 55, 698, 1, 0, Gx.LINE);
        double avgY = Double.isNaN(avg) || !any ? Double.NaN : zero - Math.min(30, avg) * 3;
        if (!any) g.text("연료 신호를 받으면 그립니다", x0 + 349, top + 84, 16, Gx.DIM, false, Gx.CENTER, 400);
        if (fx && !Double.isNaN(avgY)) g.rect(x0, (float) avgY + 1.5f, 698, 1, 0, UiFx.mix(Gx.TRIP, Gx.BG, .45));
        for (int i = 0; i < Model.BINS; i++) {
            float v = m.bins[i];
            if (v > 0) {
                int lv = fx ? UiFx.ecoLevel(v, avg) : UiFx.ECO_NONE;
                int col = fx ? ecoColor(lv) : v >= avg ? Gx.TRIP : Gx.MUTE;
                float bh = v * 3, bx = x0 + i * bw + 1.3f, bwd = bw - 2.6f;
                g.rect(bx, zero - bh, bwd, bh, 1.5f, col);
                if (fx && lv != UiFx.ECO_NONE && bh > 1) {
                    int topCol = i == Model.BINS - 1
                        ? UiFx.mix(col, 0xffffffff, .2 + .45 * UiFx.pulse(now))
                        : UiFx.mix(col, 0xffffffff, .4);
                    g.rect(bx, zero - bh, bwd, Math.min(3f, bh), 1.5f, topCol);
                }
            }
            if (m.binRegen[i]) g.rect(x0 + i * bw, top + 104, bw + .5f, 5, 0, Gx.WARN);
        }
        g.rect(x0, zero, 698, 1, 0, Gx.MUTE);
        if (!Double.isNaN(avgY)) {
            g.rect(x0, (float) avgY - 1, 698, 2, 0, Gx.INK);
            g.text(Fmt.dec(avg, 1), 64, (float) avgY + 5.5f, 16, Gx.INK, true, Gx.RIGHT, 40);
        }
        if (!(avgY - top < 28)) g.text("30+", 64, top + 15.5f, 16, Gx.DIM, false, Gx.RIGHT, 40);
        if (!(avgY - top > 82)) g.text("0", 64, zero + 5.5f, 16, Gx.DIM, false, Gx.RIGHT, 40);
        g.text("2분 전", x0, 347, 16, Gx.DIM, false, Gx.LEFT, 90);
        g.text("1분 전", x0 + 349, 347, 16, Gx.DIM, false, Gx.CENTER, 90);
        g.text("지금", 770, 347, 16, Gx.DIM, false, Gx.RIGHT, 90);
    }

    private float legend(float x, String s, int col, boolean line) {
        float w = g.text(s, x, 213, 16, Gx.DIM, false, Gx.RIGHT, 200);
        if (line) g.rect(x - w - 24, 207, 18, 2, 0, col);
        else g.rect(x - w - 18, 201, 12, 12, 2, col);
        return x - w - (line ? 40 : 34);
    }

    // ---- 타이어·배터리

    private Path car, glass, wheels;

    private void tyre() {
        wheel(16, 12, 0);
        wheel(485, 12, 1);
        wheel(16, 138, 2);
        wheel(485, 138, 3);
        if (car == null) {
            car = new Path();
            car.moveTo(45, 34);
            car.quadTo(75, 8, 105, 34);
            car.lineTo(112, 90);
            car.lineTo(112, 190);
            car.quadTo(112, 236, 75, 238);
            car.quadTo(38, 236, 38, 190);
            car.lineTo(38, 90);
            car.close();
            glass = new Path();
            glass.moveTo(48, 92);
            glass.quadTo(75, 78, 102, 92);
            glass.lineTo(97, 118);
            glass.lineTo(53, 118);
            glass.close();
            glass.moveTo(54, 184);
            glass.lineTo(96, 184);
            glass.lineTo(101, 206);
            glass.quadTo(75, 214, 49, 206);
            glass.close();
        }
        g.c.save();
        g.c.translate(325, 8);
        g.path(car, 2, Gx.MUTE);
        g.path(glass, 2, Gx.MUTE);
        for (int i = 0; i < 4; i++) g.rect(i % 2 == 0 ? 26 : 114, i < 2 ? 52 : 168, 10, 40, 3, Gx.DIM);
        g.c.restore();

        g.rect(16, 264, 768, 97, 6, Gx.PANEL);
        g.text("배터리", 30, 288, 17, Gx.DIM, true, Gx.LEFT, 90);
        String[] n = {"전압", "전류", "잔량", "온도", "수명", "용량"}, id = {"bv", "ba", "bs", "bt", "bh", "bc"};
        for (int i = 0; i < 6; i++) {
            float x = 30 + i * 123.3f, in = i > 0 ? 12 : 0;
            if (i > 0) g.rect(x, 296, 1, 54, 0, Gx.LINE);
            lab(n[i], x + in, 312, Gx.LEFT);
            g.val(m.text(id[i]), Items.ALL.get(id[i]).unit, x + in, 343, 30, 16, ink(id[i]), Gx.LEFT, 106);
        }
    }

    /** TPMS는 시동 직후 센서가 보고할 때까지 1~2분 걸린다. 어댑터가 붙어 기다리는 동안 보여 줄 문구. */
    private boolean tpmsWaiting() {
        return core.obd.status().startsWith("연결됨");
    }

    private void wheel(float x, float y, int i) {
        String p = m.text("tp" + i), t = m.text("tt" + i);
        g.rect(x, y, 299, 116, 6, Gx.PANEL);
        if (p == null && t == null && tpmsWaiting()) {
            g.text("연결 중", x + 149.5f, y + 71, 28, Gx.DIM, true, Gx.CENTER, 260);
            return;
        }
        float pw = g.width(p == null ? Gx.NONE : p, 50, p != null) + (p == null ? 0 : g.width("psi", 18, false) + 4);
        float tw = g.width(t == null ? Gx.NONE : t, 50, true) + (t == null ? 0 : g.width("°C", 18, false) + 4), sw = g.width("/", 36, false);
        float l = x + 149.5f - (pw + tw + sw + 28) / 2, b = y + 76;
        g.val(p, "psi", l, b, 50, 18, ink("tp" + i), Gx.LEFT, 160);
        g.text("/", l + pw + 14, b, 36, Gx.MUTE, false, Gx.LEFT, 40);
        g.val(t, "°C", l + pw + sw + 28, b, 50, 18, ink("tt" + i), Gx.LEFT, 160);
    }

    // ---- 정비

    private static int color(Maint.Left l) {
        return l.late ? Gx.LATE : l.soon ? Gx.WARN : Gx.INK;
    }

    private static String unit(boolean km, int v) {
        return (km ? "km " : "개월 ") + (v < 0 ? "지남" : "남음");
    }

    private void maintBar(Maint.Left l, float x, float y, float w) {
        g.rect(x, y, w, 6, 3, Gx.TRACK);
        if (l == null) return;
        float b = (float) Math.max(0, Math.min(1, l.part)) * w;
        if (b >= 3) g.rect(x, y, b, 6, 3, l.soon ? Gx.WARN : Gx.FILL);
    }

    private static String every(Maint c) {
        String a = c.every > 0 ? Fmt.comma(c.every) + " km" : "", b = c.months > 0 ? c.months + "개월" : "";
        return a.length() + b.length() == 0 ? "주기 없음" : a + (a.length() > 0 && b.length() > 0 ? " 또는 " : "") + b + "마다";
    }

    private void maintList() {
        final int odo = odo();
        boolean can = m.parked(), live = !Double.isNaN(m.shown("odo"));
        float w = g.text("누적 거리", 16, 29, 17, Gx.DIM, false, Gx.LEFT, 120);
        w += 8 + g.val(odo < 0 ? null : Fmt.comma(odo), "km", 16 + w + 8, 30, 20, 17, Gx.INK, Gx.LEFT, 200);
        if (!live) lab(odo < 0 ? "(아직 받지 못함)" : "(마지막으로 받은 값)", 16 + w + 8, 29, Gx.LEFT);
        lab(saved.length() > 0 ? "저장했습니다: " + saved : can ? "항목을 누르면 고칠 수 있습니다" : "정차하면 고칠 수 있습니다", 784, 29, Gx.RIGHT);

        Maint[] a = m.maint.clone();
        Arrays.sort(a, new Comparator<Maint>() {
            @Override public int compare(Maint x, Maint y) {
                Maint.Left p = x.left(odo, m.month), q = y.left(odo, m.month);
                return Double.compare(p == null ? 9 : p.part, q == null ? 9 : q.part);
            }
        });
        Maint h = a[0];
        Maint.Left l = h.left(odo, m.month);
        g.rect(16, 44, 262, 317, 6, Gx.PANEL);
        lab(l == null ? "기록을 넣어 주세요" : "가장 먼저 할 것", 30, 74, Gx.LEFT);
        g.text(h.name, 30, 107, 26, Gx.INK, true, Gx.LEFT, 234);
        if (l != null) {
            float x = 30;
            if (l.late || l.soon) x += g.text("▲", x, 160, 28, color(l), true, Gx.LEFT, 40) + 6;
            g.val(Fmt.comma(Math.abs(l.value)), unit(l.km, l.value), x, 160, 46, 18, color(l), Gx.LEFT, 264 - x);
            maintBar(l, 30, 177, 234);
            lab(every(h), 30, 212, Gx.LEFT);
            if (h.last >= 0) lab("마지막 " + Fmt.comma(h.last) + " km", 30, 238, Gx.LEFT);
        } else {
            lab("교환 기록이 없습니다", 30, 144, Gx.LEFT);
            lab(every(h), 30, 170, Gx.LEFT);
        }
        key(30, 291, 148, 56, "mdone:" + h.id, "교환했어요", can && odo >= 0 ? GO : OFF);
        key(186, 291, 78, 56, "mopen:" + h.id, "고치기", can ? 0 : OFF);
        for (int i = 1; i < a.length; i++) {
            float x = 288 + (i - 1) % 2 * 253, y = 44 + (i - 1) / 2 * 109;
            card(a[i], a[i].left(odo, m.month), x, y, can);
        }
    }

    private void card(Maint c, Maint.Left l, float x, float y, boolean can) {
        boolean down = can && spot(x, y, 243, 99, "mopen:" + c.id);
        g.rect(x, y, 243, 99, 6, !can ? Gx.PANEL : down ? Gx.EDGE : Gx.CARD);
        if (can) g.frame(x, y, 243, 99, 6, Gx.EDGE);
        float o = 0;
        if (l != null && l.hasOther) o = g.text("또는 " + Fmt.comma(Math.abs(l.other)) + (l.km ? "개월" : " km") + (l.other < 0 ? " 지남" : ""), x + 230, y + 26, 16, Gx.DIM, false, Gx.RIGHT, 120) + 8;
        g.text(c.name, x + 13, y + 26, 18, Gx.INK, false, Gx.LEFT, 217 - o);
        if (l == null) g.text(c.every > 0 || c.months > 0 ? "기록 없음" : "주기 없음", x + 13, y + 60, 20, Gx.DIM, false, Gx.LEFT, 200);
        else {
            float s = x + 13;
            if (l.late || l.soon) s += g.text("▲", s, y + 62, 20, color(l), true, Gx.LEFT, 40) + 5;
            g.val(Fmt.comma(Math.abs(l.value)), unit(l.km, l.value), s, y + 63, 28, 18, color(l), Gx.LEFT, x + 230 - s);
        }
        maintBar(l, x + 13, y + 80, 217);
    }

    private void head(String title, String s, boolean warn) {
        g.text(title, 16, 34, 20, Gx.INK, true, Gx.LEFT, 330);
        g.text(s, 784, 34, 16, warn ? Gx.WARN : Gx.DIM, false, Gx.RIGHT, 430);
    }

    private boolean blind() {
        return Double.isNaN(m.shown("spd"));
    }

    private String parkedNote() {
        return blind() ? "▲ 속도를 알 수 없습니다. 꼭 정차한 뒤 고치세요" : "출발하면 저장하지 않고 닫힙니다";
    }

    /** −, 값, + 한 줄. 값을 누르면 숫자판이 열린다. */
    private void step(float x, float y, float w, float side, String a, String amount, String v, String padKey, int f, float size) {
        key(x, y, side, 52, a + ":-" + amount, "−", f | BIG);
        float mw = w - side * 2 - 8;
        if (padKey == null) {
            g.rect(x + side + 4, y, mw, 52, 6, Gx.PANEL);
            g.text(v, x + w / 2, y + 33, size, Gx.INK, true, Gx.CENTER, mw - 8);
        } else key(x + side + 4, y, mw, 52, "pad:" + padKey, v, f | BOLD);
        key(x + w - side, y, side, 52, a + ":" + amount, "+", f | BIG);
    }

    private void maintEdit() {
        Maint c = mt.c;
        int odo = odo();
        Maint.Left l = c.left(odo, m.month);
        head(c.name + " 기록", mt.done ? "지금 거리와 날짜를 넣었습니다. 맞으면 저장하세요" : parkedNote(), mt.done || blind());
        String[] n = {"교환 주기", "기간", "마지막 교환", "교환한 때"};
        for (int i = 0; i < 4; i++) lab(n[i], 16, 82 + i * 62, Gx.LEFT);
        step(112, 50, 414, 60, "mev", "1000", c.every > 0 ? Fmt.comma(c.every) + " km" : "거리 안 봄", "every", 0, 20);
        step(112, 112, 414, 60, "mmo", "1", c.months > 0 ? c.months + "개월" : "기간 안 봄", null, 0, 20);
        key(112, 174, 414, 52, "pad:last", c.last < 0 ? "눌러서 거리 넣기" : Fmt.comma(c.last) + " km", BOLD);
        step(112, 236, 414, 60, "mat", "1", m.month == 0 ? "시계가 맞지 않음" : c.at < 0 ? "기록 없음" : c.at / 12 + "년 " + (c.at % 12 + 1) + "월", null, m.month == 0 ? OFF : 0, 20);

        g.rect(540, 50, 244, 238, 6, Gx.PANEL);
        if (c.last >= 0 && odo >= 0) g.text("교환 후 " + Fmt.comma(odo - c.last) + " km 달림", 662, 78, 17, Gx.DIM, false, Gx.CENTER, 224);
        if (c.at >= 0 && m.month > 0) g.text(m.month - c.at + "개월 지남", 662, 103, 17, Gx.DIM, false, Gx.CENTER, 224);
        g.text("다음 교환까지", 662, 140, 17, Gx.DIM, false, Gx.CENTER, 224);
        if (l == null) g.val(null, null, 662, 178, 34, 0, Gx.INK, Gx.CENTER, 220);
        else {
            g.val(Fmt.comma(Math.abs(l.value)), unit(l.km, l.value), 662, 178, 34, 18, color(l), Gx.CENTER, 222);
            if (l.hasOther) g.text("또는 " + Fmt.comma(Math.abs(l.other)) + (l.km ? "개월 " : " km ") + (l.other < 0 ? "지남" : "남음"), 662, 205, 17, Gx.DIM, false, Gx.CENTER, 224);
        }
        boolean now = odo >= 0 && c.last == odo && (m.month == 0 || c.at == m.month);
        key(552, 228, 220, 48, "mnow", "지금 교환했어요", odo < 0 && m.month == 0 ? OFF : now ? ON : 0);
        foot("처음 주기로");
    }

    private void foot(String reset) {
        key(16, 298, 150, 52, "reset", reset, 0);
        key(474, 298, 150, 52, "cancel", "취소", 0);
        key(634, 298, 150, 52, "save", "저장", GO);
    }

    // ---- 신호 확인

    private void signals() {
        boolean can = m.parked();
        float w = (768 - 30) / 6f;
        for (int i = 0; i < 6; i++) key(16 + i * (w + 6), 12, w, 48, "grp:" + i, i == LINK ? "연결" : Items.GROUPS[i], grp == i ? ON : 0);
        if (grp == LINK) {
            link(can);
            return;
        }
        Item[] a = Items.BY_GROUP[grp];
        for (int i = 0; i < a.length; i++) row(a[i], 16 + i % 2 * 390, 68 + i / 2 * 55, can);
        String s = saved.length() > 0 ? "저장했습니다: " + saved : state();
        if (s == null) s = can ? "고칠 항목을 누르세요" : "정차하면 항목을 눌러 고칠 수 있습니다";
        int ok = 0;
        for (Cfg c : m.cfg.values()) if (c.ok) ok++;
        g.text(s, 16, 356, 17, s.startsWith("▲") ? Gx.WARN : Gx.DIM, false, Gx.LEFT, 520);
        lab((m.liveSignals() > 0 ? "기록 중 · " : "") + "확인한 값 " + ok + "/" + Items.ALL.size(), 784, 356, Gx.RIGHT);
    }

    /** 신호가 안 올 때 어디까지 됐는지. 잘 오면 null. */
    private String state() {
        if (!core.link.up()) return "▲ 내비의 신호 서비스에 연결하지 못했습니다";
        if (!core.everReceived()) return "▲ 연결했지만 아직 온 신호가 없습니다. 시동 상태를 확인하세요";
        if (core.arriving() == 0) return "▲ 신호가 끊겼습니다. 시동 상태를 확인하세요";
        return core.noEngineSignal() ? "▲ " + NO_ENGINE : null;
    }

    private void row(Item i, float x, float y, boolean can) {
        Cfg c = m.cfg.get(i.id);
        Model.Val v = m.calc(i, c);
        Src sel = i.find(c.src);
        Src q = v.src != null ? v.src : sel;
        Cfg sc = q == sel || sel == null ? c : Cfg.fromSrc(i, q);
        boolean open = can && !i.diagOnly(), down = open && spot(x, y, 378, 52, "open:" + i.id);
        g.rect(x, y, 378, 52, 6, !open ? Gx.PANEL : down ? Gx.EDGE : Gx.CARD);
        if (open) g.frame(x, y, 378, 52, 6, Gx.EDGE);
        boolean odd = Model.odd(i, v.value);
        String s = Fmt.item(i, v.value);
        g.text(i.name + (c.ok ? " ✓" : ""), x + 12, y + 21, 18, Gx.DIM, false, Gx.LEFT, 190);
        g.val(s == null ? null : (odd ? "▲ " : "") + s, i.unit, x + 366, y + 22, 21, 16, m.dim(i.id) ? Gx.DIM : Gx.INK, Gx.RIGHT, 170);
        if (i.diagOnly()) {
            g.text("차에 물어봐야 나오는 값 · 이 버전에는 없음", x + 12, y + 43, 15, Gx.MUTE, false, Gx.LEFT, 354);
            return;
        }
        if (q == null) {
            g.text("사용 안 함", x + 12, y + 43, 15, Gx.DIM, false, Gx.LEFT, 354);
            return;
        }
        if (q.type == Src.APP) {
            g.text(q.how, x + 12, y + 43, 15, Gx.DIM, false, Gx.LEFT, 354);
            return;
        }
        boolean obd = Obd.has(q.can);
        if (obd) g.mono("OBD " + Obd.cmd(q.can), x + 12, y + 43, 15, Gx.DIM, false, Gx.LEFT);
        else g.mono("0x" + Integer.toHexString(q.can).toUpperCase(java.util.Locale.US), x + 12, y + 43, 15, Gx.DIM, false, Gx.LEFT);
        Model.Frame f = m.frame(q.can);
        boolean na = obd && core.obd.unavailable(q.can);
        boolean tp = (i.id.startsWith("tp") || i.id.startsWith("tt")) && tpmsWaiting();
        if (f == null) {
            g.text(na ? "미지원" : tp ? "연결 중" : "받은 값 없음", x + 366, y + 43, 15, Gx.DIM, false, Gx.RIGHT, 200);
            return;
        }
        int n = obd ? 6 : 8, need = Src.width(sc.rd);
        int start = obd ? Math.max(0, Math.min(sc.at - 2, f.d.length - n)) : 0;
        float bx = obd ? x + 112 : x + 82, step = obd ? 23 : 26;
        for (int k = 0; k < n && start + k < f.d.length; k++) {
            int idx = start + k;
            boolean use = idx >= sc.at && idx < sc.at + need;
            g.mono(Fmt.hex2(f.d[idx]), bx, y + 43, 15, use ? Gx.INK : Gx.DIM, use, Gx.LEFT);
            bx += step;
        }
        if (na) {
            g.text("미지원", x + 366, y + 43, 15, Gx.DIM, false, Gx.RIGHT, 60);
        } else {
            long age = m.now - f.t;
            g.text(age < 60000 ? Fmt.dec(age / 1000.0, 1) + "초" : age / 60000 + "분 전", x + 366, y + 43, 15, Gx.DIM, false, Gx.RIGHT, 60);
        }
    }

    /** OBD 어댑터를 찾아 고르는 화면. 이름이 아니라 사용자가 고른 MAC 주소를 기억한다. */
    private void obdPage() {
        boolean can = m.parked();
        String st = core.obd.status();
        g.text("OBD 어댑터", 16, 28, 20, Gx.INK, true, Gx.LEFT, 140);
        g.text(st, 784, 28, 16, st.startsWith("▲") ? Gx.WARN : Gx.DIM, false, Gx.RIGHT, 600);
        key(16, 38, 132, 40, "obdback", "← 연결", 0);
        key(156, 38, 184, 40, "obdscan", core.obd.discovering() ? "찾는 중…" : "주변 기기 찾기", can ? GO : OFF);
        key(348, 38, 130, 40, "obdforget", "선택 해제", can && (m.s.obdMac.length() > 0 || m.s.obdUsb.length() > 0) ? 0 : OFF);
        key(486, 38, 170, 40, "obdset", "블루투스 설정", can ? 0 : OFF);

        List<ObdLink.Dev> ds = core.obd.devices();
        if (ds.isEmpty()) {
            g.rect(16, 84, 768, 252, 6, Gx.PANEL);
            g.text(core.obd.discovering() ? "주변 블루투스 기기를 찾는 중입니다…" : "어댑터가 없습니다. 블루투스는 '주변 기기 찾기', USB는 꽂으면 여기에 뜹니다.",
                400, 180, 19, core.obd.discovering() ? Gx.INK : Gx.DIM, false, Gx.CENTER, 720);
            g.text("블루투스는 찾은 기기를 누르면 PIN(1234→0000)을 앱이 자동 입력해 연결합니다.", 400, 216, 16, Gx.DIM, false, Gx.CENTER, 720);
            g.text("USB OBD를 쓰려면 host 모드로 부팅하고 USB 권한 도우미(stinger_hook.sh)가 있어야 합니다.", 400, 246, 16, Gx.DIM, false, Gx.CENTER, 720);
            return;
        }
        int max = Math.min(6, ds.size());
        for (int i = 0; i < max; i++) {
            ObdLink.Dev d = ds.get(i);
            float y = 82 + i * 44;
            boolean usbDev = d.mac.startsWith("USB:");
            boolean cur = d.mac.equalsIgnoreCase(usbDev ? m.s.obdUsb : m.s.obdMac);
            boolean down = can && spot(16, y, 768, 40, "obddev:" + d.mac);
            g.rect(16, y, 768, 40, 6, down ? Gx.EDGE : cur ? Gx.CARD : Gx.PANEL);
            g.frame(16, y, 768, 40, 6, cur ? Gx.INK : Gx.EDGE);
            g.text(d.name, 30, y + 26, 18, Gx.INK, cur, Gx.LEFT, 330);
            g.mono(usbDev ? d.mac.substring(4) : d.mac, 380, y + 25, 15, Gx.DIM, false, Gx.LEFT);
            String tag = cur ? (st.startsWith("연결됨") ? "연결됨" : "선택됨") : usbDev ? "USB" : d.bonded ? "페어링됨" : "새 기기";
            g.text(tag, 770, y + 25, 16, cur ? Gx.TRIP : Gx.DIM, cur, Gx.RIGHT, 150);
        }
        String hint = ds.size() > max ? "기기가 더 있습니다 (" + (ds.size() - max) + "개). 블루투스 설정에서 고르세요." : "USB OBD 어댑터는 꽂으면 목록에 바로 뜹니다. 고른 기기의 주소를 기억합니다.";
        g.text(hint, 784, 362, 15, Gx.DIM, false, Gx.RIGHT, 760);
    }

    private void link(boolean can) {
        g.rect(16, 68, 468, 258, 6, Gx.PANEL);
        String[] n = {"신호 서비스", "들어오는 메시지", "안 오는 신호", "OBD 어댑터", "신호 기록", "주행 기록", "버전"};
        ArrayList<Integer> miss = core.missing();
        StringBuilder b = new StringBuilder();
        for (int c : miss) b.append(b.length() > 0 ? "  " : "").append("0x").append(Integer.toHexString(c).toUpperCase(java.util.Locale.US));
        String none = miss.isEmpty() ? "없음" : b.toString();
        float y = 94;
        String[] v = {core.link.up() ? "연결됨" : "▲ 연결하지 못함", core.arriving() + "종" + (core.everReceived() ? "" : " (한 번도 오지 않음)"), none, core.obd.status(),
            core.rec.files + "개 · " + Fmt.dec(core.rec.bytes / 1048576.0, 1) + " MB", driveState(core.drive), VERSION};
        for (int i = 0; i < 7; i++) {
            lab(n[i], 30, y, Gx.LEFT);
            if (i == 2) y = g.wrap(v[i], 176, y, 17, 25, Gx.INK, 294) + 28;
            else {
                g.text(v[i], 176, y, i == 3 ? 16 : 18, v[i].startsWith("▲") ? Gx.WARN : Gx.INK, true, Gx.LEFT, 294);
                y += 30;
            }
        }
        key(496, 68, 288, 42, "obd", "OBD 어댑터", can ? GO : OFF);
        g.text("블루투스 어댑터를 찾아 고르고 연결합니다", 498, 126, 14, Gx.DIM, false, Gx.LEFT, 286);
        key(496, 132, 288, 42, "export", "기록 복사 · 저장 위치 보기", can ? 0 : OFF);
        String sd = core.rec.sdState();
        g.text(sd, 498, 190, 14, sd.startsWith("SD 기록됨") ? Gx.TRIP : sd.contains("없음") ? Gx.WARN : Gx.DIM, false, Gx.LEFT, 286);
        key(496, 196, 140, 42, "log", m.s.log ? "주행 기록 끄기" : "주행 기록 켜기", can ? (m.s.log ? ON : 0) : OFF);
        key(644, 196, 140, 42, "fx", m.s.uiFx ? "UI 강화 끄기" : "UI 강화 켜기", can ? (m.s.uiFx ? ON : 0) : OFF);
        g.text("2초마다 기록", 498, 254, 14, Gx.DIM, false, Gx.LEFT, 132);
        g.text("바·숫자 강조", 646, 254, 14, m.s.uiFx ? Gx.TRIP : Gx.DIM, false, Gx.LEFT, 132);
        key(496, 264, 288, 42, "autoshow", m.s.autoShow ? "자동 화면 끄기" : "자동 화면 켜기", can ? (m.s.autoShow ? ON : 0) : OFF);
        g.text("10초 뒤 5초마다 주행·DPF·에코·타이어", 498, 322, 14, m.s.autoShow ? Gx.TRIP : Gx.DIM, false, Gx.LEFT, 286);
        String st = note.length() > 0 ? null : state();
        if (st != null) g.text(st, 16, 351, 17, Gx.WARN, false, Gx.LEFT, 768);
        int n2 = note.indexOf('\n');
        g.text(n2 < 0 ? note : note.substring(0, n2), 16, n2 < 0 ? 351 : 345, 17, Gx.INK, false, Gx.LEFT, 768);
        if (n2 >= 0) g.text(note.substring(n2 + 1), 16, 366, 15, Gx.DIM, false, Gx.LEFT, 768);
    }

    private String driveState(DriveLog d) {
        if (!m.s.log) return "꺼짐";
        if (d.failed) return "▲ 저장하지 못함";
        return d.files + "개 · " + Fmt.dec(d.bytes / 1048576.0, 1) + " MB · GPS " + (d.gps(m.now) ? "수신 중" : "없음");
    }

    // ---- 값 수정

    private void edit() {
        Item i = ed.i;
        Cfg c = ed.c;
        Src q = i.find(c.src);
        Model.Val v = m.calc(i, c);
        if (i.kind == Item.LEFT && !Double.isNaN(ed.left)) v.value = ed.left;
        if (i.kind == Item.SINCE && ed.km >= 0) v.value = ed.km;
        boolean odd = Model.odd(i, v.value), app = q != null && q.type == Src.APP, free = q != null && !app;
        Model.Frame f = free ? m.frame(q.can) : null;
        head(i.name + " 수정", parkedNote(), blind());

        lab("가져올 곳", 16, 82, Gx.LEFT);
        int n = 1;
        for (Src s : i.src) if (s.type != Src.DIAG) n++;
        float w = (426 - (n - 1) * 6) / n, x = 100;
        for (Src s : i.src) {
            if (s.type == Src.DIAG) continue;
            key(x, 50, w, 52, "src:" + s.key, s.label, s.key.equals(c.src) ? ON : 0);
            x += w + 6;
        }
        key(x, 50, w, 52, "src:off", "사용 안 함", q == null ? ON : 0);

        if (q == null) g.wrap("이 값은 화면에 —로 나옵니다.", 16, 142, 17, 25, Gx.DIM, 500);
        else if (q.text != null) g.wrap(q.text, 16, 142, 17, 25, Gx.DIM, 500);
        else {
            lab("읽을 자리", 16, 144, Gx.LEFT);
            int need = Src.width(c.rd);
            for (int k = 0; k < 8; k++) {
                boolean on = k >= c.at && k < c.at + need;
                key2(100 + k * 54, 112, 48, 52, "at:" + k, "b" + k, f != null && k < f.d.length ? "" + (f.d[k] & 255) : Gx.NONE, on ? ON : 0);
            }
            lab("읽는 방법", 16, 206, Gx.LEFT);
            for (int k = 0; k < 6; k++) key2(100 + k * 72, 174, 66, 52, "rd:" + k, Src.READ[k][0], Src.READ[k][1], c.rd == k ? ON : 0);
        }

        if (i.kind == Item.SINCE) {
            keyLR(16, 236, 250, 52, "pad:km", "지금 거리", Double.isNaN(since()) ? Gx.NONE : Fmt.dec(since(), 0) + " km", !app || m.s.lastOdo < 0 ? OFF : 0);
            keyLR(276, 236, 250, 52, "pad:start", "지난 재생 시작", Double.isNaN(start()) ? Gx.NONE : Fmt.dec(start(), 1) + " g", 0);
        } else if (i.kind == Item.LEFT && app) {
            keyLR(16, 236, 250, 52, "full", "가득 넣음", Fmt.dec(Items.TANK, 0) + " L", 0);
            keyLR(276, 236, 250, 52, "pad:left", "지금 남은 양", Double.isNaN(left()) ? Gx.NONE : Fmt.dec(left(), 1) + " L", 0);
        } else if (i.kind == Item.SELECT && free) {
            lab(i.ask, 16, 268, Gx.LEFT);
            for (int k = 0; k < 4; k++) key(100 + k * 108, 236, 102, 52, "on:" + k, "" + k, c.on == k ? ON : 0);
        } else if (i.kind == Item.LEVER && free) {
            lab("지금 위치", 16, 268, Gx.LEFT);
            for (int k = 0; k < 4; k++)
                key2(100 + k * 108, 236, 102, 52, "lev:" + k, "" + Cfg.LEVERS.charAt(k), c.map[k] < 0 ? Gx.NONE : "" + c.map[k], v.raw < 0 ? OFF : v.value == k ? ON : 0);
        } else if (free) {
            double ms = c.mul >= 10 ? .1 : c.mul >= 1 ? .01 : c.mul >= .1 ? .005 : .0005;
            double as = Math.abs(c.add) >= 200 || i.id.equals("rpm") ? 1 : i.id.equals("flow") ? .1 : .5;
            lab("곱하기", 16, 268, Gx.LEFT);
            step(100, 236, 180, 48, "mul", plain(ms), Fmt.num(c.mul), "mul", 0, 18);
            g.text("더하기", 313, 268, 17, Gx.DIM, false, Gx.CENTER, 60);
            step(346, 236, 180, 48, "add", plain(as), Fmt.num(c.add), "add", 0, 18);
        }
        result(i, c, q, v, f, odd);
        foot("처음 값으로");
    }

    private void result(Item i, Cfg c, Src q, Model.Val v, Model.Frame f, boolean odd) {
        g.rect(540, 50, 244, 238, 6, Gx.PANEL);
        String top, more = null;
        if (q == null) top = "사용하지 않음";
        else if (q.type == Src.APP) top = q.how;
        else if (v.src != null && v.src != q) top = f == null || m.now - f.t > Model.SLOW_MS ? "받은 값 없음" : "지금은 값이 없음";
        else if (v.raw < 0) top = f == null || m.now - f.t > Model.SLOW_MS ? "받은 값 없음" : "지금은 값이 없음";
        else if (i.kind == Item.SELECT || i.kind == Item.LEVER) top = "받은 값 " + v.raw;
        else {
            top = Fmt.num(Math.rint(v.in * 100) / 100) + " × " + Fmt.num(c.mul) + (c.add == 0 ? "" : (c.add < 0 ? " − " : " + ") + Fmt.num(Math.abs(c.add)));
            if (q.gauge) more = "− 대기압 " + Fmt.dec(m.baro(), 0) + ", ÷ 1000";
        }
        float y = 78;
        g.text(top, 662, y, 17, Gx.DIM, false, Gx.CENTER, 224);
        if (more != null) g.text(more, 662, y += 24, 17, Gx.DIM, false, Gx.CENTER, 224);
        String s = Fmt.item(i, v.value);
        if (s != null) g.text("= " + s + " " + i.unit, 662, y += 24, 17, Gx.INK, true, Gx.CENTER, 224);
        else if (v.raw >= 0) g.text("= 맞는 값 없음", 662, y += 24, 17, Gx.DIM, false, Gx.CENTER, 224);
        if (odd) g.text("▲ 나올 수 없는 값", 662, y + 24, 17, Gx.WARN, false, Gx.CENTER, 224);

        if (i.id.equals("soot") || i.id.equals("regen") || i.id.equals("km")) {
            boolean soot = i.id.equals("soot"), rg = (i.id.equals("regen") ? odd ? Double.NaN : v.value : m.shown("regen")) > .5;
            String km = i.id.equals("km") ? odd ? null : s : m.text("km");
            DpfWindow.paint(g, m, 570, 148, soot ? odd ? null : s : m.text("soot"), soot ? c.ok : m.cfg.get("soot").ok, false, rg, km, 255);
        } else {
            g.text(i.name, 662, 166, 17, Gx.DIM, false, Gx.CENTER, 224);
            g.val(odd ? null : s, i.unit, 662, 209, 42, 18, Gx.INK, Gx.CENTER, 220);
        }
        key(552, 228, 220, 48, "ok", c.ok ? "✓ 확인됨" : "값이 맞으면 누르기", c.ok ? ON : s == null || odd ? OFF : 0);
    }

    private void padView() {
        String f = pad.f, title, help, u = "";
        if (f.equals("mul")) {
            title = ed.i.name + " · 곱하는 수";
            help = "받은 값에 곱합니다. 처음 값은 " + Fmt.num(ed.i.find(ed.c.src).mul) + "입니다.";
        } else if (f.equals("add")) {
            title = ed.i.name + " · 더하는 수";
            help = "곱한 뒤에 더합니다. 빼려면 +/−를 누릅니다. 처음 값은 " + Fmt.num(ed.i.find(ed.c.src).add) + "입니다.";
        } else if (f.equals("km")) {
            title = "재생 후 주행거리";
            help = "Torque에서 본 거리를 넣으면 거기서부터 이어서 셉니다.";
            u = "km";
        } else if (f.equals("start")) {
            title = "지난 재생이 시작된 양";
            help = "DPF 화면 막대의 빨간 눈금 위치입니다. 다음 재생이 시작되면 앱이 새로 기록합니다.";
            u = "g";
        } else if (f.equals("left")) {
            title = "지금 남은 양";
            help = "계기판 눈금을 보고 넣습니다. 그다음부터 쓴 만큼 앱이 뺍니다.";
            u = "L";
        } else if (f.equals("price")) {
            title = "경유 1 L 값";
            help = "주유한 값을 넣습니다. 이번 주행 기름값도 새 값으로 다시 계산합니다.";
            u = "원";
        } else if (f.equals("every")) {
            title = mt.c.name + " 교환 주기";
            help = "몇 km마다 바꿀지 넣습니다. 0을 넣으면 거리는 보지 않습니다.";
            u = "km";
        } else {
            title = mt.c.name + " 마지막 교환";
            help = "바꿨을 때의 누적 거리를 넣습니다." + (odo() < 0 ? "" : " 지금 누적 거리보다 클 수 없습니다.");
            u = "km";
        }
        boolean ok = padOk();
        g.text(title, 16, 34, 20, Gx.INK, true, Gx.LEFT, 376);
        float y = g.wrap(help, 16, 61, 16, 23, Gx.DIM, 376);
        if (blind()) g.wrap("▲ 속도를 알 수 없습니다. 꼭 정차한 뒤 고치세요", 16, y + 23, 16, 23, Gx.WARN, 376);
        g.rect(16, 140, 376, 72, 6, Gx.PANEL);
        g.frame(16, 140, 376, 72, 6, Gx.EDGE);
        g.val(pad.s.length() == 0 ? null : pad.s.replace('-', '−'), u, 32, 191, 44, 18, Gx.INK, Gx.LEFT, 344);
        if (!ok && pad.s.length() > 0) g.text(range(padLo()) + "~" + range(padHi()) + " 사이로 넣으세요", 16, 233, 17, Gx.WARN, false, Gx.LEFT, 376);
        if (f.equals("add")) key(16, 242, 376, 50, "d:s", "+/− 부호 바꾸기", 0);
        key(16, 301, 183, 60, "padx", "취소", 0);
        key(209, 301, 183, 60, "padok", "입력", ok ? GO : OFF);
        String[] k = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "b"};
        for (int i = 0; i < 12; i++)
            key(412 + i % 3 * 126.67f, 12 + i / 3 * 89.25f, 118.67f, 81.25f, "d:" + k[i], i == 11 ? "←" : k[i], (i == 9 && whole() ? OFF : 0) | BIG);
    }

    private static int maxAt(Cfg c, Src q) {
        if (q != null && Obd.has(q.can)) return 63;
        return Math.max(0, 7 - (Src.width(c.rd) - 1));
    }

    private static String range(double v) {
        return Math.abs(v) >= 1000 ? Fmt.comma(Math.round(v)) : Fmt.num(v);
    }
}

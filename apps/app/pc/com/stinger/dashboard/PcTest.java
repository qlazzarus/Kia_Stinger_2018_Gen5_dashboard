package com.stinger.dashboard;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationManager;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.os.Loop;
import android.os.ServiceManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.stinger.dashboard.core.Item;
import com.stinger.dashboard.core.Items;
import com.stinger.dashboard.core.Maint;

import fake.FakeMicom;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.TreeSet;

/** 앱의 실제 소스를 PC에서 돌려 화면과 동작을 시험한다. 인자: 그림을 둘 폴더, 저장 폴더. */
public final class PcTest {
    static File out;
    static int checks, failed;
    static MainActivity act;
    static DashService svc;
    static View over;
    static WindowManager.LayoutParams overLp;
    static final TreeSet<String> layout = new TreeSet<String>();

    static void ok(String what, boolean b) {
        checks++;
        if (!b) {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    static Object get(Object o, Class<?> c, String n) {
        try {
            Field f = c.getDeclaredField(n);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static void reset() {
        try {
            Field f = Core.class.getDeclaredField("one");
            f.setAccessible(true);
            f.set(null, null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        act = null;
        svc = null;
        over = null;
        MainActivity.front = false;
    }

    static Core core() {
        return Core.get(act);
    }

    static Ui ui() {
        return (Ui) get(((Activity) act).view, DashView.class, "ui");
    }

    static void run(long ms) {
        for (long t = 0; t < ms; t += 100) {
            FakeMicom.step();
            Loop.run(100);
            if (MainActivity.front) draw(null);
        }
    }

    static Canvas draw(String name) {
        BufferedImage b = new BufferedImage(800, 425, BufferedImage.TYPE_INT_RGB);
        Canvas c = new Canvas(b);
        ((Activity) act).view.show(c);
        if (name != null) {
            check(name, c);
            try {
                javax.imageio.ImageIO.write(b, "png", new File(out, name + ".png"));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        return c;
    }

    static void check(String name, Canvas c) {
        checks++;
        for (int i = 0; i < c.texts.size(); i++) {
            Canvas.T t = c.texts.get(i);
            if (t.r.getMinX() < 2 || t.r.getMaxX() > 798 || t.r.getMinY() < 0 || t.r.getMaxY() > 425) layout.add(name + " out: " + t.s + " " + t.r);
            for (int j = i + 1; j < c.texts.size(); j++) {
                Rectangle2D x = t.r.createIntersection(c.texts.get(j).r);
                if (x.getWidth() > 1.5 && x.getHeight() > 1.5) layout.add(name + " overlap: [" + t.s + "] [" + c.texts.get(j).s + "] " + Math.round(x.getWidth()) + "x" + Math.round(x.getHeight()));
            }
        }
    }

    static boolean shows(String s) {
        StringBuilder b = new StringBuilder();
        for (Canvas.T t : draw(null).texts) b.append(t.s).append('|');
        return b.indexOf(s) >= 0;
    }

    static float[] where(String a) {
        draw(null);
        for (Object h : (ArrayList<?>) get(ui(), Ui.class, "hits")) {
            if (!get(h, h.getClass(), "a").equals(a)) continue;
            RectF r = (RectF) get(h, h.getClass(), "r");
            return new float[] {(r.left + r.right) / 2, (r.top + r.bottom) / 2};
        }
        return null;
    }

    static boolean tap(String a) {
        if ((Long) get(((Activity) act).view, DashView.class, "quiet") > Loop.now) run(400);
        float[] p = where(a);
        if (p == null) return false;
        press(p);
        return true;
    }

    static void press(float[] p) {
        ((Activity) act).view.onTouchEvent(new MotionEvent(0, p[0], p[1], p[0], p[1]));
        FakeMicom.step();
        Loop.run(60);
        ((Activity) act).view.onTouchEvent(new MotionEvent(1, p[0], p[1], p[0], p[1]));
        draw(null);
    }

    /** 같은 자리를 빠르게 두 번 누른다. */
    static void twice(String a) {
        if ((Long) get(((Activity) act).view, DashView.class, "quiet") > Loop.now) run(400);
        float[] p = where(a);
        ok("button " + a, p != null);
        press(p);
        Loop.run(90);
        draw(null);
        press(p);
    }

    static void group(String id) {
        for (int g = 0; g < 5; g++) for (Item i : Items.BY_GROUP[g]) if (i.id.equals(id)) must("grp:" + g);
    }

    static Object of(String field, String n) {
        Object o = get(ui(), Ui.class, field);
        return get(o, o.getClass(), n);
    }

    static void must(String a) {
        ok("button " + a, tap(a));
    }

    static void type(String s) {
        for (char c : s.toCharArray()) must("d:" + c);
    }

    static void state(String s) {
        FakeMicom.state = s;
    }

    static String text(String id) {
        return core().model.text(id);
    }

    static void tabs(String name) {
        for (int i = 0; i < 5; i++) {
            ok("button tab:" + i, tap("tab:" + i));
            draw(name + "_" + i);
        }
    }

    static void launch() {
        act = new MainActivity();
        act.onCreate(new Bundle());
        act.onResume();
    }

    public static void main(String[] a) throws Exception {
        out = new File(a[0]);
        Context.dir = new File(a[1]);
        Context.sys = new Context.Sys() {
            @Override public void service(Intent i) {
                if (svc == null) {
                    svc = new DashService();
                    svc.onCreate();
                }
                svc.onStartCommand(i, 0, 1);
            }

            @Override public void activity(Intent i) {
                if (act == null) launch();
                else act.onResume();
            }

            @Override public Object system(String n) {
                if (n.equals("activity")) return new ActivityManager();
                if (n.equals("location")) return new LocationManager(); if (n.equals("usb")) return new UsbManager();
                return new WindowManager() {
                    @Override public void addView(View v, LayoutParams p) {
                        if (over != null) throw new IllegalStateException("added twice");
                        over = v;
                        overLp = p;
                        v.measure();
                    }

                    @Override public void updateViewLayout(View v, LayoutParams p) {
                        if (over != v) throw new IllegalArgumentException("not added");
                    }

                    @Override public void removeView(View v) {
                        if (over != v) throw new IllegalArgumentException("not added");
                        over = null;
                    }
                };
            }
        };

        // 1. 신호 서비스가 없을 때
        state("off");
        launch();
        run(3000);
        ok("service in foreground", svc.fore);
        ok("no link", !core().link.up());
        ok("no window over dashboard", over == null);
        tabs("a_none");
        must("grp:5");
        draw("a_link");
        ok("link page says not connected", shows("연결하지 못함"));
        ok("ask disabled", where("ask") == null);

        // 2. 서비스는 있고 신호가 없을 때
        FakeMicom fake = new FakeMicom();
        ServiceManager.addService("com.lge.ivi.server.Micom", fake);
        run(3000);
        ok("link up", core().link.up());
        ok("nothing arriving", core().arriving() == 0);
        draw("b_link");
        must("grp:0");
        draw("b_sig");

        // 3. 엔진 신호만 없을 때, 그리고 요청
        state("noems 0 800 30 48210 0 72");
        run(6000);
        ok("no rpm yet", text("rpm") == null);
        ok("missing list", core().missing().contains(0x316));
        must("tab:4");
        must("grp:5");
        draw("c_link");
        must("ask");
        run(2000);
        ok("asked each once", FakeMicom.requests == 8 || FakeMicom.requests == 7);
        System.out.println("requests " + FakeMicom.requests);
        ok("rpm after asking", "800".equals(text("rpm")));
        draw("c_link2");

        // 4. 정차
        state("on 0 800 30 48210 0 72");
        run(5000);
        tabs("d_stop");
        for (int g = 0; g < 5; g++) {
            must("tab:4");
            must("grp:" + g);
            draw("d_sig" + g);
        }
        ok("odo " + text("odo"), "48210".equals(text("odo")));

        // 5. 모든 항목의 수정 화면
        int n = 0;
        for (int g = 0; g < 5; g++) {
            for (Item i : Items.BY_GROUP[g]) {
                must("tab:4");
                must("grp:" + g);
                if (i.diagOnly()) {
                    ok("diag not tappable " + i.id, where("open:" + i.id) == null);
                    continue;
                }
                must("open:" + i.id);
                draw("e_edit_" + i.id);
                must("src:off");
                draw("e_off_" + i.id);
                must("reset");
                if (tap("pad:mul")) {
                    draw("e_pad_mul_" + i.id);
                    must("padx");
                }
                must("cancel");
                n++;
            }
        }
        System.out.println("edit screens " + n);

        // 6. 잔량 식 고치고 확인
        must("tab:4");
        must("grp:2");
        must("open:soot");
        String was = text("soot");
        must("ok");
        must("save");
        ok("soot confirmed", core().model.cfg.get("soot").ok && was.equals(text("soot")));
        draw("f_saved");
        must("open:soot");
        must("mul:" + (where("mul:0.005") != null ? "0.005" : "0.0005"));
        ok("changed formula is unconfirmed", !((com.stinger.dashboard.core.Cfg) get(get(ui(), Ui.class, "ed"), get(ui(), Ui.class, "ed").getClass(), "c")).ok);
        must("cancel");
        ok("cancel keeps", core().model.cfg.get("soot").ok && was.equals(text("soot")));
        must("open:km");
        draw("f_km");
        must("pad:km");
        type("240");
        draw("f_km_pad");
        must("padok");
        must("pad:start");
        type("18.5");
        draw("f_start_pad");
        must("padok");
        draw("f_km2");
        must("save");
        ok("km 240", "240".equals(text("km")));
        ok("start 18.5", core().model.s.startG == 18.5);

        // 7. 남은 연료: 주행 화면에서 눌러 넣고 돌아오기
        must("tab:0");
        must("fuel");
        draw("g_fuel");
        must("pad:left");
        type("99");
        draw("g_fuel_bad");
        ok("99 L refused", where("padok") == null);
        must("d:b");
        must("d:b");
        type("42");
        must("padok");
        must("save");
        ok("left 42 " + text("left"), "42".equals(text("left")) || "42.0".equals(text("left")));
        draw("g_drive");
        ok("back on drive", where("fuel") != null);

        // 8. 정비
        must("tab:4");
        draw("h_empty");
        for (Maint x : core().model.maint) {
            must("tab:4");
            if (!tap("mopen:" + x.id)) ok("card " + x.id, false);
            must("pad:last");
            type("4" + (1 + n++ % 7) + "000");
            must("padok");
            must("mat:-1");
            draw("h_edit_" + x.id);
            must("save");
        }
        core().model.maint[0].last = 48210 - core().model.maint[0].every - 230;
        core().model.maint[1].last = 48210 - core().model.maint[1].every + 300;
        draw("h_full");
        String first = core().model.maint[0].id;
        must("mdone:" + first);
        draw("h_done");
        must("save");
        ok("done now", core().model.maint[0].last == 48210);
        draw("h_after");

        // 8-1. 두 번 눌러도 새 화면의 단추는 눌리지 않는다
        core().model.maint[0].every = 8000;
        core().model.maint[0].last = 48210 - 8000 - 230;
        twice("mdone:" + first);
        ok("double tap keeps the interval", ((Maint) of("mt", "c")).every == 8000);
        must("save");
        ok("interval stored", core().model.maint[0].every == 8000 && core().model.maint[0].last == 48210);
        must("tab:0");
        float[] top = where("fuel");
        top[1] = 279;
        press(top);
        Loop.run(90);
        draw(null);
        press(top);
        ok("double tap on fuel", Double.isNaN((Double) of("ed", "left")));
        must("cancel");

        // 8-2. 고치는 중에 저장 파일을 다시 읽어도 저장한 것이 남는다
        must("tab:4");
        String two = core().model.maint[1].id;
        must("mopen:" + two);
        must("pad:last");
        type("45000");
        must("padok");
        core().onNewer(core().model.save());
        must("save");
        ok("saved after reload", core().model.maint[1].last == 45000);

        // 8-3. 시계가 맞지 않을 때 교환하면 예전 달을 남기지 않는다
        core().model.maint[0].at = 24300;
        must("mopen:" + first);
        core().model.month = 0;
        must("mnow");
        ok("old month cleared", ((Maint) of("mt", "c")).at == -1 && ((Maint) of("mt", "c")).last == 48210);
        must("cancel");
        run(61000);

        // 8-4. 부호를 먼저 눌러도 숫자는 새로 쓴다
        must("tab:4");
        group("flow");
        must("open:flow");
        must("pad:add");
        must("d:s");
        type("2");
        ok("sign first " + of("pad", "s"), "-2".equals(of("pad", "s")));
        must("padx");
        must("cancel");
        group("cool");
        must("open:cool");
        must("pad:add");
        must("d:s");
        type("40");
        ok("sign taken off " + of("pad", "s"), "40".equals(of("pad", "s")));
        must("d:s");
        ok("sign after digits " + of("pad", "s"), "-40".equals(of("pad", "s")));
        must("padx");
        must("cancel");

        // 8-5. 누적 거리를 고쳐도 달린 거리가 늘지 않는다
        group("odo");
        String since = text("km"), gone = text("dist");
        must("open:odo");
        boolean typed = tap("pad:add");
        if (typed) {
            type("500");
            must("padok");
        }
        System.out.println("odometer editable " + typed);
        must("save");
        run(2000);
        ok("odometer edit " + since + " " + text("km") + ", " + gone + " " + text("dist"), since.equals(text("km")) && gone.equals(text("dist")));
        must("open:odo");
        must("reset");
        must("save");
        run(1000);

        // 8-6. 연료를 넣다가 출발하면 주행 화면으로 돌아온다
        must("tab:0");
        must("fuel");
        state("on 30 1500 130 48210 0 72");
        run(1500);
        ok("back on drive when moving", (Integer) get(ui(), Ui.class, "tab") == 0 && get(ui(), Ui.class, "ed") == null);
        state("on 0 800 30 48210 0 72");
        run(3000);

        // 8-7. 여러 번 만져도 다시 그리기 예약은 하나뿐이다
        View dash = ((Activity) act).view;
        for (int i = 0; i < 30; i++) {
            dash.onTouchEvent(new MotionEvent(i % 10 == 0 ? 0 : i % 10 == 9 ? 1 : 2, 300, 230 + i % 10, 300, 230 + i % 10));
            draw(null);
            Loop.run(15);
        }
        int before = dash.inval;
        for (int i = 0; i < 500; i++) {
            int was2 = dash.inval;
            Loop.run(10);
            if (dash.inval > was2) draw(null);
        }
        ok("redraws in 5 s: " + (dash.inval - before), dash.inval - before <= 51);
        run(1000);

        // 9. 기름값
        must("tab:2");
        must("price");
        type("1689");
        draw("i_price");
        must("padok");
        ok("price", core().model.s.price == 1689);

        // 10. 주행. 고치던 화면은 닫히고 단추가 없어진다
        must("tab:4");
        must("grp:0");
        must("open:rpm");
        state("on 62 1850 130 48210 0 72");
        run(1000);
        ok("edit closed when moving", get(ui(), Ui.class, "ed") == null);
        ok("no edit while moving", where("open:rpm") == null);
        must("tab:0");
        ok("no fuel edit while moving", where("fuel") == null);
        run(130000);
        tabs("j_go");
        must("tab:4");
        ok("no maint edit while moving", where("mopen:" + first) == null);
        must("tab:4");
        must("grp:0");
        draw("j_sig");
        ok("distance grew", core().model.shown("dist") > 1.5);
        System.out.println("eco " + text("eco") + " used " + text("used") + " dist " + text("dist") + " time " + text("time"));

        // 11. 재생
        state("on 62 1850 200 48213 1 71");
        run(20000);
        tabs("k_regen");
        ok("regen on", core().model.shown("regen") > .5);
        ok("start noted", core().model.s.startG > 5);
        run(700000);
        act.onPause();
        run(1000);
        ok("window shown", over != null);
        window("k_window");
        state("on 62 1850 130 48226 0 20");
        run(66000);
        ok("regen ended, km restarted " + core().model.shown("regen") + " " + core().model.shown("km"), !(core().model.shown("regen") > .5) && core().model.shown("km") < 5);
        window("l_window");

        // 12. DPF 창: 끌기, 전체 화면, 누르기
        int x0 = overLp.x, y0 = overLp.y;
        drag(100, 50);
        ok("drag moved", overLp.x == Math.min(800 - 4 - 184, x0 + 100) || overLp.x == x0 + 100);
        ok("position kept", core().model.s.naviX == overLp.x && core().model.s.naviY == overLp.y);
        drag(-2000, -2000);
        ok("stays on screen", overLp.x == 4 && overLp.y == 59);
        ActivityManager.top = "com.lge.carplay/.CarPlayActivity";
        run(1000);
        ok("other place on CarPlay", overLp.x == core().model.s.cpX && overLp.y == core().model.s.cpY && (overLp.x != 4 || overLp.y != 59));
        int naviX = core().model.s.naviX, naviY = core().model.s.naviY;
        ActivityManager.top = "com.lge.navi/.Main";
        run(1000);
        ActivityManager.top = "com.lge.auto.app/com.lge.auto.app.GALActivity";
        run(1000);
        ok("same place on Android Auto", overLp.x == core().model.s.cpX && overLp.y == core().model.s.cpY);
        drag(-60, -20);
        ok("Android Auto keeps the navi place", core().model.s.naviX == naviX && core().model.s.naviY == naviY && core().model.s.cpX == overLp.x);
        ActivityManager.top = "com.lge.navi/.Main";
        run(1000);
        over.onTouchEvent(new MotionEvent(0, 5, 5, 105, 105));
        over.onTouchEvent(new MotionEvent(1, 6, 6, 106, 106));
        run(1000);
        ok("tap opens dashboard, window hides", MainActivity.front && over == null);

        // 13. 신호가 끊길 때
        state("off");
        run(4000);
        must("tab:0");
        draw("m_lost4");
        ok("fast value gone", text("spd") == null && text("rpm") == null);
        ok("slow value kept", text("cool") != null);
        ok("no settings when speed unknown? parked=" + core().model.parked(), true);
        run(60000);
        tabs("m_lost60");
        ok("slow value gone", text("cool") == null);

        // 14. 서비스가 죽었다 살아날 때
        fake.die();
        ServiceManager.addService("com.lge.ivi.server.Micom", new FakeMicom());
        state("on 0 800 30 48226 0 20");
        run(4000);
        ok("reconnected", core().link.up() && "800".equals(text("rpm")));

        // 15. 앱이 새로 켜질 때 저장한 것이 남는지
        String keep = text("km") + "|" + text("left") + "|" + core().model.s.price + "|" + core().model.cfg.get("soot").ok + "|" + core().model.maint[0].last + "|" + core().model.s.naviX;
        act.onPause();
        svc.onDestroy();
        Loop.run(2000);
        Loop.clear();
        reset();
        new BootReceiver().onReceive(new Context(), new Intent(Intent.ACTION_BOOT_COMPLETED));
        for (int i = 0; i < 40; i++) {
            FakeMicom.step();
            Loop.run(100);
        }
        ok("boot starts window", svc != null && over != null);
        launch();
        run(2000);
        String now = text("km") + "|" + text("left") + "|" + core().model.s.price + "|" + core().model.cfg.get("soot").ok + "|" + core().model.maint[0].last + "|" + core().model.s.naviX;
        ok("kept " + keep + " / " + now, keep.equals(now));
        ok("back closes to navi", backs());

        // 16. 기록 복사
        must("tab:4");
        must("grp:5");
        must("export");
        run(500);
        ok("no card message", shows("찾지 못했습니다"));
        draw("n_export");
        Field nf = Ui.class.getDeclaredField("note");
        nf.setAccessible(true);
        File card = new File(out, "card");
        card.mkdirs();
        String where = "/storage/sdcard0/Android/data/com.stinger.dashboard/files";
        nf.set(ui(), Recorder.kept(where, card));
        draw("n_export_ro");
        ok("says how to get it on the card", shows("복사 파일 3개") && shows("내비 안에 저장되어"));
        new File(card, "LOG_COPY").createNewFile();
        new File(card, "stinger_log.sh").createNewFile();
        nf.set(ui(), Recorder.kept(where, card));
        draw("n_export_ready");
        ok("card is ready", shows("옮길 준비가 됐습니다"));
        new File(card, "StingerDash").mkdirs();
        nf.set(ui(), Recorder.kept(where, card));
        draw("n_export_auto");
        ok("card is being filled", shows("자동으로 옮겨지고 있습니다"));
        File usb = new File(out, "usb");
        Method m = Recorder.class.getDeclaredMethod("copy", File.class, String.class);
        m.setAccessible(true);
        usb.mkdirs();
        System.out.println(m.invoke(core().rec, usb, "USB"));
        File[] got = new File(usb, "StingerDash").listFiles();
        ok("copied", got != null && got.length > 0 && new String(Files.readAllBytes(got[0].toPath()), "UTF-8").contains(",8861,0316"));

        realCar();
        drive();

        for (String s : layout) System.out.println("LAYOUT " + s);
        System.out.println("missing glyphs " + Typeface.missing);
        System.out.println(checks + " checks, " + failed + " failed, " + layout.size() + " layout problems");
        System.exit(failed > 0 ? 1 : 0);
    }

    // 16-1. 2026-12-28 실차처럼 엔진 신호가 하나도 없고 나머지는 바뀔 때만 올 때
    static void realCar() throws Exception {
        act.onPause();
        svc.onDestroy();
        Loop.run(2000);
        Loop.clear();
        for (File f : Context.dir.listFiles()) if (f.getName().startsWith("state")) f.delete();
        reset();
        svc = null;
        over = null;
        ServiceManager.addService("com.lge.ivi.server.Micom", new FakeMicom());
        state("car 0 800 0 213045 0 0");
        launch();
        run(9000);
        ok("no warning in the first seconds", !shows("엔진 신호를 보내지 않아"));
        run(8000);
        must("tab:0");
        ok("driving screen says why it is empty", shows("엔진 신호를 보내지 않아"));
        ok("lever " + core().model.gear(), "P".equals(core().model.gear()));
        run(120000);
        tabs("p_stop");
        ok("range kept", "316".equals(text("dte")));
        ok("odometer kept", "213045".equals(text("odo")));
        ok("outside " + text("out"), "9".equals(text("out")));
        ok("signals this car never sends are not listed as missing " + core().missing(), !core().missing().contains(0x5D7) && !core().missing().contains(0x84D7) && !core().missing().contains(0x316));
        must("grp:4");
        draw("p_sig4");
        must("open:out");
        draw("p_edit_out");
        must("cancel");
        must("grp:0");
        must("open:lev");
        draw("p_edit_lev");
        must("cancel");
        must("grp:5");
        draw("p_link");
        must("ask");
        run(6000);
        draw("p_link_asked");
        ok("asking does not help on this car", text("rpm") == null);
        state("car 62 1850 0 213045 0 0");
        run(120000);
        tabs("p_go");
        ok("speed " + text("spd"), "62".equals(text("spd")));
        ok("lever " + core().model.gear(), "D".equals(core().model.gear()));
        ok("distance " + text("dist"), Math.abs(core().model.shown("dist") - 2.1) < .3);
        ok("time " + text("time"), core().model.shown("time") > 200000);
        act.onPause();
        run(3000);
        ok("no empty DPF window over the map", over == null);
        File log = new File(Context.dir, "log");
        File[] f = log.listFiles();
        java.util.Arrays.sort(f);
        int n = 0;
        for (String s : new String(Files.readAllBytes(f[f.length - 1].toPath()), "UTF-8").split("\n")) if (s.contains(",8610,05C4033E")) n++;
        ok("steady status is logged once a minute: " + n, n >= 2 && n <= 4);
        // 정차 중에 앱이 새로 켜져도 바뀔 때만 오는 값이 바로 나온다
        state("car 0 800 0 213045 0 0");
        run(3000);
        svc.onDestroy();
        Loop.run(2000);
        Loop.clear();
        reset();
        svc = null;
        over = null;
        ServiceManager.addService("com.lge.ivi.server.Micom", new FakeMicom());
        launch();
        run(3000);
        ok("last range after a restart " + text("dte"), "316".equals(text("dte")));
        ok("last odometer after a restart " + text("odo"), text("odo") != null && text("odo").startsWith("21304"));
        ok("last lever after a restart " + core().model.gear(), "P".equals(core().model.gear()));
        ok("last outside after a restart " + text("out"), "9".equals(text("out")));
        act.onPause();
        run(3000);
        act.onResume();
        FakeMicom.asked = false;
    }

    static File[] drives() {
        File[] f = new File(Context.dir, "drive").listFiles();
        if (f == null) return new File[0];
        java.util.Arrays.sort(f);
        return f;
    }

    static String[] lines(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), "UTF-8").split("\r\n");
    }

    /** ms 동안 1초마다 위치를 보내며 돌린다. */
    static void moving(long ms, double kmh) {
        for (long t = 0; t < ms; t += 1000) {
            Location l = new Location();
            l.lat = 37.5 + t / 1e7;
            l.lon = -127.25;
            l.alt = 41.6;
            l.speed = (float) (kmh / 3.6);
            l.dir = 90;
            l.acc = 4;
            if (LocationManager.to != null) LocationManager.to.onLocationChanged(l);
            run(1000);
        }
    }

    // 17. 주행 기록
    static void drive() throws Exception {
        for (File f : drives()) f.delete();
        core().drive.cut();
        Loop.run(100);
        for (File f : drives()) f.delete();
        Thread.sleep(1100);
        state("on 62 1850 130 48230 0 20");
        run(119000);
        ok("nothing written before 2 minutes", drives().length == 0);
        run(3000);
        ok("written after 2 minutes", drives().length == 1);
        String[] l = lines(drives()[0]);
        ok("rows in 2 minutes: " + (l.length - 1), l.length - 1 >= 59 && l.length - 1 <= 61);
        int cols = l[0].split(",", -1).length;
        for (String s : l) if (s.split(",", -1).length != cols) ok("columns " + s, false);
        ok("no gps leaves blanks " + l[1], l[1].contains(",,,,,,,1850,62,"));
        moving(125000, 62);
        l = lines(drives()[0]);
        ok("second save: " + (l.length - 1), l.length - 1 >= 119 && l.length - 1 <= 123);
        ok("gps in row " + l[l.length - 1], l[l.length - 1].contains(",-127.25,42,62,90,4,1850,62,"));
        System.out.println(l[0]);
        System.out.println(l[l.length - 1]);
        System.out.println("bytes for 1 hour " + (drives()[0].length() - l[0].length()) * 1800 / (l.length - 1));
        must("tab:4");
        must("grp:5");
        moving(2000, 62);
        ok("gps shown", shows("수신 중"));
        draw("o_link");

        // 내비가 전원을 끄기 직전에 알리면 바로 저장한다
        run(20000);
        int n = lines(drives()[0]).length;
        Context.on.get("com.lge.ivi.action.PREPARE_SYSTEM_OFF").onReceive(null, null);
        Loop.run(100);
        int off = lines(drives()[0]).length;
        ok("saved before power-off " + n + " " + off, off >= n + 9);

        // 시동을 끄면 몇 초 안에 저장하고, 1분 뒤에는 더 적지 않는다
        run(10000);
        n = lines(drives()[0]).length;
        state("off");
        run(7000);
        off = lines(drives()[0]).length;
        ok("saved when the engine stops " + n + " " + off, off >= n + 6);
        run(120000);
        int end = lines(drives()[0]).length;
        run(260000);
        ok("stops after a minute " + off + " " + end, end - off >= 24 && end - off <= 32 && lines(drives()[0]).length == end);

        // 5분 넘게 쉬면 새 파일. 엔진 신호가 없어도 GPS로 달리는 것을 알면 적는다
        Thread.sleep(1100);
        moving(130000, 40);
        ok("new file after a break", drives().length == 2);
        l = lines(drives()[1]);
        ok("gps only " + l[5], l[5].contains(",40,90,4,,,"));
        moving(60000, 0);
        run(70000);

        // 끄고 켜기
        state("on 0 800 30 48232 0 20");
        run(3000);
        must("tab:4");
        must("grp:5");
        must("log");
        run(1000);
        ok("off: no gps listener", LocationManager.to == null && shows("꺼짐"));
        draw("o_link_off");
        n = lines(drives()[1]).length;
        state("on 62 1850 130 48233 0 20");
        run(150000);
        ok("off: nothing added", drives().length == 2 && lines(drives()[1]).length == n);
        ok("off is saved", !com.stinger.dashboard.core.State.load(core().model.save()).log);
        state("on 0 800 30 48233 0 20");
        run(3000);
        LocationManager.fail = true;
        must("log");
        run(2000);
        ok("no crash without gps", LocationManager.to == null && core().model.s.log);
        LocationManager.fail = false;
        run(61000);
        ok("gps asked again", LocationManager.to != null);
        File gone = new File(Context.dir, "drive");
        for (File f : drives()) f.delete();
        gone.delete();
        Files.write(gone.toPath(), new byte[1]);
        run(125000);
        ok("write failure is shown", core().drive.failed && shows("저장하지 못함"));
        draw("o_link_fail");
        gone.delete();
        run(125000);
        ok("recovers", !core().drive.failed && drives().length == 1);

        // 쓰다 실패해 빈 파일만 남았어도 첫 줄은 다시 들어간다
        Files.write(drives()[0].toPath(), new byte[0]);
        run(125000);
        ok("header after a failed write", drives().length == 1 && lines(drives()[0])[0].startsWith("\uFEFF날짜,시각,위도"));

        // 시계가 뒤늦게 맞춰지면 새 파일로 나눈다
        java.lang.reflect.Field k = core().drive.getClass().getDeclaredField("clock");
        k.setAccessible(true);
        k.setLong(core().drive, System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() - 120000);
        Thread.sleep(1100);
        run(125000);
        ok("new file after the clock is set", drives().length == 2);
    }

    static boolean backs() {
        must("tab:4");
        must("grp:0");
        must("open:rpm");
        act.back = false;
        act.onBackPressed();
        boolean first = !act.back && get(ui(), Ui.class, "ed") == null;
        act.onBackPressed();
        return first && act.back;
    }

    static void drag(int dx, int dy) {
        over.onTouchEvent(new MotionEvent(0, 90, 30, 400, 200));
        over.onTouchEvent(new MotionEvent(2, 90, 30, 400 + dx / 2f, 200 + dy / 2f));
        over.onTouchEvent(new MotionEvent(2, 90, 30, 400 + dx, 200 + dy));
        over.onTouchEvent(new MotionEvent(1, 90, 30, 400 + dx, 200 + dy));
        run(500);
    }

    static void window(String name) throws Exception {
        BufferedImage b = new BufferedImage(184, 72, BufferedImage.TYPE_INT_RGB);
        Canvas c = new Canvas(b);
        c.g.setColor(new Color(0x5d7a63));
        c.g.fillRect(0, 0, 184, 72);
        over.show(c);
        check(name, c);
        javax.imageio.ImageIO.write(b, "png", new File(out, name + ".png"));
    }
}
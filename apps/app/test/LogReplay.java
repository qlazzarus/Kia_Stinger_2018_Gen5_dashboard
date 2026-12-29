import com.stinger.dashboard.core.Elm;
import com.stinger.dashboard.core.Model;
import com.stinger.dashboard.core.Obd;
import com.stinger.dashboard.core.SniffGate;
import com.stinger.dashboard.core.Sniffer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 실제 차량 로그(sig_*.csv)의 OBD 원문을 앱 코어(Elm.parse, Model, Sniffer)에 그대로 먹여 보는 PC 재생 시험.
 *
 *   java -cp out/replay LogReplay <sig_*.csv 파일 또는 폴더>...
 *
 * 로그는 앱이 처음 받은 응답만 남기고(명령별 연결당 1회) 220자(probe는 120자)에서 자르므로
 * 연속 주행 전체가 아니라 "실제로 남은 원문 표본"을 재생한다. Bluetooth/USB I/O 자체는 재생하지 않는다.
 */
public class LogReplay {
    static final Pattern LINE = Pattern.compile(
        "^\\d+,,obd (rx|probe) ([0-9A-F]+) (OK|NONE|REFUSED|BUS|BAD)(?: ([0-9A-F]{2}))? \\d+ms(?: (.*))? @");

    static int checks, fails;
    static int rxLines, probeLines, skipped, busLines;
    static int stateOk, stateBad, payloadChecked, payloadBad, clippedOwn, modelFed, valueChecked, parseForeign;
    static int sniffFrames, sniffMsgs, sniffForeign;
    static final Map<String, Integer> sniffKeys = new TreeMap<String, Integer>();
    static final Map<String, Integer> foreignKeys = new TreeMap<String, Integer>();
    static final Map<String, Integer> loggedStates = new TreeMap<String, Integer>();
    static final Map<String, int[]> fileStats = new LinkedHashMap<String, int[]>();
    static final Map<String, String> clippedLines = new LinkedHashMap<String, String>();
    static final List<String> failures = new ArrayList<String>();

    static final class Rec {
        long ms;
        String kind, cmd, state, code, raw;
        int no;
    }

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            fails++;
            if (failures.size() < 40) failures.add(what);
        }
    }

    public static void main(String[] args) throws Exception {
        List<Path> files = new ArrayList<Path>();
        Set<String> names = new LinkedHashSet<String>();
        for (String a : args) addPath(Paths.get(a), files, names);
        if (files.isEmpty()) {
            System.out.println("usage: LogReplay <sig_*.csv file or directory>...");
            System.exit(2);
        }
        Collections.sort(files);
        for (Path f : files) replayFile(f);
        report();
        if (fails > 0) System.exit(1);
    }

    static void addPath(Path p, List<Path> out, Set<String> names) throws IOException {
        if (Files.isDirectory(p)) {
            DirectoryStream<Path> ds = Files.newDirectoryStream(p, "sig_*.csv");
            try {
                for (Path f : ds) {
                    if (Files.isRegularFile(f) && names.add(f.getFileName().toString())) out.add(f);
                }
            } finally {
                ds.close();
            }
        } else if (Files.isRegularFile(p)) {
            if (names.add(p.getFileName().toString())) out.add(p);
        } else {
            System.out.println("skip missing " + p);
        }
    }

    static Obd.Req req(String cmd) {
        for (Obd.Req r : Obd.ALL.values()) if (r.cmd.equals(cmd)) return r;
        for (int b : Obd.SUPPORT_BASES) if (cmd.equals("01" + hex2(b))) return Obd.supportProbe(b);
        return null;
    }

    static int st(String s) {
        if ("OK".equals(s)) return Elm.OK;
        if ("REFUSED".equals(s)) return Elm.REFUSED;
        if ("BUS".equals(s)) return Elm.BUS;
        if ("BAD".equals(s)) return Elm.BAD;
        return Elm.NONE;
    }

    /** 로그에 적힌 요청 명령(010C, 22E0F1)의 응답 키. Obd.ALL에 없는 옛 명령도 비교할 수 있다. */
    static int keyOf(String cmd) {
        int sid = Integer.parseInt(cmd.substring(0, 2), 16);
        int id = Integer.parseInt(cmd.substring(2), 16);
        return (sid == 1 ? 0x10000 : 0x220000) | id;
    }

    static void replayFile(Path f) throws IOException {
        List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
        Model model = new Model();
        Model sniffModel = new Model();
        Model foreignModel = new Model();
        Sniffer sniffer = new Sniffer();
        Set<Integer> seenKeys = new LinkedHashSet<Integer>();
        List<Long> foreignAt = new ArrayList<Long>();
        long fuelAt = -1;
        double fuelLeft = Double.NaN;
        int[] stat = new int[6]; // lines, parsed, sniff msgs, foreign msgs, mismatches, clipped
        fileStats.put(f.getFileName().toString(), stat);
        int no = 0;
        for (String line : lines) {
            no++;
            if (line.contains(",link up @")) {
                // 하루 한 파일에 재부팅 세션이 이어 붙어 시각이 0부터 다시 시작한다. 앱처럼 모델과 조립 버퍼를 새로 만든다.
                model = new Model();
                sniffModel = new Model();
                foreignModel = new Model();
                sniffer = new Sniffer();
                seenKeys.clear();
                fuelAt = -1;
                fuelLeft = Double.NaN;
            }
            Matcher m = LINE.matcher(line);
            if (!m.find()) continue;
            Rec r = new Rec();
            r.no = no;
            r.kind = m.group(1);
            r.cmd = m.group(2);
            r.state = m.group(3);
            r.code = m.group(4);
            String raw = m.group(5);
            r.raw = raw == null ? "" : raw.trim();
            r.ms = leadingMs(line);
            stat[0]++;
            if ("rx".equals(r.kind)) rxLines++; else probeLines++;
            String key = r.kind + " " + r.cmd + " " + r.state;
            Integer c = loggedStates.get(key);
            loggedStates.put(key, c == null ? 1 : c + 1);
            if ("BUS".equals(r.state)) busLines++;

            Obd.Req q = req(r.cmd);
            String[] toks = frames(r.raw);

            // 1) Elm.parse 재생: 로그에 남은 원문을 명령별 CR 구분으로 되돌려 넣는다.
            if (q != null) {
                stat[1]++;
                String input;
                if (toks.length > 0) {
                    StringBuilder b = new StringBuilder();
                    for (String t : r.raw.trim().split("\\s+")) {
                        // 로그가 자른 끝의 반쪽 CAN 토큰은 버리되, STOPPED 같은 어댑터 문구는 Elm.parse에 그대로 보여 준다.
                        if (!frame(t) && t.matches("[0-9A-F]+")) continue;
                        if (b.length() > 0) b.append('\r');
                        b.append(t);
                    }
                    input = b.toString();
                } else {
                    input = r.raw;
                }
                Elm.Reply rep = Elm.parse(input, q);
                if (rep.foreign) parseForeign++;
                if (rep.state == st(r.state)) {
                    stateOk++;
                } else if (logClipped(r) && ("OK".equals(r.state) || "BAD".equals(r.state) && rep.state == Elm.NONE)) {
                    // 로그가 자르는 글자 수(220/120)에 걸려 우리 응답이나 뒤의 STOPPED가 로그에 없는 경우
                    clippedOwn++;
                    stat[5]++;
                    clippedLines.put(base(f) + ":" + no, r.kind + " " + r.cmd + " got " + name(rep.state)
                        + " raw=" + r.raw);
                } else {
                    stateBad++;
                    stat[4]++;
                    check(false, base(f) + ":" + no + " parse " + r.cmd + " logged " + r.state
                        + " got " + name(rep.state) + " raw=" + clip(r.raw));
                }
                if ("REFUSED".equals(r.state) && rep.state == Elm.REFUSED && r.code != null) {
                    check(rep.code == Integer.parseInt(r.code, 16),
                        base(f) + ":" + no + " refused code " + r.code + " got " + hex2(rep.code));
                }
                // 독립 재조립한 우리 응답과 바이트 비교
                byte[] expect = expectedPayload(toks, q);
                if (expect != null) {
                    payloadChecked++;
                    if (rep.state != Elm.OK || rep.d == null || !hex(rep.d).equals(hex(expect))) {
                        payloadBad++;
                        stat[4]++;
                        check(false, base(f) + ":" + no + " payload " + r.cmd + " want " + hex(expect)
                            + " got " + (rep.d == null ? "null" : hex(rep.d)));
                    }
                }
                // 2) Model에 넣고 그 자리에서 값이 계산되는지
                if (rep.state == Elm.OK && rep.d != null) {
                    boolean freshFuel = q.key == Obd.FUEL && (!seenKeys.contains(Obd.FUEL) || r.ms - fuelAt > 300000);
                    model.frame(q.key, rep.d, r.ms);
                    modelFed++;
                    modelValue(model, q.key, rep.d, base(f) + ":" + no, freshFuel, fuelLeft);
                    seenKeys.add(q.key);
                    if (q.key == Obd.FUEL && rep.d.length > 4 && (rep.d[4] & 255) != 255) {
                        fuelAt = r.ms;
                        fuelLeft = model.shown("left");
                    }
                }
            } else {
                skipped++;
            }

            // 3) Sniffer 재생: 로그의 모든 CAN 프레임을 ATMA 줄처럼 하나씩 먹인다.
            int wantKey = keyOf(r.cmd);
            for (int i = 0; i < toks.length; i++) {
                long t = r.ms + i;
                Sniffer.Msg sm = sniffer.feed(toks[i], t);
                sniffFrames++;
                if (sm == null) continue;
                sniffMsgs++;
                stat[2]++;
                String sk = hexKey(sm.key);
                Integer cc = sniffKeys.get(sk);
                sniffKeys.put(sk, cc == null ? 1 : cc + 1);
                sniffModel.frame(sm.key, sm.d, t);
                if (sm.key == Obd.BAT && sm.d.length > 37) checkBattery(sniffModel, sm.d, base(f) + ":" + no + " sniff");
                boolean foreign = sm.key != wantKey;
                if (foreign) {
                    sniffForeign++;
                    stat[3]++;
                    if (foreignAt.isEmpty() || foreignAt.get(foreignAt.size() - 1) != Long.valueOf(t)) foreignAt.add(t);
                    Integer fc = foreignKeys.get(sk);
                    foreignKeys.put(sk, fc == null ? 1 : fc + 1);
                    foreignModel.frame(sm.key, sm.d, t);
                    checkSniffed(foreignModel, sm, t, base(f) + ":" + no);
                }
            }
        }
        simulateGate(base(f), foreignAt);
    }

    /** 로그에 남은 다른 진단기 흔적 시각만으로 SniffGate 전환을 따라가 본다(참고용). */
    static void simulateGate(String name, List<Long> at) {
        if (at.isEmpty()) return;
        SniffGate g = new SniffGate();
        int resumed = 0;
        long first = at.get(0);
        for (int i = 0; i < at.size(); i++) {
            long t = at.get(i);
            if (g.sniffing() && g.due(t)) {
                g.resume(g.retryAt());
                resumed++;
            }
            if (!g.sniffing()) g.foreign(t);
            else g.line(t, true);
        }
        long last = g.lastObdAt();
        System.out.println(String.format(Locale.US,
            "  %-32s foreign evidence %d msgs, %d..%d ms; sniff from %d, level %d, retry due %d (+%d ms after last evidence), mid-retries %d",
            name, at.size(), first, at.get(at.size() - 1), g.sniffAt(), g.level(), g.retryAt(), g.retryAt() - last, resumed));
    }
    static boolean logClipped(Rec r) {
        return r.raw.length() >= ("probe".equals(r.kind) ? 117 : 217);
    }

    /** 로그 원문에서 계산한 값이 Model.shown()과 같은지(명령별 대표 항목). */
    static void modelValue(Model m, int key, byte[] d, String where, boolean freshFuel, double prevFuelLeft) {
        if (key == Obd.RPM && d.length >= 2) {
            valueChecked++;
            check(near(m.shown("rpm"), (((d[0] & 255) << 8) | (d[1] & 255)) / 4.0), where + " rpm=" + m.shown("rpm"));
        } else if (key == Obd.MAP && d.length >= 1) {
            valueChecked++;
            // 그 시점까지 받은 대기압이 없으면 1013 hPa로 계산한다(Model.baro()).
            double baro = m.frame(Obd.BARO_STD) != null ? m.shown("baro") : Double.NaN;
            if (Double.isNaN(baro) && m.frame(Obd.BARO) != null) baro = m.shown("baro");
            if (Double.isNaN(baro)) baro = 1013;
            check(near(m.shown("boost"), ((d[0] & 255) * 10 - baro) / 1000.0), where + " boost=" + m.shown("boost"));
        } else if (key == Obd.MAF && d.length >= 2) {
            valueChecked++;
            check(near(m.shown("maf"), (((d[0] & 255) << 8) | (d[1] & 255)) * .01), where + " maf=" + m.shown("maf"));
        } else if (key == Obd.FLOW && d.length >= 2) {
            valueChecked++;
            check(near(m.shown("flow"), (((d[0] & 255) << 8) | (d[1] & 255)) * .05), where + " flow=" + m.shown("flow"));
        } else if (key == Obd.COOL && d.length >= 1) {
            valueChecked++;
            double want = (d[0] & 255) == 255 ? Double.NaN : (d[0] & 255) - 40;
            check(same(m.shown("cool"), want), where + " cool=" + m.shown("cool"));
        } else if (key == Obd.BARO_STD && d.length >= 1) {
            valueChecked++;
            double want = (d[0] & 255) == 255 ? Double.NaN : (d[0] & 255) * 10.0;
            check(same(m.shown("baro"), want), where + " baro=" + m.shown("baro"));
        } else if (key == Obd.BARO && d.length > 9) {
            valueChecked++;
            // 기본 출처가 0133이면 그 값이 우선한다. 22ED01 값 자체는 Sniffer 쪽에서 외부 응답만으로 검증한다.
            check(m.frame(Obd.BARO) != null, where + " 22ED01 stored");
        } else if (key == Obd.DPF && d.length > 32) {
            valueChecked++;
            check(near(m.shown("dp"), Math.max(0, (d[31] & 255) * 4.31373 - 100)), where + " dp=" + m.shown("dp"));
            check(near(m.shown("iat"), (d[20] & 255) * .784314 - 50), where + " iat=" + m.shown("iat"));
            check(near(m.shown("dt"), (d[32] & 255) * 4.70588 + 99), where + " dt=" + m.shown("dt"));
        } else if (key == Obd.SOOT && d.length > 7) {
            valueChecked++;
            check(near(m.shown("soot"), (d[7] & 255) * .38824), where + " soot=" + m.shown("soot"));
        } else if (key == Obd.ATF && d.length > 22) {
            valueChecked++;
            check(near(m.shown("atf"), (d[13] & 255) - 40), where + " atf=" + m.shown("atf"));
            int raw = d[21] & 255;
            double want = raw == 255 || raw > 8 ? Double.NaN : raw;
            check(same(m.shown("num"), want), where + " gear=" + m.shown("num") + " raw=" + raw);
        } else if (key == Obd.VOLT && d.length >= 2) {
            valueChecked++;
            double bv = (((d[0] & 255) << 8) | (d[1] & 255)) * .001;
            // 22ED27? b34..35? ?? ??? ??? ?? ???. ????? ??? ?? 0142? ???.
            Model.Frame bf = m.frame(Obd.BAT);
            if (bf != null && bf.d.length > 37 && m.now - bf.t <= 60000) {
                int vu = ((bf.d[34] & 255) << 8) | (bf.d[35] & 255);
                if (vu != 0xFFFF) bv = vu / 1000.0 + 6;
            }
            check(near(m.shown("bv"), bv), where + " bv=" + m.shown("bv"));
        } else if (key == Obd.BAT && d.length > 37) {
            checkBattery(m, d, where);
        } else if (key == Obd.TPMS_REQ && d.length > 17) {
            valueChecked++;
            // 빈 응답이면 Model이 최근 바퀴 값을 합치므로, 합쳐진 프레임에서 기대값을 낸다.
            byte[] fd = m.frame(Obd.TPMS_REQ).d;
            int raw = fd[4] & 255;
            // 센서가 보고하지 않으면 raw 0/255 -> "연결 중"으로 값 없음
            double want = raw == 0 || raw == 255 ? Double.NaN : raw * .2;
            check(same(m.shown("tp0"), want), where + " tp0=" + m.shown("tp0") + " raw=" + raw);
        } else if (key == Obd.FUEL && d.length > 4) {
            valueChecked++;
            int raw = d[4] & 255;
            if (raw == 255) {
                check(Double.isNaN(m.shown("left")), where + " fuel 255 none");
            } else if (freshFuel) {
                // 5분 넘게 비었거나 첫 표본이면 새 기준값(0.5 L 단위)
                check(near(m.shown("left"), 0.5 * raw), where + " left=" + m.shown("left"));
            } else {
                // 표본 하나에 0.5 L 넘게 움직이지 않는다
                double got = m.shown("left");
                check(!Double.isNaN(got) && Math.abs(got - prevFuelLeft) <= 0.5 + 1e-6,
                    where + " left step " + prevFuelLeft + " -> " + got + " raw=" + raw);
            }
        }
    }

    /** 22ED27 b32..37: 전류(부호 16-bit/10 A), 전압(/1000+6 V), 온도(/2−40 °C). 0xFFFF는 값 없음. */
    static void checkBattery(Model m, byte[] d, String where) {
        valueChecked++;
        int cu = ((d[32] & 255) << 8) | (d[33] & 255);
        int vu = ((d[34] & 255) << 8) | (d[35] & 255);
        int tu = ((d[36] & 255) << 8) | (d[37] & 255);
        double cur = cu == 0xFFFF ? Double.NaN : (short) cu / 10.0;
        double vol = vu == 0xFFFF ? Double.NaN : vu / 1000.0 + 6;
        double tmp = tu == 0xFFFF ? Double.NaN : tu / 2.0 - 40;
        int soc = d[9] & 255;
        check(same(m.shown("bv"), vol), where + " bat.bv=" + m.shown("bv"));
        check(same(m.shown("ba"), cur), where + " bat.ba=" + m.shown("ba"));
        check(same(m.shown("bt"), tmp), where + " bat.bt=" + m.shown("bt"));
        check(same(m.shown("bs"), soc == 255 ? Double.NaN : soc), where + " bat.bs=" + m.shown("bs"));
    }

    static boolean same(double a, double b) {
        return Double.isNaN(a) ? Double.isNaN(b) : !Double.isNaN(b) && Math.abs(a - b) <= 1e-4 * Math.max(1, Math.abs(b));
    }

    static void checkSniffed(Model fm, Sniffer.Msg sm, long t, String where) {
        if (sm.key == Obd.BARO && sm.d.length > 9) {
            valueChecked++;
            check(near(fm.shown("baro"), (sm.d[9] & 255) * 13.72549),
                where + " sniffed 22ED01 baro=" + fm.shown("baro"));
        } else if (sm.key == (0x10000 | 0x04) && sm.d.length >= 1) {
            // 0104 엔진 부하: 현재 앱 항목에는 없지만 표준 PID 응답으로 온전히 재조립되는지
            valueChecked++;
            check(sm.d.length >= 1 && fm.frame(0x10004) != null, where + " sniffed 0104");
        } else if (sm.key == Obd.SULFUR && sm.d.length >= 2) {
            valueChecked++;
            int raw = ((sm.d[0] & 255) << 8) | (sm.d[1] & 255);
            check(near(fm.shown("sulfur"), raw * .15259), where + " sniffed 22ED29 sulfur=" + fm.shown("sulfur"));
        } else if (sm.key == Obd.CRANK && sm.d.length > 30) {
            valueChecked++;
            check(near(fm.shown("ctq"), (sm.d[30] & 255) * 600.0 / 255), where + " sniffed 22ED05 ctq=" + fm.shown("ctq"));
        }
    }

    static boolean near(double a, double b) {
        return !Double.isNaN(a) && Math.abs(a - b) <= 1e-4 * Math.max(1, Math.abs(b));
    }

    static long leadingMs(String line) {
        int i = 0;
        while (i < line.length() && Character.isDigit(line.charAt(i))) i++;
        return i == 0 ? 0 : Long.parseLong(line.substring(0, i));
    }

    static String base(Path f) {
        return f.getFileName().toString();
    }

    static String clip(String s) {
        return s.length() <= 90 ? s : s.substring(0, 90) + "...";
    }

    /** 로그 원문에서 온전한 CAN 프레임만 고른다(로그가 자른 끝의 반쪽 토큰은 버린다). */
    static String[] frames(String raw) {
        if (raw == null || raw.length() == 0) return new String[0];
        List<String> ok = new ArrayList<String>();
        for (String p : raw.trim().split("\\s+")) if (frame(p)) ok.add(p);
        return ok.toArray(new String[ok.size()]);
    }

    /** 11비트 CAN 헤더(3자) + 1~8바이트. ATS0/ATH1 ELM327 출력 한 줄. */
    static boolean frame(String t) {
        if (t.length() < 5 || t.length() > 19 || (t.length() & 1) == 0) return false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'A' && c <= 'F')) return false;
        }
        return true;
    }

    /** 독립 재조립: 로그의 프레임들에서 이 요청의 응답(서비스·번호 제외 데이터)을 찾는다. */
    static byte[] expectedPayload(String[] toks, Obd.Req q) {
        byte[] buf = null;
        int need = 0, seq = 0;
        for (String t : toks) {
            if (!frame(t)) continue;
            int hdr = Integer.parseInt(t.substring(0, 3), 16);
            if (hdr != q.hdr + 8) continue;
            byte[] d = unhex(t.substring(3));
            if (d.length == 0) continue;
            int p = d[0] & 255, type = p >> 4;
            byte[] msg = null;
            if (type == 0) {
                int len = p & 15;
                if (len <= 0 || len > d.length - 1) continue;
                msg = new byte[len];
                System.arraycopy(d, 1, msg, 0, len);
            } else if (type == 1) {
                if (d.length < 8) continue;
                need = ((p & 15) << 8) | (d[1] & 255);
                if (need < 8) continue;
                buf = new byte[need];
                System.arraycopy(d, 2, buf, 0, 6);
                seq = 1;
            } else if (type == 2 && buf != null && (p & 15) == seq) {
                int off = 6 + (seq - 1) * 7;
                int k = Math.min(d.length - 1, need - off);
                System.arraycopy(d, 1, buf, off, k);
                seq = (seq + 1) & 15;
                if (off + k >= need) { msg = buf; buf = null; }
            }
            if (msg == null) continue;
            if (msg.length >= 3 && (msg[0] & 255) == 0x7f && (msg[1] & 255) == q.sid) return null;
            int skip = q.sid == 1 ? 2 : 3;
            if (msg.length <= skip || (msg[0] & 255) != q.sid + 0x40) continue;
            int id = q.sid == 1 ? msg[1] & 255 : ((msg[1] & 255) << 8) | (msg[2] & 255);
            if (id != q.id) continue;
            byte[] out = new byte[msg.length - skip];
            System.arraycopy(msg, skip, out, 0, out.length);
            return out;
        }
        return null;
    }

    static byte[] unhex(String s) {
        if ((s.length() & 1) != 0) return new byte[0];
        byte[] d = new byte[s.length() / 2];
        for (int i = 0; i < d.length; i++) {
            d[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return d;
    }

    static String hex(byte[] d) {
        StringBuilder b = new StringBuilder();
        for (byte x : d) b.append(b.length() == 0 ? "" : " ").append(String.format(Locale.US, "%02X", x & 255));
        return b.toString();
    }

    static String hex2(int v) {
        return String.format(Locale.US, "%02X", v & 255);
    }

    static String hexKey(int key) {
        if ((key & 0xff0000) == 0x220000) return String.format(Locale.US, "22%04X", key & 0xffff);
        if ((key & 0xff0000) == 0x010000) return String.format(Locale.US, "01%02X", key & 0xff);
        return String.format(Locale.US, "%X", key);
    }

    static String name(int st) {
        switch (st) {
            case Elm.OK: return "OK";
            case Elm.NONE: return "NONE";
            case Elm.REFUSED: return "REFUSED";
            case Elm.BUS: return "BUS";
            case Elm.BAD: return "BAD";
            default: return "?";
        }
    }

    static void report() {
        System.out.println("files " + fileStats.size() + ", rx lines " + rxLines + ", probe lines " + probeLines
            + ", unsupported-cmd skipped " + skipped + ", BUS lines " + busLines);
        System.out.println("Elm.parse: logged state matched " + stateOk + ", mismatched " + stateBad
            + ", own reply cut by log clip " + clippedOwn + ", foreign flag on " + parseForeign + " lines");
        System.out.println("payload bytes: checked " + payloadChecked + ", mismatched " + payloadBad);
        System.out.println("Model: payloads fed " + modelFed + ", value checks " + valueChecked);
        System.out.println("Sniffer: frames " + sniffFrames + ", messages " + sniffMsgs
            + ", from other tester " + sniffForeign);
        System.out.println("Sniffer keys: " + sniffKeys);
        System.out.println("Other-tester keys (sniffed): " + foreignKeys);
        if (!clippedLines.isEmpty()) {
            System.out.println("Cut by log clip (not failures):");
            for (Map.Entry<String, String> e : clippedLines.entrySet()) {
                System.out.println("  " + e.getKey() + " " + clip(e.getValue()));
            }
        }
        for (Map.Entry<String, int[]> e : fileStats.entrySet()) {
            int[] s = e.getValue();
            if (s[0] == 0) continue;
            System.out.println(String.format(Locale.US, "  %-32s lines=%-3d parsed=%-3d sniff=%-3d foreign=%-2d bad=%-2d clipped=%d",
                e.getKey(), s[0], s[1], s[2], s[3], s[4], s[5]));
        }
        if (!failures.isEmpty()) {
            System.out.println("Failures (first " + failures.size() + "):");
            for (String x : failures) System.out.println("  FAIL " + x);
        }
        System.out.println(checks + " checks, " + fails + " failed");
    }
}

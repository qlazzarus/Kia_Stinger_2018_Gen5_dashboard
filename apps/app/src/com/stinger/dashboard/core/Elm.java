package com.stinger.dashboard.core;

import java.io.IOException;

/**
 * ELM327 어댑터와 주고받는 글자. 블루투스는 모르고 Pipe로만 말하므로 PC에서 시험한다.
 * 차에 보내는 것은 읽기 전용 서비스 01과 22뿐이다. 다른 것은 send()가 막는다.
 */
public final class Elm {
    public interface Pipe {
        void write(byte[] b) throws IOException;

        /** 한 글자. ms 안에 오지 않으면 -1, 끊겼으면 IOException. */
        int read(int ms) throws IOException;
    }

    public interface Log {
        void line(String s);
    }

    /** 어댑터가 제때 답하지 않음. 연결을 새로 해야 한다. */
    public static final class Late extends IOException {
        Late(String s) {
            super(s);
        }
    }

    /** OK: 값이 옴, NONE: 답 없음, REFUSED: 차가 거절함, BUS: 차와 통신이 안 됨, BAD: 답이 깨짐. */
    public static final int OK = 0, NONE = 1, REFUSED = 2, BUS = 3, BAD = 4;

    public static final class Reply {
        public int state = NONE, code;
        /** 서비스와 번호를 뺀 데이터. Torque 식의 A가 d[0]이다. */
        public byte[] d;
        public String raw = "";
        /** 우리 요청의 응답이 아닌 OBD 응답(다른 진단기의 것)이 같은 응답 문자열에 섞였는지. */
        public boolean foreign;
    }

    private static final int AT_MS = 2000, ASK_MS = 6000, LONG = 8192;

    private final Pipe pipe;
    private final Log log;
    private int hdr = -1;
    private boolean fcSet;
    /** ATMA(엿듣기) 중인지, 그리고 부분 줄을 모아 두는 버퍼. */
    private boolean monitor, fcOff;
    private final StringBuilder monBuf = new StringBuilder(64);
    /** 어댑터가 말한 이름. */
    public String name = "";

    public Elm(Pipe pipe, Log log) {
        this.pipe = pipe;
        this.log = log;
    }

    /** 보내도 되는 글자인지. 설정 명령(AT)과 읽기 요청만 통과한다. */
    static boolean allowed(String s) {
        if (s.matches("AT[A-Z0-9]+")) return !s.startsWith("ATPP") && !s.startsWith("ATMA") && !s.startsWith("ATBRD");
        return s.matches("01[0-9A-F]{2}|22[0-9A-F]{4}");
    }

    /** 앞의 답이 늦게 온 것을 버린다. 끊임없이 들어와도 여기서 멈추지 않게 상한을 둔다. */
    private void drain() throws IOException {
        for (int n = 0; n < 512 && pipe.read(0) >= 0; n++) continue;
    }

    private String send(String s, int ms) throws IOException {
        if (!allowed(s)) throw new IllegalArgumentException(s);
        // 앞의 답이 늦게 온 것은 버린다
        drain();
        pipe.write((s + "\r").getBytes("US-ASCII"));
        String r = prompt(s, ms);
        // 에코를 끄기 전에는 보낸 글자가 그대로 돌아온다
        int i = r.indexOf(s);
        return i < 0 ? r : r.substring(i + s.length());
    }

    private String prompt(String s, int ms) throws IOException {
        StringBuilder b = new StringBuilder(64);
        long end = System.nanoTime() + ms * 1000000L;
        while (true) {
            long left = (end - System.nanoTime()) / 1000000;
            int c = left <= 0 ? -1 : pipe.read((int) left);
            if (c < 0) throw new Late(s + " → " + clean(b.toString()));
            if (c == '>') return b.toString();
            if (c == 0) continue;
            b.append((char) c);
            if (b.length() > LONG) throw new IOException(s + " → 답이 끝나지 않음");
        }
    }

    static String clean(String s) {
        return s.replaceAll("[^\\x20-\\x7e]+", " ").trim();
    }

    private String at(String s, int ms) throws IOException {
        String r = clean(send(s, ms));
        log.line(s + " → " + r);
        return r;
    }

    private boolean ok(String s) throws IOException {
        return at(s, AT_MS).contains("OK");
    }

    private void must(String s) throws IOException {
        if (!ok(s) && !ok(s)) throw new IOException(s + "를 받아들이지 않음");
    }

    /** 어댑터를 처음 상태로 돌리고, 스팅어의 진단 통신(11비트 CAN, 500 kbps)에 맞춘다. */
    public void open() throws IOException {
        hdr = -1;
        fcSet = false;
        monitor = false;
        fcOff = false;
        monBuf.setLength(0);
        String r;
        try {
            r = at("ATZ", 4000);
        } catch (Late e) {
            // 앞의 연결에서 하던 일이 남아 있으면 첫 글자는 그 일을 멈추는 데 쓰인다
            log.line("ATZ late: " + e.getMessage());
            r = at("ATZ", 5000);
        }
        must("ATE0");
        if (!r.contains("ELM") && !r.contains("OBD")) r = at("ATI", AT_MS);
        name = r.length() > 40 ? r.substring(0, 40) : r;
        ok("ATL0");
        ok("ATS0");
        must("ATH1");
        ok("ATAL");
        ok("ATCAF1");
        must("ATSP6");
        ok("ATAT1");
        ok("ATST64");
    }

    /** 물어볼 제어기를 고른다. 그 제어기의 답(번호 + 8)만 받는다. */
    private void target(int h) throws IOException {
        if (h == hdr) return;
        hdr = -1;
        String s = hex3(h);
        must("ATSH" + s);
        // 엿듣기(ATMA) 때 껐던 자동 흐름 제어를 되살린다
        if (fcOff && ok("ATCFC1")) fcOff = false;
        // 긴 응답은 물어본 제어기만 받으면 되지만, 이 명령을 모르는 어댑터도 있어서 있어도 없어도 된다
        ok("ATCRA" + hex3(h + 8));
        // 여러 줄로 오는 답을 이어 달라는 신호를 물어본 제어기에게 보낸다. 모르는 어댑터는 알아서 한다
        if (ok("ATFCSH" + s) && !fcSet) fcSet = ok("ATFCSD300000") && ok("ATFCSM1");
        hdr = h;
    }

    static String hex3(int v) {
        return Integer.toHexString(0x1000 | v).substring(1).toUpperCase(java.util.Locale.US);
    }

    public Reply ask(Obd.Req r) throws IOException {
        target(r.hdr);
        return parse(send(r.cmd, ASK_MS), r);
    }

    /** ATMA(monitor all)로 들어가 다른 진단기의 OBD 통신과 차량 CAN을 엿듣는다. 우리 요청과 흐름 제어는 멈춘다.
     *  v3.3: 기본은 수신 필터를 풀어 전체 11비트 CAN(진단 7E0~7EF + 엔진/변속 CAN 0x316 등)을 받는다.
     *  ATCRA(인자 없음)나 ATAR을 거절하는 어댑터만 7EX/7E8로 물러난다. narrow면 처음부터 7EX/7E8만 받는다.
     *  돌려주는 값은 실제로 걸린 필터("ALL", "7EX", "7E8")다. */
    public String monitorStart(boolean narrow) throws IOException {
        drain();
        // 다른 진단기의 멀티프레임 통신에 우리가 흐름 제어(FC)를 보내지 않게 한다.
        // ATCFC0를 받아들이지 않는 어댑터는 ATMA에서도 FC를 보낼 수 있으므로 엿듣기 자체를 하지 않는다.
        if (!ok("ATCFC0")) throw new IOException("ATCFC0 거부: 공존 엿듣기 불가");
        fcOff = true;
        hdr = -1;
        fcSet = false;
        String filter = null;
        if (!narrow) {
            // ATCM000 makes every CAN mask bit "don't care" so ATMA receives all IDs. If the clone rejects it,
            // fall back to ATCRA/ATAR (restore the default receive filter).
            if (ok("ATCM000") || ok("ATCRA") || ok("ATAR")) filter = "ALL";
        }
        if (filter == null) {
            if (!narrow && ok("ATCRA7EX")) filter = "7EX";
            else if (ok("ATCRA7E8")) filter = "7E8";
            else throw new IOException("수신 필터를 받아들이지 않음");
        }
        monBuf.setLength(0);
        monitor = true;
        pipe.write("ATMA\r".getBytes("US-ASCII"));
        return filter;
    }

    /** 진단용: 지정한 응답 헤더 하나(예 7A8, 7CE)만 받아 ATMA로 엿듣는다. */
    public String monitorStartRaw(String id) throws IOException {
        drain();
        if (!ok("ATCFC0")) throw new IOException("ATCFC0 거부: 공존 엿듣기 불가");
        fcOff = true;
        hdr = -1;
        fcSet = false;
        if (!ok("ATCRA" + id)) throw new IOException("수신 필터 " + id + "를 받아들이지 않음");
        monBuf.setLength(0);
        monitor = true;
        pipe.write("ATMA\r".getBytes("US-ASCII"));
        return id;
    }

    /** 엿듣기 중인지. ATMA가 스스로 끝나 '>'를 받으면 false가 된다. */
    public boolean monitoring() {
        return monitor;
    }

    /** 모니터(ATMA)에서 한 줄을 읽는다. ms 안에 줄이 끝나지 않으면 null이고 받은 조각은 다음 호출에 이어 읽는다. */
    public String monitorLine(int ms) throws IOException {
        long end = ms <= 0 ? 0 : System.nanoTime() + ms * 1000000L;
        while (true) {
            int wait;
            if (ms <= 0) wait = 0;
            else {
                long left = (end - System.nanoTime()) / 1000000;
                if (left < 0) return null;
                wait = (int) Math.max(1, left);
            }
            int c = pipe.read(wait);
            if (c < 0) {
                if (ms > 0 && System.nanoTime() < end) continue;
                return null;
            }
            if (c == '>') {
                monitor = false;
                if (monBuf.length() > 0) {
                    String s = monBuf.toString();
                    monBuf.setLength(0);
                    return s;
                }
                return null;
            }
            if (c == '\r' || c == '\n') {
                if (monBuf.length() == 0) continue;
                String s = monBuf.toString();
                monBuf.setLength(0);
                return s;
            }
            if (c == 0) continue;
            if (monBuf.length() < 160) monBuf.append((char) c);
        }
    }

    /** 엿듣기를 멈추고 평소 요청 모드로 돌아간다. 다음 ask()가 헤더·필터·흐름 제어를 다시 세운다. */
    public void monitorStop() throws IOException {
        // 이미 스스로 끝나 '>'가 와 있으면 '\r'를 보내지 않는다. ELM327은 '\r'만 받으면 앞 명령(ATMA)을 되풀이한다
        for (int k = 0; monitor && k < LONG; k++) {
            int c = pipe.read(0);
            if (c < 0) break;
            if (c == '>') monitor = false;
        }
        if (monitor) {
            // ATMA는 아무 글자나 보내면 멈추고 '>'를 보낸다.
            // 빈 \r은 프롬프트에서 직전 명령(ATMA)을 되풀이하므로, ATMA 종료가 늦게 보이는 경합에서도 안전한 ATI를 보낸다
            pipe.write("ATI\r".getBytes("US-ASCII"));
            long end = System.nanoTime() + AT_MS * 1000000L;
            while (true) {
                long left = (end - System.nanoTime()) / 1000000;
                int c = left <= 0 ? -1 : pipe.read((int) Math.max(1, left));
                if (c < 0) throw new Late("ATMA 멈춤");
                if (c == '>') break;
            }
        }
        monitorAbort();
    }

    /** ATMA를 보내지 않고 엿듣기 상태만 되돌린다('?'로 거절당했을 때 등). */
    public void monitorAbort() {
        monitor = false;
        monBuf.setLength(0);
        hdr = -1;
        fcSet = false;
    }

    private static int nib(char c) {
        return c >= '0' && c <= '9' ? c - '0' : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
    }

    /** "7E8" + 데이터로 된 한 줄. 그런 줄이 아니면 null. */
    private static byte[] line(String t, String rx) {
        if (t.length() < 5 || t.length() > 19 || (t.length() & 1) == 0 || !t.startsWith(rx)) return null;
        byte[] d = new byte[(t.length() - 3) / 2];
        for (int i = 0; i < d.length; i++) {
            int h = nib(t.charAt(3 + i * 2)), l = nib(t.charAt(4 + i * 2));
            if (h < 0 || l < 0) return null;
            d[i] = (byte) (h << 4 | l);
        }
        return d;
    }

    /** 어댑터가 준 글자를 풀어 물어본 값을 찾는다. 여러 줄로 온 답은 순서를 확인하며 잇는다.
     *  같은 OBD 버스에 다른 진단기가 있으면 남의 응답(특히 멀티프레임)이 섞여 들어올 수 있다.
     *  첫 프레임의 서비스·번호가 이 요청의 응답(양성 41/62 또는 부정 7F)과 다르면 그 응답이 끝날 때까지 무시하고,
     *  우리 응답 뒤에 섞인 남의 응답은 r.foreign으로 알려 준다(엿듣기 전환 판단용). */
    public static Reply parse(String s, Obd.Req q) {
        Reply r = new Reply();
        r.raw = clean(s);
        String rx = hex3(q.hdr + 8);
        byte[] buf = null;
        int n = 0, seq = 0;
        boolean bad = false, bus = false, foreignOpen = false;
        for (String x : s.toUpperCase(java.util.Locale.US).split("[\r\n]+")) {
            String t = x.replaceAll("[^\\x21-\\x7e]", "");
            byte[] d = line(t, rx);
            if (d == null) {
                if (t.contains("UNABLE") || t.contains("CANERROR") || t.contains("BUS") || t.contains("FBERROR")) bus = true;
                else if (t.contains("ERROR") || t.contains("FULL") || t.contains("STOPPED") || t.contains("?") || t.contains("ALERT") || t.contains("RESET") || t.startsWith(rx)) bad = true;
                continue;
            }
            int p = d[0] & 255;
            byte[] m = null;
            if (p >> 4 == 0) {
                if (p == 0 || p > d.length - 1) {
                    bad = true;
                    continue;
                }
                m = new byte[p];
                System.arraycopy(d, 1, m, 0, p);
            } else if (p >> 4 == 1) {
                int len = d.length < 8 ? 0 : (p & 15) << 8 | d[1] & 255;
                if (len < 8) {
                    bad = true;
                    continue;
                }
                // 다른 진단기의 멀티프레임 응답이면 우리 버퍼를 건드리지 않고 버린다.
                if (!headMatches(q, d)) {
                    r.foreign = true;
                    foreignOpen = true;
                    buf = null;
                    continue;
                }
                foreignOpen = false;
                buf = new byte[len];
                n = 6;
                seq = 1;
                System.arraycopy(d, 2, buf, 0, 6);
                continue;
            } else if (p >> 4 == 2) {
                // 버린 다른 응답의 이어짐은 무시한다.
                if (foreignOpen) {
                    r.foreign = true;
                    continue;
                }
                if (buf == null) {
                    // 첫 프레임 없이 온 이어짐 프레임: 남의 응답 꼬리이거나 첫 프레임을 놓친 것
                    r.foreign = true;
                    continue;
                }
                if ((p & 15) != seq) {
                    buf = null;
                    bad = true;
                    r.foreign = true;
                    continue;
                }
                int k = Math.min(d.length - 1, buf.length - n);
                System.arraycopy(d, 1, buf, n, k);
                n += k;
                seq = seq + 1 & 15;
                if (n == buf.length) {
                    m = buf;
                    buf = null;
                }
            } else {
                continue;
            }
            if (m == null) continue;
            if (m.length >= 3 && (m[0] & 255) == 0x7f) {
                if ((m[1] & 255) != q.sid) {
                    r.foreign = true; // 다른 서비스 요청이 거절된 답
                    continue;
                }
                // 7F에는 요청 번호가 없어 남의 거절과 구분할 수 없다. 우리 것으로 보고 기록만 한다.
                if (r.state == NONE) {
                    r.code = m[2] & 255;
                    // 0x78(보류), 0x21(바쁨), 0x22(조건 미충족)은 일시 거절이라 미지원으로 확정하지 않는다
                    if (r.code != 0x78 && r.code != 0x21 && r.code != 0x22) r.state = REFUSED;
                }
                continue;
            }
            int skip = q.sid == 1 ? 2 : 3;
            if (m.length <= skip) {
                // 데이터가 없는 양성 응답은 깨진 응답(우리 서비스)·남의 응답(다른 서비스)으로 나눈다
                if ((m[0] & 255) == q.sid + 0x40) bad = true;
                else if (positive(m)) r.foreign = true;
                continue;
            }
            if ((m[0] & 255) != q.sid + 0x40) {
                if (positive(m)) r.foreign = true;
                continue;
            }
            int id = q.sid == 1 ? m[1] & 255 : (m[1] & 255) << 8 | m[2] & 255;
            if (id != q.id) {
                r.foreign = true;
                continue;
            }
            if (r.state != OK) {
                r.state = OK;
                r.code = 0; // 앞에 섞인 7F 거절 코드를 남기지 않는다
                r.d = new byte[m.length - skip];
                System.arraycopy(m, skip, r.d, 0, r.d.length);
            }
            // 우리 응답을 찾은 뒤에도 계속 읽어, 뒤에 섞인 남의 응답 표시(r.foreign)를 붙인다
        }
        if (r.state == NONE) {
            if (bad || buf != null) r.state = BAD;
            else if (bus) r.state = BUS;
        }
        return r;
    }

    /** 서비스 01/22의 양성 응답(41..4A PID …, 62/63 DID …) 모양인지. */
    private static boolean positive(byte[] m) {
        if (m == null || m.length == 0) return false;
        int b = m[0] & 255;
        return b >= 0x41 && b <= 0x4a || b == 0x62 || b == 0x63;
    }

    /** 멀티프레임 첫 프레임(b[0]=PCI, b[1]=길이, b[2..7]=첫 6바이트)이 이 요청의 응답인지. */
    static boolean headMatches(Obd.Req q, byte[] d) {
        if (d.length < 8) return false;
        int b0 = d[2] & 255;
        if (b0 == 0x7f) return (d[3] & 255) == q.sid;
        if (b0 != q.sid + 0x40) return false;
        if (q.sid == 1) return (d[3] & 255) == q.id;
        return ((d[3] & 255) << 8 | (d[4] & 255)) == q.id;
    }
}

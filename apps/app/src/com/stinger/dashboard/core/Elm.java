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
    }

    private static final int AT_MS = 2000, ASK_MS = 6000, LONG = 8192;

    private final Pipe pipe;
    private final Log log;
    private int hdr = -1;
    private boolean fcSet;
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

    private String send(String s, int ms) throws IOException {
        if (!allowed(s)) throw new IllegalArgumentException(s);
        // 앞의 답이 늦게 온 것은 버린다
        while (pipe.read(0) >= 0) continue;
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
     *  첫 프레임의 서비스·번호가 이 요청의 응답(양성 41/62 또는 부정 7F)과 다르면 그 응답이 끝날 때까지 무시한다. */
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
                if (foreignOpen) continue;
                if (buf == null) continue;
                if ((p & 15) != seq) {
                    buf = null;
                    bad = true;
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
            if (m.length >= 3 && (m[0] & 255) == 0x7f && (m[1] & 255) == q.sid) {
                r.code = m[2] & 255;
                // 0x78은 "조금 뒤에 답하겠다"이다. 이어서 답이 오면 그것을 쓴다
                if (r.code != 0x78) r.state = REFUSED;
                continue;
            }
            int skip = q.sid == 1 ? 2 : 3;
            if (m.length <= skip || (m[0] & 255) != q.sid + 0x40) continue;
            int id = q.sid == 1 ? m[1] & 255 : (m[1] & 255) << 8 | m[2] & 255;
            if (id != q.id) continue;
            r.state = OK;
            r.d = new byte[m.length - skip];
            System.arraycopy(m, skip, r.d, 0, r.d.length);
            return r;
        }
        if (r.state == NONE && (bad || buf != null)) r.state = BAD;
        else if (r.state == NONE && bus) r.state = BUS;
        return r;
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

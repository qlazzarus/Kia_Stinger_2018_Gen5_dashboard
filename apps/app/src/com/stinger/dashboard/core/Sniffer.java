package com.stinger.dashboard.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ELM327 ATMA(monitor all) 모드로 엿들은 CAN 프레임을 OBD-II 응답으로 다시 맞춘다.
 * 다른 진단기가 OBD 버스에 보낸 요청의 응답(41 PID …, 62 DID …, 멀티프레임)을
 * 우리 Model.frame이 쓰는 key(0x10000|PID, 0x220000|DID)와 데이터 모양으로 바꾼다.
 * Android 클래스를 쓰지 않아 PC에서 시험한다.
 */
public final class Sniffer {
    /** 스니핑으로 얻은 응답 하나. d는 서비스·번호를 뺀 데이터다. */
    public static final class Msg {
        public final int key;
        public final byte[] d;

        Msg(int key, byte[] d) {
            this.key = key;
            this.d = d;
        }
    }

    private static final class Asm {
        byte[] buf;
        int n, seq;
        long t;
    }

    private static final class Frame {
        int hdr;
        byte[] d;
    }

    private final Map<Integer, Asm> open = new HashMap<Integer, Asm>();
    private boolean activity;
    private long lastLine;

    /** 마지막 feed() 줄이 OBD 요청/응답이었는지. 조용한 시간(재개 판단)에 쓴다. */
    public boolean activity() {
        return activity;
    }

    public long lastLineTime() {
        return lastLine;
    }

    public void reset() {
        open.clear();
        activity = false;
        lastLine = 0;
    }

    /** ATMA 한 줄을 먹이고, 완성된 OBD 응답이나 감시할 일반 CAN 프레임이 있으면 돌려준다. */
    public Msg feed(String line, long t) {
        activity = false;
        lastLine = t;
        Frame f = parse(line);
        if (f == null) return null;
        byte[] d = f.d;
        if (d.length == 0) return null;
        if (!isObdHeader(f.hdr)) {
            // 전체 수신(ATMA ALL)에서 잡힌 11비트 일반 CAN 프레임. OBD 통신 활동으로는 세지 않는다.
            if (!canSignal(f.hdr)) return null;
            byte[] x = new byte[d.length];
            System.arraycopy(d, 0, x, 0, d.length);
            return new Msg(f.hdr, x);
        }
        // 오래된 조립 버퍼는 버린다(다른 진단기 프레임이 끊겼을 때)
        if (!open.isEmpty()) {
            for (Integer k : new java.util.ArrayList<Integer>(open.keySet())) {
                Asm a = open.get(k);
                if (a != null && t - a.t > 3000) open.remove(k);
            }
        }
        int p = d[0] & 255, type = p >> 4;
        if (type == 0) {
            int len = p & 15;
            if (len <= 0 || len > 7 || len > d.length - 1) return null; // 11비트 CAN 단일 프레임은 7바이트까지
            open.remove(f.hdr); // 같은 헤더에 남은 미완성 멀티프레임은 폐기
            activity = isObdFrame(f.hdr, d, 1, len);
            return msg(d, 1, len);
        } else if (type == 1) {
            if (d.length < 8) return null;
            int len = ((p & 15) << 8) | (d[1] & 255);
            if (len < 8) return null;
            activity = isObdFrame(f.hdr, d, 2, Math.min(6, len));
            Asm a = new Asm();
            a.buf = new byte[len];
            System.arraycopy(d, 2, a.buf, 0, 6);
            a.n = 6;
            a.seq = 1;
            a.t = t;
            open.put(f.hdr, a);
            return null;
        } else if (type == 2) {
            // 첫 프레임을 놓쳤어도 OBD 헤더의 이어짐 프레임이면 버스가 아직 OBD 통신 중이다.
            if (isObdHeader(f.hdr)) activity = true;
            Asm a = open.get(f.hdr);
            if (a == null) return null;
            if ((p & 15) != a.seq) {
                open.remove(f.hdr);
                return null;
            }
            int k = Math.min(d.length - 1, a.buf.length - a.n);
            System.arraycopy(d, 1, a.buf, a.n, k);
            a.n += k;
            a.seq = a.seq + 1 & 15;
            a.t = t;
            if (a.n >= a.buf.length) {
                open.remove(f.hdr);
                return msg(a.buf, 0, a.buf.length);
            }
            return null;
        }
        return null;
    }

    /** 이 줄이 OBD 통신(요청 또는 응답)처럼 보이는지. 다른 진단기가 버스에 있는지 판단용. */
    public static boolean activityLine(String line) {
        Frame f = parse(line);
        if (f == null || f.d.length == 0) return false;
        int p = f.d[0] & 255, type = p >> 4;
        if (type == 0) {
            int len = p & 15;
            if (len <= 0 || len > 7 || len > f.d.length - 1) return false;
            return isObdFrame(f.hdr, f.d, 1, len);
        } else if (type == 1) {
            if (f.d.length < 8) return false;
            int len = ((p & 15) << 8) | (f.d[1] & 255);
            if (len < 8) return false;
            return isObdFrame(f.hdr, f.d, 2, Math.min(6, len));
        } else if (type == 2) {
            // 이어짐 프레임만 따로 보이면 다른 OBD 멀티프레임 통신 중으로 본다(진단 헤더만).
            return isObdHeader(f.hdr);
        }
        return false;
    }

    /** 진단 원문 기록용: OBD 진단 헤더(7E0~7EF 등)의 CAN 한 줄인지. 서비스 바이트와 무관하게 본다. */
    public static boolean isObdLine(String line) {
        Frame f = parse(line);
        return f != null && f.d.length > 0 && isObdHeader(f.hdr);
    }

    /** 진단 원문 기록용: 11비트 CAN 한 줄(OBD 헤더와 일반 CAN 모두)인지. 29비트·잡음 줄은 거른다. */
    public static boolean isRawLine(String line) {
        Frame f = parse(line);
        return f != null && f.d.length > 0;
    }

    /** 값을 읽을 일반 CAN ID인지. MICOM 펌웨어·opendbc에서 자리를 확인한 것만 먼저 받는다. */
    public static boolean canSignal(int id) {
        return id == 0x316 || id == 0x329 || id == 0x492;
    }

    /** 다른 진단기가 보낸 OBD 요청 줄인지(능동 무송신 엿보기에서 상대 감지용). 응답·흐름 제어·이어짐은 false. */
    public static boolean requestLine(String line) {
        Frame f = parse(line);
        if (f == null || f.d.length == 0 || !isObdHeader(f.hdr)) return false;
        int p = f.d[0] & 255, type = p >> 4, off;
        if (type == 0) {
            int len = p & 15;
            if (len <= 0 || len > 7 || len > f.d.length - 1) return false;
            off = 1;
        } else if (type == 1) {
            if (f.d.length < 8) return false;
            int len = ((p & 15) << 8) | (f.d[1] & 255);
            if (len < 8) return false;
            off = 2;
        } else {
            return false;
        }
        if (off >= f.d.length) return false;
        int b = f.d[off] & 255;
        // 요청 서비스: 01~0A, 21~23(UDS), 3E(TesterPresent). 응답(41~4A/62/63/7F)과 구분한다.
        return b >= 0x01 && b <= 0x0a || b >= 0x21 && b <= 0x23 || b == 0x3e;
    }

    /** 이미 서비스·번호를 뺀 응답 데이터가 OBD 양성/부정 응답 모양인지(Elm.parse가 남의 단일 응답을 표시할 때). */
    public static boolean obdPayload(byte[] m) {
        if (m == null || m.length == 0) return false;
        int b = m[0] & 255;
        return b >= 0x41 && b <= 0x4a || b == 0x62 || b == 0x63 || b == 0x7f;
    }

    private static boolean isObdHeader(int h) {
        return h >= 0x7e0 && h <= 0x7ef || h >= 0x7a0 && h <= 0x7af
            || h >= 0x7c0 && h <= 0x7cf || h >= 0x7d0 && h <= 0x7df;
    }

    private static boolean isObdFrame(int hdr, byte[] d, int off, int len) {
        if (!isObdHeader(hdr) || len <= 0 || off + len > d.length) return false;
        int b = d[off] & 255;
        // 요청: 01~0A, 21~23, 3E / 응답: 41~4A, 62, 63, 7F
        return b >= 0x01 && b <= 0x0a || b >= 0x21 && b <= 0x23 || b == 0x3e
            || b >= 0x41 && b <= 0x4a || b == 0x62 || b == 0x63 || b == 0x7f;
    }

    private static Msg msg(byte[] d, int off, int len) {
        if (len <= 0 || off + len > d.length) return null;
        int b0 = d[off] & 255;
        if (b0 == 0x41 && len >= 3) {          // 표준 서비스 01 응답(데이터 1바이트 이상)
            int pid = d[off + 1] & 255;
            byte[] x = new byte[len - 2];
            System.arraycopy(d, off + 2, x, 0, x.length);
            return new Msg(0x10000 | pid, x);
        }
        if (b0 == 0x62 && len >= 4) {          // 서비스 22 응답(데이터 1바이트 이상)
            int did = (d[off + 1] & 255) << 8 | (d[off + 2] & 255);
            byte[] x = new byte[len - 3];
            System.arraycopy(d, off + 3, x, 0, x.length);
            return new Msg(0x220000 | did, x);
        }
        return null;
    }

    private static Frame parse(String line) {
        if (line == null) return null;
        // "7E8 06 41 00 BE 1F ..." 또는 "7E8064100BE1F..." 둘 다 받는다. 공백을 뺀 전체 길이가 홀수(3+2n)여야 11비트 CAN이다.
        String s = line.replace(" ", "").replace("\t", "").trim().toUpperCase(Locale.US);
        if (s.length() < 5 || (s.length() & 1) == 0) return null;
        String h = s.substring(0, 3);
        if (!hex(h)) return null;
        String rest = s.substring(3);
        if (rest.length() < 2 || !hex(rest) || rest.length() > 16) return null; // 11비트 CAN 8바이트까지
        Frame f = new Frame();
        f.hdr = Integer.parseInt(h, 16);
        f.d = new byte[rest.length() / 2];
        for (int i = 0; i < f.d.length; i++) {
            f.d[i] = (byte) Integer.parseInt(rest.substring(i * 2, i * 2 + 2), 16);
        }
        return f;
    }

    private static boolean hex(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'A' && c <= 'F')) return false;
        }
        return s.length() > 0;
    }
}

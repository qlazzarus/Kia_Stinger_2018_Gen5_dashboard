package com.stinger.dashboard;

import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;

/**
 * USB OBD 어댑터(ELM327 USB)에 흔히 쓰는 USB-시리얼 칩을 다루는 최소 구현.
 * CH340/CH341, CP210x, PL2303, FTDI, 표준 CDC ACM을 지원한다.
 * 안드로이드 4.2.2에는 커널 시리얼 드라이버가 없어 사용자 공간(UsbManager)에서 직접 제어한다.
 */
final class UsbSerial {
    static final int CH340 = 1, CP21XX = 2, PL2303 = 3, FTDI = 4, CDC = 5;
    private static final int T = 5000;
    private static final int BAUD = 38400;

    final UsbDevice dev;
    final int type;
    private final UsbDeviceConnection conn;
    private final ArrayList<UsbInterface> claimed = new ArrayList<UsbInterface>();
    private UsbEndpoint rin, wout;
    private int ctrlIndex;
    private int plType;         // PL2303: 1=01, 2=HX, 3=T, 4=HXN
    private boolean ftdiPortIndex;
    private final byte[] ftTmp;

    /** 이 기기가 지원하는 USB-시리얼 칩인지. 0이면 지원하지 않음. */
    static int typeOf(UsbDevice d) {
        if (d == null) return 0;
        int v = d.getVendorId(), p = d.getProductId();
        if (v == 0x1a86 && (p == 0x7523 || p == 0x5523)) return CH340;
        if (v == 0x10c4 && (p == 0xea60 || p == 0xea70 || p == 0xea71)) return CP21XX;
        if (v == 0x067b && (p == 0x2303 || p >= 0x23a3 && p <= 0x23f3)) return PL2303;
        if (v == 0x0403 && (p == 0x6001 || p == 0x6010 || p == 0x6011 || p == 0x6014 || p == 0x6015 || p == 0x6049)) return FTDI;
        try {
            boolean comm = false;
            for (int i = 0; i < d.getInterfaceCount(); i++) {
                UsbInterface u = d.getInterface(i);
                if (u.getInterfaceClass() == UsbConstants.USB_CLASS_COMM && u.getInterfaceSubclass() == 2) comm = true;
            }
            if (comm) return CDC;
        } catch (RuntimeException e) {
            // 이상한 디스크립터는 무시
        }
        return 0;
    }

    static String nameOf(UsbDevice d) {
        int t = typeOf(d);
        String n = t == CH340 ? "CH340" : t == CP21XX ? "CP210x" : t == PL2303 ? "PL2303" : t == FTDI ? "FTDI" : "CDC ACM";
        return "USB OBD (" + n + ")";
    }

    static String idOf(UsbDevice d) {
        return String.format(Locale.US, "USB:%04X:%04X", d.getVendorId(), d.getProductId());
    }

    UsbSerial(UsbDeviceConnection conn, UsbDevice dev) throws IOException {
        this.conn = conn;
        this.dev = dev;
        this.type = typeOf(dev);
        if (type == 0) throw new IOException("지원하지 않는 USB 장치");
        this.ftTmp = new byte[Math.max(64, 64)];
    }

    void open(int baud) throws IOException {
        if (type == CH340) openCh340();
        else if (type == CP21XX) openCp21xx();
        else if (type == PL2303) openPl2303();
        else if (type == FTDI) openFtdi();
        else openCdc();
        if (rin == null || wout == null) throw new IOException("USB 통신 끝점을 찾지 못했습니다");
        set8N1(baud);
    }

    /** OBDLink EX처럼 115200을 쓰거나, 일반 ELM327처럼 38400을 쓰는 어댑터를 위해 바꿔 끼운다. */
    void setBaud(int baud) throws IOException {
        set8N1(baud);
    }

    void close() {
        for (UsbInterface u : claimed) {
            try {
                conn.releaseInterface(u);
            } catch (RuntimeException e) {
                // 이미 풀림
            }
        }
        claimed.clear();
        try {
            conn.close();
        } catch (RuntimeException e) {
            // 이미 닫힘
        }
    }

    private void claim(UsbInterface u) throws IOException {
        if (!conn.claimInterface(u, true)) throw new IOException("USB 인터페이스를 잡지 못했습니다");
        claimed.add(u);
    }

    private void endpoints(UsbInterface u) throws IOException {
        for (int i = 0; i < u.getEndpointCount(); i++) {
            UsbEndpoint e = u.getEndpoint(i);
            if (e.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
            if (e.getDirection() == UsbConstants.USB_DIR_IN) rin = e;
            else if (e.getDirection() == UsbConstants.USB_DIR_OUT) wout = e;
        }
    }

    // ---- 읽기/쓰기

    /** 있으면 양수 바이트 수. 시간이 지나면 0. */
    int read(byte[] buf, int timeoutMs) throws IOException {
        int to = timeoutMs <= 0 ? 1 : Math.min(timeoutMs, 100);
        if (type == FTDI) {
            int n = conn.bulkTransfer(rin, ftTmp, ftTmp.length, to);
            if (n <= 2) return 0;
            int max = Math.max(1, rin.getMaxPacketSize());
            int out = 0;
            for (int src = 0; src < n && out < buf.length; src += max) {
                int a = src + 2, b = Math.min(src + max, n);
                if (b <= a) continue;
                int len = Math.min(b - a, buf.length - out);
                System.arraycopy(ftTmp, a, buf, out, len);
                out += len;
            }
            return out;
        }
        int n = conn.bulkTransfer(rin, buf, Math.min(buf.length, 256), to);
        return n > 0 ? n : 0;
    }

    void write(byte[] b) throws IOException {
        int max = Math.max(1, wout.getMaxPacketSize());
        int off = 0;
        while (off < b.length) {
            int len = Math.min(max, b.length - off);
            byte[] out;
            if (off == 0) out = b;
            else {
                out = new byte[len];
                System.arraycopy(b, off, out, 0, len);
            }
            int n = conn.bulkTransfer(wout, out, len, 2000);
            if (n <= 0) throw new IOException("USB에 쓰지 못했습니다");
            off += n;
        }
    }

    // ---- 공통

    private void set8N1(int baud) throws IOException {
        if (type == CH340) {
            chSetBaud(baud);
            if (chOut(0x9a, 0x2518, 0xc3) < 0) throw new IOException("CH340 설정 실패");
        } else if (type == CP21XX) {
            cpBaud(baud);
            cpConfig(0x03, 0x0800);   // 8 data bits, 1 stop, no parity
        } else if (type == PL2303) {
            byte[] line = new byte[7];
            line[0] = (byte) baud; line[1] = (byte) (baud >> 8); line[2] = (byte) (baud >> 16); line[3] = (byte) (baud >> 24);
            line[4] = 0; // stop 1
            line[5] = 0; // parity none
            line[6] = 8;
            plCtrl(0x20, 0, 0, line);
            plReset();
        } else if (type == FTDI) {
            ftBaud(baud);
            ftCtrl(4, 8, 1, null);    // 8 data bits, parity none, stop 1
        } else if (type == CDC) {
            byte[] msg = {(byte) baud, (byte) (baud >> 8), (byte) (baud >> 16), (byte) (baud >> 24), 0, 0, 8};
            int r = conn.controlTransfer(0x21, 0x20, 0, ctrlIndex, msg, msg.length, T);
            if (r < 0) throw new IOException("CDC 라인 설정 실패");
            conn.controlTransfer(0x21, 0x22, 3, ctrlIndex, null, 0, T); // DTR + RTS
        }
    }

    // ---- CH340/CH341

    private void openCh340() throws IOException {
        for (int i = 0; i < dev.getInterfaceCount(); i++) claim(dev.getInterface(i));
        endpoints(dev.getInterface(dev.getInterfaceCount() - 1));
        chOut(0xa1, 0, 0);
        chSetBaud(9600);
        if (chOut(0x9a, 0x2518, 0xc3) < 0) throw new IOException("CH340 초기화 실패");
        if (chOut(0xa1, 0x501f, 0xd90a) < 0) throw new IOException("CH340 초기화 실패");
        chSetBaud(9600);
        chOut(0xa4, 0xffff, 0);
    }

    private int chOut(int req, int val, int idx) {
        return conn.controlTransfer(0x40, req, val, idx, null, 0, T);
    }

    private void chSetBaud(int baud) throws IOException {
        long factor, divisor;
        if (baud == 921600) { divisor = 7; factor = 0xf300; }
        else if (baud == 307200) { divisor = 7; factor = 0xd900; }
        else {
            factor = 1532620800L / baud;
            divisor = 3;
            while (factor > 0xfff0 && divisor > 0) { factor >>= 3; divisor--; }
            if (factor > 0xfff0) throw new IOException("CH340 baud");
            factor = 0x10000 - factor;
        }
        divisor |= 0x80;
        int v1 = (int) ((factor & 0xff00) | divisor), v2 = (int) (factor & 0xff);
        if (chOut(0x9a, 0x1312, v1) < 0 || chOut(0x9a, 0x0f2c, v2) < 0) throw new IOException("CH340 baud 설정 실패");
    }

    // ---- CP210x

    private void openCp21xx() throws IOException {
        UsbInterface u = dev.getInterface(0);
        claim(u);
        endpoints(u);
        ctrlIndex = u.getId();
        cpConfig(0x00, 1);       // UART enable
        cpConfig(0x07, 0x300);   // DTR/RTS disable
        cpConfig16(0x13, new byte[16]); // flow control none
    }

    private void cpConfig(int req, int val) throws IOException {
        int r = conn.controlTransfer(0x41, req, val, ctrlIndex, null, 0, T);
        if (r != 0) throw new IOException("CP210x 설정 실패: " + req);
    }

    private void cpConfig16(int req, byte[] data) throws IOException {
        int r = conn.controlTransfer(0x41, req, 0, ctrlIndex, data, data.length, T);
        if (r != data.length) throw new IOException("CP210x 흐름 설정 실패");
    }

    private void cpBaud(int baud) throws IOException {
        byte[] d = {(byte) baud, (byte) (baud >> 8), (byte) (baud >> 16), (byte) (baud >> 24)};
        int r = conn.controlTransfer(0x41, 0x1e, 0, ctrlIndex, d, 4, T);
        if (r < 0) throw new IOException("CP210x baud 설정 실패");
    }

    // ---- PL2303

    private void openPl2303() throws IOException {
        UsbInterface u = dev.getInterface(0);
        claim(u);
        for (int i = 0; i < u.getEndpointCount(); i++) {
            UsbEndpoint e = u.getEndpoint(i);
            int a = e.getAddress() & 0x0f;
            if (e.getDirection() == UsbConstants.USB_DIR_IN && e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (a == 3 || rin == null) rin = e;
            } else if (e.getDirection() == UsbConstants.USB_DIR_OUT && e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (a == 2 || wout == null) wout = e;
            }
        }
        byte[] raw = conn.getRawDescriptors();
        if (raw == null || raw.length < 14) throw new IOException("PL2303 디스크립터를 읽지 못했습니다");
        int usbVersion = ((raw[3] & 255) << 8) | (raw[2] & 255);
        int deviceVersion = ((raw[13] & 255) << 8) | (raw[12] & 255);
        int maxPacket0 = raw[7] & 255;
        if (dev.getDeviceClass() == 0x02 || maxPacket0 != 64) plType = 1;
        else if (usbVersion == 0x0200) {
            if ((deviceVersion == 0x0300 || deviceVersion == 0x0500) && testPlHx()) plType = 3;
            else plType = 4;
        } else plType = 2;
        plReset();
        if (plType != 4) plBlackMagic();
        plCtrl(0x22, 0, 0, null);
        if (plType == 4) plVendorOut(0x0a, 0xff, null);
        else plVendorOut(0, 0, null);
    }

    private void plReset() throws IOException {
        if (plType == 4) plVendorOut(0x07, 3, null);
        else {
            plVendorOut(0x08, 0, null);
            plVendorOut(0x09, 0, null);
        }
    }

    private boolean testPlHx() {
        try {
            plVendorIn(0x8080, 0, 1);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void plBlackMagic() throws IOException {
        plVendorIn(0x8484, 0, 1);
        plVendorOut(0x0404, 0, null);
        plVendorIn(0x8484, 0, 1);
        plVendorIn(0x8383, 0, 1);
        plVendorIn(0x8484, 0, 1);
        plVendorOut(0x0404, 1, null);
        plVendorIn(0x8484, 0, 1);
        plVendorIn(0x8383, 0, 1);
        plVendorOut(0, 1, null);
        plVendorOut(1, 0, null);
        plVendorOut(2, plType == 1 ? 0x24 : 0x44, null);
    }

    private byte[] plVendorIn(int val, int idx, int len) throws IOException {
        byte[] b = new byte[len];
        int req = plType == 4 ? 0x81 : 0x01;
        int r = conn.controlTransfer(0xc0, req, val, idx, b, len, T);
        if (r != len) throw new IOException("PL2303 제어 읽기 실패");
        return b;
    }

    private void plVendorOut(int val, int idx, byte[] data) throws IOException {
        int req = plType == 4 ? 0x80 : 0x01;
        int len = data == null ? 0 : data.length;
        int r = conn.controlTransfer(0x40, req, val, idx, data, len, T);
        if (r != len) throw new IOException("PL2303 제어 쓰기 실패");
    }

    private void plCtrl(int req, int val, int idx, byte[] data) throws IOException {
        int len = data == null ? 0 : data.length;
        int r = conn.controlTransfer(0x21, req, val, idx, data, len, T);
        if (r != len) throw new IOException("PL2303 라인 설정 실패");
    }

    // ---- FTDI

    private void openFtdi() throws IOException {
        UsbInterface u = dev.getInterface(0);
        claim(u);
        endpoints(u);
        if (rin == null || wout == null) throw new IOException("FTDI 끝점이 없습니다");
        if (ftCtrl(0, 0, 1, null) != 0) throw new IOException("FTDI 리셋 실패");
        if (ftCtrl(1, 0x0300, 1, null) != 0) throw new IOException("FTDI 제어 실패");
        if (ftCtrl(2, 0, 1, null) != 0) throw new IOException("FTDI 흐름 설정 실패");
        byte[] raw = conn.getRawDescriptors();
        int dtype = raw != null && raw.length > 13 ? raw[13] & 255 : 0;
        ftdiPortIndex = dtype == 7 || dtype == 8 || dtype == 9 || dev.getInterfaceCount() > 1;
    }

    private int ftCtrl(int req, int val, int idx, byte[] data) {
        return conn.controlTransfer(0x40, req, val, idx, data, data == null ? 0 : data.length, T);
    }

    private void ftBaud(int baud) throws IOException {
        int divisor, sub;
        if (baud >= 2500000) { divisor = 0; sub = 0; }
        else if (baud >= 1750000) { divisor = 1; sub = 0; }
        else {
            divisor = (24000000 << 1) / baud;
            divisor = (divisor + 1) >> 1;
            sub = divisor & 7;
            divisor >>= 3;
            if (divisor > 0x3fff) throw new IOException("FTDI baud");
        }
        int value = divisor, index = 0;
        switch (sub) {
            case 0: break;
            case 4: value |= 0x4000; break;
            case 2: value |= 0x8000; break;
            case 1: value |= 0xc000; break;
            case 3: index |= 1; break;
            case 5: value |= 0x4000; index |= 1; break;
            case 6: value |= 0x8000; index |= 1; break;
            case 7: value |= 0xc000; index |= 1; break;
            default: break;
        }
        if (ftdiPortIndex) index = (index << 8) | 1;
        if (ftCtrl(3, value, index, null) != 0) throw new IOException("FTDI baud 설정 실패");
    }

    // ---- CDC ACM

    private void openCdc() throws IOException {
        UsbInterface ctrl = null, data = null;
        for (int i = 0; i < dev.getInterfaceCount(); i++) {
            UsbInterface u = dev.getInterface(i);
            if (u.getInterfaceClass() == UsbConstants.USB_CLASS_COMM && u.getInterfaceSubclass() == 2) ctrl = u;
            if (u.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) data = u;
        }
        if (ctrl != null && data != null) {
            claim(ctrl);
            claim(data);
            ctrlIndex = ctrl.getId();
            endpoints(data);
        } else {
            UsbInterface u = dev.getInterface(0);
            if (u.getInterfaceClass() != UsbConstants.USB_CLASS_COMM || u.getInterfaceSubclass() != 2) {
                throw new IOException("CDC ACM 인터페이스가 없습니다");
            }
            claim(u);
            ctrlIndex = u.getId();
            endpoints(u);
        }
    }
}

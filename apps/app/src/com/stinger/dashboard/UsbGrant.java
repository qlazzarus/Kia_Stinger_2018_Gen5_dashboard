package com.stinger.dashboard;

import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * 루트 부팅 훅(stinger_hook.sh)이 app_process로 띄우는 보조 프로세스.
 * 이 내비는 USB 권한 창(SystemUI)이 동작하지 않아, 앱 대신 지원 USB-시리얼(OBD) 장치의
 * 권한을 대시보드 앱 UID에 부여한다. 일반 앱이 아니라 root(uid 0)로 실행된다.
 * 무엇을 했는지 /data/local/stinger/usb_grant.log에 남긴다.
 */
public final class UsbGrant {
    private static final String LOG = "/data/local/stinger/usb_grant.log";

    public static void main(String[] args) {
        int uid;
        try {
            uid = Integer.parseInt(args.length > 0 ? args[0] : "-1");
        } catch (RuntimeException e) {
            return;
        }
        if (uid <= 0) return;
        log("start uid=" + uid);
        String last = "";
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method getService = sm.getMethod("getService", String.class);
            Class<?> ic = Class.forName("android.hardware.usb.IUsbManager");
            Class<?> stub = Class.forName("android.hardware.usb.IUsbManager$Stub");
            Method asInterface = stub.getMethod("asInterface", IBinder.class);
            // 이 내비(LGE)의 IUsbManager는 AOSP 4.2의 HashMap getDeviceList() 대신
            // getDeviceList(out Bundle)이다. 두 모양을 모두 받는다.
            Method getList;
            boolean viaBundle = false;
            try {
                getList = ic.getMethod("getDeviceList", Bundle.class);
                viaBundle = true;
            } catch (NoSuchMethodException e) {
                getList = ic.getMethod("getDeviceList");
            }
            Method grant = ic.getMethod("grantDevicePermission", UsbDevice.class, int.class);
            boolean saidService = false;
            while (true) {
                try {
                    IBinder b = (IBinder) getService.invoke(null, "usb");
                    if (b != null) {
                        if (!saidService) {
                            saidService = true;
                            log("usb service ok getDeviceList(" + (viaBundle ? "Bundle" : "Map") + ")");
                        }
                        Object iusb = asInterface.invoke(null, b);
                        ArrayList<UsbDevice> ds = new ArrayList<UsbDevice>();
                        if (viaBundle) {
                            Bundle out = new Bundle();
                            getList.invoke(iusb, out);
                            for (String k : out.keySet()) {
                                Object x = out.get(k);
                                if (x instanceof UsbDevice) ds.add((UsbDevice) x);
                            }
                        } else {
                            Object o = getList.invoke(iusb);
                            if (o instanceof Map) {
                                for (Object x : ((Map<?, ?>) o).values()) {
                                    if (x instanceof UsbDevice) ds.add((UsbDevice) x);
                                }
                            }
                        }
                        StringBuilder sb = new StringBuilder();
                        if (!ds.isEmpty()) {
                            Collections.sort(ds, new java.util.Comparator<UsbDevice>() {
                                @Override public int compare(UsbDevice a, UsbDevice b) {
                                    return id(a).compareTo(id(b));
                                }
                            });
                            for (UsbDevice d : ds) {
                                if (!isObd(d)) continue;
                                if (sb.length() > 0) sb.append(' ');
                                sb.append(id(d));
                                try {
                                    grant.invoke(iusb, d, uid);
                                    sb.append("=granted");
                                } catch (Throwable t) {
                                    Throwable c = t.getCause() != null ? t.getCause() : t;
                                    sb.append("=fail(").append(c.getClass().getSimpleName());
                                    if (c.getMessage() != null) sb.append(' ').append(c.getMessage());
                                    sb.append(')');
                                }
                            }
                        }
                        String now = sb.length() == 0 ? "no obd device" : sb.toString();
                        if (!now.equals(last)) {
                            last = now;
                            log(now);
                        }
                    }
                } catch (Throwable t) {
                    Throwable c = t.getCause() != null ? t.getCause() : t;
                    String now = "error " + c.getClass().getSimpleName() + ": " + c.getMessage();
                    if (!now.equals(last)) {
                        last = now;
                        log(now);
                    }
                }
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        } catch (Throwable t) {
            log("fatal " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static String id(UsbDevice d) {
        return String.format(Locale.US, "%04X:%04X", d.getVendorId(), d.getProductId());
    }

    private static void log(String s) {
        java.io.FileWriter w = null;
        try {
            w = new java.io.FileWriter(LOG, true);
            w.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " " + s + "\n");
        } catch (Throwable t) {
            // 로그를 못 남겨도 권한 부여는 계속한다
        } finally {
            if (w != null) try {
                w.close();
            } catch (Throwable t) {
                // 이미 닫힘
            }
        }
    }

    private static boolean isObd(UsbDevice d) {
        int v = d.getVendorId(), p = d.getProductId();
        if (v == 0x1a86 && (p == 0x7523 || p == 0x5523)) return true;
        if (v == 0x10c4 && (p == 0xea60 || p == 0xea70 || p == 0xea71)) return true;
        if (v == 0x067b && (p == 0x2303 || p >= 0x23a3 && p <= 0x23f3)) return true;
        if (v == 0x0403 && (p == 0x6001 || p == 0x6010 || p == 0x6011 || p == 0x6014 || p == 0x6015 || p == 0x6049)) return true;
        try {
            for (int i = 0; i < d.getInterfaceCount(); i++) {
                if (d.getInterface(i).getInterfaceClass() == 2) return true;
            }
        } catch (RuntimeException e) {
            // 이상한 디스크립터
        }
        return false;
    }

    private UsbGrant() {}
}

package com.stinger.dashboard;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import com.stinger.dashboard.core.Drive;
import com.stinger.dashboard.core.Model;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * 주행 기록. 달리는 동안 2초마다 화면 값과 GPS 위치를 한 줄로 모아, 2분마다 한 번에 파일에 붙인다.
 * 시동을 끄면 2분을 기다리지 않고 바로 저장한다. SD카드로 옮기는 일은 sd-card 폴더의 stinger_log.sh가 한다.
 */
final class DriveLog implements LocationListener {
    private static final long ROW_MS = 2000, SAVE_MS = 120000;
    /** 멈춘 뒤 이만큼은 계속 적는다. 신호 대기로 엔진이 잠깐 꺼져도 끊기지 않는다. */
    private static final long TAIL_MS = 60000;
    /** 멈춘 지 이만큼 되면 전원이 꺼질 수 있으니 저장한다. */
    private static final long STOP_MS = 3000;
    /** 이보다 오래 쉬었으면 새 파일로 나눈다. */
    private static final long NEW_MS = 300000;
    private static final long FIX_MS = 5000, RETRY_MS = 60000, TOTAL_MAX = 48L << 20;

    private final Context c;
    private final Model m;
    private final File dir;
    private final Handler io;
    private final SimpleDateFormat time = new SimpleDateFormat("yyyy-MM-dd,HH:mm:ss", Locale.US);
    private final StringBuilder buf = new StringBuilder(24576);
    private Drive.Fix fix;
    private long fixAt = -FIX_MS, askAt = -1, activeAt = -1, rowAt = -1, bufAt;
    /** 파일 이름을 지을 때 시계가 가리키던 때. */
    private long clock;
    private boolean listening, stopSaved;
    private String name;
    volatile long bytes;
    volatile int files;
    volatile boolean failed;

    DriveLog(Context c, Model m, File dir, Handler io) {
        this.c = c;
        this.m = m;
        this.dir = dir;
        this.io = io;
        io.post(new Runnable() {
            @Override public void run() {
                trim(null);
            }
        });
    }

    // ---- GPS

    /** 내비가 쓰는 것과 같은 안드로이드 GPS를 함께 듣는다. 못 켜면 1분 뒤에 다시 해 본다. */
    private void listen(long now, boolean on) {
        if (on == listening || on && askAt >= 0 && now - askAt < RETRY_MS) return;
        askAt = now;
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        try {
            if (on) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            else {
                lm.removeUpdates(this);
                askAt = -1;
            }
            listening = on;
        } catch (RuntimeException e) {
            Log.w("StingerDash", "gps", e);
        }
    }

    boolean gps(long now) {
        return now - fixAt < FIX_MS;
    }

    @Override public void onLocationChanged(Location l) {
        if (l.getLatitude() == 0 && l.getLongitude() == 0) return;
        Drive.Fix f = new Drive.Fix();
        f.lat = l.getLatitude();
        f.lon = l.getLongitude();
        if (l.hasAltitude()) f.alt = l.getAltitude();
        if (l.hasSpeed()) f.kmh = l.getSpeed() * 3.6;
        if (l.hasBearing()) f.dir = l.getBearing();
        if (l.hasAccuracy()) f.acc = l.getAccuracy();
        fix = f;
        fixAt = SystemClock.elapsedRealtime();
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) {}

    @Override public void onProviderEnabled(String p) {}

    @Override public void onProviderDisabled(String p) {}

    // ---- 기록

    /** 차량 신호가 하나도 안 와도 GPS로 달리는 것을 알면 적는다. */
    private boolean active(long now) {
        return m.engine() == 1 || m.shown("spd") > 0 || m.shown("flow") > .05 || gps(now) && fix.kmh >= 5;
    }

    void tick(long now) {
        listen(now, m.s.log);
        if (active(now)) {
            activeAt = now;
            stopSaved = false;
        }
        boolean go = m.s.log && activeAt >= 0 && now - activeAt <= TAIL_MS;
        if (go && (rowAt < 0 || now - rowAt >= ROW_MS)) {
            // 시계가 뒤늦게 맞춰지면 옛날 날짜 파일에 계속 적지 않고 새 파일로 나눈다
            long off = System.currentTimeMillis() - now;
            if (name == null || now - rowAt > NEW_MS || off - clock > 60000) {
                save();
                clock = off;
                name = "drive_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".csv";
            }
            rowAt = rowAt < 0 || now - rowAt >= ROW_MS * 2 ? now : rowAt + ROW_MS;
            if (buf.length() == 0) bufAt = now;
            Drive.row(buf, time.format(new Date()), gps(now) ? fix : null, m);
        }
        boolean stop = !stopSaved && now - activeAt >= STOP_MS;
        if (buf.length() == 0 || go && !stop && now - bufAt < SAVE_MS) return;
        if (stop) stopSaved = true;
        save();
    }

    /** 다음 줄부터 새 파일에 적는다. */
    void cut() {
        save();
        name = null;
    }

    void save() {
        if (buf.length() == 0) return;
        final String s = buf.toString();
        final File f = new File(dir, name);
        buf.setLength(0);
        io.post(new Runnable() {
            @Override public void run() {
                append(f, s);
            }
        });
    }

    private void append(File f, String s) {
        FileOutputStream o = null;
        long old = f.length();
        try {
            boolean first = old == 0;
            if (first) {
                dir.mkdirs();
                trim(f);
            }
            byte[] b = (first ? Drive.header() + s : s).getBytes("UTF-8");
            o = new FileOutputStream(f, true);
            o.write(b);
            o.getFD().sync();
            bytes += b.length;
            if (first) files++;
            failed = false;
        } catch (IOException e) {
            failed = true;
            Log.w("StingerDash", "drive log failed", e);
            // 자리가 없어 쓰다 만 줄은 지운다. 다음 줄이 거기에 이어 붙으면 칸이 밀린다
            try {
                if (o != null) o.getChannel().truncate(old);
            } catch (IOException x) {
                // 지우지 못해도 다음 저장은 계속한다
            }
        } finally {
            Store.close(o);
        }
    }

    /** 이 앱이 만든 주행 기록만, 오래된 것부터 지운다. */
    private void trim(File keep) {
        File[] a = dir.listFiles();
        if (a == null) return;
        Arrays.sort(a);
        long sum = 0;
        for (File f : a) sum += f.length();
        int n = a.length;
        for (File f : a) {
            if (sum <= TOTAL_MAX) break;
            long l = f.length();
            if (f.equals(keep) || !f.getName().startsWith("drive_") || !f.delete()) continue;
            sum -= l;
            n--;
        }
        bytes = sum;
        files = n;
    }
}

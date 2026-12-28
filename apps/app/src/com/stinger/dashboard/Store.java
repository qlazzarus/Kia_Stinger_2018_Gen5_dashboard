package com.stinger.dashboard;

import android.os.Handler;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * 설정과 기록을 파일 하나에 저장한다. 새 파일에 다 쓴 뒤 바꿔치기해서, 쓰는 중에 전원이 꺼져도 앞의 것이 남는다.
 * 내비가 메모리 상태를 통째로 되살려 켜지면 앱이 옛날 값을 들고 있을 수 있다. 파일의 순번이 내가 쓴 것과 다르면 덮어쓰지 않고 파일을 다시 읽는다.
 */
final class Store {
    interface Newer {
        void onNewer(Properties p);
    }

    private final File file, old, tmp;
    private final Handler io, main;
    private final Newer newer;
    private long seq;

    Store(File dir, Handler io, Handler main, Newer newer) {
        file = new File(dir, "state.properties");
        old = new File(dir, "state.old");
        tmp = new File(dir, "state.tmp");
        this.io = io;
        this.main = main;
        this.newer = newer;
    }

    private static Properties read(File f) {
        if (!f.exists()) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            Properties p = new Properties();
            p.load(in);
            return p.getProperty("seq") == null ? null : p;
        } catch (IOException e) {
            return null;
        } catch (IllegalArgumentException e) {
            return null;
        } finally {
            close(in);
        }
    }

    private Properties read() {
        Properties p = read(file);
        return p != null ? p : read(old);
    }

    private static long seq(Properties p) {
        try {
            return p == null ? 0 : Long.parseLong(p.getProperty("seq"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 처음 한 번, io 스레드가 쓰기 전에 부른다. 저장한 것이 없으면 빈 것. */
    Properties load() {
        Properties p = read();
        seq = seq(p);
        return p == null ? new Properties() : p;
    }

    void save(final Properties p) {
        io.post(new Runnable() {
            @Override public void run() {
                if (adopt()) return;
                write(p);
            }
        });
    }

    /** 다른 때에 쓴 더 새로운 파일이 있으면 그것으로 바꾼다. */
    void check() {
        io.post(new Runnable() {
            @Override public void run() {
                adopt();
            }
        });
    }

    private boolean adopt() {
        final Properties d = read();
        long s = seq(d);
        if (d == null || s == seq) return false;
        seq = s;
        main.post(new Runnable() {
            @Override public void run() {
                newer.onNewer(d);
            }
        });
        return true;
    }

    private void write(Properties p) {
        p.setProperty("seq", Long.toString(seq + 1));
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            p.store(out, null);
            out.getFD().sync();
            out.close();
            out = null;
            if (file.exists()) {
                old.delete();
                if (!file.renameTo(old)) throw new IOException("rename old");
            }
            if (!tmp.renameTo(file)) throw new IOException("rename new");
            seq++;
        } catch (IOException e) {
            Log.w("StingerDash", "save failed", e);
        } finally {
            close(out);
        }
    }

    static void close(java.io.Closeable c) {
        try {
            if (c != null) c.close();
        } catch (IOException e) {
            // 닫지 못해도 할 일이 없다
        }
    }
}

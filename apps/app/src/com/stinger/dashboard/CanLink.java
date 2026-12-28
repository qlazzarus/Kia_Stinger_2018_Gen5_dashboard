package com.stinger.dashboard;

import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;

import com.stinger.dashboard.core.Items;

import java.util.ArrayList;

/**
 * 내비의 신호 서비스(com.lge.ivi.server.Micom)에 붙어 차량 신호를 받는다.
 * com.lge.ivi.jar의 IVIMessageManager가 보내는 것과 같은 바인더 호출을 직접 쓴다. 듣기만 하고, 보내는 것은 ask() 하나뿐이다.
 */
final class CanLink {
    interface Sink {
        void onMessage(int lg, byte[] data, long t);

        void onLink(boolean up);

        /** 붙기 전에 마지막으로 온 값. 바뀔 때만 오는 신호는 이것이 없으면 다음에 바뀔 때까지 빈칸이다. */
        void onLast(int lg, byte[] data, long t);
    }

    private static final String SERVICE = "com.lge.ivi.server.Micom", I_SERVICE = "com.lge.ivi.IIVIMessageService", I_DISPATCHER = "com.lge.ivi.IIVIMessageDispatcher";
    private static final int REGISTER = 1, SEND_RAW = 6, LAST = 9, DISPATCH = 1;
    /** TMU_ASK_CAN_DATA. 순정 프로그램이 배터리 신호(0x549)를 달라고 할 때 쓰는 메시지. */
    private static final int ASK = 0x0723;
    private static final int RETRY_MS = 2000, QUEUE_MAX = 2000;

    private final Handler main;
    private final Sink sink;
    private final int[] ids;
    private IBinder service;

    private static final class Msg {
        int lg;
        byte[] d;
        long t;
    }

    private ArrayList<Msg> queue = new ArrayList<Msg>(), spare = new ArrayList<Msg>();
    private boolean posted;

    CanLink(Handler main, Sink sink) {
        this.main = main;
        this.sink = sink;
        ids = new int[Items.LG.length + Items.LISTEN_ONLY.length];
        int n = 0;
        for (int[] a : Items.LG) ids[n++] = a[0];
        for (int a : Items.LISTEN_ONLY) ids[n++] = a;
    }

    boolean up() {
        return service != null;
    }

    private final Runnable connect = new Runnable() {
        @Override public void run() {
            if (service != null) return;
            IBinder b = find();
            if (b != null) {
                try {
                    b.linkToDeath(death, 0);
                    register(b);
                    service = b;
                    sink.onLink(true);
                    for (int[] a : Items.LG) if (Items.onChange(a[1])) last(b, a[0]);
                    return;
                } catch (RemoteException e) {
                    // 아래에서 다시 시도
                } catch (RuntimeException e) {
                    android.util.Log.w("StingerDash", "register failed", e);
                }
                try {
                    b.unlinkToDeath(death, 0);
                } catch (RuntimeException e) {
                    // 이미 끊김
                }
            }
            main.postDelayed(this, RETRY_MS);
        }
    };

    void start() {
        main.removeCallbacks(connect);
        main.post(connect);
    }

    private final IBinder.DeathRecipient death = new IBinder.DeathRecipient() {
        @Override public void binderDied() {
            main.post(new Runnable() {
                @Override public void run() {
                    if (service == null) return;
                    service = null;
                    sink.onLink(false);
                    main.removeCallbacks(connect);
                    main.postDelayed(connect, 500);
                }
            });
        }
    };

    private static IBinder find() {
        try {
            return (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, SERVICE);
        } catch (Exception e) {
            return null;
        }
    }

    private void register(IBinder b) throws RemoteException {
        Parcel p = Parcel.obtain(), r = Parcel.obtain();
        try {
            p.writeInterfaceToken(I_SERVICE);
            p.writeIntArray(ids);
            p.writeStrongBinder(dispatcher);
            p.writeString("com.stinger.dashboard");
            b.transact(REGISTER, p, r, 0);
            r.readException();
        } finally {
            r.recycle();
            p.recycle();
        }
    }

    /** 신호 서비스가 갖고 있는 마지막 값을 읽는다. 제어기에는 아무것도 보내지 않는다. */
    private void last(IBinder b, int lg) {
        Parcel p = Parcel.obtain(), r = Parcel.obtain();
        try {
            p.writeInterfaceToken(I_SERVICE);
            p.writeInt(lg);
            b.transact(LAST, p, r, 0);
            r.readException();
            if (r.readInt() == 0 || r.readInt() != lg) return;
            byte[] d = compose(lg, r);
            if (d != null) sink.onLast(lg, d, SystemClock.elapsedRealtime());
        } catch (RemoteException e) {
            // 서비스가 죽었으면 death가 다시 붙인다
        } catch (RuntimeException e) {
            android.util.Log.w("StingerDash", "last " + Integer.toHexString(lg), e);
        } finally {
            r.recycle();
            p.recycle();
        }
    }

    /** 서비스는 값을 풀어서 준다(펌웨어의 writeToParcel 순서). 신호로 올 때와 같은 8바이트로 되돌린다. */
    private static byte[] compose(int lg, Parcel r) {
        byte[] d = new byte[8];
        int[] v = new int[lg == 0x84D6 ? 6 : lg == 0x84D7 ? 7 : 2];
        for (int i = 0; i < v.length; i++) v[i] = r.readInt();
        switch (lg) {
            case 0x84D6:   // 주행 가능 거리, 경고, 단위, 평균, 순간, 누적 거리
                d[0] = (byte) (v[0] >> 4);
                d[1] = (byte) (v[0] << 4);
                d[2] = (byte) (v[3] >> 2);
                d[3] = (byte) (v[3] << 6 | v[4] >> 4 & 63);
                d[4] = (byte) (v[4] << 4);
                put24(d, 5, v[5]);
                return d;
            case 0x84D7:   // 브레이크, 레버, 변속기 종류, ISG 둘, 엔진, 배터리
                d[0] = (byte) (v[0] << 4 | v[1] & 15);
                d[1] = (byte) v[2];
                d[2] = (byte) v[5];
                d[3] = (byte) v[6];
                return d;
            case 0x84D5:   // 외기온 °C, °F
                d[0] = (byte) v[0];
                d[1] = (byte) v[1];
                return d;
            case 0x84ED:   // 속도, 누적 거리(0.1 km)
                d[0] = (byte) v[0];
                put24(d, 1, v[1]);
                return d;
            default:
                return null;
        }
    }

    private static void put24(byte[] d, int at, int v) {
        d[at] = (byte) (v >> 16);
        d[at + 1] = (byte) (v >> 8);
        d[at + 2] = (byte) v;
    }

    /** 이 신호를 달라고 내비에 한 번 요청한다. 사용자가 단추를 눌렀을 때만 쓴다. */
    boolean ask(int can) {
        if (service == null) return false;
        Parcel p = Parcel.obtain(), r = Parcel.obtain();
        try {
            p.writeInterfaceToken(I_SERVICE);
            p.writeInt(ASK);
            p.writeByteArray(new byte[] {(byte) (can >> 8), (byte) can});
            service.transact(SEND_RAW, p, r, 0);
            r.readException();
            return true;
        } catch (RemoteException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        } finally {
            r.recycle();
            p.recycle();
        }
    }

    private final Binder dispatcher = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(I_DISPATCHER);
                return true;
            }
            if (code != DISPATCH) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(I_DISPATCHER);
            Msg m = new Msg();
            m.lg = data.readInt();
            m.d = data.createByteArray();
            m.t = SystemClock.elapsedRealtime();
            if (m.d == null) return true;
            synchronized (CanLink.this) {
                if (queue.size() < QUEUE_MAX) queue.add(m);
                if (!posted) {
                    posted = true;
                    main.post(drain);
                }
            }
            return true;
        }
    };

    private final Runnable drain = new Runnable() {
        @Override public void run() {
            ArrayList<Msg> q;
            synchronized (CanLink.this) {
                q = queue;
                queue = spare;
                spare = q;
                posted = false;
            }
            for (int i = 0; i < q.size(); i++) {
                Msg m = q.get(i);
                sink.onMessage(m.lg, m.d, m.t);
            }
            q.clear();
        }
    };
}

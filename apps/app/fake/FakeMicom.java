package fake;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * 시험용. 앱에는 들어가지 않는다. PC 시험(pc 폴더)과 에뮬레이터에서 같이 쓴다.
 * 내비의 신호 서비스 자리에 가짜를 세우고, /data/local/tmp/fake.txt에 적힌 상태대로 차량 신호를 보낸다.
 * 바인더 호출 모양은 펌웨어의 IIVIMessageService$Stub과 IIVIMessageDispatcher$Stub$Proxy를 그대로 따랐다.
 * fake.txt: "상태 속도 회전수 연료원본 누적거리 재생값 잔량원본", 상태는 on, off(신호 없음), noems(엔진 신호만 없음, 요청하면 보냄),
 * car(실차에서 본 대로: 0x88xx는 없고 요청해도 안 옴. 0x8610만 0.5초마다, 나머지는 바뀔 때만)
 */
public class FakeMicom extends Binder {
    static final HashMap<IBinder, int[]> clients = new HashMap<IBinder, int[]>();
    public static volatile boolean asked;
    public static String state;
    public static int requests;

    @Override protected boolean onTransact(int code, Parcel d, Parcel r, int flags) throws RemoteException {
        if (code == INTERFACE_TRANSACTION) {
            r.writeString("com.lge.ivi.IIVIMessageService");
            return true;
        }
        d.enforceInterface("com.lge.ivi.IIVIMessageService");
        if (code == 1) {
            int[] ids = d.createIntArray();
            final IBinder b = d.readStrongBinder();
            String name = d.readString();
            System.out.println("register " + name + " ids " + ids.length + " pid " + getCallingPid());
            synchronized (clients) {
                clients.put(b, ids);
            }
            b.linkToDeath(new DeathRecipient() {
                @Override public void binderDied() {
                    System.out.println("client died");
                    synchronized (clients) {
                        clients.remove(b);
                    }
                }
            }, 0);
            r.writeNoException();
            return true;
        }
        if (code == 6) {
            int id = d.readInt();
            byte[] p = d.createByteArray();
            StringBuilder s = new StringBuilder();
            for (byte x : p) s.append(String.format("%02X ", x));
            System.out.println("sendRaw " + Integer.toHexString(id) + " " + s);
            if (id == 0x723) {
                asked = true;
                requests++;
            }
            r.writeNoException();
            return true;
        }
        if (code == 9) {
            int id = d.readInt();
            byte[] b;
            synchronized (last) {
                b = last.get(id);
            }
            r.writeNoException();
            if (b == null) {
                r.writeInt(0);
                return true;
            }
            int[] u = new int[8];
            for (int i = 0; i < 8; i++) u[i] = b[i] & 255;
            r.writeInt(1);
            r.writeInt(id);
            int[] v = id == 0x84D6 ? new int[] {u[0] << 4 | u[1] >> 4, u[1] & 3, u[4] & 3, u[2] << 2 | u[3] >> 6, (u[3] & 63) << 4 | u[4] >> 4, u[5] << 16 | u[6] << 8 | u[7]}
                : id == 0x84D7 ? new int[] {u[0] >> 4 & 3, u[0] & 15, u[1], 0, 0, u[2] & 7, u[3], 0, 0, 0, 0, u[6] >> 5, 0}
                : id == 0x84D5 ? new int[] {u[0], u[1], 0, u[5] >> 3 & 3, 0, 1, 0, 0} : new int[] {u[0], u[1] << 16 | u[2] << 8 | u[3], 0, 0, 0};
            for (int x : v) r.writeInt(x);
            return true;
        }
        return super.onTransact(code, d, r, flags);
    }

    /** 실차의 서비스도 0x84xx는 마지막 값을 갖고 있다가 9번 호출에 준다. */
    static final HashMap<Integer, byte[]> last = new HashMap<Integer, byte[]>();

    static void send(int lg, int can, int... v) {
        byte[] b = new byte[can > 0 ? 10 : Math.max(8, v.length)];
        int o = 0;
        if (can > 0) {
            b[o++] = (byte) (can >> 8);
            b[o++] = (byte) can;
        }
        for (int x : v) b[o++] = (byte) x;
        if (lg >> 8 == 0x84) synchronized (last) {
            last.put(lg, b);
        }
        ArrayList<IBinder> to = new ArrayList<IBinder>();
        synchronized (clients) {
            for (java.util.Map.Entry<IBinder, int[]> e : clients.entrySet()) for (int i : e.getValue()) if (i == lg) to.add(e.getKey());
        }
        for (IBinder c : to) {
            Parcel p = Parcel.obtain();
            try {
                p.writeInterfaceToken("com.lge.ivi.IIVIMessageDispatcher");
                p.writeInt(lg);
                p.writeByteArray(b);
                c.transact(1, p, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException e) {
                System.out.println("send failed " + e);
            } finally {
                p.recycle();
            }
        }
    }

    static String[] conf() {
        if (state != null) return state.split(" +");
        FileInputStream in = null;
        try {
            in = new FileInputStream(new File("/data/local/tmp/fake.txt"));
            byte[] b = new byte[200];
            int n = in.read(b);
            return new String(b, 0, n, "UTF-8").trim().split(" +");
        } catch (Exception e) {
            return new String[] {"off"};
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception e) {
                // 시험용
            }
        }
    }

    public static void main(String[] a) throws Exception {
        Class.forName("android.os.ServiceManager").getMethod("addService", String.class, IBinder.class).invoke(null, "com.lge.ivi.server.Micom", new FakeMicom());
        System.out.println("added");
        while (true) {
            Thread.sleep(100);
            step();
        }
    }

    private static double km = -1;
    private static int base = -1, n, sentO = -1, sentD = -1;

    /** 0.1초마다 한 번. */
    public static void step() {
        n++;
        String[] c = conf();
        if (c.length < 7 || c[0].equals("off")) return;
        int spd = Integer.parseInt(c[1]), rpm = Integer.parseInt(c[2]) * 4, flow = Integer.parseInt(c[3]), odo = Integer.parseInt(c[4]), rg = Integer.parseInt(c[5]), soot = Integer.parseInt(c[6]);
        if (odo != base) {
            base = odo;
            km = odo + .4;
        }
        km += spd / 36000.0;
        int o = (int) km;
        boolean d = spd > 0, car = c[0].equals("car"), ems = !car && (!c[0].equals("noems") || asked);
        if (n % 5 == 0) send(0x8610, 0, 5, rpm > 0 ? 0xC4 : 0x44, d ? 3 : 0x43, spd, 0, 7, 0x76 - n % 3, 7, 0x6D, 0x0B, n & 31);
        // 드라이브 모드 프레임(0x84FA). 바이트7 상위 니블 = 모드 코드. 실차 정차 캡처대로 6=0x01, 7=0x50(코드 5).
        if (n % 20 == 1) send(0x84FA, 0, 0, 0, 0, 0, 0, 0, 0x01, 0x50);
        if (sentD != (d ? 1 : 0)) {
            sentD = d ? 1 : 0;
            send(0x84D7, 0, d ? 0x15 : 0x10, 1, 3, 0, 0, 0, 0x20, 0);
        }
        if (car) {
            if (sentO != o) {
                sentO = o;
                send(0x84D6, 0, 0x13, 0xC0, 0, 0, 0, o >> 16, o >> 8, o);
                send(0x84D5, 0, 0x31, 0x57, 0, 0, 0, 0, 8, 0);
            }
            return;
        }
        if (ems) {
            send(0x8861, 0x316, 0x0D, 0x3A, rpm, rpm >> 8, 0x2F, 0x14, spd, 0x81);
            send(0x8867, 0x200, flow, flow >> 8, 0x5A, 0, 0, 0, 0, 0);
            send(0x8866, 0x492, 0, rg == 1 ? 0x25 : d ? 0x52 : 0x2D, 0, 0x08, soot, rg, 0x3E, 0x10);
            send(0x8874, 0x111, 0, d ? 0x45 : 0x40, 0x80, 0x22, 0x79, rpm, rpm >> 8, d ? 5 : 4);
            send(0x8875, 0x112, 0x20, d ? 5 : 0, 0, 0, 0, 0, 0x10, 0);
        }
        int o10 = (int) (km * 10);
        send(0x84ED, 0, spd, o10 >> 16, o10 >> 8, o10, 0, 0, 0, 0);
        if (n % 5 == 0) {
            if (ems) {
                send(0x8862, 0x329, 0x40, 0xB5, 0x80, 0x11, 0x20, 0x28, 0x1F, 0x16);
                send(0x8863, 0x545, 0xE0, 0, 0x1A, 0, 0x80, 0, 0, 0);
                send(0x8864, 0x547, 0x7D, 0x1F, 0x69, 0x3C, 0, 0x80, 0, 0);
            }
            send(0x885C, 0x593, 0, 1, 0x24, 0x24, 0x25, 0x25, 0, 0);
            send(0x8860, 0x549, 0x46, 0x82, 0x56, 0xA4, 0x1F, 0x20, 0x5C, 0);
            send(0x84D6, 0, 0x23, 0, 0x23, 0x0A, 0x80, o >> 16, o >> 8, o);
            send(0x8852, 0x541, 1, 2, 3, 4, 5, 6, 7, 8);
        }
    }
}
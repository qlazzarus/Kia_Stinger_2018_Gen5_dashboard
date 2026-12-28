package android.os;
import java.util.*;
public class Binder implements IBinder {
    private final ArrayList<DeathRecipient> watch = new ArrayList<DeathRecipient>();
    private boolean dead;
    protected boolean onTransact(int code, Parcel d, Parcel r, int f) throws RemoteException { return false; }
    public final boolean transact(int code, Parcel d, Parcel r, int f) throws RemoteException {
        if (dead) throw new RemoteException();
        d.pos = 0;
        boolean b = onTransact(code, d, (f & FLAG_ONEWAY) != 0 ? null : r, f);
        if (!b) throw new IllegalStateException("unknown transaction " + code);
        if (d.pos != d.v.size()) throw new IllegalStateException("unread arguments in " + code);
        if (r != null) r.pos = 0;
        return b;
    }
    public void linkToDeath(DeathRecipient r, int f) throws RemoteException { if (dead) throw new RemoteException(); watch.add(r); }
    public boolean unlinkToDeath(DeathRecipient r, int f) { return watch.remove(r); }
    public static int getCallingPid() { return 1; }
    public void die() { dead = true; for (DeathRecipient r : new ArrayList<DeathRecipient>(watch)) r.binderDied(); }
}

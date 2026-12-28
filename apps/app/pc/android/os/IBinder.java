package android.os;
public interface IBinder {
    int INTERFACE_TRANSACTION = 0x5f4e5446, FLAG_ONEWAY = 1;
    interface DeathRecipient { void binderDied(); }
    boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException;
    void linkToDeath(DeathRecipient r, int f) throws RemoteException;
    boolean unlinkToDeath(DeathRecipient r, int f);
}

package android.location;
/** PC 시험용. fail이면 켜지 못하는 GPS를 흉내 낸다. */
public class LocationManager {
    public static final String GPS_PROVIDER = "gps";
    public static LocationListener to;
    public static boolean fail;
    public void requestLocationUpdates(String p, long ms, float m, LocationListener l) { if (fail) throw new SecurityException("no gps"); to = l; }
    public void removeUpdates(LocationListener l) { if (to == l) to = null; }
}
package android.location;
import android.os.Bundle;
public interface LocationListener { void onLocationChanged(Location l); void onStatusChanged(String p, int s, Bundle b); void onProviderEnabled(String p); void onProviderDisabled(String p); }
package android.location;
public class Location {
    public double lat, lon, alt; public float speed, dir, acc;
    public double getLatitude() { return lat; }
    public double getLongitude() { return lon; }
    public double getAltitude() { return alt; }
    public float getSpeed() { return speed; }
    public float getBearing() { return dir; }
    public float getAccuracy() { return acc; }
    public boolean hasAltitude() { return true; }
    public boolean hasSpeed() { return true; }
    public boolean hasBearing() { return true; }
    public boolean hasAccuracy() { return true; }
}
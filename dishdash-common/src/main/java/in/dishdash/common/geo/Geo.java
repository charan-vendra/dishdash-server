package in.dishdash.common.geo;

public final class Geo {
    private static final double EARTH_KM = 6371;

    private Geo() {}

    /** Straight-line distance in kilometres. */
    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLng / 2), 2);
        return 2 * EARTH_KM * Math.asin(Math.sqrt(a));
    }

    /** One decimal place, halves up. */
    public static double round1(double km) {
        return Math.round(km * 10) / 10.0;
    }
}

package app.myteslaspeed.core;

/** 一個測速執法點。headings 是會被拍的行車方向（度，北為 0）；空陣列代表不分方向。 */
public final class Camera {
    public final String city;
    public final String address;
    public final double lat;
    public final double lon;
    public final double[] headings;
    public final int limit;
    public final boolean section;
    public final String directionText;
    /** 推測的道路種類（國道、快速道路、高架、平面、一般道路）。 */
    public final RoadType road;

    public Camera(String city, String address, double lat, double lon, double[] headings,
                  int limit, boolean section, String directionText) {
        this(city, address, lat, lon, headings, limit, section, directionText, "");
    }

    public Camera(String city, String address, double lat, double lon, double[] headings,
                  int limit, boolean section, String directionText, String dept) {
        this.city = city;
        this.address = address;
        this.lat = lat;
        this.lon = lon;
        this.headings = headings;
        this.limit = limit;
        this.section = section;
        this.directionText = directionText;
        this.road = RoadType.classify(address, dept, limit);
    }

    public boolean anyDirection() { return headings.length == 0; }

    /** 這個行車方向會不會被這支測速拍到（容許誤差 toleranceDeg）。 */
    public boolean matchesHeading(double heading, double toleranceDeg) {
        if (anyDirection()) return true;
        for (double h : headings) if (Geo.angleDiff(h, heading) <= toleranceDeg) return true;
        return false;
    }

    public String key() { return lat + "," + lon + "," + directionText; }
}

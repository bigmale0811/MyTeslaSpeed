package app.myteslaspeed.core;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 依目前位置、車速、行進方向決定要不要播報。
 * 規則：測速點要在車頭前方、拍攝方向和行車方向相符；
 * 遠距（依車速約 15 秒前，最少 300 公尺）先預告一次，近距 150 公尺內若超速再提醒一次。
 */
public final class AlertEngine {
    public enum Kind { APPROACH, OVERSPEED }

    public static final class Alert {
        public final Kind kind;
        public final Camera camera;
        public final int distanceMeters;
        public final int speedKmh;
        Alert(Kind kind, Camera camera, int distanceMeters, int speedKmh) {
            this.kind = kind; this.camera = camera; this.distanceMeters = distanceMeters; this.speedKmh = speedKmh;
        }
        public String speech() {
            int d = Math.max(50, (distanceMeters + 25) / 50 * 50);
            String what = camera.section ? "區間測速" : "測速照相";
            String lim = camera.limit > 0 ? "，速限 " + camera.limit : "";
            if (kind == Kind.OVERSPEED) return "請減速，目前 " + speedKmh + "，速限 " + camera.limit;
            return "前方 " + d + " 公尺，" + what + lim;
        }
    }

    /** 下一個測速點的狀態，給畫面顯示用。 */
    public static final class Status {
        public final Camera next;
        public final int distanceMeters;
        Status(Camera next, int distanceMeters) { this.next = next; this.distanceMeters = distanceMeters; }
    }

    static final double SEARCH_RADIUS = 1200;
    static final double AHEAD_TOLERANCE = 35;
    static final double HEADING_TOLERANCE = 45;
    static final double OVERSPEED_DISTANCE = 150;
    static final double MIN_SPEED_MS = 4; // 約 15 km/h，太慢時 GPS 方向不準

    private final CameraIndex index;
    private final Map<String, Integer> announced = new HashMap<>(); // key -> 已播報到哪一階段
    private double lastHeading = Double.NaN;
    private Status status = new Status(null, -1);

    public AlertEngine(CameraIndex index) { this.index = index; }

    public Status status() { return status; }

    /**
     * @param speedMs 車速（公尺/秒）
     * @param headingDeg GPS 行進方向，沒有時給 NaN
     * @return 要播報的提醒，沒有則回傳 null
     */
    public Alert update(double lat, double lon, double speedMs, double headingDeg) {
        if (!Double.isNaN(headingDeg) && speedMs >= MIN_SPEED_MS) lastHeading = headingDeg;
        forgetPassed(lat, lon);
        if (Double.isNaN(lastHeading) || speedMs < MIN_SPEED_MS) { status = new Status(null, -1); return null; }

        Camera best = null;
        double bestDist = Double.MAX_VALUE;
        for (Camera c : index.near(lat, lon, SEARCH_RADIUS)) {
            double d = Geo.distance(lat, lon, c.lat, c.lon);
            double toCam = Geo.bearing(lat, lon, c.lat, c.lon);
            boolean ahead = d < 30 || Geo.angleDiff(toCam, lastHeading) <= AHEAD_TOLERANCE;
            if (!ahead || !c.matchesHeading(lastHeading, HEADING_TOLERANCE)) continue;
            if (d < bestDist) { best = c; bestDist = d; }
        }
        status = new Status(best, best == null ? -1 : (int) bestDist);
        if (best == null) return null;

        int speedKmh = (int) Math.round(speedMs * 3.6);
        double approachDist = Math.max(300, speedMs * 15);
        int stage = announced.getOrDefault(best.key(), 0);
        if (stage < 1 && bestDist <= approachDist) {
            announced.put(best.key(), 1);
            return new Alert(Kind.APPROACH, best, (int) bestDist, speedKmh);
        }
        if (stage < 2 && bestDist <= OVERSPEED_DISTANCE && best.limit > 0 && speedKmh > best.limit) {
            announced.put(best.key(), 2);
            return new Alert(Kind.OVERSPEED, best, (int) bestDist, speedKmh);
        }
        return null;
    }

    /** 離開 1.5 公里以上的測速點，下次經過可以再提醒。 */
    private void forgetPassed(double lat, double lon) {
        Iterator<Map.Entry<String, Integer>> it = announced.entrySet().iterator();
        while (it.hasNext()) {
            String[] p = it.next().getKey().split(",", 3);
            if (Geo.distance(lat, lon, Double.parseDouble(p[0]), Double.parseDouble(p[1])) > 1500) it.remove();
        }
    }
}

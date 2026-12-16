package app.myteslaspeed.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 依目前位置、車速、行進方向決定要不要播報。
 * 規則：測速點要在車頭前方、拍攝方向和行車方向相符；
 * 一般道路 500 公尺、國道和快速道路 1 公里先預告一次，近距 150 公尺內若超速再提醒一次。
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
            String what = camera.road.spoken + (camera.section ? "區間測速" : "測速照相");
            String lim = camera.limit > 0 ? "，速限 " + camera.limit : "";
            if (kind == Kind.OVERSPEED) return "請減速，目前 " + speedKmh + "，速限 " + camera.limit;
            String far = d >= 1000 ? "1 公里" : d + " 公尺";
            return "前方 " + far + "，" + what + lim;
        }
    }

    /** 實際經過一支測速時的紀錄：最接近時的距離和車速。 */
    public static final class Pass {
        public final Camera camera;
        public final int speedKmh;
        public final int closestMeters;
        public final long timeMillis;
        Pass(Camera camera, int speedKmh, int closestMeters, long timeMillis) {
            this.camera = camera; this.speedKmh = speedKmh; this.closestMeters = closestMeters; this.timeMillis = timeMillis;
        }
        public boolean over() { return camera.limit > 0 && speedKmh > camera.limit; }
    }

    private static final class Tracking {
        final Camera camera;
        double minDist = Double.MAX_VALUE;
        int speedAtMin;
        long timeAtMin;
        Tracking(Camera c) { camera = c; }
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
    static final double TRACK_DISTANCE = 400;   // 前方這個距離內的測速開始追蹤是否經過
    static final double PASS_DISTANCE = 80;     // 最接近時在這個距離內才算「經過」
    static final double MOVING_AWAY = 25;       // 比最接近時又遠了這麼多，代表已經過去
    static final int QUIET_MARGIN = 5;          // 安靜模式：車速到速限減 5 才預告

    private final CameraIndex index;
    private final Map<String, Integer> announced = new HashMap<>(); // key -> 已播報到哪一階段
    private double lastHeading = Double.NaN;
    private Status status = new Status(null, -1);
    private final Map<String, Tracking> tracking = new HashMap<>();
    private final List<Pass> passes = new ArrayList<>();
    private boolean quiet;

    public AlertEngine(CameraIndex index) { this.index = index; }

    public Status status() { return status; }

    /** 安靜模式：只在車速接近或超過速限時才預告（不知道速限的照樣預告）。 */
    public void setQuiet(boolean quiet) { this.quiet = quiet; }

    /** 取出上次之後實際經過的測速點。 */
    public List<Pass> pollPasses() {
        List<Pass> out = new ArrayList<>(passes);
        passes.clear();
        return out;
    }

    public Alert update(double lat, double lon, double speedMs, double headingDeg) {
        return update(lat, lon, speedMs, headingDeg, 0L);
    }

    /**
     * @param speedMs 車速（公尺/秒）
     * @param headingDeg GPS 行進方向，沒有時給 NaN
     * @return 要播報的提醒，沒有則回傳 null
     */
    public Alert update(double lat, double lon, double speedMs, double headingDeg, long timeMillis) {
        if (!Double.isNaN(headingDeg) && speedMs >= MIN_SPEED_MS) lastHeading = headingDeg;
        forgetPassed(lat, lon);
        trackPasses(lat, lon, speedMs, timeMillis);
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
        if (bestDist <= TRACK_DISTANCE && !tracking.containsKey(best.key()))
            tracking.put(best.key(), new Tracking(best));

        int speedKmh = (int) Math.round(speedMs * 3.6);
        double approachDist = best.road.approachMeters(best.limit);
        int stage = announced.getOrDefault(best.key(), 0);
        boolean worthSaying = !quiet || best.limit <= 0 || speedKmh >= best.limit - QUIET_MARGIN;
        if (stage < 1 && bestDist <= approachDist && worthSaying) {
            announced.put(best.key(), 1);
            return new Alert(Kind.APPROACH, best, (int) bestDist, speedKmh);
        }
        if (stage < 2 && bestDist <= OVERSPEED_DISTANCE && best.limit > 0 && speedKmh > best.limit) {
            announced.put(best.key(), 2);
            return new Alert(Kind.OVERSPEED, best, (int) bestDist, speedKmh);
        }
        return null;
    }

    /** 追蹤前方的測速點，離開時記下最接近時的車速。 */
    private void trackPasses(double lat, double lon, double speedMs, long timeMillis) {
        Iterator<Tracking> it = tracking.values().iterator();
        while (it.hasNext()) {
            Tracking t = it.next();
            double d = Geo.distance(lat, lon, t.camera.lat, t.camera.lon);
            if (d < t.minDist) {
                t.minDist = d;
                t.speedAtMin = (int) Math.round(speedMs * 3.6);
                t.timeAtMin = timeMillis;
            } else if (d > t.minDist + MOVING_AWAY) {
                if (t.minDist <= PASS_DISTANCE)
                    passes.add(new Pass(t.camera, t.speedAtMin, (int) Math.round(t.minDist), t.timeAtMin));
                it.remove();
            }
        }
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

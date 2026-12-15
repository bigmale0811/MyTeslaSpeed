package app.myteslaspeed.core;

import java.util.ArrayList;
import java.util.List;

/** 一趟行程：里程、最高速、平均速，以及經過的每支測速和每段區間。 */
public final class Trip {
    /** 經過一支測速的紀錄。 */
    public static final class CameraPass {
        public final long timeMillis;
        public final String address;
        public final int limit;
        public final int speedKmh;
        public final boolean section;
        public CameraPass(long timeMillis, String address, int limit, int speedKmh, boolean section) {
            this.timeMillis = timeMillis; this.address = address; this.limit = limit;
            this.speedKmh = speedKmh; this.section = section;
        }
        public boolean over() { return limit > 0 && speedKmh > limit; }
    }

    /** 一段區間測速的平均速度。 */
    public static final class SectionRun {
        public final long startMillis;
        public final String address;
        public final int limit;
        public final int meters;
        public final int avgKmh;
        public SectionRun(long startMillis, String address, int limit, int meters, int avgKmh) {
            this.startMillis = startMillis; this.address = address; this.limit = limit;
            this.meters = meters; this.avgKmh = avgKmh;
        }
        public boolean over() { return limit > 0 && avgKmh > limit; }
    }

    static final float MAX_ACCURACY = 30f;     // 定位誤差超過 30 公尺的點不算里程
    static final double MAX_PLAUSIBLE_MS = 70; // 兩點間換算超過 252 km/h 視為定位跳點
    static final double MOVING_MS = 1.5;

    public final long startMillis;
    private long endMillis;
    private double meters;
    private long movingMillis;
    private int maxKmh;
    private boolean hasLast;
    private double lastLat, lastLon;
    private long lastTime;
    public final List<CameraPass> passes = new ArrayList<>();
    public final List<SectionRun> sections = new ArrayList<>();

    public Trip(long startMillis) { this.startMillis = startMillis; this.endMillis = startMillis; }

    /** 從存檔還原用。 */
    public Trip(long startMillis, long endMillis, double meters, long movingMillis, int maxKmh) {
        this.startMillis = startMillis; this.endMillis = endMillis; this.meters = meters;
        this.movingMillis = movingMillis; this.maxKmh = maxKmh;
    }

    /** @param accuracyMeters 定位誤差，不知道時給 0 */
    public void addFix(long time, double lat, double lon, double speedMs, float accuracyMeters) {
        if (time > endMillis) endMillis = time;
        if (accuracyMeters > MAX_ACCURACY) return;
        if (hasLast) {
            long dt = time - lastTime;
            double d = Geo.distance(lastLat, lastLon, lat, lon);
            if (dt > 0 && dt < 30_000 && d / (dt / 1000.0) <= MAX_PLAUSIBLE_MS) {
                if (speedMs >= MOVING_MS) {
                    meters += d;
                    movingMillis += dt;
                    int kmh = (int) Math.round(speedMs * 3.6);
                    if (kmh > maxKmh) maxKmh = kmh;
                }
            }
        }
        hasLast = true;
        lastLat = lat; lastLon = lon; lastTime = time;
    }

    public void addPass(AlertEngine.Pass p) {
        passes.add(new CameraPass(p.timeMillis, p.camera.address, p.camera.limit, p.speedKmh, p.camera.section));
    }

    public void addSection(SectionTracker.Result r) {
        sections.add(new SectionRun(r.startMillis, r.camera.address, r.camera.limit, r.meters, r.avgKmh));
    }

    public long endMillis() { return endMillis; }
    public double meters() { return meters; }
    public long movingMillis() { return movingMillis; }
    public int maxKmh() { return maxKmh; }
    public int avgMovingKmh() { return movingMillis <= 0 ? 0 : (int) Math.round(meters / (movingMillis / 1000.0) * 3.6); }

    public int overCount() {
        int n = 0;
        for (CameraPass p : passes) if (p.over()) n++;
        for (SectionRun s : sections) if (s.over()) n++;
        return n;
    }

    /** 太短的行程（例如停車場移車）不存。 */
    public boolean worthSaving() { return meters >= 300 || !passes.isEmpty(); }
}

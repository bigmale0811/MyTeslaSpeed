package app.myteslaspeed.core;

/**
 * 區間測速：經過區間測速點後開始累計實際行駛距離和時間，算出平均速度。
 * 開放資料每個區間只有一個座標，所以平均速度從經過那個點開始算；
 * 地址裡寫得出長度時，用長度判斷何時結束並顯示剩餘距離。
 */
public final class SectionTracker {
    /** 要播報的訊息；沒有時為 null。 */
    public static final class Event {
        public final String speech;
        Event(String speech) { this.speech = speech; }
    }

    /** 一段區間的結果，給行程紀錄用。 */
    public static final class Result {
        public final Camera camera;
        public final long startMillis;
        public final int meters;
        public final int avgKmh;
        Result(Camera camera, long startMillis, int meters, int avgKmh) {
            this.camera = camera; this.startMillis = startMillis; this.meters = meters; this.avgKmh = avgKmh;
        }
    }

    static final int MAX_UNKNOWN_LENGTH = 15000;   // 不知道長度時，最多追 15 公里
    static final long MAX_MILLIS = 40 * 60_000L;
    static final int MIN_METERS_FOR_WARNING = 300;
    static final long MIN_MILLIS_FOR_WARNING = 20_000L;
    static final long WARNING_INTERVAL = 60_000L;

    private Camera camera;
    private int lengthMeters;
    private long startMillis, lastWarning;
    private double meters;
    private double lastLat, lastLon;
    private Result lastResult;

    public boolean active() { return camera != null; }
    public Camera camera() { return camera; }
    public int averageKmh(long now) {
        long t = now - startMillis;
        return t <= 0 ? 0 : (int) Math.round(meters / (t / 1000.0) * 3.6);
    }
    public int traveledMeters() { return (int) meters; }
    /** 路段長度（公尺），不知道時回傳 -1。 */
    public int lengthMeters() { return lengthMeters; }
    /** 剩餘距離（公尺），不知道長度時回傳 -1。 */
    public int remainingMeters() { return lengthMeters < 0 ? -1 : Math.max(0, lengthMeters - (int) meters); }

    /** 取出剛結束的一段（只取一次）。 */
    public Result pollResult() { Result r = lastResult; lastResult = null; return r; }

    /** 經過一支區間測速時呼叫。 */
    public Event onPass(Camera c, long now, double lat, double lon) {
        if (!c.section) return null;
        if (camera != null) {
            if (camera.key().equals(c.key())) return null;
            // 路段中途又經過另一支區間測速：多半是同一段的另一端，結束這段。
            return finish(now);
        }
        camera = c;
        lengthMeters = SectionLength.meters(c.address);
        startMillis = now;
        lastWarning = now - WARNING_INTERVAL;
        meters = 0;
        lastLat = lat; lastLon = lon;
        String len = lengthMeters > 0 ? "，全長約 " + oneDecimal(lengthMeters / 1000.0) + " 公里" : "";
        return new Event("進入區間測速" + (c.limit > 0 ? "，速限 " + c.limit : "") + len);
    }

    /** 每次定位更新時呼叫。 */
    public Event onFix(long now, double lat, double lon) {
        if (camera == null) return null;
        meters += Geo.distance(lastLat, lastLon, lat, lon);
        lastLat = lat; lastLon = lon;
        int limitMeters = lengthMeters > 0 ? lengthMeters : MAX_UNKNOWN_LENGTH;
        if (meters >= limitMeters || now - startMillis > MAX_MILLIS) return finish(now);
        int avg = averageKmh(now);
        if (camera.limit > 0 && avg > camera.limit && meters >= MIN_METERS_FOR_WARNING
                && now - startMillis >= MIN_MILLIS_FOR_WARNING && now - lastWarning >= WARNING_INTERVAL) {
            lastWarning = now;
            return new Event("區間平均 " + avg + "，速限 " + camera.limit + "，請放慢");
        }
        return null;
    }

    /** 停止提醒時呼叫，把進行中的區間結束掉。 */
    public void stop(long now) { if (camera != null) finish(now); }

    private Event finish(long now) {
        int avg = averageKmh(now);
        Camera c = camera;
        lastResult = new Result(c, startMillis, (int) meters, avg);
        camera = null;
        if (meters < MIN_METERS_FOR_WARNING) return null;
        return new Event("區間結束，平均 " + avg + (c.limit > 0 && avg > c.limit ? "，超過速限 " + c.limit : ""));
    }

    private static String oneDecimal(double v) {
        long t = Math.round(v * 10);
        return t % 10 == 0 ? String.valueOf(t / 10) : (t / 10) + "." + (t % 10);
    }
}

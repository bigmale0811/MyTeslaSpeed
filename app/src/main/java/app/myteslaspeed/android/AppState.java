package app.myteslaspeed.android;

/** 服務和畫面之間共用的狀態。只有畫面開著時才會收到更新。 */
final class AppState {
    private AppState() {}

    interface Listener { void onStateChanged(); }

    static volatile boolean running;
    static volatile int cameraCount = -1;
    static volatile long dataUpdatedAt;
    static volatile String dataMessage = "";
    static volatile int speedKmh = -1;
    // 前方最近的測速（沒有時 nextDistance 為 -1）
    static volatile int nextDistance = -1;
    static volatile int nextLimit;
    static volatile boolean nextSection;
    static volatile String nextAddress = "";
    // 進行中的區間測速
    static volatile boolean sectionActive;
    static volatile int sectionAvg, sectionLimit, sectionTraveled, sectionLength = -1;
    static volatile String lastSpoken = "";

    private static Listener listener;

    static synchronized void setListener(Listener l) { listener = l; }

    static void changed() {
        Listener l;
        synchronized (AppState.class) { l = listener; }
        if (l != null) l.onStateChanged();
    }
}

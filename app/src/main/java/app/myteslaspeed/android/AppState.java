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
    /** 主畫面有沒有在前景（Android 只准前景時讓服務開始用麥克風）。 */
    static volatile boolean uiVisible;
    /** 測速服務已經拿到麥克風（喚醒詞可以聽）。 */
    static volatile boolean micReady;
    static volatile String wakeMessage = "";

    private static Listener listener;

    static synchronized void setListener(Listener l) { listener = l; }

    /** 只在目前的接收者還是自己時才清掉（換頁時新畫面可能已經接手）。 */
    static synchronized void clearListener(Listener l) { if (listener == l) listener = null; }

    private static int visibleScreens;

    static synchronized void screenStarted() { visibleScreens++; uiVisible = true; }

    static synchronized void screenStopped() { visibleScreens = Math.max(0, visibleScreens - 1); uiVisible = visibleScreens > 0; }

    static void changed() {
        Listener l;
        synchronized (AppState.class) { l = listener; }
        if (l != null) l.onStateChanged();
    }
}

package app.myteslaspeed.android;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * 和 MyMusic 連動：連上 MyMusic 的播放服務，顯示正在播的歌，播放／暫停／切歌和語音點歌。
 * 沒裝 MyMusic 或 MyMusic 還是舊版時，切歌按鍵改送一般的媒體鍵，控制手機上正在播放的 App。
 * 所有方法都在主執行緒執行。
 */
final class MusicLink {
    static final String MUSIC_PACKAGE = "app.mymusic.android";
    private static final ComponentName SERVICE = new ComponentName(MUSIC_PACKAGE, MUSIC_PACKAGE + ".PlaybackService");
    private static final long CONNECT_TIMEOUT_MS = 6000;

    interface Listener { void onMusicChanged(); }

    private static MusicLink instance;

    static synchronized MusicLink get(Context c) {
        if (instance == null) instance = new MusicLink(c.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> users = new HashSet<>();
    private MediaBrowser browser;
    private MediaController controller;
    private Listener listener;
    private Runnable pending;
    private boolean failed;
    private static long lastAutoPlay;

    String title = "", artist = "";
    boolean playing;

    private MusicLink(Context app) { this.app = app; }

    void setListener(Listener l) { listener = l; notifyChanged(); }

    boolean installed() {
        try {
            app.getPackageManager().getPackageInfo(MUSIC_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    boolean connected() { return controller != null; }

    /** 連不上：通常是 MyMusic 還沒更新到 0.9.6。 */
    boolean failed() { return failed; }

    /** 有人要用（畫面、上車自動播放）時保持連線；都不用了就斷開。 */
    void use(String who) {
        users.add(who);
        connect();
    }

    void release(String who) {
        users.remove(who);
        if (users.isEmpty()) disconnect();
    }

    private void connect() {
        if (browser != null || !installed()) return;
        failed = false;
        browser = new MediaBrowser(app, SERVICE, new MediaBrowser.ConnectionCallback() {
            @Override public void onConnected() {
                if (browser == null) return;
                controller = new MediaController(app, browser.getSessionToken());
                controller.registerCallback(callback, main);
                readState();
                Runnable r = pending;
                pending = null;
                if (r != null) r.run();
                notifyChanged();
            }

            @Override public void onConnectionSuspended() {
                dropController();
                browser = null;
                notifyChanged();
            }

            @Override public void onConnectionFailed() {
                dropController();
                browser = null;
                failed = true;
                notifyChanged();
            }
        }, null);
        try {
            browser.connect();
        } catch (RuntimeException e) {
            browser = null;
            failed = true;
        }
    }

    private void disconnect() {
        pending = null;
        dropController();
        if (browser != null) {
            try { browser.disconnect(); } catch (RuntimeException ignored) { }
            browser = null;
        }
    }

    private void dropController() {
        if (controller != null) {
            try { controller.unregisterCallback(callback); } catch (RuntimeException ignored) { }
            controller = null;
        }
    }

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { readState(); notifyChanged(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { readState(); notifyChanged(); }
        @Override public void onSessionDestroyed() { dropController(); browser = null; notifyChanged(); }
    };

    private void readState() {
        if (controller == null) return;
        MediaMetadata m = controller.getMetadata();
        title = m == null ? "" : text(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        artist = m == null ? "" : text(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        PlaybackState s = controller.getPlaybackState();
        int st = s == null ? PlaybackState.STATE_NONE : s.getState();
        playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING;
    }

    private static String text(MediaMetadata m, String key, String fallback) {
        CharSequence v = m.getText(key);
        if (v == null || v.length() == 0) v = m.getText(fallback);
        return v == null ? "" : v.toString();
    }

    private void notifyChanged() {
        Listener l = listener;
        if (l != null) l.onMusicChanged();
    }

    /** 連上 MyMusic 再做；連不上就改用 fallback（可為 null）。 */
    private void whenConnected(Runnable action, Runnable fallback) {
        if (controller != null) { action.run(); return; }
        if (!installed()) { if (fallback != null) fallback.run(); return; }
        pending = action;
        connect();
        main.postDelayed(() -> {
            if (pending != action) return;
            pending = null;
            if (fallback != null) fallback.run();
        }, CONNECT_TIMEOUT_MS);
    }

    void playPause() {
        if (controller != null) { if (playing) controller.getTransportControls().pause(); else play(); }
        else mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    void next() {
        if (controller != null) controller.getTransportControls().skipToNext();
        else mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    void previous() {
        if (controller != null) controller.getTransportControls().skipToPrevious();
        else mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    void pause() {
        if (controller != null) controller.getTransportControls().pause();
        else mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
    }

    /** 播放：MyMusic 有上次的播放清單就接著播，沒有就播我的最愛。 */
    void play() {
        whenConnected(() -> {
            if (controller.getMetadata() == null) controller.getTransportControls().playFromSearch("我的最愛", new Bundle());
            else controller.getTransportControls().play();
        }, () -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY));
    }

    /** 語音點歌：交給 MyMusic 先找我的最愛和歌單，找不到再搜尋 YouTube。回傳是否送出。 */
    boolean search(String query) {
        if (!installed()) return false;
        whenConnected(() -> controller.getTransportControls().playFromSearch(query, new Bundle()), null);
        return true;
    }

    /**
     * 上車自動播放：等藍牙音訊接好再播，播不起來就補送一次媒體播放鍵。
     * done 在最後一步之後呼叫，讓廣播接收器可以結束。
     */
    void autoPlay(Runnable done) {
        // 藍牙短暫斷線又連回來時，不要把你自己按掉的音樂又放出來。
        long now = SystemClock.elapsedRealtime();
        if (lastAutoPlay != 0 && now - lastAutoPlay < 10 * 60_000L) { if (done != null) done.run(); return; }
        lastAutoPlay = now;
        use("car");
        main.postDelayed(this::play, 3000);
        main.postDelayed(() -> {
            if (!playing && installed()) mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
            if (done != null) done.run();
        }, 9000);
    }

    /** 下車：不再為了自動播放保持連線（音樂本身不會停，藍牙斷開時 MyMusic 會自己暫停）。 */
    void carLeft() { release("car"); }

    /** 真的下車了（斷線超過寬限時間）才算，下次上車可以再自動播放。 */
    static void resetAutoPlay() { lastAutoPlay = 0; }

    private void mediaKey(int code) {
        AudioManager am = app.getSystemService(AudioManager.class);
        if (am == null) return;
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
    }
}

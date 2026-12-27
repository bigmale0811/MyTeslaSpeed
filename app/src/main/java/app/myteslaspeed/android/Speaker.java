package app.myteslaspeed.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * 語音與短音播報。播報前向系統要求「短暫、可降音量」的音訊焦點（可在設定關掉），
 * 音樂 App（例如 MyMusic）會自動降低音量，全部講完放掉焦點後恢復。
 * 聲音走手機目前的輸出，連著車子藍牙時就從車上喇叭播。
 */
final class Speaker {
    private static final String EARCON_APPROACH = "[approach]";
    private static final String EARCON_URGENT = "[urgent]";

    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private TextToSpeech tts;
    private volatile boolean ready;
    private volatile boolean duck = true;
    private Runnable pending;
    private int playing; // 還沒播完的段數，歸零才放掉音訊焦點

    Speaker(Context context) {
        Context app = context.getApplicationContext();
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build();
        tts = new TextToSpeech(app, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            int r = tts.setLanguage(Locale.TAIWAN);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                tts.setLanguage(Locale.CHINESE);
            File a = tone(app, "approach.wav", 880, 2, 120, 90);
            File u = tone(app, "urgent.wav", 1320, 3, 100, 60);
            if (a != null) tts.addEarcon(EARCON_APPROACH, a);
            if (u != null) tts.addEarcon(EARCON_URGENT, u);
            ready = true;
            Runnable p;
            synchronized (this) { p = pending; pending = null; }
            if (p != null) p.run();
        });
        tts.setAudioAttributes(attrs);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { finished(); }
            @Override @SuppressWarnings("deprecation") public void onError(String id) { finished(); }
            @Override public void onError(String id, int code) { finished(); }
            @Override public void onStop(String id, boolean interrupted) { finished(); }
        });
    }

    /** 播報時要不要讓音樂變小聲。 */
    void setDuck(boolean duck) { this.duck = duck; }

    /** 立刻播（蓋掉還在講的舊提醒）。 */
    void speak(String text) { say(text, TextToSpeech.QUEUE_FLUSH); }

    /** 排在目前這句之後播。 */
    void speakNext(String text) { say(text, TextToSpeech.QUEUE_ADD); }

    /** 短嗶聲：預告兩聲，超速三聲較高音。text 只用來顯示在畫面上。 */
    void beep(boolean urgent, String text) {
        AppState.lastSpoken = "（短音）" + text;
        if (!ready) {
            synchronized (this) { pending = () -> beep(urgent, text); }
            return;
        }
        begin();
        tts.playEarcon(urgent ? EARCON_URGENT : EARCON_APPROACH, TextToSpeech.QUEUE_FLUSH, null, "beep-" + System.nanoTime());
    }

    private void say(String text, int mode) {
        AppState.lastSpoken = text;
        if (!ready) {
            synchronized (this) { pending = () -> say(text, mode); }
            return;
        }
        begin();
        tts.speak(text, mode, null, "alert-" + System.nanoTime());
    }

    private synchronized void begin() {
        playing++;
        if (duck) audio.requestAudioFocus(focus);
    }

    private long lastDone;

    /** App 正在講話，或剛講完不到 1.5 秒（喚醒詞要忽略這段時間，免得把自己的聲音當成有人叫）。 */
    synchronized boolean busy() {
        return playing > 0 || android.os.SystemClock.elapsedRealtime() - lastDone < 1500;
    }

    private synchronized void finished() {
        lastDone = android.os.SystemClock.elapsedRealtime();
        if (playing > 0) playing--;
        if (playing == 0) audio.abandonAudioFocusRequest(focus);
    }

    void shutdown() {
        audio.abandonAudioFocusRequest(focus);
        tts.stop();
        tts.shutdown();
    }

    /** 產生一段嗶聲的 WAV 檔（16-bit 單聲道），存在 App 自己的資料夾。 */
    private static File tone(Context c, String name, int hz, int count, int toneMs, int gapMs) {
        int rate = 22050;
        int toneSamples = rate * toneMs / 1000, gapSamples = rate * gapMs / 1000;
        int total = count * toneSamples + (count - 1) * gapSamples;
        ByteBuffer b = ByteBuffer.allocate(44 + total * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + total * 2).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(total * 2);
        for (int k = 0; k < count; k++) {
            for (int i = 0; i < toneSamples; i++) {
                double fade = Math.min(1.0, Math.min(i, toneSamples - i) / (rate * 0.005)); // 頭尾 5ms 淡入淡出，避免爆音
                b.putShort((short) (Math.sin(2 * Math.PI * hz * i / rate) * 0.6 * fade * Short.MAX_VALUE));
            }
            if (k < count - 1) for (int i = 0; i < gapSamples; i++) b.putShort((short) 0);
        }
        File f = new File(c.getFilesDir(), name);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(b.array());
            return f;
        } catch (IOException e) {
            return null;
        }
    }
}

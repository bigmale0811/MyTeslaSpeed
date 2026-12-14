package app.myteslaspeed.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * 語音播報。播報前向系統要求「短暫、可降音量」的音訊焦點，
 * 音樂 App（例如 MyMusic）會自動降低音量，講完放掉焦點後恢復。
 * 聲音走手機目前的輸出，連著車子藍牙時就從車上喇叭播。
 */
final class Speaker {
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private TextToSpeech tts;
    private volatile boolean ready;
    private String pending;

    Speaker(Context context) {
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build();
        tts = new TextToSpeech(context.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS) return;
            int r = tts.setLanguage(Locale.TAIWAN);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                tts.setLanguage(Locale.CHINESE);
            ready = true;
            String p;
            synchronized (this) { p = pending; pending = null; }
            if (p != null) speak(p);
        });
        tts.setAudioAttributes(attrs);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { audio.abandonAudioFocusRequest(focus); }
            @Override @SuppressWarnings("deprecation") public void onError(String id) { audio.abandonAudioFocusRequest(focus); }
            @Override public void onError(String id, int code) { audio.abandonAudioFocusRequest(focus); }
        });
    }

    void speak(String text) {
        AppState.lastSpoken = text;
        if (!ready) {
            synchronized (this) { pending = text; }
            return;
        }
        audio.requestAudioFocus(focus);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alert-" + System.nanoTime());
    }

    void shutdown() {
        audio.abandonAudioFocusRequest(focus);
        tts.stop();
        tts.shutdown();
    }
}

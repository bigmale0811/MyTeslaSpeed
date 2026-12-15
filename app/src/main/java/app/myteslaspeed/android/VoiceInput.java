package app.myteslaspeed.android;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

import app.myteslaspeed.core.VoiceCommand;

/**
 * 按一下麥克風聽一句話，用手機的麥克風和手機內建的語音辨識（通常是 Google）。
 * 聽的時候先把音樂暫停，聽完照指令切歌、點歌，或恢復原本的音樂。
 */
final class VoiceInput {
    interface Listener {
        /** 狀態文字，例如「請說…」「聽到：下一首」。 */
        void onVoiceStatus(String text, boolean listening);
    }

    private final Context context;
    private final MusicLink music;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private boolean listening, resumeAfter;

    VoiceInput(Context context, MusicLink music, Listener listener) {
        this.context = context;
        this.music = music;
        this.listener = listener;
    }

    static boolean available(Context c) { return SpeechRecognizer.isRecognitionAvailable(c); }

    boolean listening() { return listening; }

    void toggle() {
        if (listening) { cancel(); return; }
        if (!available(context)) {
            listener.onVoiceStatus("這支手機沒有語音辨識服務，請安裝或開啟 Google App", false);
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(callback);
        }
        resumeAfter = music.playing;
        if (resumeAfter) music.pause();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-TW");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        listening = true;
        listener.onVoiceStatus("請說：下一首、暫停、播放周杰倫晴天…", true);
        try {
            recognizer.startListening(i);
        } catch (RuntimeException e) {
            finish("無法開始聽：" + e.getMessage());
        }
    }

    void cancel() {
        if (recognizer != null) recognizer.cancel();
        finish("");
    }

    void destroy() {
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        listening = false;
    }

    private void finish(String status) {
        boolean was = listening;
        listening = false;
        if (was && resumeAfter) music.play();
        resumeAfter = false;
        listener.onVoiceStatus(status, false);
    }

    private void handle(String heard) {
        VoiceCommand c = VoiceCommand.parse(heard);
        listening = false;
        switch (c.type) {
            case NEXT: music.next(); music.play(); done("下一首"); break;
            case PREVIOUS: music.previous(); music.play(); done("上一首"); break;
            case PAUSE: done("暫停"); break;
            case RESUME: music.play(); done("播放"); break;
            case PLAY_FAVORITES:
                if (music.search("我的最愛")) done("播放我的最愛"); else { music.play(); done("播放"); }
                break;
            case SEARCH:
                if (music.search(c.query)) done("找「" + c.query + "」");
                else { if (resumeAfter) music.play(); done("要裝 MyMusic 才能點歌"); }
                break;
            default:
                if (resumeAfter) music.play();
                done("沒聽清楚，請再按一次");
        }
        resumeAfter = false;
    }

    private void done(String what) { listener.onVoiceStatus("聽到：" + what, false); }

    private final RecognitionListener callback = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) { }
        @Override public void onBeginningOfSpeech() { listener.onVoiceStatus("聽著…", true); }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { listener.onVoiceStatus("辨識中…", true); }
        @Override public void onPartialResults(Bundle partialResults) { }
        @Override public void onEvent(int eventType, Bundle params) { }

        @Override public void onError(int error) {
            String why;
            switch (error) {
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: why = "沒聽清楚，請再按一次"; break;
                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: why = "語音辨識需要網路，請稍後再試"; break;
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: why = "需要麥克風權限"; break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: why = "語音辨識忙碌中，請再按一次"; break;
                default: why = "語音辨識失敗（" + error + "）";
            }
            finish(why);
        }

        @Override public void onResults(Bundle results) {
            ArrayList<String> heard = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (heard == null || heard.isEmpty()) { finish("沒聽清楚，請再按一次"); return; }
            handle(heard.get(0));
        }
    };
}

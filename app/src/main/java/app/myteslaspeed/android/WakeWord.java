package app.myteslaspeed.android;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

import app.myteslaspeed.core.WakeGate;
import java.util.concurrent.Executors;

/**
 * 喚醒詞：提醒中一直用離線模型聽「你好小特」，聽到就嗶一聲，接著用手機語音辨識聽一句指令。
 * 只辨識這一句（加上「其他聲音」），不用網路，比一般語音辨識省電。
 */
final class WakeWord implements RecognitionListener, VoiceInput.Listener {
    static final String PHRASE = WakeGate.PHRASE;
    private static final String GRAMMAR = "[\"你好 小 特\", \"[unk]\"]";
    private static final float RATE = 16000f;

    private static WakeWord active;

    private final Context context;
    private final Speaker speaker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final VoiceInput command;
    private final WakeGate gate = new WakeGate();
    private Model model;
    private Recognizer recognizer;
    private SpeechService speech;
    private boolean stopped, holding, inCommand;

    private WakeWord(Context context, Speaker speaker) {
        this.context = context;
        this.speaker = speaker;
        command = new VoiceInput(context, MusicLink.get(context), this);
    }

    static boolean canRun(Context c) {
        return AlertSettings.wake(c) && VoskModel.ready(c)
                && c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** 由測速服務在取得麥克風權限後呼叫。 */
    static void start(Context context, Speaker speaker) {
        if (active != null || !canRun(context)) return;
        active = new WakeWord(context, speaker);
        MusicLink.get(context).use("wake");
        active.load();
    }

    static void stop() {
        WakeWord w = active;
        active = null;
        if (w != null) w.shutdown();
    }

    /** 畫面上按了「按一下說話」時先讓出麥克風，講完再繼續聽。 */
    static void hold(boolean on) {
        WakeWord w = active;
        if (w == null) return;
        w.holding = on;
        if (on) w.pauseListening(); else w.main.postDelayed(w::listen, 800);
    }

    static boolean listening() { return active != null && active.speech != null; }

    private void load() {
        io.execute(() -> {
            try {
                Model m = new Model(VoskModel.dir(context).getAbsolutePath());
                Recognizer r = new Recognizer(m, RATE, GRAMMAR);
                r.setWords(true); // 每個字附上把握度和時間，用來擋掉誤觸
                main.post(() -> {
                    if (stopped) { r.close(); m.close(); return; }
                    model = m;
                    recognizer = r;
                    listen();
                });
            } catch (Exception | UnsatisfiedLinkError e) {
                AppState.wakeMessage = "喚醒詞無法啟動：" + e.getMessage();
                AppState.changed();
            }
        });
    }

    private void listen() {
        if (stopped || holding || inCommand || recognizer == null || speech != null) return;
        try {
            speech = new SpeechService(recognizer, RATE);
            speech.startListening(this);
            AppState.wakeMessage = "";
        } catch (Exception e) {
            speech = null;
            AppState.wakeMessage = "麥克風無法使用：" + e.getMessage();
        }
        AppState.changed();
    }

    private void pauseListening() {
        if (speech != null) {
            speech.cancel();
            speech.shutdown();
            speech = null;
            AppState.changed();
        }
    }

    private void shutdown() {
        stopped = true;
        main.removeCallbacksAndMessages(null);
        pauseListening();
        if (command.listening()) command.cancel();
        command.destroy();
        MusicLink.get(context).release("wake");
        io.execute(() -> {
            if (recognizer != null) recognizer.close();
            if (model != null) model.close();
        });
        io.shutdown();
        AppState.changed();
    }

    /** 只看一句講完的結果，而且每個字都要夠有把握（見 WakeGate）。 */
    private static boolean heardPhrase(String json) {
        try {
            JSONArray arr = new JSONObject(json).optJSONArray("result");
            if (arr == null) return false;
            List<WakeGate.Word> words = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                words.add(new WakeGate.Word(o.optString("word", ""), o.optDouble("conf", 0),
                        o.optDouble("start", 0), o.optDouble("end", 0)));
            }
            return WakeGate.isWake(words);
        } catch (Exception e) {
            return false;
        }
    }

    private void woke() {
        if (inCommand || stopped) return;
        inCommand = true;
        pauseListening();
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
            main.postDelayed(tone::release, 400);
        } catch (RuntimeException ignored) {}
        main.postDelayed(() -> {
            if (!stopped) command.toggle();
        }, 350);
    }

    // ---- Vosk 回呼（在主執行緒） ----
    @Override public void onPartialResult(String hypothesis) { }
    @Override public void onResult(String hypothesis) {
        // App 自己正在講（測速提醒、「沒聽懂」）時聽到的不算。
        if (!speaker.busy() && heardPhrase(hypothesis)) woke();
    }
    @Override public void onFinalResult(String hypothesis) { }
    @Override public void onError(Exception e) {
        pauseListening();
        main.postDelayed(this::listen, 3000);
    }
    @Override public void onTimeout() { pauseListening(); listen(); }

    // ---- 指令辨識結果 ----
    @Override public void onVoiceStatus(String text, boolean listening) {
        if (listening) return;
        String say = null;
        long wait;
        if (text.contains("沒聽清楚")) {
            // 叫醒後什麼都沒聽到，多半是音樂誤觸：不出聲，晚一點再聽，連續誤觸就等更久。
            wait = gate.nothingHeard();
            AppState.wakeMessage = "剛才可能是誤觸，" + (wait / 1000) + " 秒後再聽";
            AppState.changed();
            main.postDelayed(() -> { inCommand = false; listen(); }, wait);
            return;
        }
        wait = gate.commandHeard();
        if (text.contains("沒聽懂")) say = "沒聽懂，請再說一次";
        else if (text.contains("網路")) say = "語音辨識需要網路";
        else if (text.contains("MyMusic")) say = "要裝 MyMusic 才能點歌";
        else if (text.startsWith("語音辨識失敗") || text.startsWith("無法開始聽") || text.contains("權限")) say = "語音辨識失敗";
        if (say != null) speaker.speak(say);
        AppState.wakeMessage = text;
        AppState.changed();
        main.postDelayed(() -> { inCommand = false; listen(); }, wait);
    }
}

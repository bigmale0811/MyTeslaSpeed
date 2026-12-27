package app.myteslaspeed.core;

import java.util.List;

/**
 * 喚醒詞的把關：
 * 1. 只聽「你好小特」這一句時，辨識器容易把音樂或 App 自己的語音硬湊成這一句，
 *    所以要每個字都夠有把握、整句也要有正常說話的長度才算；
 * 2. 被叫醒後什麼都沒聽到，多半是誤觸：不說話，下次也晚一點再聽，連續誤觸就越等越久。
 */
public final class WakeGate {
    public static final String PHRASE = "你好小特";
    /** 每個字的最低把握（Vosk 的 conf，0～1）。 */
    public static final double MIN_CONF = 0.85;
    /** 「你好小特」正常說大約 0.6～1.5 秒；太短多半是雜音。 */
    public static final double MIN_SECONDS = 0.45;
    public static final long AFTER_COMMAND_MS = 3000;
    public static final long MAX_BACKOFF_MS = 60_000;

    /** 一個字的辨識結果。 */
    public static final class Word {
        public final String text;
        public final double conf, start, end;
        public Word(String text, double conf, double start, double end) {
            this.text = text; this.conf = conf; this.start = start; this.end = end;
        }
    }

    private int emptyRounds;

    /** 這一段辨識結果算不算真的喊了「你好小特」。 */
    public static boolean isWake(List<Word> words) {
        if (words == null || words.isEmpty()) return false;
        StringBuilder joined = new StringBuilder();
        for (Word w : words) joined.append(w.text);
        String all = joined.toString().replace(" ", "");
        int at = all.indexOf(PHRASE);
        if (at < 0) return false;
        // 找出組成這一句的那幾個字
        int pos = 0, from = -1, to = -1;
        for (int i = 0; i < words.size(); i++) {
            String t = words.get(i).text.replace(" ", "");
            int s = pos, e = pos + t.length();
            if (e > at && s < at + PHRASE.length()) { if (from < 0) from = i; to = i; }
            pos = e;
        }
        if (from < 0) return false;
        for (int i = from; i <= to; i++) if (words.get(i).conf < MIN_CONF) return false;
        return words.get(to).end - words.get(from).start >= MIN_SECONDS;
    }

    /** 叫醒後的指令有聽到東西（不論聽不聽得懂）。 */
    public long commandHeard() {
        emptyRounds = 0;
        return AFTER_COMMAND_MS;
    }

    /** 叫醒後什麼都沒聽到：回傳要等多久再開始聽喚醒詞。 */
    public long nothingHeard() {
        emptyRounds++;
        long wait = AFTER_COMMAND_MS << Math.min(emptyRounds, 5);
        return Math.min(wait, MAX_BACKOFF_MS);
    }

    public int emptyRounds() { return emptyRounds; }
}

package app.myteslaspeed.core;

import java.util.Locale;

/** 把語音辨識出來的一句話，變成音樂指令：切歌、暫停、繼續，或點一首歌。 */
public final class VoiceCommand {
    public enum Type { NEXT, PREVIOUS, PAUSE, RESUME, PLAY_FAVORITES, SEARCH, NONE }

    public final Type type;
    /** 點歌時要找的歌名／歌手／歌單；其他指令為空字串。 */
    public final String query;

    private VoiceCommand(Type type, String query) { this.type = type; this.query = query; }

    private static final String[] NEXT = {"下一首", "下一個", "下一曲", "換一首", "換首歌", "換歌", "切歌", "跳過", "next"};
    private static final String[] PREVIOUS = {"上一首", "上一個", "上一曲", "前一首", "回上一首", "previous"};
    private static final String[] PAUSE = {"暫停", "停止", "停一下", "先停", "關掉音樂", "安靜", "pause", "stop"};
    private static final String[] RESUME = {"繼續", "恢復", "接著播", "接著放", "resume"};
    private static final String[] PLAY_ONLY = {"播放", "播", "放", "播音樂", "放音樂", "播歌", "放歌", "開始播放", "開音樂", "play"};
    private static final String[] PLAY_PREFIX = {"我想聽", "我要聽", "幫我放", "幫我播", "請播放", "播放", "來一首", "來點", "放一首", "播一首", "放", "播", "play "};
    private static final String[] FAVORITES = {"音樂", "歌", "我的最愛", "最愛", "收藏", "隨便", "隨便一首", "一首歌", "點歌"};
    private static final String[] SUFFIX = {"的歌曲", "的歌", "的音樂", "這首歌", "這首", "那首", "吧", "好了", "一下"};

    public static VoiceCommand parse(String heard) {
        String raw = heard == null ? "" : heard.trim();
        String t = squash(raw);
        if (t.isEmpty()) return new VoiceCommand(Type.NONE, "");
        if (any(t, NEXT)) return new VoiceCommand(Type.NEXT, "");
        if (any(t, PREVIOUS)) return new VoiceCommand(Type.PREVIOUS, "");
        if (any(t, PAUSE)) return new VoiceCommand(Type.PAUSE, "");
        if (any(t, RESUME)) return new VoiceCommand(Type.RESUME, "");
        for (String p : PLAY_ONLY) if (t.equals(squash(p))) return new VoiceCommand(Type.RESUME, "");

        String rest = raw;
        boolean changed = true;
        while (changed) {
            changed = false;
            String lower = rest.toLowerCase(Locale.ROOT);
            for (String p : PLAY_PREFIX) {
                if (lower.startsWith(p) && rest.length() > p.length()) { rest = rest.substring(p.length()).trim(); changed = true; break; }
            }
            for (String s : SUFFIX) {
                if (rest.endsWith(s) && rest.length() > s.length()) { rest = rest.substring(0, rest.length() - s.length()).trim(); changed = true; break; }
            }
        }
        rest = rest.replaceAll("[。．.!！?？，,]+$", "").trim();
        String r = squash(rest);
        if (r.isEmpty() || r.startsWith("隨便")) return new VoiceCommand(Type.PLAY_FAVORITES, "");
        for (String f : FAVORITES) if (r.equals(squash(f))) return new VoiceCommand(Type.PLAY_FAVORITES, "");
        return new VoiceCommand(Type.SEARCH, rest);
    }

    private static boolean any(String t, String[] words) {
        for (String w : words) {
            String s = squash(w);
            // 短指令要整句相同，避免「暫停」誤判歌名裡剛好有的字；長指令出現在句中即可。
            if (t.equals(s) || (s.length() >= 2 && t.length() <= s.length() + 4 && t.contains(s))) return true;
        }
        return false;
    }

    private static String squash(String s) {
        StringBuilder b = new StringBuilder();
        String lower = s.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); ) {
            int cp = lower.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) b.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        return b.toString();
    }

    @Override public String toString() { return type + (query.isEmpty() ? "" : ":" + query); }
}

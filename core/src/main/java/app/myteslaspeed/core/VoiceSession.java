package app.myteslaspeed.core;

import java.util.List;

/**
 * 一次「聽一句話」的結果判斷。
 *
 * 手機的語音辨識（多半是 Google）有兩個常見毛病：
 * 1. 已經給出辨識結果之後，又多送一個「沒有比對結果」的錯誤；
 * 2. 先送「沒有比對結果」，過一下才送真正的辨識結果。
 * 以前照收到的順序處理，就會一邊照指令點歌，一邊說「沒聽清楚」。
 * 這裡規定一次只處理一個結果；「沒聽到」類的錯誤先等一下，看結果會不會晚到。
 */
public final class VoiceSession {
    /** 「沒聽到」類錯誤之後，再等多久看辨識結果會不會晚到。 */
    public static final long LATE_RESULT_WAIT_MS = 1500;

    public enum Action {
        /** 照 text 執行指令。 */
        HANDLE,
        /** 先別說話，LATE_RESULT_WAIT_MS 後呼叫 lateResultTimeout()。 */
        WAIT,
        /** 真的沒聽到。 */
        NOT_HEARD,
        /** 其他錯誤（網路、權限…），照錯誤碼提示。 */
        FAIL,
        /** 這一次已經處理過了，什麼都不做。 */
        IGNORE
    }

    public static final class Decision {
        public final Action action;
        public final String text;
        Decision(Action action, String text) { this.action = action; this.text = text; }
    }

    private boolean done;
    private boolean waiting;
    private String partial = "";

    public boolean done() { return done; }

    public void partial(List<String> texts) {
        String t = first(texts);
        if (!t.isEmpty()) partial = t;
    }

    public Decision results(List<String> texts) {
        if (done) return ignore();
        done = true;
        String t = first(texts);
        if (t.isEmpty()) t = partial;
        return t.isEmpty() ? new Decision(Action.NOT_HEARD, "") : new Decision(Action.HANDLE, t);
    }

    /** soft：沒有比對結果或說話逾時，可能只是結果晚到。 */
    public Decision error(boolean soft) {
        if (done) return ignore();
        if (soft) {
            waiting = true;
            return new Decision(Action.WAIT, "");
        }
        done = true;
        return new Decision(Action.FAIL, "");
    }

    public Decision lateResultTimeout() {
        if (done || !waiting) return ignore();
        done = true;
        return partial.isEmpty() ? new Decision(Action.NOT_HEARD, "") : new Decision(Action.HANDLE, partial);
    }

    public void cancel() { done = true; }

    private static Decision ignore() { return new Decision(Action.IGNORE, ""); }

    private static String first(List<String> texts) {
        if (texts == null) return "";
        for (String s : texts) if (s != null && !s.trim().isEmpty()) return s.trim();
        return "";
    }
}

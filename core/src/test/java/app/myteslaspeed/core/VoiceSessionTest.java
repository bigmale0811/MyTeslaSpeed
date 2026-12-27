package app.myteslaspeed.core;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class VoiceSessionTest {
    @Test public void errorAfterResultIsIgnored() {
        VoiceSession s = new VoiceSession();
        VoiceSession.Decision d = s.results(Arrays.asList("播放周杰倫晴天"));
        assertEquals(VoiceSession.Action.HANDLE, d.action);
        assertEquals("播放周杰倫晴天", d.text);
        assertEquals(VoiceSession.Action.IGNORE, s.error(true).action);
        assertEquals(VoiceSession.Action.IGNORE, s.error(false).action);
        assertEquals(VoiceSession.Action.IGNORE, s.lateResultTimeout().action);
    }

    @Test public void noMatchThenLateResultStillHandled() {
        VoiceSession s = new VoiceSession();
        assertEquals(VoiceSession.Action.WAIT, s.error(true).action);
        VoiceSession.Decision d = s.results(Arrays.asList("下一首"));
        assertEquals(VoiceSession.Action.HANDLE, d.action);
        assertEquals("下一首", d.text);
        assertEquals("等待結束時不能再說沒聽到", VoiceSession.Action.IGNORE, s.lateResultTimeout().action);
    }

    @Test public void noMatchWithNothingIsNotHeard() {
        VoiceSession s = new VoiceSession();
        assertEquals(VoiceSession.Action.WAIT, s.error(true).action);
        assertEquals(VoiceSession.Action.NOT_HEARD, s.lateResultTimeout().action);
    }

    @Test public void noMatchUsesPartialText() {
        VoiceSession s = new VoiceSession();
        s.partial(Arrays.asList("我想聽告白氣球"));
        assertEquals(VoiceSession.Action.WAIT, s.error(true).action);
        VoiceSession.Decision d = s.lateResultTimeout();
        assertEquals(VoiceSession.Action.HANDLE, d.action);
        assertEquals("我想聽告白氣球", d.text);
    }

    @Test public void emptyResultFallsBackToPartial() {
        VoiceSession s = new VoiceSession();
        s.partial(Arrays.asList("暫停"));
        assertEquals("暫停", s.results(Collections.singletonList(" ")).text);
    }

    @Test public void hardErrorFailsOnce() {
        VoiceSession s = new VoiceSession();
        assertEquals(VoiceSession.Action.FAIL, s.error(false).action);
        assertEquals(VoiceSession.Action.IGNORE, s.results(Arrays.asList("下一首")).action);
    }
}

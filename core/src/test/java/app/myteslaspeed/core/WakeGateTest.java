package app.myteslaspeed.core;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class WakeGateTest {
    private static WakeGate.Word w(String t, double conf, double s, double e) { return new WakeGate.Word(t, conf, s, e); }

    @Test public void clearPhraseWakes() {
        assertTrue(WakeGate.isWake(Arrays.asList(w("你好", 1.0, 0.2, 0.6), w("小", 0.97, 0.6, 0.8), w("特", 0.95, 0.8, 1.0))));
    }

    @Test public void lowConfidenceDoesNotWake() {
        assertFalse(WakeGate.isWake(Arrays.asList(w("你好", 0.6, 0.2, 0.6), w("小", 0.97, 0.6, 0.8), w("特", 0.95, 0.8, 1.0))));
    }

    @Test public void tooShortDoesNotWake() {
        assertFalse("音樂裡一瞬間的聲音", WakeGate.isWake(Arrays.asList(w("你好", 1, 0.20, 0.30), w("小", 1, 0.30, 0.35), w("特", 1, 0.35, 0.40))));
    }

    @Test public void unknownOnlyDoesNotWake() {
        assertFalse(WakeGate.isWake(Arrays.asList(w("[unk]", 1, 0, 1))));
        assertFalse(WakeGate.isWake(null));
    }

    @Test public void phraseAmongOtherWords() {
        assertTrue(WakeGate.isWake(Arrays.asList(w("[unk]", 0.5, 0, 0.3), w("你好", 0.9, 0.4, 0.8), w("小", 0.9, 0.8, 1.0), w("特", 0.9, 1.0, 1.2))));
    }

    @Test public void backsOffAfterEmptyRounds() {
        WakeGate g = new WakeGate();
        long a = g.nothingHeard(), b = g.nothingHeard(), c = g.nothingHeard();
        assertTrue(a < b && b < c);
        for (int i = 0; i < 10; i++) g.nothingHeard();
        assertEquals(WakeGate.MAX_BACKOFF_MS, g.nothingHeard());
        assertEquals(WakeGate.AFTER_COMMAND_MS, g.commandHeard());
        assertEquals(0, g.emptyRounds());
    }
}

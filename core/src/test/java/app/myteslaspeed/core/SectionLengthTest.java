package app.myteslaspeed.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class SectionLengthTest {
    @Test public void kilometerPlusMeters() {
        assertEquals(12000, SectionLength.meters("台9線68k+600m至56k+600m"));
        assertEquals(7479, SectionLength.meters("台9線129k+404m至136k+883m(觀音隧道)"));
    }

    @Test public void kilometerWords() {
        assertEquals(2100, SectionLength.meters("台3線82.2公里至84.3公里"));
        assertEquals(7000, SectionLength.meters("台61線北向122.6公里至115.6公里及台61線122.2公里至130.2公里"));
    }

    @Test public void dashAndK() {
        assertEquals(5200, SectionLength.meters("台26線尖山段8.5-13.7K"));
        assertEquals(2500, SectionLength.meters("臺11線24.1K-26.6K"));
        assertEquals(3480, SectionLength.meters("臺11線129.61至126.13K(小馬)"));
        assertEquals(4500, SectionLength.meters("金門大橋5K至0.5K(西向)"));
    }

    @Test public void roadNameBetween() {
        assertEquals(2736, SectionLength.meters("南澳鄉台9線110k+960m至蘇澳鎮台9線108k+224m(東澳隧道)"));
    }

    @Test public void unknown() {
        assertEquals(-1, SectionLength.meters("台15線鳳鼻隧道"));
        assertEquals(-1, SectionLength.meters("蘇花改仁水隧道"));
        assertEquals(-1, SectionLength.meters(null));
    }
}

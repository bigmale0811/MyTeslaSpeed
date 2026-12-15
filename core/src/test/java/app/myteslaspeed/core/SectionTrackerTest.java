package app.myteslaspeed.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class SectionTrackerTest {
    static final Camera SECTION = new Camera("宜蘭縣", "台9線10k至12k", 24.0, 121.0, new double[0], 60, true, "雙向(區間測速)");

    /** 往北開 meters 公尺後的緯度。 */
    private static double north(double meters) { return 24.0 + meters / 111_195.0; }

    @Test public void announcesStartWithLength() {
        SectionTracker t = new SectionTracker();
        SectionTracker.Event e = t.onPass(SECTION, 0, 24.0, 121.0);
        assertEquals("進入區間測速，速限 60，全長約 2 公里", e.speech);
        assertTrue(t.active());
        assertEquals(2000, t.remainingMeters());
    }

    @Test public void averageAndEndAfterLength() {
        SectionTracker t = new SectionTracker();
        t.onPass(SECTION, 0, 24.0, 121.0);
        // 每秒 50/3.6 公尺，等於 50 km/h
        double ms = 50 / 3.6;
        SectionTracker.Event last = null;
        for (int s = 1; s <= 200 && t.active(); s++) last = t.onFix(s * 1000L, north(ms * s), 121.0);
        assertFalse(t.active());
        assertEquals("區間結束，平均 50", last.speech);
        SectionTracker.Result r = t.pollResult();
        assertEquals(50, r.avgKmh);
        assertNull(t.pollResult());
    }

    @Test public void warnsWhenAverageOverLimit() {
        SectionTracker t = new SectionTracker();
        t.onPass(SECTION, 0, 24.0, 121.0);
        double ms = 80 / 3.6;
        String warning = null;
        for (int s = 1; s <= 40; s++) {
            SectionTracker.Event e = t.onFix(s * 1000L, north(ms * s), 121.0);
            if (e != null && warning == null) warning = e.speech;
        }
        assertEquals("區間平均 80，速限 60，請放慢", warning);
    }

    @Test public void secondSectionCameraEndsIt() {
        SectionTracker t = new SectionTracker();
        Camera other = new Camera("宜蘭縣", "台9線", 24.01, 121.0, new double[0], 60, true, "雙向(區間測速)");
        t.onPass(SECTION, 0, 24.0, 121.0);
        t.onFix(60_000L, north(1000), 121.0);
        assertNotNull(t.onPass(other, 61_000L, north(1000), 121.0));
        assertFalse(t.active());
    }

    @Test public void ignoresNormalCamera() {
        SectionTracker t = new SectionTracker();
        assertNull(t.onPass(AlertEngineTest.NORTH, 0, 24.0, 121.0));
        assertFalse(t.active());
    }
}

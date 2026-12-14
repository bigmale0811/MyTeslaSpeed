package app.myteslaspeed.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class DirectionParserTest {
    private static void assertDirs(String text, double... expected) {
        double[] got = DirectionParser.parse(text);
        assertArrayEquals(text, expected, got, 0.001);
    }

    @Test public void bothWaysMeansAnyDirection() {
        assertDirs("南北雙向");
        assertDirs("東西雙向");
        assertDirs("雙向");
        assertDirs("多向");
        assertDirs("雙向兼闖紅燈");
        assertDirs("");
    }

    @Test public void freewayWords() {
        assertDirs("北上方向", 0);
        assertDirs("南下", 180);
        assertDirs("北上", 0);
    }

    @Test public void fromTo() {
        assertDirs("東往西", 270);
        assertDirs("西往東", 90);
        assertDirs("南向北", 0);
        assertDirs("北往南", 180);
        assertDirs("東北向西南", 225);
        assertDirs("西北向東南", 135);
    }

    @Test public void singleDirection() {
        assertDirs("東向", 90);
        assertDirs("西向", 270);
        assertDirs("南向60北向70", 180, 0);
    }

    @Test public void pairWords() {
        assertDirs("東西向", 90, 270);
        assertDirs("南北向", 0, 180);
    }

    @Test public void notesInParenthesesAreIgnored() {
        assertDirs("南北雙向(區間測速)");
        assertDirs("北上(區間測速)", 0);
    }

    @Test public void limits() {
        assertEquals(60, DirectionParser.parseLimit("60"));
        assertEquals(60, DirectionParser.parseLimit("南向60北向70"));
        assertEquals(0, DirectionParser.parseLimit(""));
    }
}

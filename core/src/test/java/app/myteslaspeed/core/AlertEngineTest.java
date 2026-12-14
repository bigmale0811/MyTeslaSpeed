package app.myteslaspeed.core;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class AlertEngineTest {
    // 一支拍「北上」的測速，速限 60
    static final Camera NORTH = new Camera("臺中市", "測試路", 24.1500, 120.6500, new double[]{0}, 60, false, "北上");

    private static AlertEngine engine(Camera... cams) { return new AlertEngine(new CameraIndex(Arrays.asList(cams))); }

    /** 從測速點正南方 meters 公尺處往北開。 */
    private static double latSouth(double meters) { return NORTH.lat - meters / 111_195.0; }

    @Test public void announcesOnceWhenApproachingAhead() {
        AlertEngine e = engine(NORTH);
        double speed = 50 / 3.6; // 50 km/h
        assertNull(e.update(latSouth(1000), NORTH.lon, speed, 0));
        AlertEngine.Alert a = e.update(latSouth(290), NORTH.lon, speed, 0);
        assertNotNull(a);
        assertEquals(AlertEngine.Kind.APPROACH, a.kind);
        assertEquals("前方 300 公尺，測速照相，速限 60", a.speech());
        assertNull("不重複播報", e.update(latSouth(250), NORTH.lon, speed, 0));
    }

    @Test public void warnsWhenOverLimitClose() {
        AlertEngine e = engine(NORTH);
        double fast = 80 / 3.6;
        assertNotNull(e.update(latSouth(300), NORTH.lon, fast, 0));
        AlertEngine.Alert a = e.update(latSouth(120), NORTH.lon, fast, 0);
        assertNotNull(a);
        assertEquals(AlertEngine.Kind.OVERSPEED, a.kind);
        assertEquals("請減速，目前 80，速限 60", a.speech());
    }

    @Test public void ignoresOppositeDirection() {
        AlertEngine e = engine(NORTH);
        // 在測速點北方往南開：測速點在前方，但它只拍北上
        double lat = NORTH.lat + 200 / 111_195.0;
        assertNull(e.update(lat, NORTH.lon, 50 / 3.6, 180));
    }

    @Test public void ignoresCameraBehind() {
        AlertEngine e = engine(NORTH);
        double lat = NORTH.lat + 200 / 111_195.0; // 已經開過，往北
        assertNull(e.update(lat, NORTH.lon, 50 / 3.6, 0));
    }

    @Test public void silentWhenStopped() {
        AlertEngine e = engine(NORTH);
        assertNull(e.update(latSouth(200), NORTH.lon, 1, 0));
    }

    @Test public void announcesAgainOnNextPass() {
        AlertEngine e = engine(NORTH);
        double speed = 50 / 3.6;
        assertNotNull(e.update(latSouth(280), NORTH.lon, speed, 0));
        e.update(NORTH.lat + 2000 / 111_195.0, NORTH.lon, speed, 0); // 開遠了
        assertNotNull(e.update(latSouth(280), NORTH.lon, speed, 0));
    }

    @Test public void sectionCameraSpeech() {
        Camera sec = new Camera("某縣", "區間", NORTH.lat, NORTH.lon, new double[0], 90, true, "南北雙向(區間測速)");
        AlertEngine e = engine(sec);
        AlertEngine.Alert a = e.update(latSouth(400), NORTH.lon, 100 / 3.6, 0);
        assertNotNull(a);
        assertEquals("前方 400 公尺，區間測速，速限 90", a.speech());
    }
}

package app.myteslaspeed.core;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class RoadTypeTest {
    @Test public void classifiesByAddressAndDept() {
        assertEquals(RoadType.FREEWAY, RoadType.classify("國道1號北向170.5公里", "", 100));
        assertEquals(RoadType.FREEWAY, RoadType.classify("某路段", "內政部警政署國道公路警察局", 110));
        assertEquals(RoadType.EXPRESSWAY, RoadType.classify("台74線13K北向", "臺中市政府警察局", 80));
        assertEquals(RoadType.EXPRESSWAY, RoadType.classify("快速道路往大里", "", 70));
        assertEquals(RoadType.ELEVATED, RoadType.classify("五權西路高架往西", "", 70));
        assertEquals(RoadType.SURFACE, RoadType.classify("高架下平面道路往南", "", 50));
        assertEquals(RoadType.LOCAL, RoadType.classify("文心路三段", "", 50));
        assertEquals(RoadType.LOCAL, RoadType.classify("台3線", "", 60));
    }

    @Test public void approachDistance() {
        assertEquals(500, RoadType.LOCAL.approachMeters(60));
        assertEquals(500, RoadType.SURFACE.approachMeters(50));
        assertEquals(1000, RoadType.FREEWAY.approachMeters(100));
        assertEquals(1000, RoadType.EXPRESSWAY.approachMeters(70));
        assertEquals(1000, RoadType.LOCAL.approachMeters(90));
    }

    @Test public void localCameraWaitsUntil500m() {
        Camera c = new Camera("臺中市", "文心路", 24.15, 120.65, new double[]{0}, 60, false, "北上");
        AlertEngine e = new AlertEngine(new CameraIndex(Arrays.asList(c)));
        double speed = 100 / 3.6;
        assertNull("快也不在 1 公里外講", e.update(c.lat - 800 / 111_195.0, c.lon, speed, 0));
        AlertEngine.Alert a = e.update(c.lat - 480 / 111_195.0, c.lon, speed, 0);
        assertNotNull(a);
        assertEquals("前方 500 公尺，測速照相，速限 60", a.speech());
    }

    @Test public void freewayCameraAt1km() {
        Camera c = new Camera("臺中市", "國道1號南向", 24.15, 120.65, new double[]{0}, 100, false, "北上",
                "內政部警政署國道公路警察局");
        AlertEngine e = new AlertEngine(new CameraIndex(Arrays.asList(c)));
        double speed = 100 / 3.6;
        assertNull(e.update(c.lat - 1150 / 111_195.0, c.lon, speed, 0));
        AlertEngine.Alert a = e.update(c.lat - 990 / 111_195.0, c.lon, speed, 0);
        assertNotNull(a);
        assertEquals("前方 1 公里，國道測速照相，速限 100", a.speech());
    }

    @Test public void elevatedLabel() {
        Camera c = new Camera("臺中市", "五權西路高架", 24.15, 120.65, new double[]{0}, 70, false, "北上");
        AlertEngine e = new AlertEngine(new CameraIndex(Arrays.asList(c)));
        AlertEngine.Alert a = e.update(c.lat - 300 / 111_195.0, c.lon, 60 / 3.6, 0);
        assertEquals("前方 300 公尺，高架測速照相，速限 70", a.speech());
    }
}

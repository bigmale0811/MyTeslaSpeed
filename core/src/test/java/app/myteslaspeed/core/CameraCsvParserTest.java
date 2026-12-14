package app.myteslaspeed.core;

import static org.junit.Assert.*;
import java.io.StringReader;
import java.util.List;
import org.junit.Test;

public class CameraCsvParserTest {
    static final String CSV = "﻿CityName,RegionName,Address,DeptNm,BranchNm,Longitude,Latitude,direct,limit\n"
            + "金門縣,金湖鎮,金湖鎮黃海路(陽明湖路段),金門縣警察局,金湖分局,118.43147,24.458809,南北雙向,60\n"
            + "臺中市,西屯區,\"臺灣大道三段,近市政路\",臺中市政府警察局,第六分局,120.6387,24.1621,東往西,60\n"
            + "壞資料,,,,,abc,,雙向,50\n"
            + "某縣,,區間測速路段,某局,某分局,120.5,23.5,南北雙向(區間測速),90\n";

    @Test public void parsesRows() throws Exception {
        List<Camera> cams = CameraCsvParser.parse(new StringReader(CSV));
        assertEquals(3, cams.size());
        Camera a = cams.get(0);
        assertEquals(24.458809, a.lat, 1e-6);
        assertEquals(118.43147, a.lon, 1e-6);
        assertEquals(60, a.limit);
        assertTrue(a.anyDirection());
        Camera b = cams.get(1);
        assertEquals("臺灣大道三段,近市政路", b.address);
        assertArrayEquals(new double[]{270}, b.headings, 0.001);
        assertTrue(cams.get(2).section);
        assertFalse(a.section);
    }
}

package app.myteslaspeed.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 以 0.01 度（約 1 公里）切格子，快速找出附近的測速點。 */
public final class CameraIndex {
    private static final double CELL = 0.01;
    private final Map<Long, List<Camera>> grid = new HashMap<>();
    private final int size;

    public CameraIndex(List<Camera> cameras) {
        for (Camera c : cameras) grid.computeIfAbsent(key(cell(c.lat), cell(c.lon)), k -> new ArrayList<>()).add(c);
        size = cameras.size();
    }

    public int size() { return size; }

    public List<Camera> near(double lat, double lon, double radiusMeters) {
        int r = (int) Math.ceil(radiusMeters / 1000.0) + 1;
        int la = cell(lat), lo = cell(lon);
        List<Camera> out = new ArrayList<>();
        for (int i = -r; i <= r; i++)
            for (int j = -r; j <= r; j++) {
                List<Camera> cs = grid.get(key(la + i, lo + j));
                if (cs == null) continue;
                for (Camera c : cs) if (Geo.distance(lat, lon, c.lat, c.lon) <= radiusMeters) out.add(c);
            }
        return out;
    }

    private static int cell(double v) { return (int) Math.floor(v / CELL); }
    private static long key(int a, int b) { return ((long) a << 32) ^ (b & 0xffffffffL); }
}

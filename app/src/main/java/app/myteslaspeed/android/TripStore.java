package app.myteslaspeed.android;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.myteslaspeed.core.Trip;

/** 行程紀錄存在手機 App 自己的資料夾，一趟一個檔，最多留 300 趟。 */
final class TripStore {
    private static final int MAX_TRIPS = 300;
    private final File dir;

    TripStore(Context c) {
        dir = new File(c.getFilesDir(), "trips");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    void save(Trip t) throws IOException, JSONException {
        JSONObject o = new JSONObject()
                .put("start", t.startMillis).put("end", t.endMillis())
                .put("meters", t.meters()).put("moving", t.movingMillis()).put("max", t.maxKmh());
        JSONArray passes = new JSONArray();
        for (Trip.CameraPass p : t.passes)
            passes.put(new JSONObject().put("t", p.timeMillis).put("a", p.address).put("l", p.limit)
                    .put("s", p.speedKmh).put("sec", p.section));
        JSONArray sections = new JSONArray();
        for (Trip.SectionRun s : t.sections)
            sections.put(new JSONObject().put("t", s.startMillis).put("a", s.address).put("l", s.limit)
                    .put("m", s.meters).put("v", s.avgKmh));
        o.put("passes", passes).put("sections", sections);
        File tmp = new File(dir, t.startMillis + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(new File(dir, t.startMillis + ".json"))) throw new IOException("存檔失敗");
        trim();
    }

    /** 新的在前。 */
    List<Trip> list() {
        List<Trip> out = new ArrayList<>();
        for (File f : files()) {
            try { out.add(read(f)); } catch (Exception ignored) { /* 壞掉的檔略過 */ }
        }
        return out;
    }

    void delete(Trip t) {
        //noinspection ResultOfMethodCallIgnored
        new File(dir, t.startMillis + ".json").delete();
    }

    private List<File> files() {
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".json"));
        List<File> list = fs == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(fs));
        Collections.sort(list, (a, b) -> b.getName().compareTo(a.getName()));
        return list;
    }

    private void trim() {
        List<File> fs = files();
        //noinspection ResultOfMethodCallIgnored
        for (int i = MAX_TRIPS; i < fs.size(); i++) fs.get(i).delete();
    }

    private static Trip read(File f) throws IOException, JSONException {
        byte[] data;
        try (InputStream in = new FileInputStream(f)) {
            data = new byte[(int) f.length()];
            int off = 0, n;
            while (off < data.length && (n = in.read(data, off, data.length - off)) > 0) off += n;
        }
        JSONObject o = new JSONObject(new String(data, StandardCharsets.UTF_8));
        Trip t = new Trip(o.getLong("start"), o.getLong("end"), o.getDouble("meters"), o.getLong("moving"), o.getInt("max"));
        JSONArray ps = o.optJSONArray("passes");
        if (ps != null) for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.getJSONObject(i);
            t.passes.add(new Trip.CameraPass(p.getLong("t"), p.optString("a"), p.optInt("l"), p.optInt("s"), p.optBoolean("sec")));
        }
        JSONArray ss = o.optJSONArray("sections");
        if (ss != null) for (int i = 0; i < ss.length(); i++) {
            JSONObject s = ss.getJSONObject(i);
            t.sections.add(new Trip.SectionRun(s.getLong("t"), s.optString("a"), s.optInt("l"), s.optInt("m"), s.optInt("v")));
        }
        return t;
    }
}

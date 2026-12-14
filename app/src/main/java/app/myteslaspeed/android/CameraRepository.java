package app.myteslaspeed.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

import app.myteslaspeed.core.Camera;
import app.myteslaspeed.core.CameraCsvParser;

/** 下載並保存警政署「測速執法設置點」開放資料（政府資料開放授權條款第 1 版）。 */
final class CameraRepository {
    static final String SOURCE_URL =
            "https://opdadm.moi.gov.tw/api/v1/no-auth/resource/api/dataset/"
            + "EA5E6FCD-B82D-43B7-A5CF-E9893253187E/resource/C747D994-94B2-4529-982C-4B925334CE77/download";
    static final long MAX_AGE_MS = 24L * 60 * 60 * 1000;

    private final File file;
    private final SharedPreferences prefs;

    CameraRepository(Context context) {
        file = new File(context.getFilesDir(), "cameras.csv");
        prefs = context.getSharedPreferences("cameras", Context.MODE_PRIVATE);
    }

    long updatedAt() { return file.exists() ? prefs.getLong("updated_at", file.lastModified()) : 0; }

    boolean isStale() { return !file.exists() || System.currentTimeMillis() - updatedAt() > MAX_AGE_MS; }

    /** 下載最新資料；成功才取代舊檔，失敗時保留舊資料。 */
    List<Camera> download() throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
        HttpURLConnection conn = (HttpURLConnection) new URL(SOURCE_URL).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("測速資料下載失敗（HTTP " + code + "）");
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        } finally {
            conn.disconnect();
        }
        List<Camera> cams = parse(tmp);
        if (cams.size() < 100) {
            tmp.delete();
            throw new IOException("下載的測速資料只有 " + cams.size() + " 筆，先沿用舊資料");
        }
        if (!tmp.renameTo(file)) throw new IOException("無法儲存測速資料");
        prefs.edit().putLong("updated_at", System.currentTimeMillis()).apply();
        return cams;
    }

    List<Camera> loadCached() throws IOException {
        if (!file.exists()) throw new IOException("還沒有測速資料，請連上網路更新");
        return parse(file);
    }

    private static List<Camera> parse(File f) throws IOException {
        try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            return CameraCsvParser.parse(r);
        }
    }
}

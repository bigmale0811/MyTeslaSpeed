package app.myteslaspeed.android;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 喚醒詞用的離線中文語音模型（Vosk 小型中文模型，約 42 MB）。
 * 使用者在設定頁按下載才下載一次，存在 App 自己的資料夾，更新 App 不用重下。
 */
final class VoskModel {
    private VoskModel() {}

    static final String URL_ZIP = "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip";
    static final int APPROX_MB = 42;

    /** 下載進度 0～100；-1 代表沒在下載。 */
    static volatile int progress = -1;
    static volatile String message = "";
    private static Runnable onChange;

    static void setOnChange(Runnable r) { onChange = r; }

    private static void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    static File dir(Context c) { return new File(c.getFilesDir(), "vosk-cn"); }

    static boolean ready(Context c) {
        File d = dir(c);
        return new File(d, "am").isDirectory() && new File(d, "conf").isDirectory();
    }

    static void download(Context context) {
        if (progress >= 0) return;
        Context app = context.getApplicationContext();
        progress = 0;
        message = "";
        changed();
        Executors.newSingleThreadExecutor().execute(() -> {
            File tmp = new File(app.getCacheDir(), "vosk.zip");
            File out = dir(app);
            File work = new File(app.getFilesDir(), "vosk-cn.part");
            try {
                fetch(tmp);
                deleteTree(work);
                unzip(tmp, work);
                File root = singleChild(work);
                deleteTree(out);
                if (!root.renameTo(out)) throw new IOException("無法搬移模型資料夾");
                deleteTree(work);
                if (!ready(app)) throw new IOException("模型檔案不完整");
                message = "";
            } catch (IOException | RuntimeException e) {
                message = "下載失敗：" + e.getMessage();
                deleteTree(work);
            } finally {
                tmp.delete();
                progress = -1;
                changed();
            }
        });
    }

    private static void fetch(File to) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_ZIP).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("伺服器回應 " + c.getResponseCode());
            long total = c.getContentLengthLong();
            try (InputStream in = new BufferedInputStream(c.getInputStream());
                 OutputStream o = new FileOutputStream(to)) {
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    o.write(buf, 0, n);
                    done += n;
                    int p = total > 0 ? (int) (done * 95 / total) : 0;
                    if (p != last) { last = p; progress = p; changed(); }
                }
            }
        } finally {
            c.disconnect();
        }
    }

    private static void unzip(File zip, File into) throws IOException {
        String base = into.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new java.io.FileInputStream(zip)))) {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            while ((e = z.getNextEntry()) != null) {
                File f = new File(into, e.getName());
                // 不讓壓縮檔裡的路徑跑到資料夾外面。
                if (!f.getCanonicalPath().startsWith(base)) throw new IOException("壓縮檔路徑不正確");
                if (e.isDirectory()) { f.mkdirs(); continue; }
                File parent = f.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream o = new FileOutputStream(f)) {
                    int n;
                    while ((n = z.read(buf)) > 0) o.write(buf, 0, n);
                }
            }
        }
        progress = 99;
        changed();
    }

    /** 壓縮檔裡通常包一層 vosk-model-small-cn-0.22 資料夾。 */
    private static File singleChild(File dir) {
        File[] kids = dir.listFiles();
        if (kids != null && kids.length == 1 && kids[0].isDirectory()) return kids[0];
        return dir;
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}

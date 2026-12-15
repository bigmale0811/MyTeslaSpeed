package app.myteslaspeed.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 自動更新：開 App 時到 GitHub 下載頁看有沒有新版，有就提示；
 * 按「更新」後下載 APK、核對大小、SHA-256、套件名稱、版本與簽章，再交給 Android 的安裝畫面。
 * Android 規定第一次要在設定裡允許本 App「安裝不明應用程式」，每次安裝也會有系統的確認畫面。
 */
final class AppUpdater {
    private static final String REPO = "https://github.com/bigmale0811/MyTeslaSpeed/releases/";
    private static final String FEED = REPO + "latest/download/latest.json";
    private static final long CHECK_INTERVAL = 6 * 60 * 60 * 1000L;
    static final String APK_NAME = "update.apk";

    interface Listener { void onUpdateChanged(); }

    static final class Release {
        final int versionCode;
        final String versionName, tag, apk, sha256, notes;
        final long size;

        Release(JSONObject j) {
            versionCode = j.optInt("versionCode", 0);
            versionName = j.optString("versionName", "");
            tag = j.optString("tag", "");
            apk = j.optString("apk", "");
            sha256 = j.optString("sha256", "").toLowerCase(Locale.ROOT);
            size = j.optLong("size", 0);
            String n = j.optString("notes", "");
            notes = n.length() > 300 ? n.substring(0, 300) : n;
            if (versionCode <= 0 || !versionName.matches("[0-9A-Za-z._-]{1,30}") || !tag.matches("[0-9A-Za-z._-]{1,60}")
                    || !apk.matches("[0-9A-Za-z._-]{1,100}\\.apk") || !sha256.matches("[0-9a-f]{64}")
                    || size < 10_000 || size > 60_000_000)
                throw new IllegalArgumentException("版本資訊格式不對");
        }
    }

    static volatile Release available;
    static volatile boolean busy;
    static volatile int progress = -1;      // 下載百分比；-1 表示沒有在下載
    static volatile String status = "";
    private static volatile boolean installWhenAllowed;
    private static Listener listener;

    static synchronized void setListener(Listener l) { listener = l; }

    private static void changed() {
        Listener l;
        synchronized (AppUpdater.class) { l = listener; }
        if (l != null) l.onUpdateChanged();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    static String installedName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return ""; }
    }

    static long installedCode(Context c) {
        try { return code(c.getPackageManager().getPackageInfo(c.getPackageName(), 0)); }
        catch (PackageManager.NameNotFoundException e) { return 0; }
    }

    private static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    /** 開 App 時呼叫：6 小時內查過就用上次的結果，不重複連線。 */
    static void checkIfDue(Context c) {
        Context app = c.getApplicationContext();
        restoreSaved(app);
        if (System.currentTimeMillis() - prefs(app).getLong("checked", 0) < CHECK_INTERVAL) return;
        check(app, false);
    }

    /** 設定頁「檢查更新」。 */
    static void checkNow(Context c) { check(c.getApplicationContext(), true); }

    private static void restoreSaved(Context c) {
        if (available != null) return;
        String saved = prefs(c).getString("release", null);
        if (saved == null) return;
        try {
            Release r = new Release(new JSONObject(saved));
            if (r.versionCode > installedCode(c)) available = r;
            else cleanUp(c);
        } catch (Exception e) { prefs(c).edit().remove("release").apply(); }
    }

    private static void check(Context c, boolean manual) {
        if (busy) return;
        busy = true;
        status = "正在檢查新版本…";
        changed();
        new Thread(() -> {
            try {
                String raw = readText(new URL(FEED));
                Release r = new Release(new JSONObject(raw));
                prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply();
                if (r.versionCode > installedCode(c)) {
                    available = r;
                    prefs(c).edit().putString("release", raw).apply();
                    status = "有新版本 " + r.versionName;
                } else {
                    available = null;
                    cleanUp(c);
                    status = "已經是最新版";
                }
            } catch (Exception e) {
                status = manual ? "檢查失敗：" + friendly(e) : "";
            } finally {
                busy = false;
                changed();
            }
        }, "update-check").start();
    }

    /** 按「更新」：下載、驗證，然後開系統安裝畫面。 */
    static void downloadAndInstall(Activity a) {
        Release r = available;
        if (r == null || busy) return;
        Context c = a.getApplicationContext();
        File apk = apkFile(c);
        if (apk.isFile() && prefs(c).getInt("ready_version", 0) == r.versionCode) {
            install(a);
            return;
        }
        busy = true;
        progress = 0;
        status = "正在下載 " + r.versionName + "…";
        changed();
        new Thread(() -> {
            File part = new File(dir(c), "update.part");
            try {
                download(new URL(REPO + "download/" + r.tag + "/" + r.apk), part, r.size);
                verify(c, part, r);
                if (apk.exists() && !apk.delete()) throw new IOException("無法覆蓋舊的下載檔");
                if (!part.renameTo(apk)) throw new IOException("無法儲存下載檔");
                prefs(c).edit().putInt("ready_version", r.versionCode).apply();
                status = "下載完成";
                a.runOnUiThread(() -> install(a));
            } catch (Exception e) {
                status = "更新失敗：" + friendly(e);
            } finally {
                part.delete();
                busy = false;
                progress = -1;
                changed();
            }
        }, "update-download").start();
    }

    /** 回到 App 時，如果剛剛去設定允許了安裝，就接著開安裝畫面。 */
    static void resumeInstallIfAllowed(Activity a) {
        if (!installWhenAllowed) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) return;
        installWhenAllowed = false;
        install(a);
    }

    private static void install(Activity a) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            installWhenAllowed = true;
            status = "請允許「安裝不明應用程式」，再按返回回到 App";
            changed();
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
            return;
        }
        Uri uri = Uri.parse("content://" + UpdateProvider.authority(a) + "/" + APK_NAME);
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(i);
            status = "請在系統畫面按「更新」或「安裝」";
        } catch (Exception e) {
            status = "打不開系統安裝畫面";
        }
        changed();
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "updates");
        d.mkdirs();
        return d;
    }

    static File apkFile(Context c) { return new File(dir(c), APK_NAME); }

    private static void cleanUp(Context c) {
        apkFile(c).delete();
        prefs(c).edit().remove("release").remove("ready_version").apply();
    }

    // ---- 網路 ----

    /** 只走 HTTPS，只接受 GitHub 自己的網址（下載會轉到 githubusercontent.com）。 */
    private static HttpURLConnection open(URL url) throws IOException {
        URL target = url;
        for (int i = 0; i < 6; i++) {
            String host = target.getHost().toLowerCase(Locale.ROOT);
            if (!"https".equals(target.getProtocol())
                    || !(host.equals("github.com") || host.endsWith(".githubusercontent.com")))
                throw new SecurityException("不是 GitHub 的下載網址");
            HttpURLConnection conn = (HttpURLConnection) target.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "MyTeslaSpeed-Android");
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null) throw new IOException("下載網址轉址失敗");
                target = new URL(target, loc);
                continue;
            }
            if (code != 200) {
                conn.disconnect();
                throw new IOException(code == 404 ? "GitHub 上還沒有版本資訊" : "HTTP " + code);
            }
            return conn;
        }
        throw new IOException("轉址太多次");
    }

    private static String readText(URL url) throws IOException {
        HttpURLConnection conn = open(url);
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > 65536) throw new IOException("版本資訊太大");
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        } finally { conn.disconnect(); }
    }

    private static void download(URL url, File target, long expected) throws IOException {
        HttpURLConnection conn = open(url);
        try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[32768];
            long total = 0;
            int n, last = -1;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > expected) throw new SecurityException("檔案大小不符");
                out.write(buf, 0, n);
                int pct = (int) (total * 100 / expected);
                if (pct != last) { last = pct; progress = pct; changed(); }
            }
            if (total != expected) throw new SecurityException("檔案大小不符");
        } finally { conn.disconnect(); }
    }

    // ---- 驗證 ----

    private static void verify(Context c, File f, Release r) throws Exception {
        if (f.length() != r.size || !sha256(f).equals(r.sha256)) throw new SecurityException("檔案內容不符");
        PackageManager pm = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo archive = pm.getPackageArchiveInfo(f.getAbsolutePath(), flags);
        PackageInfo installed = pm.getPackageInfo(c.getPackageName(), flags);
        if (archive == null || !c.getPackageName().equals(archive.packageName))
            throw new SecurityException("不是 MyTeslaSpeed 的安裝檔");
        if (code(archive) != r.versionCode || code(archive) <= code(installed))
            throw new SecurityException("版本號不符");
        Set<String> a = signers(archive), b = signers(installed);
        if (!a.isEmpty() && !a.equals(b)) throw new SecurityException("簽章不同，不能覆蓋安裝");
    }

    private static Set<String> signers(PackageInfo p) {
        Signature[] s = Build.VERSION.SDK_INT >= 28
                ? (p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners())
                : p.signatures;
        Set<String> out = new HashSet<>();
        if (s != null) for (Signature x : s) out.add(x.toCharsString());
        return out;
    }

    private static String sha256(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) d.update(buf, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : d.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    private static String friendly(Exception e) {
        if (e instanceof SecurityException) return e.getMessage();
        if (e instanceof IllegalArgumentException) return e.getMessage();
        if (e instanceof IOException) {
            String m = e.getMessage();
            return m != null && !m.startsWith("HTTP") && !m.contains("/") ? m : "連不上 GitHub，請確認網路";
        }
        return "請稍後再試";
    }
}

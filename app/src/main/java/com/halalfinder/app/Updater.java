package com.halalfinder.app;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONObject;

/**
 * In-app updater, same proven flow as MyTV IPTV:
 * version.json via the Contents API (raw Accept) → DownloadManager download
 * (Contents API first so CDN staleness never serves the old APK, GitHub raw as
 * fallback) → poll to completion → unknown-sources prompt → installer.
 */
public class Updater {

    public interface InfoCallback {
        void done(int remoteCode, String remoteName, String notes, boolean error);
    }

    private static final String VERSION_URL =
            "https://api.github.com/repos/ZenithStellar/halal-finder/contents/version.json";
    private static final String APK_API_URL =
            "https://api.github.com/repos/ZenithStellar/halal-finder/contents/HalalFinder.apk";
    private static final String APK_CDN_URL =
            "https://github.com/ZenithStellar/halal-finder/raw/main/HalalFinder.apk";
    private static final String APK_FILE_NAME = "HalalFinder-update.apk";

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(chain -> chain.proceed(chain.request().newBuilder()
                    .header("User-Agent", "HalalFinder/1.0 (Android)")
                    .build()))
            .build();

    public static int installedCode(android.app.Activity act) {
        try {
            return act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String installedName(android.app.Activity act) {
        try {
            return act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    /** Manual check: always answers, so the UI can say "up to date" too. */
    public static void checkInfo(android.app.Activity act, InfoCallback cb) {
        new Thread(() -> {
            try {
                Request req = new Request.Builder()
                        .url(VERSION_URL)
                        .header("Accept", "application/vnd.github.raw")
                        .build();
                try (Response resp = CLIENT.newCall(req).execute()) {
                    if (resp.code() != 200 || resp.body() == null) {
                        act.runOnUiThread(() -> cb.done(0, "", "", true));
                        return;
                    }
                    JSONObject v = new JSONObject(resp.body().string());
                    int code = v.optInt("versionCode", 0);
                    String name = v.optString("versionName", "");
                    String notes = v.optString("notes", "");
                    act.runOnUiThread(() -> cb.done(code, name, notes, false));
                }
            } catch (Exception e) {
                act.runOnUiThread(() -> cb.done(0, "", "", true));
            }
        }).start();
    }

    /** Startup check: show the update dialog once per unseen remote version. */
    public static void silentCheck(android.app.Activity act) {
        checkInfo(act, (code, name, notes, error) -> {
            if (error || code <= 0) return;
            if (code <= installedCode(act)) return;
            android.content.SharedPreferences prefs =
                    act.getSharedPreferences("updater", android.content.Context.MODE_PRIVATE);
            if (prefs.getInt("seen", -1) == code) return;
            showUpdateDialog(act, code, name, notes);
        });
    }

    public static void showUpdateDialog(android.app.Activity act, int code, String name, String notes) {
        try {
            new androidx.appcompat.app.AlertDialog.Builder(act)
                    .setTitle("Update available — " + name)
                    .setMessage(notes.isEmpty() ? "A newer version is available." : notes)
                    .setPositiveButton("Download and install", (d, w) -> download(act))
                    .setNegativeButton("Later", null)
                    .setOnDismissListener(d ->
                            act.getSharedPreferences("updater", android.content.Context.MODE_PRIVATE)
                                    .edit().putInt("seen", code).apply())
                    .show();
        } catch (Exception ignored) {
        }
    }

    // ---------- download + install (MyTV IPTV pattern) ----------

    public static void download(android.app.Activity act) {
        android.widget.Toast.makeText(act, "Downloading update…", android.widget.Toast.LENGTH_SHORT).show();
        android.app.DownloadManager dm =
                (android.app.DownloadManager) act.getSystemService(android.app.DownloadManager.class);
        // Contents API first: the raw CDN keeps serving the previous APK for a while
        // after a publish. DownloadManager supports per-request headers.
        android.app.DownloadManager.Request req =
                new android.app.DownloadManager.Request(android.net.Uri.parse(APK_API_URL));
        req.addRequestHeader("Accept", "application/vnd.github.raw");
        req.addRequestHeader("User-Agent", "HalalFinder-Update/" + installedCode(act));
        req.setTitle("Halal Finder update");
        req.setDescription("Downloading latest APK");
        req.setMimeType("application/vnd.android.package-archive");
        req.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        req.setDestinationInExternalFilesDir(act, null, APK_FILE_NAME);
        long id;
        try {
            id = dm.enqueue(req);
        } catch (Exception e) {
            // API unreachable (offline / rate limit) — fall back to the CDN copy.
            android.app.DownloadManager.Request fb =
                    new android.app.DownloadManager.Request(android.net.Uri.parse(APK_CDN_URL));
            fb.setTitle("Halal Finder update");
            fb.setDescription("Downloading latest APK");
            fb.setMimeType("application/vnd.android.package-archive");
            fb.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            fb.setDestinationInExternalFilesDir(act, null, APK_FILE_NAME);
            try {
                id = dm.enqueue(fb);
            } catch (Exception e2) {
                android.widget.Toast.makeText(act, "Could not start the download",
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        }
        pollDownload(act, dm, id);
    }

    private static void pollDownload(android.app.Activity act,
                                     android.app.DownloadManager dm, final long id) {
        new Thread(() -> {
            android.app.DownloadManager.Query q = new android.app.DownloadManager.Query();
            q.setFilterById(id);
            boolean done = false;
            for (int i = 0; i < 600 && !done; i++) {   // up to 10 min
                try { Thread.sleep(1000); } catch (InterruptedException ignored) { }
                try (android.database.Cursor c = dm.query(q)) {
                    if (c != null && c.moveToFirst()) {
                        int st = c.getInt(c.getColumnIndex(
                                android.app.DownloadManager.COLUMN_STATUS));
                        if (st == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                            final android.net.Uri uri = dm.getUriForDownloadedFile(id);
                            act.runOnUiThread(() -> promptInstall(act, uri));
                            done = true;
                        } else if (st == android.app.DownloadManager.STATUS_FAILED) {
                            act.runOnUiThread(() -> android.widget.Toast.makeText(act,
                                    "Download failed — please try again",
                                    android.widget.Toast.LENGTH_LONG).show());
                            done = true;
                        }
                    }
                } catch (Exception ignored) { }
            }
        }).start();
    }

    private static void promptInstall(android.app.Activity act, android.net.Uri uri) {
        if (uri == null) {
            android.widget.Toast.makeText(act, "Update file not found",
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && !act.getPackageManager().canRequestPackageInstalls()) {
            try {
                act.startActivity(new android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + act.getPackageName())));
            } catch (Exception ignored) { }
            android.widget.Toast.makeText(act,
                    "Allow \"Install unknown apps\", then check for updates again",
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            act.startActivity(intent);
        } catch (Exception e) {
            android.widget.Toast.makeText(act, "Couldn't open the installer",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}

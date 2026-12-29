package com.halalfinder.app;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONObject;

/**
 * In-app update check against version.json in the GitHub repo (same flow as MyTV IPTV).
 * Reads through the Contents API (raw Accept) so CDN staleness never hides a real update.
 */
public class Updater {

    public static final String REPO = "ZenithStellar/halal-finder";
    private static final String VERSION_URL =
            "https://api.github.com/repos/" + REPO + "/contents/version.json";
    private static final String APK_URL =
            "https://github.com/" + REPO + "/raw/main/HalalFinder.apk";

    public static void check(android.app.Activity activity) {
        new Thread(() -> {
            try {
                OkHttpClient client = new OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .build();
                Request req = new Request.Builder()
                        .url(VERSION_URL)
                        .header("Accept", "application/vnd.github.raw")
                        .header("User-Agent", "HalalFinder/1.0 (Android)")
                        .build();
                int remoteCode;
                String remoteName;
                String notes;
                try (Response resp = client.newCall(req).execute()) {
                    if (resp.code() != 200 || resp.body() == null) return;
                    JSONObject v = new JSONObject(resp.body().string());
                    remoteCode = v.optInt("versionCode", 0);
                    remoteName = v.optString("versionName", "");
                    notes = v.optString("notes", "");
                }
                if (remoteCode <= 0) return;

                int installed = activity.getPackageManager()
                        .getPackageInfo(activity.getPackageName(), 0).versionCode;

                if (remoteCode > installed) {
                    android.content.SharedPreferences prefs =
                            activity.getSharedPreferences("updater", android.content.Context.MODE_PRIVATE);
                    if (prefs.getInt("seen", -1) == remoteCode) return;
                    activity.runOnUiThread(() -> show(activity, remoteCode, remoteName, notes));
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    private static void show(android.app.Activity activity, int code, String name, String notes) {
        try {
            new androidx.appcompat.app.AlertDialog.Builder(activity)
                    .setTitle("Update available — " + name)
                    .setMessage(notes.isEmpty() ? "A newer version is available." : notes)
                    .setPositiveButton("Download", (d, w) -> {
                        try {
                            activity.startActivity(new android.content.Intent(
                                    android.content.Intent.ACTION_VIEW, android.net.Uri.parse(APK_URL)));
                        } catch (Exception ignored) {
                        }
                    })
                    .setNegativeButton("Later", null)
                    .setOnDismissListener(d ->
                            activity.getSharedPreferences("updater", android.content.Context.MODE_PRIVATE)
                                    .edit().putInt("seen", code).apply())
                    .show();
        } catch (Exception ignored) {
        }
    }
}

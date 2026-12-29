package com.halalfinder.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Recent scans, stored as a bounded JSON array in SharedPreferences. */
public class HistoryStore {

    public static class Entry {
        public String code;
        public String name;
        public String status;
        public long ts;
    }

    private static final String PREF = "history";
    private static final String KEY = "items";
    private static final int MAX = 30;

    public static synchronized void add(Context ctx, String code, String name, String status) {
        try {
            List<Entry> all = list(ctx);
            Entry e = new Entry();
            e.code = code;
            e.name = name == null || name.isEmpty() ? "Barcode " + code : name;
            e.status = status;
            e.ts = System.currentTimeMillis();
            // move an existing entry for the same barcode to the top
            List<Entry> out = new ArrayList<>();
            out.add(e);
            for (Entry old : all) {
                if (!old.code.equals(code) && out.size() < MAX) out.add(old);
            }
            JSONArray arr = new JSONArray();
            for (Entry item : out) {
                JSONObject o = new JSONObject();
                o.put("code", item.code);
                o.put("name", item.name);
                o.put("status", item.status);
                o.put("ts", item.ts);
                arr.put(o);
            }
            prefs(ctx).edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static synchronized List<Entry> list(Context ctx) {
        List<Entry> out = new ArrayList<>();
        try {
            String raw = prefs(ctx).getString(KEY, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.code = o.optString("code", "");
                e.name = o.optString("name", "");
                e.status = o.optString("status", "unknown");
                e.ts = o.optLong("ts", 0);
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
}

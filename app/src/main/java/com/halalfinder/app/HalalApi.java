package com.halalfinder.app;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Halal lookup client.
 * Primary source: halalopenfoodfacts.org (Open Food Facts fork with a computed halal_status).
 * Fallback: world.openfoodfacts.org v2 API, halal status derived from declared labels.
 */
public class HalalApi {

    public static class Result {
        public String code;
        public String name;
        public String brand;
        public String quantity;
        public String ingredients;
        public String status = "unknown"; // halal | haram | doubtful | unknown
        public List<String> findings = new ArrayList<>();
        public boolean certified;
        public boolean found;
    }

    public interface Callback {
        void done(Result result);
    }

    private static final String HOF_URL = "https://halalopenfoodfacts.org/proxy/v2/product/%s.json";
    private static final String OFF_URL = "https://world.openfoodfacts.org/api/v2/product/%s.json?fields=product_name,brands,quantity,ingredients_text,labels_tags,ingredients_analysis_tags";

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(chain -> chain.proceed(chain.request().newBuilder()
                    .header("User-Agent", "HalalFinder/1.0 (Android)")
                    .build()))
            .build();

    public static void check(String code, Callback cb) {
        new Thread(() -> cb.done(checkBlocking(code))).start();
    }

    public static Result checkBlocking(String code) {
        Result r = fromHof(code);
        if (!r.found) r = fromOff(code);
        r.code = code;
        return r;
    }

    private static String get(String url) throws Exception {
        Request req = new Request.Builder().url(url).build();
        try (Response resp = CLIENT.newCall(req).execute()) {
            if (resp.code() != 200 || resp.body() == null) return null;
            String body = resp.body().string();
            return body.isEmpty() ? null : body;
        }
    }

    private static Result fromHof(String code) {
        Result r = new Result();
        try {
            String body = get(String.format(HOF_URL, code));
            if (body == null) return r;
            JSONObject root = new JSONObject(body);
            JSONObject p = root.optJSONObject("product");
            if (p == null) return r;
            r.found = true;
            fillBasics(r, p);
            r.status = p.optString("halal_status", "unknown");
            JSONObject halal = p.optJSONObject("halal");
            if (halal != null) {
                r.certified = halal.optBoolean("verified_certification", false);
                JSONArray rs = halal.optJSONArray("reasons");
                if (rs != null) {
                    for (int i = 0; i < rs.length(); i++) {
                        JSONObject o = rs.getJSONObject(i);
                        String mapped = mapReason(o.optString("type", ""));
                        if (mapped != null && !r.findings.contains(mapped)) r.findings.add(mapped);
                    }
                }
                JSONArray sig = halal.optJSONArray("ingredient_signals");
                if (sig != null) {
                    for (int i = 0; i < sig.length(); i++) {
                        String s = cleanTag(sig.optString(i, ""));
                        if (!s.isEmpty() && !r.findings.contains(s)) r.findings.add(s);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return r;
    }

    private static Result fromOff(String code) {
        Result r = new Result();
        try {
            String body = get(String.format(OFF_URL, code));
            if (body == null) return r;
            JSONObject root = new JSONObject(body);
            if (root.optInt("status", 0) != 1) return r;
            JSONObject p = root.optJSONObject("product");
            if (p == null) return r;
            r.found = true;
            fillBasics(r, p);

            JSONArray labels = p.optJSONArray("labels_tags");
            List<String> tagList = new ArrayList<>();
            if (labels != null) {
                for (int i = 0; i < labels.length(); i++) tagList.add(labels.optString(i, ""));
            }
            boolean hasHalal = containsTag(tagList, "halal");
            boolean hasHaram = containsTag(tagList, "haram") || containsTag(tagList, "alcohol")
                    || containsTag(tagList, "pork");
            if (hasHaram) {
                r.status = "haram";
                r.findings.add("Non-halal ingredients or labels declared on record");
            } else if (hasHalal) {
                r.status = "halal";
                r.certified = true;
                r.findings.add("Halal label declared on this product");
            } else {
                r.status = "unknown";
            }
        } catch (Exception ignored) {
        }
        return r;
    }

    private static void fillBasics(Result r, JSONObject p) {
        r.name = p.optString("product_name", "").trim();
        r.brand = p.optString("brands", "").trim();
        r.quantity = p.optString("quantity", "").trim();
        r.ingredients = p.optString("ingredients_text", "").trim();
    }

    private static boolean containsTag(List<String> tags, String word) {
        for (String t : tags) {
            if (t != null && t.toLowerCase().contains(word)) return true;
        }
        return false;
    }

    /** Map a HOF reason type to a fixed English finding line. Returns null when nothing to say. */
    private static String mapReason(String type) {
        String t = type == null ? "" : type.toLowerCase();
        if (t.contains("ingredients-ok")) return "No alcohol or pork-derived ingredients in the ingredient list";
        if (t.contains("pork")) return "Pork-derived ingredient detected";
        if (t.contains("alcohol")) return "Alcohol detected in the ingredient list";
        if (t.contains("halal-label")) return "Halal label declared on this product";
        if (t.contains("exclusion")) return "Non-halal label declared on this product";
        if (t.contains("uncertain") || t.contains("doubtful") || t.contains("conflict"))
            return "Ingredient of uncertain or conflicting origin";
        return null;
    }

    private static String cleanTag(String tag) {
        if (tag == null) return "";
        String s = tag.trim();
        if (s.startsWith("en:")) s = s.substring(3);
        s = s.replace('-', ' ');
        if (s.isEmpty()) return "";
        return "Ingredient flagged: " + s;
    }

    /** English summary line for a status, used when the source summary is not English. */
    public static String summaryFor(Result r) {
        switch (r.status) {
            case "halal":
                return r.certified
                        ? "A halal certification is on record and no non-halal ingredients were flagged."
                        : "No alcohol or pork-derived ingredients were found in the ingredient list.";
            case "haram":
                return "The ingredient list contains non-halal ingredients.";
            case "doubtful":
                return "Some ingredients could not be verified. Check the packaging before consuming.";
            default:
                return "The database has no halal verdict for this product.";
        }
    }
}

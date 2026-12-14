package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Persistent registry for user-added remote catalog endpoints.
 * Stores metadata only; it never executes catalog-provided code.
 */
public final class RemoteCatalogStore {
    private static final String PREFS = "gezgin_remote_catalogs";
    private static final String KEY_SOURCES = "sources";

    public static final class Source {
        public final String id;
        public final String url;
        public final String name;
        public final String kind;
        public final boolean enabled;
        public final long lastChecked;

        private Source(String id, String url, String name, String kind,
                       boolean enabled, long lastChecked) {
            this.id = id;
            this.url = url;
            this.name = name;
            this.kind = kind;
            this.enabled = enabled;
            this.lastChecked = lastChecked;
        }
    }

    private final SharedPreferences prefs;

    public RemoteCatalogStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized List<Source> list() {
        JSONArray array;
        try {
            array = new JSONArray(prefs.getString(KEY_SOURCES, "[]"));
        } catch (JSONException ex) {
            return Collections.emptyList();
        }
        List<Source> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            result.add(read(item));
        }
        return Collections.unmodifiableList(result);
    }

    public synchronized Source add(String url, String name, String kind) throws JSONException {
        String normalized = normalizeUrl(url);
        JSONArray array = readArray();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && normalized.equalsIgnoreCase(item.optString("url"))) {
                throw new IllegalArgumentException("Bu kaynak zaten eklenmiş.");
            }
        }
        JSONObject item = new JSONObject();
        String id = UUID.randomUUID().toString();
        item.put("id", id);
        item.put("url", normalized);
        item.put("name", safe(name));
        item.put("kind", safe(kind));
        item.put("enabled", true);
        item.put("lastChecked", 0L);
        array.put(item);
        save(array);
        return read(item);
    }

    public synchronized boolean setEnabled(String id, boolean enabled) throws JSONException {
        JSONArray array = readArray();
        boolean changed = false;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                item.put("enabled", enabled);
                changed = true;
                break;
            }
        }
        if (changed) save(array);
        return changed;
    }

    public synchronized boolean updateCheck(String id, String name, String kind, long checkedAt)
            throws JSONException {
        JSONArray array = readArray();
        boolean changed = false;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                if (name != null && !name.trim().isEmpty()) item.put("name", name.trim());
                if (kind != null && !kind.trim().isEmpty()) item.put("kind", kind.trim());
                item.put("lastChecked", Math.max(0L, checkedAt));
                changed = true;
                break;
            }
        }
        if (changed) save(array);
        return changed;
    }

    public synchronized boolean remove(String id) {
        JSONArray old = readArray();
        JSONArray next = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            if (id.equals(item.optString("id"))) removed = true;
            else next.put(item);
        }
        if (removed) save(next);
        return removed;
    }

    private JSONArray readArray() {
        try {
            return new JSONArray(prefs.getString(KEY_SOURCES, "[]"));
        } catch (JSONException ex) {
            return new JSONArray();
        }
    }

    private void save(JSONArray array) {
        prefs.edit().putString(KEY_SOURCES, array.toString()).apply();
    }

    private static Source read(JSONObject item) {
        return new Source(item.optString("id"), item.optString("url"),
                item.optString("name"), item.optString("kind"),
                item.optBoolean("enabled", true), item.optLong("lastChecked", 0L));
    }

    private static String normalizeUrl(String value) {
        if (value == null) throw new IllegalArgumentException("Kaynak adresi boş.");
        String url = value.trim();
        if (!url.regionMatches(true, 0, "https://", 0, 8) || url.length() <= 8) {
            throw new IllegalArgumentException("Kaynak adresi HTTPS olmalıdır.");
        }
        return url;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}

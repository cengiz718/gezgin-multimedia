package me.aap.fermata.addon.catalog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reads Nuvio repository metadata only. JavaScript scraper files are never executed. */
public final class NuvioPluginCatalog {
    public static final class Plugin {
        public final String id, name, description, version, author, filename, logo;
        public final boolean enabled;
        public final List<String> types, formats, languages;
        private Plugin(JSONObject item) {
            id = clean(item.optString("id"));
            name = first(item.optString("name"), id);
            description = clean(item.optString("description"));
            version = clean(item.optString("version"));
            author = clean(item.optString("author"));
            filename = clean(item.optString("filename"));
            logo = safeHttps(item.optString("logo"));
            enabled = item.optBoolean("enabled", true);
            types = strings(item.optJSONArray("supportedTypes"));
            formats = strings(item.optJSONArray("formats"));
            languages = strings(item.optJSONArray("contentLanguage"));
        }
    }

    public static final class Repository {
        public final String name, version, description, author;
        public final List<Plugin> plugins;
        private Repository(JSONObject json, List<Plugin> plugins) {
            name = clean(json.optString("name"));
            version = clean(json.optString("version"));
            description = clean(json.optString("description"));
            author = clean(json.optString("author"));
            this.plugins = Collections.unmodifiableList(plugins);
        }
    }

    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private NuvioPluginCatalog() { }

    public static Repository load(String manifestUrl) throws IOException, JSONException {
        JSONObject json = new JSONObject(read(manifestUrl));
        JSONArray array = json.optJSONArray("scrapers");
        if (array == null) throw new IOException("Nuvio manifest içinde scrapers listesi bulunamadı.");
        List<Plugin> plugins = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            Plugin plugin = new Plugin(item);
            if (!plugin.id.isEmpty() && !plugin.name.isEmpty()) plugins.add(plugin);
        }
        return new Repository(json, plugins);
    }

    private static String read(String value) throws IOException {
        return RemoteCatalogHttp.getJson(value, MAX_BYTES, "Nuvio manifest");
    }

    private static List<String> strings(JSONArray array) {
        if (array == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String value = clean(array.optString(i));
            if (!value.isEmpty()) result.add(value);
        }
        return Collections.unmodifiableList(result);
    }

    private static String safeHttps(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null ? value : "";
        } catch (RuntimeException ex) { return ""; }
    }
    private static String clean(String value) { return value == null ? "" : value.trim(); }
    private static String first(String a, String b) { return a.isEmpty() ? b : a; }
}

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

/** Reads CloudStream repository metadata only; it never loads or executes .cs3 bytecode. */
public final class CloudStreamPluginCatalog {
    public static final class Plugin {
        public final String name;
        public final String internalName;
        public final String description;
        public final String url;
        public final String language;
        public final String version;
        public final String status;
        public final List<String> tvTypes;
        public final List<String> authors;

        private Plugin(JSONObject json) {
            name = json.optString("name", json.optString("internalName", "Bilinmeyen eklenti"));
            internalName = json.optString("internalName", "");
            description = json.optString("description", "");
            url = json.optString("url", "");
            language = json.optString("language", "");
            version = json.optString("version", "");
            status = json.optString("status", "");
            tvTypes = strings(json.optJSONArray("tvTypes"));
            authors = strings(json.optJSONArray("authors"));
        }
    }

    private static final int TIMEOUT = 12000;
    private static final int LIMIT = 3 * 1024 * 1024;

    private CloudStreamPluginCatalog() { }

    public static List<Plugin> load(String repositoryUrl) throws IOException, JSONException {
        JSONObject manifest = new JSONObject(read(repositoryUrl));
        if (manifest.optInt("manifestVersion", 0) != 1) {
            throw new IOException("Bu kaynak CloudStream manifest biçiminde değil.");
        }
        JSONArray lists = manifest.optJSONArray("pluginLists");
        if (lists == null || lists.length() == 0) {
            throw new IOException("Depoda pluginLists adresi bulunamadı.");
        }

        List<Plugin> plugins = new ArrayList<>();
        for (int i = 0; i < lists.length(); i++) {
            String listUrl = lists.optString(i, "").trim();
            if (listUrl.isEmpty()) continue;
            JSONArray array = new JSONArray(read(listUrl));
            for (int j = 0; j < array.length(); j++) {
                JSONObject item = array.optJSONObject(j);
                if (item == null) continue;
                Plugin plugin = new Plugin(item);
                if (!plugin.name.trim().isEmpty()) plugins.add(plugin);
            }
        }
        return Collections.unmodifiableList(plugins);
    }

    private static String read(String value) throws IOException {
        URL url;
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null) throw new IOException("Yalnızca güvenli HTTPS adresleri desteklenir.");
            url = uri.toURL();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Kaynak adresi geçersiz.", ex);
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "GezginMultimedia/1.0");
        try {
            int code = connection.getResponseCode();
            if (code >= 300 && code < 400) throw new IOException("Kaynak yönlendirme yaptı; güvenlik için izlenmedi.");
            if (code < 200 || code >= 300) throw new IOException("Kaynak HTTP " + code + " yanıtı verdi.");
            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0, n;
                while ((n = in.read(buffer)) != -1) {
                    total += n;
                    if (total > LIMIT) throw new IOException("Katalog listesi 3 MB sınırını aşıyor.");
                    out.write(buffer, 0, n);
                }
                return out.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static List<String> strings(JSONArray array) {
        if (array == null) return Collections.emptyList();
        List<String> values = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "").trim();
            if (!value.isEmpty()) values.add(value);
        }
        return Collections.unmodifiableList(values);
    }
}

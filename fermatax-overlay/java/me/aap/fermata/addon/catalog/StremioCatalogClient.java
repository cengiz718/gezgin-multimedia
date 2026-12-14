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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Minimal Stremio catalog client. It reads metadata and direct stream URLs only; it never executes add-on code. */
public final class StremioCatalogClient {
    public static final class Catalog {
        public final String type, id, name;
        private Catalog(JSONObject json) {
            type = clean(json.optString("type"));
            id = clean(json.optString("id"));
            name = first(json.optString("name"), id);
        }
    }

    public static final class Meta {
        public final String type, id, name, poster, description;
        private Meta(JSONObject json, String fallbackType) {
            type = first(json.optString("type"), fallbackType);
            id = clean(json.optString("id"));
            name = first(json.optString("name"), id);
            poster = clean(json.optString("poster"));
            description = clean(json.optString("description"));
        }
    }

    public static final class Stream {
        public final String name, title, url, description;
        private Stream(JSONObject json) {
            name = clean(json.optString("name"));
            title = clean(json.optString("title"));
            url = clean(json.optString("url"));
            description = clean(json.optString("description"));
        }
        public String displayName() {
            return first(name, title, url);
        }
    }

    private static final int TIMEOUT_MS = 12000;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    private StremioCatalogClient() { }

    public static List<Catalog> catalogs(String manifestUrl) throws IOException, JSONException {
        JSONObject manifest = new JSONObject(read(manifestUrl));
        JSONArray values = manifest.optJSONArray("catalogs");
        if (values == null) throw new IOException("Manifest içinde catalogs alanı bulunamadı.");
        List<Catalog> result = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.optJSONObject(i);
            if (item == null) continue;
            Catalog catalog = new Catalog(item);
            if (!catalog.type.isEmpty() && !catalog.id.isEmpty()) result.add(catalog);
        }
        return Collections.unmodifiableList(result);
    }

    public static List<Meta> metas(String manifestUrl, Catalog catalog) throws IOException, JSONException {
        String endpoint = endpoint(manifestUrl, "catalog", catalog.type, catalog.id);
        JSONObject response = new JSONObject(read(endpoint));
        JSONArray values = response.optJSONArray("metas");
        if (values == null) throw new IOException("Katalog yanıtında metas listesi bulunamadı.");
        List<Meta> result = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.optJSONObject(i);
            if (item == null) continue;
            Meta meta = new Meta(item, catalog.type);
            if (!meta.id.isEmpty()) result.add(meta);
        }
        return Collections.unmodifiableList(result);
    }

    public static List<Stream> streams(String manifestUrl, Meta meta) throws IOException, JSONException {
        String endpoint = endpoint(manifestUrl, "stream", meta.type, meta.id);
        JSONObject response = new JSONObject(read(endpoint));
        JSONArray values = response.optJSONArray("streams");
        if (values == null) throw new IOException("İçerik için streams listesi bulunamadı.");
        List<Stream> result = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.optJSONObject(i);
            if (item == null) continue;
            Stream stream = new Stream(item);
            if (isHttpUrl(stream.url)) result.add(stream);
        }
        return Collections.unmodifiableList(result);
    }

    private static String endpoint(String manifestUrl, String resource, String type, String id)
            throws IOException {
        try {
            URI base = URI.create(manifestUrl);
            if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null
                    || base.getUserInfo() != null) throw new IOException("Manifest HTTPS olmalıdır.");
            String path = base.getPath();
            if (path == null || path.isEmpty()) path = "/";
            if (path.endsWith("/manifest.json")) path = path.substring(0, path.length() - "manifest.json".length());
            else if (!path.endsWith("/")) path += "/";
            String url = new URI("https", null, base.getHost(), base.getPort(),
                    path + resource + "/" + encode(type) + "/" + encode(id) + ".json",
                    null, null).toASCIIString();
            return url;
        } catch (IllegalArgumentException | java.net.URISyntaxException ex) {
            throw new IOException("Katalog adresi geçersiz.", ex);
        }
    }

    private static String encode(String value) throws IOException {
        try { return URLEncoder.encode(value, "UTF-8").replace("+", "%20"); }
        catch (Exception ex) { throw new IOException("Adres kodlanamadı.", ex); }
    }

    private static String read(String value) throws IOException {
        URL url;
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null) throw new IOException("Yalnızca HTTPS katalog adresleri desteklenir.");
            url = uri.toURL();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Katalog adresi geçersiz.", ex);
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "GezginMultimedia/1.0");
        try {
            int status = connection.getResponseCode();
            if (status >= 300 && status < 400) throw new IOException("Katalog yönlendirme yaptı; güvenlik için izlenmedi.");
            if (status < 200 || status >= 300) throw new IOException("Katalog HTTP " + status + " yanıtı verdi.");
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0, count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("Katalog yanıtı 3 MB sınırını aşıyor.");
                    output.write(buffer, 0, count);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static boolean isHttpUrl(String value) {
        try {
            URI uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (RuntimeException ex) { return false; }
    }

    private static String clean(String value) { return value == null ? "" : value.trim(); }
    private static String first(String... values) {
        for (String value : values) if (value != null && !value.trim().isEmpty()) return value.trim();
        return "";
    }
}
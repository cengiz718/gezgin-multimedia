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
import java.util.HashSet;
import java.util.Set;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Safely inspects remote JSON catalog manifests before a source is offered to the UI.
 *
 * This class deliberately does not execute remote code and does not treat arbitrary JSON
 * as an installable Fermata add-on. Call inspect() from a worker thread, never the UI thread.
 */
public final class RemoteCatalogInspector {
    public enum Kind {
        STREMIO_COMPATIBLE_MANIFEST,
        CLOUDSTREAM_PLUGIN_REPOSITORY,
        NUVIO_PLUGIN_REPOSITORY,
        BADGE_CATALOG,
        GENERIC_JSON_CATALOG,
        UNKNOWN
    }

    public static final class Result {
        public final String sourceUrl;
        public final Kind kind;
        public final String name;
        public final String description;
        public final String version;
        public final List<String> resources;
        public final List<String> types;
        public final List<String> pluginLists;
        public final List<String> topLevelKeys;

        private Result(String sourceUrl, Kind kind, String name, String description,
                       String version, List<String> resources, List<String> types,
                       List<String> pluginLists, List<String> topLevelKeys) {
            this.sourceUrl = sourceUrl;
            this.kind = kind;
            this.name = name;
            this.description = description;
            this.version = version;
            this.resources = Collections.unmodifiableList(resources);
            this.types = Collections.unmodifiableList(types);
            this.pluginLists = Collections.unmodifiableList(pluginLists);
            this.topLevelKeys = Collections.unmodifiableList(topLevelKeys);
        }
    }

    private static final int CONNECT_TIMEOUT_MS = (int) TimeUnit.SECONDS.toMillis(8);
    private static final int READ_TIMEOUT_MS = (int) TimeUnit.SECONDS.toMillis(12);
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    private RemoteCatalogInspector() { }

    /** Fetches and classifies an HTTPS JSON endpoint. Execute on a background thread. */
    public static Result inspect(String sourceUrl) throws IOException, JSONException {
        URL url = validateUrl(sourceUrl);
        HttpURLConnection connection = openFollowingHttpsRedirects(url);

        try {
            String contentType = connection.getContentType();
            if (contentType != null && !(contentType.toLowerCase(Locale.ROOT).contains("json")
                    || contentType.toLowerCase(Locale.ROOT).startsWith("text/plain")
                    || contentType.toLowerCase(Locale.ROOT).startsWith("application/octet-stream"))) {
                throw new IOException("Kaynak JSON olmayan içerik türü döndürdü: " + contentType);
            }

            byte[] bytes;
            try (InputStream input = connection.getInputStream()) {
                bytes = readBounded(input, MAX_RESPONSE_BYTES);
            }
            String body = new String(bytes, StandardCharsets.UTF_8).trim();
            if (body.isEmpty()) throw new IOException("Kaynak boş yanıt döndürdü.");

            JSONObject json;
            try {
                json = new JSONObject(body);
            } catch (JSONException objectError) {
                throw new JSONException("Kaynak geçerli bir JSON nesnesi değil: " + objectError.getMessage());
            }

            List<String> keys = new ArrayList<>();
            JSONArray names = json.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) keys.add(names.optString(i));
            }

            List<String> resources = strings(json.optJSONArray("resources"));
            List<String> types = strings(json.optJSONArray("types"));
            List<String> pluginLists = strings(json.optJSONArray("pluginLists"));
            boolean stremio = json.has("id") && json.has("version")
                    && (json.has("catalogs") || (!resources.isEmpty() && !types.isEmpty()));
            boolean cloudStream = json.optInt("manifestVersion", 0) == 1 && !pluginLists.isEmpty();
            boolean nuvio = json.optJSONArray("scrapers") != null;
            boolean badges = json.has("badges") || json.has("badge") || json.has("badgeSets")
                    || (json.optJSONArray("filters") != null && json.optJSONArray("groups") != null);

            Kind kind = stremio ? Kind.STREMIO_COMPATIBLE_MANIFEST
                    : nuvio ? Kind.NUVIO_PLUGIN_REPOSITORY
                    : cloudStream ? Kind.CLOUDSTREAM_PLUGIN_REPOSITORY
                    : badges ? Kind.BADGE_CATALOG
                    : keys.isEmpty() ? Kind.UNKNOWN : Kind.GENERIC_JSON_CATALOG;

            return new Result(sourceUrl, kind,
                    json.optString("name", json.optString("id", "")),
                    json.optString("description", ""),
                    json.optString("version", ""),
                    resources, types, pluginLists, keys);
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Follows a small number of HTTPS redirects. Every redirect target is revalidated,
     * so a source cannot downgrade the request to clear-text HTTP.
     */
    private static HttpURLConnection openFollowingHttpsRedirects(URL initial) throws IOException {
        URL current = initial;
        Set<String> visited = new HashSet<>();
        for (int redirects = 0; redirects <= 5; redirects++) {
            if (!visited.add(current.toExternalForm())) {
                throw new IOException("Kaynak yönlendirme döngüsü oluşturdu.");
            }
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "GezginMultimedia/1.0");

            int status = connection.getResponseCode();
            if (status >= 200 && status < 300) return connection;

            if (status == 301 || status == 302 || status == 303
                    || status == 307 || status == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.trim().isEmpty()) {
                    throw new IOException("Kaynak yönlendirme adresi göndermedi.");
                }
                if (redirects == 5) {
                    throw new IOException("Kaynak çok fazla yönlendirme yaptı.");
                }
                try {
                    URL next = current.toURI().resolve(location.trim()).toURL();
                    current = validateUrl(next.toExternalForm());
                } catch (java.net.URISyntaxException | IllegalArgumentException ex) {
                    throw new IOException("Kaynak yönlendirme adresi geçersiz.", ex);
                }
                continue;
            }

            connection.disconnect();
            throw new IOException("Kaynak HTTP " + status + " yanıtı verdi.");
        }
        throw new IOException("Kaynak yönlendirme tamamlanamadı.");
    }

    private static URL validateUrl(String value) throws IOException {
        if (value == null || value.trim().isEmpty()) throw new IOException("Kaynak adresi boş.");
        try {
            URI uri = URI.create(value.trim());
            String scheme = uri.getScheme();
            if (scheme == null || !"https".equalsIgnoreCase(scheme)) {
                throw new IOException("Kaynak adresi HTTPS olmalıdır.");
            }
            if (uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IOException("Kaynak adresi geçersiz.");
            }
            return uri.toURL();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Kaynak adresi geçersiz.", ex);
        }
    }

    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit) throw new IOException("Kaynak yanıtı 2 MB sınırını aşıyor.");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static List<String> strings(JSONArray array) {
        if (array == null) return Collections.emptyList();
        List<String> values = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            Object value = array.opt(i);
            if (value instanceof String && !((String) value).trim().isEmpty()) {
                values.add(((String) value).trim());
            } else if (value instanceof JSONObject) {
                String name = ((JSONObject) value).optString("name", "");
                if (!name.isEmpty()) values.add(name);
            }
        }
        return values;
    }
}

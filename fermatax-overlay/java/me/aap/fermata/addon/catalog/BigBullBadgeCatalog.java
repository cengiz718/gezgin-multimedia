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
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Reads BigBull's Nuvio badge filters and matches release labels; no remote code is executed. */
public final class BigBullBadgeCatalog {
    public static final class Badge {
        public final String id, name, groupId, imageUrl;
        private final Pattern pattern;
        private Badge(JSONObject json) {
            id = clean(json.optString("id"));
            name = clean(json.optString("name"));
            groupId = clean(json.optString("groupId"));
            imageUrl = safeHttps(json.optString("imageURL"));
            Pattern compiled = null;
            try {
                if (json.optBoolean("isEnabled", true)) {
                    String regex = json.optString("pattern");
                    if (!regex.isEmpty() && regex.length() <= 512) compiled = Pattern.compile(regex);
                }
            } catch (PatternSyntaxException ignored) { }
            pattern = compiled;
        }
        public boolean matches(String text) {
            return pattern != null && text != null && pattern.matcher(text).find();
        }
    }

    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private BigBullBadgeCatalog() { }

    public static List<Badge> load(String url) throws IOException, JSONException {
        JSONObject json = new JSONObject(read(url));
        JSONArray filters = json.optJSONArray("filters");
        if (filters == null) throw new IOException("Rozet JSON içinde filters listesi bulunamadı.");
        List<Badge> result = new ArrayList<>();
        for (int i = 0; i < filters.length(); i++) {
            JSONObject item = filters.optJSONObject(i);
            if (item == null || !"filter".equalsIgnoreCase(item.optString("type", "filter"))) continue;
            Badge badge = new Badge(item);
            if (!badge.name.isEmpty() && badge.pattern != null) result.add(badge);
        }
        return Collections.unmodifiableList(result);
    }

    public static List<Badge> match(List<Badge> badges, String text) {
        List<Badge> result = new ArrayList<>();
        if (badges != null) for (Badge badge : badges) if (badge.matches(text)) result.add(badge);
        return result;
    }

    private static String read(String value) throws IOException {
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null) throw new IOException("Rozet kaynağı HTTPS olmalıdır.");
            HttpURLConnection connection = (HttpURLConnection) new URL(value).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) throw new IOException("Rozet kaynağı yönlendirme yaptı; güvenlik için izlenmedi.");
                if (status < 200 || status >= 300) throw new IOException("Rozet kaynağı HTTP " + status + " yanıtı verdi.");
                try (InputStream in = connection.getInputStream();
                     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int total = 0, count;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > MAX_BYTES) throw new IOException("Rozet JSON 3 MB sınırını aşıyor.");
                        out.write(buffer, 0, count);
                    }
                    return new String(out.toByteArray(), StandardCharsets.UTF_8);
                }
            } finally {
                connection.disconnect();
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Rozet kaynağı adresi geçersiz.", ex);
        }
    }

    private static String safeHttps(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null ? value : "";
        } catch (RuntimeException ex) { return ""; }
    }
    private static String clean(String value) { return value == null ? "" : value.trim(); }
}

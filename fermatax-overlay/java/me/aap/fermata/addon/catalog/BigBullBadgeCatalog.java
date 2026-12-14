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
        return RemoteCatalogHttp.getJson(value, MAX_BYTES, "Rozet kataloğu");
    }

    private static String safeHttps(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null ? value : "";
        } catch (RuntimeException ex) { return ""; }
    }
    private static String clean(String value) { return value == null ? "" : value.trim(); }
}

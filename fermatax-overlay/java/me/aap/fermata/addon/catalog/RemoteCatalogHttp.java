package me.aap.fermata.addon.catalog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/** Shared bounded HTTPS JSON transport for remote catalog adapters. */
final class RemoteCatalogHttp {
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 12000;
    private static final int MAX_REDIRECTS = 5;

    private RemoteCatalogHttp() { }

    static String getJson(String address, int maxBytes, String sourceName) throws IOException {
        URL current = validate(address);
        Set<String> visited = new HashSet<>();
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            if (!visited.add(current.toExternalForm())) {
                throw new IOException(sourceName + " yönlendirme döngüsü oluşturdu.");
            }
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "GezginMultimedia/1.0");
            try {
                int status = connection.getResponseCode();
                if (status >= 200 && status < 300) {
                    try (InputStream input = connection.getInputStream();
                         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                        byte[] buffer = new byte[8192];
                        int total = 0;
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            total += count;
                            if (total > maxBytes) {
                                throw new IOException(sourceName + " yanıtı " + (maxBytes / 1024 / 1024)
                                        + " MB sınırını aşıyor.");
                            }
                            output.write(buffer, 0, count);
                        }
                        String body = new String(output.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).trim();
                        if (body.isEmpty()) throw new IOException(sourceName + " boş yanıt döndürdü.");
                        return body;
                    }
                }
                if (status == 301 || status == 302 || status == 303
                        || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException(sourceName + " yönlendirme adresi göndermedi.");
                    }
                    if (redirects == MAX_REDIRECTS) {
                        throw new IOException(sourceName + " çok fazla yönlendirme yaptı.");
                    }
                    try {
                        current = validate(new URL(current, location.trim()).toExternalForm());
                    } catch (IllegalArgumentException ex) {
                        throw new IOException(sourceName + " yönlendirme adresi geçersiz.", ex);
                    }
                    continue;
                }
                throw new IOException(sourceName + " HTTP " + status + " yanıtı verdi.");
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException(sourceName + " yönlendirme tamamlanamadı.");
    }

    private static URL validate(String address) throws IOException {
        if (address == null || address.trim().isEmpty()) {
            throw new IOException("Kaynak adresi boş.");
        }
        try {
            URI uri = URI.create(address.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IOException("Yalnızca geçerli HTTPS kaynakları desteklenir.");
            }
            return uri.toURL();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Kaynak adresi geçersiz.", ex);
        }
    }
}

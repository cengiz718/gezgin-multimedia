package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONException;

import java.io.IOException;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import me.aap.fermata.R;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.vfs.m3u.M3uFile;
import me.aap.utils.resource.Rid;

/** UI for adding and managing user-supplied remote JSON catalog endpoints. */
public final class RemoteCatalogDialog {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RemoteCatalogDialog() { }

    public static void show(Context context, MainActivityDelegate activity) {
        new AlertDialog.Builder(context)
                .setTitle("Programa Ekle")
                .setItems(new CharSequence[]{"Yeni kaynak ekle", "Hazır depoları ekle", "Kayıtlı kaynakları yönet"},
                        (dialog, which) -> {
                            if (which == 0) addDialog(context);
                            else if (which == 1) showPresets(context, activity);
                            else showSources(context, activity);
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }


    private static final String[][] PRESETS = {
            {"MRC Türkçe", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json"},
            {"TurkSpor", "https://raw.githubusercontent.com/Wiojelt/TurkSpor/main/repo.json"},
            {"TurkSinema", "https://raw.githubusercontent.com/Wiojelt/TurkSinema/main/repo.json"},
            {"WioSinema", "https://raw.githubusercontent.com/Wiojelt/WioSinema/builds/repo.json"},
            {"WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"},
            {"WioLand / MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"},
            {"BigBull · Canlı TV Kataloğu", "https://katalog.bigbullapp.com/live/manifest.json"},
            {"BigBull · Nuvio Eklenti Deposu", "https://repo.bigbullapp.com/nuvio/manifest.json"},
            {"BigBull · Yayın Rozetleri", "https://bigbullapp.github.io/badges/bigbull-badges.json"}
    };

    private static void showPresets(Context context, MainActivityDelegate activity) {
        CharSequence[] labels = new CharSequence[PRESETS.length + 1];
        labels[0] = "Tümünü ekle (" + PRESETS.length + " depo)";
        for (int i = 0; i < PRESETS.length; i++) labels[i + 1] = PRESETS[i][0];
        new AlertDialog.Builder(context).setTitle("Hazır depolar ve kataloglar")
                .setMessage("CloudStream depolarında yalnızca eklenti bilgileri okunur; .cs3 kodu çalıştırılmaz. Stremio uyumlu BigBull canlı TV kataloğu içerik ve doğrudan yayın bağlantısı sunabilir. Nuvio eklenti deposu ve rozet JSON'u bu sürümde metadata kaynağı olarak kaydedilir.")
                .setItems(labels, (dialog, which) -> {
                    if (which == 0) {
                        addAllPresets(context, activity);
                    } else {
                        int index = which - 1;
                        Toast.makeText(context, PRESETS[index][0] + " kontrol ediliyor…", Toast.LENGTH_SHORT).show();
                        EXECUTOR.execute(() -> inspectAndSave(context, PRESETS[index][1]));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private static void addAllPresets(Context context, MainActivityDelegate activity) {
        Toast.makeText(context, PRESETS.length + " kaynak sırayla kontrol ediliyor…", Toast.LENGTH_LONG).show();
        EXECUTOR.execute(() -> {
            int added = 0;
            int duplicates = 0;
            int failed = 0;
            String firstError = "";
            for (String[] preset : PRESETS) {
                try {
                    RemoteCatalogInspector.Result result = RemoteCatalogInspector.inspect(preset[1]);
                    String name = result.name == null || result.name.trim().isEmpty()
                            ? preset[0] : result.name.trim();
                    RemoteCatalogStore.Source source = new RemoteCatalogStore(context)
                            .add(preset[1], name, result.kind.name());
                    new RemoteCatalogStore(context).updateCheck(source.id, name,
                            result.kind.name(), System.currentTimeMillis());
                    added++;
                } catch (IllegalArgumentException ex) {
                    if (ex.getMessage() != null && ex.getMessage().contains("zaten eklenmiş")) {
                        duplicates++;
                    } else {
                        failed++;
                        if (firstError.isEmpty()) firstError = preset[0] + ": " + ex.getMessage();
                    }
                } catch (IOException | JSONException ex) {
                    failed++;
                    if (firstError.isEmpty()) firstError = preset[0] + ": " + ex.getMessage();
                }
            }
            final int addedCount = added;
            final int duplicateCount = duplicates;
            final int failedCount = failed;
            final String error = firstError;
            MAIN.post(() -> new AlertDialog.Builder(context)
                    .setTitle("Hazır depolar tamamlandı")
                    .setMessage("Eklenen: " + addedCount
                            + "\nZaten kayıtlı: " + duplicateCount
                            + "\nBaşarısız: " + failedCount
                            + (error.isEmpty() ? "" : "\n\nİlk hata: " + error))
                    .setPositiveButton("Kayıtlı kaynakları aç", (dialog, which) -> showSources(context, activity))
                    .setNegativeButton("Kapat", null)
                    .show());
        });
    }

    private static void addDialog(Context context) {
        final EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://...");
        new AlertDialog.Builder(context)
                .setTitle("Uzak katalog ekle")
                .setMessage("Nuvio / Stremio uyumlu manifest veya JSON katalog adresini girin.")
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Kontrol et ve ekle", (dialog, which) -> {
                    String url = input.getText().toString().trim();
                    if (url.isEmpty()) {
                        Toast.makeText(context, "Kaynak adresi girilmedi.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Toast.makeText(context, "Kaynak kontrol ediliyor…", Toast.LENGTH_SHORT).show();
                    // Keep the Activity context for dialogs; the store itself uses application context.
                    EXECUTOR.execute(() -> inspectAndSave(context, url));
                })
                .show();
    }

    private static void showSources(Context context, MainActivityDelegate activity) {
        List<RemoteCatalogStore.Source> sources = new RemoteCatalogStore(context).list();
        if (sources.isEmpty()) {
            new AlertDialog.Builder(context).setTitle("Kayıtlı kaynaklar")
                    .setMessage("Henüz uzak katalog eklenmedi.")
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        CharSequence[] labels = new CharSequence[sources.size()];
        for (int i = 0; i < sources.size(); i++) {
            RemoteCatalogStore.Source source = sources.get(i);
            labels[i] = (source.enabled ? "● " : "○ ") + source.name + "\n"
                    + source.kind + " · " + source.url;
        }
        new AlertDialog.Builder(context).setTitle("Kayıtlı kaynaklar")
                .setItems(labels, (dialog, which) -> showSourceActions(context, activity, sources.get(which)))
                .setNegativeButton(android.R.string.ok, null)
                .show();
    }

    private static void showSourceActions(Context context, MainActivityDelegate activity,
                                          RemoteCatalogStore.Source source) {
        boolean cloudStream = RemoteCatalogInspector.Kind.CLOUDSTREAM_PLUGIN_REPOSITORY.name().equals(source.kind);
        boolean nuvio = isNuvioSource(source);
        boolean badges = isBadgeSource(source);
        boolean stremio = RemoteCatalogInspector.Kind.STREMIO_COMPATIBLE_MANIFEST.name().equals(source.kind);
        boolean browsable = stremio || cloudStream || nuvio || badges;
        CharSequence[] actions = stremio
                ? new CharSequence[]{"Kataloğu görüntüle", source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"}
                : cloudStream
                ? new CharSequence[]{"Eklentileri görüntüle", source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"}
                : nuvio
                ? new CharSequence[]{"Nuvio eklentilerini görüntüle", "Nuvio'da aç / kur", source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"}
                : badges
                ? new CharSequence[]{"Rozetleri önizle", source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"}
                : new CharSequence[]{source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"};
        new AlertDialog.Builder(context).setTitle(source.name)
                .setMessage(source.url + "\nTür: " + source.kind)
                .setItems(actions, (dialog, which) -> {
                    if (stremio && which == 0) {
                        loadStremioCatalogs(context, activity, source);
                        return;
                    }
                    if (cloudStream && which == 0) {
                        loadPlugins(context, source);
                        return;
                    }
                    if (nuvio && which == 0) {
                        loadNuvioPlugins(context, source);
                        return;
                    }
                    if (nuvio && which == 1) {
                        openNuvioManifest(context, source.url);
                        return;
                    }
                    if (badges && which == 0) {
                        loadBadgePreview(context, source);
                        return;
                    }
                    int action = browsable ? which - (nuvio ? 2 : 1) : which;
                    if (action == 0) {
                        try {
                            new RemoteCatalogStore(context).setEnabled(source.id, !source.enabled);
                            showSources(context, activity);
                        } catch (JSONException ex) {
                            showError(context, "Kaynak durumu kaydedilemedi.");
                        }
                    } else {
                        new AlertDialog.Builder(context).setTitle("Kaynağı sil?")
                                .setMessage(source.name + " kayıt listesinden çıkarılacak.")
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton("Sil", (confirm, selected) -> {
                                    new RemoteCatalogStore(context).remove(source.id);
                                    showSources(context, activity);
                                }).show();
                    }
                })
                .setNegativeButton("Geri", (dialog, which) -> showSources(context, activity))
                .show();
    }

    private static void loadStremioCatalogs(Context context, MainActivityDelegate activity,
                                            RemoteCatalogStore.Source source) {
        Toast.makeText(context, "Kataloglar yükleniyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                List<StremioCatalogClient.Catalog> catalogs = StremioCatalogClient.catalogs(source.url);
                MAIN.post(() -> showStremioCatalogs(context, activity, source, catalogs));
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "Kataloglar okunamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static void showStremioCatalogs(Context context, MainActivityDelegate activity,
                                            RemoteCatalogStore.Source source,
                                            List<StremioCatalogClient.Catalog> catalogs) {
        if (catalogs.isEmpty()) {
            showError(context, "Manifest içinde görüntülenebilir katalog bulunamadı.");
            return;
        }
        CharSequence[] labels = new CharSequence[catalogs.size()];
        for (int i = 0; i < catalogs.size(); i++) {
            StremioCatalogClient.Catalog item = catalogs.get(i);
            labels[i] = item.name + " · " + item.type;
        }
        new AlertDialog.Builder(context).setTitle(source.name + " · Kataloglar")
                .setItems(labels, (dialog, which) -> loadStremioMetas(context, activity, source,
                        catalogs.get(which)))
                .setNegativeButton("Geri", (dialog, which) -> showSources(context, activity))
                .show();
    }

    private static void loadStremioMetas(Context context, MainActivityDelegate activity,
                                          RemoteCatalogStore.Source source,
                                          StremioCatalogClient.Catalog catalog) {
        Toast.makeText(context, "İçerikler yükleniyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                List<StremioCatalogClient.Meta> metas = StremioCatalogClient.metas(source.url, catalog);
                MAIN.post(() -> showStremioMetas(context, activity, source, catalog, metas));
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "İçerikler okunamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static void showStremioMetas(Context context, MainActivityDelegate activity,
                                         RemoteCatalogStore.Source source,
                                         StremioCatalogClient.Catalog catalog,
                                         List<StremioCatalogClient.Meta> metas) {
        if (metas.isEmpty()) {
            showError(context, "Bu katalogda içerik bulunamadı.");
            return;
        }
        CharSequence[] labels = new CharSequence[metas.size()];
        for (int i = 0; i < metas.size(); i++) {
            StremioCatalogClient.Meta item = metas.get(i);
            labels[i] = item.name + (item.description.isEmpty() ? "" : "\\n" + item.description);
        }
        new AlertDialog.Builder(context).setTitle(catalog.name + " · " + metas.size() + " içerik")
                .setItems(labels, (dialog, which) -> loadStremioStreams(context, activity, source,
                        metas.get(which)))
                .setNeutralButton("Tüm yayınları M3U ekle", (dialog, which) ->
                        loadAllStremioStreams(context, activity, source, catalog, metas))
                .setNegativeButton("Kapat", null).show();
    }

    private static void loadStremioStreams(Context context, MainActivityDelegate activity,
                                           RemoteCatalogStore.Source source,
                                           StremioCatalogClient.Meta meta) {
        Toast.makeText(context, "Yayın bağlantıları aranıyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                List<StremioCatalogClient.Stream> streams = StremioCatalogClient.streams(source.url, meta);
                List<BigBullBadgeCatalog.Badge> badges = activeBadges(context);
                MAIN.post(() -> showStremioStreams(context, activity, meta, streams, badges));
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "Yayınlar alınamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static void showStremioStreams(Context context, MainActivityDelegate activity,
                                           StremioCatalogClient.Meta meta,
                                           List<StremioCatalogClient.Stream> streams,
                                           List<BigBullBadgeCatalog.Badge> badges) {
        if (streams.isEmpty()) {
            showError(context, "Bu içerik için doğrudan HTTP(S) yayın bulunamadı. Torrent ve harici bağlantılar oynatıcıya aktarılmaz.");
            return;
        }
        CharSequence[] labels = new CharSequence[streams.size()];
        for (int i = 0; i < streams.size(); i++) {
            StremioCatalogClient.Stream stream = streams.get(i);
            String label = stream.displayName();
            if (!stream.description.isEmpty()) label += " · " + stream.description;
            labels[i] = styledStreamLabel(label, badges);
        }
        new AlertDialog.Builder(context).setTitle(meta.name + " · Yayın seç")
                .setItems(labels, (dialog, which) -> addStreamToLibrary(context, activity, meta,
                        streams.get(which), badges))
                .setNegativeButton("Kapat", null).show();
    }

    /** Imports direct HTTP(S) streams from the selected catalog into one M3U folder. */
    private static void loadAllStremioStreams(Context context, MainActivityDelegate activity,
                                              RemoteCatalogStore.Source source,
                                              StremioCatalogClient.Catalog catalog,
                                              List<StremioCatalogClient.Meta> metas) {
        Toast.makeText(context, "Katalog yayınları topluca alınıyor…", Toast.LENGTH_LONG).show();
        EXECUTOR.execute(() -> {
            final int maxItems = Math.min(metas.size(), 300);
            final List<BigBullBadgeCatalog.Badge> badges = activeBadges(context);
            ExecutorService workers = Executors.newFixedThreadPool(8);
            List<Future<String>> jobs = new ArrayList<>();
            try {
                for (int i = 0; i < maxItems; i++) {
                    final StremioCatalogClient.Meta meta = metas.get(i);
                    jobs.add(workers.submit(() -> {
                        List<StremioCatalogClient.Stream> streams =
                                StremioCatalogClient.streams(source.url, meta);
                        StringBuilder lines = new StringBuilder();
                        for (StremioCatalogClient.Stream stream : streams) {
                            String badgeText = badgeSuffix(badges,
                                    meta.name + " " + stream.displayName() + " " + stream.description);
                            lines.append("#EXTINF:-1,")
                                    .append(safeM3uText(meta.name))
                                    .append(" - ")
                                    .append(safeM3uText(stream.displayName()))
                                    .append(" ")
                                    .append(safeM3uText(badgeText))
                                    .append("\n")
                                    .append(stream.url)
                                    .append("\n");
                        }
                        return lines.toString();
                    }));
                }
                StringBuilder playlistBody = new StringBuilder("#EXTM3U\n");
                Set<String> seen = new HashSet<>();
                int added = 0;
                for (Future<String> job : jobs) {
                    try {
                        String lines = job.get(15, TimeUnit.SECONDS);
                        if (lines == null || lines.isEmpty()) continue;
                        String[] parts = lines.split("\\n");
                        for (int i = 0; i + 1 < parts.length; i++) {
                            if (parts[i].startsWith("#EXTINF:") && seen.add(parts[i + 1].trim())) {
                                playlistBody.append(parts[i]).append("\n")
                                        .append(parts[i + 1].trim()).append("\n");
                                added++;
                            }
                        }
                    } catch (Exception ignored) {
                        // One unavailable channel must not prevent importing the remaining catalog.
                    }
                }
                final int count = added;
                if (count == 0) {
                    MAIN.post(() -> showError(context,
                            "Bu katalogdan doğrudan HTTP(S) yayın alınamadı. Harici ve torrent bağlantıları içe aktarılmaz."));
                    return;
                }
                SharedPreferences counter = context.getSharedPreferences("m3u", Context.MODE_PRIVATE);
                int id = counter.getInt("ID_COUNTER", 0) + 1;
                counter.edit().putInt("ID_COUNTER", id).apply();
                Rid rid = Rid.create("m3u", null, String.valueOf(id), -1, null);
                File playlist = playlistFile(context, id);
                try (FileOutputStream output = new FileOutputStream(playlist)) {
                    output.write(playlistBody.toString().getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
                MAIN.post(() -> {
                    M3uFile file = new M3uFile(rid);
                    file.setName("Gezgin · " + safeM3uText(catalog.name));
                    file.setUrl(playlist.getAbsolutePath());
                    file.setVideo(true);
                    file.setMaxAge(0);
                    activity.getLib().getFolders().addItem(rid.toAndroidUri()).onSuccess(item ->
                            MAIN.post(() -> {
                                activity.showFragment(R.id.folders_fragment);
                                Toast.makeText(context, count + " yayın tek M3U listesi olarak eklendi. Klasörlerden açabilirsiniz.",
                                        Toast.LENGTH_LONG).show();
                            })).onFailure(error -> MAIN.post(() ->
                            showError(context, "Toplu yayın listesi kaydedilemedi: " + error.getMessage())));
                });
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? "Toplu katalog içe aktarılamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            } finally {
                workers.shutdownNow();
            }
        });
    }

    private static void addStreamToLibrary(Context context, MainActivityDelegate activity,
                                           StremioCatalogClient.Meta meta,
                                           StremioCatalogClient.Stream stream,
                                           List<BigBullBadgeCatalog.Badge> badges) {
        try {
            SharedPreferences counter = context.getSharedPreferences("m3u", Context.MODE_PRIVATE);
            int id = counter.getInt("ID_COUNTER", 0) + 1;
            counter.edit().putInt("ID_COUNTER", id).apply();
            Rid rid = Rid.create("m3u", null, String.valueOf(id), -1, null);
            File playlist = playlistFile(context, id);
            String badgeText = badgeSuffix(badges,
                    meta.name + " " + stream.displayName() + " " + stream.description);
            String title = safeM3uText(meta.name + " " + badgeText);
            String body = "#EXTM3U\n#EXTINF:-1," + title + "\n" + stream.url + "\n";
            try (FileOutputStream output = new FileOutputStream(playlist)) {
                output.write(body.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
            M3uFile file = new M3uFile(rid);
            file.setName("Gezgin · " + meta.name);
            file.setUrl(playlist.getAbsolutePath());
            file.setVideo(true);
            file.setMaxAge(0);
            activity.getLib().getFolders().addItem(rid.toAndroidUri()).onSuccess(item ->
                    MAIN.post(() -> {
                        activity.showFragment(R.id.folders_fragment);
                        Toast.makeText(context, "Yayın Gezgin Multimedia klasörlerine eklendi. Klasörlerden açabilirsiniz.",
                                Toast.LENGTH_LONG).show();
                    })).onFailure(error -> MAIN.post(() ->
                    showError(context, "Yayın listeye eklenemedi: " + error.getMessage())));
        } catch (Exception ex) {
            showError(context, "Yayın listesi oluşturulamadı: " + ex.getMessage());
        }
    }

    /** Keep imported playlists in persistent app storage; cache files may be deleted by Android. */
    private static File playlistFile(Context context, int id) throws IOException {
        File directory = new File(context.getFilesDir(), "gezgin-playlists");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Kalıcı yayın klasörü oluşturulamadı.");
        }
        return new File(directory, "gezgin_catalog_" + id + ".m3u");
    }

    private static String safeM3uText(String value) {
        if (value == null) return "Gezgin yayın";
        return value.replace("\r", " ").replace("\n", " ").replace(",", " ").trim();
    }

    private static void loadNuvioPlugins(Context context, RemoteCatalogStore.Source source) {
        Toast.makeText(context, "Nuvio eklentileri yükleniyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                NuvioPluginCatalog.Repository repository = NuvioPluginCatalog.load(source.url);
                MAIN.post(() -> showNuvioPlugins(context, source, repository));
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "Nuvio eklentileri okunamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static void showNuvioPlugins(Context context, RemoteCatalogStore.Source source,
                                         NuvioPluginCatalog.Repository repository) {
        if (repository.plugins.isEmpty()) {
            showError(context, "Nuvio manifest içinde eklenti bulunamadı.");
            return;
        }
        CharSequence[] labels = new CharSequence[repository.plugins.size()];
        for (int i = 0; i < repository.plugins.size(); i++) {
            NuvioPluginCatalog.Plugin plugin = repository.plugins.get(i);
            labels[i] = plugin.name + " · v" + plugin.version
                    + (plugin.enabled ? "" : " · devre dışı");
        }
        new AlertDialog.Builder(context)
                .setTitle(repository.name + " · " + repository.plugins.size() + " eklenti")
                .setMessage(repository.description + "\nDepo sürümü: " + repository.version
                        + "\nYazar: " + repository.author)
                .setItems(labels, (dialog, which) ->
                        showNuvioPluginDetails(context, source, repository.plugins.get(which)))
                .setNeutralButton("Nuvio'da aç / kur", (dialog, which) -> openNuvioManifest(context, source.url))
                .setNegativeButton("Kapat", null).show();
    }

    private static void showNuvioPluginDetails(Context context, RemoteCatalogStore.Source source,
                                               NuvioPluginCatalog.Plugin plugin) {
        String details = plugin.name
                + (plugin.description.isEmpty() ? "" : "\n\n" + plugin.description)
                + "\n\nSürüm: " + plugin.version
                + "\nYazar: " + plugin.author
                + "\nTürler: " + join(plugin.types)
                + "\nFormatlar: " + join(plugin.formats)
                + "\nDiller: " + join(plugin.languages)
                + "\nDosya: " + plugin.filename
                + "\n\nEklenti manifesti tanındı. FermataX bu Nuvio JavaScript sağlayıcısını yerel olarak çalıştırmaz; Nuvio uygulamasına aktarabilirsiniz.";
        new AlertDialog.Builder(context).setTitle(plugin.name).setMessage(details)
                .setPositiveButton("Nuvio'da aç / kur", (dialog, which) -> openNuvioManifest(context, source.url))
                .setNegativeButton("Kapat", null).show();
    }

    private static void openNuvioManifest(Context context, String url) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ex) {
            showError(context, "Manifest açılamadı. Nuvio içinde Eklentiler > Depo Ekle bölümüne bu adresi yapıştırın:\\n" + url);
        }
    }

    private static void loadBadgePreview(Context context, RemoteCatalogStore.Source source) {
        Toast.makeText(context, "Rozet kuralları yükleniyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                List<BigBullBadgeCatalog.Badge> badges = BigBullBadgeCatalog.load(source.url);
                MAIN.post(() -> {
                    StringBuilder preview = new StringBuilder();
                    int limit = Math.min(24, badges.size());
                    for (int i = 0; i < limit; i++) {
                        BigBullBadgeCatalog.Badge badge = badges.get(i);
                        preview.append("• ").append(badge.name).append("\\n");
                    }
                    new AlertDialog.Builder(context).setTitle("BigBull rozet paketi")
                            .setMessage("Yüklenen kural: " + badges.size()
                                    + "\\nİlk rozetler:\\n" + preview
                                    + "\\nRozetler yayın adları ve açıklamalarındaki teknik etiketlerle eşleştirilir.")
                            .setPositiveButton(android.R.string.ok, null).show();
                });
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "Rozetler okunamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static boolean isNuvioSource(RemoteCatalogStore.Source source) {
        return RemoteCatalogInspector.Kind.NUVIO_PLUGIN_REPOSITORY.name().equals(source.kind)
                || source.url.toLowerCase(java.util.Locale.ROOT).contains("/nuvio/manifest.json");
    }

    private static boolean isBadgeSource(RemoteCatalogStore.Source source) {
        return RemoteCatalogInspector.Kind.BADGE_CATALOG.name().equals(source.kind)
                || source.url.toLowerCase(java.util.Locale.ROOT).contains("bigbull-badges.json");
    }

    private static List<BigBullBadgeCatalog.Badge> activeBadges(Context context) {
        for (RemoteCatalogStore.Source source : new RemoteCatalogStore(context).list()) {
            if (source.enabled && isBadgeSource(source)) {
                try { return BigBullBadgeCatalog.load(source.url); }
                catch (IOException | JSONException ignored) { return java.util.Collections.emptyList(); }
            }
        }
        return java.util.Collections.emptyList();
    }

    private static CharSequence styledStreamLabel(String label,
                                                   List<BigBullBadgeCatalog.Badge> badges) {
        List<BigBullBadgeCatalog.Badge> matches = BigBullBadgeCatalog.match(badges, label);
        if (matches.isEmpty()) return label;
        StringBuilder full = new StringBuilder(label);
        for (BigBullBadgeCatalog.Badge badge : matches) {
            if (full.length() > 220) break;
            full.append("  [").append(safeM3uText(badge.name)).append("]");
        }
        SpannableString styled = new SpannableString(full.toString());
        int cursor = label.length();
        for (BigBullBadgeCatalog.Badge badge : matches) {
            String token = "[" + safeM3uText(badge.name) + "]";
            int start = full.indexOf(token, cursor);
            if (start < 0) continue;
            int end = start + token.length();
            styled.setSpan(new BackgroundColorSpan(Color.rgb(212, 175, 55)),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new ForegroundColorSpan(Color.BLACK),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new StyleSpan(Typeface.BOLD),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            cursor = end;
        }
        return styled;
    }

    private static String badgeSuffix(List<BigBullBadgeCatalog.Badge> badges, String text) {
        List<BigBullBadgeCatalog.Badge> matches = BigBullBadgeCatalog.match(badges, text);
        if (matches.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (BigBullBadgeCatalog.Badge badge : matches) {
            if (out.length() > 0) out.append(" · ");
            out.append("[").append(safeM3uText(badge.name)).append("]");
            if (out.length() > 160) break;
        }
        return out.toString();
    }

    private static void loadPlugins(Context context, RemoteCatalogStore.Source source) {
        Toast.makeText(context, "Eklenti listesi yükleniyor…", Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                List<CloudStreamPluginCatalog.Plugin> plugins = CloudStreamPluginCatalog.load(source.url);
                MAIN.post(() -> showPlugins(context, source, plugins));
            } catch (IOException | JSONException ex) {
                String message = ex.getMessage() == null ? "Eklenti listesi okunamadı." : ex.getMessage();
                MAIN.post(() -> showError(context, message));
            }
        });
    }

    private static void showPlugins(Context context, RemoteCatalogStore.Source source,
                                    List<CloudStreamPluginCatalog.Plugin> plugins) {
        if (plugins.isEmpty()) {
            new AlertDialog.Builder(context).setTitle(source.name)
                    .setMessage("Bu depoda görüntülenecek eklenti bulunamadı.")
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        CharSequence[] labels = new CharSequence[plugins.size()];
        for (int i = 0; i < plugins.size(); i++) {
            CloudStreamPluginCatalog.Plugin plugin = plugins.get(i);
            labels[i] = plugin.name + (plugin.tvTypes.isEmpty() ? "" : " · " + join(plugin.tvTypes));
        }
        new AlertDialog.Builder(context).setTitle(source.name + " · " + plugins.size() + " eklenti")
                .setItems(labels, (dialog, which) -> showPluginDetails(context, plugins.get(which)))
                .setNegativeButton("Kapat", null)
                .show();
    }

    private static void showPluginDetails(Context context, CloudStreamPluginCatalog.Plugin plugin) {
        String details = plugin.name
                + (plugin.description.isEmpty() ? "" : "\n\n" + plugin.description)
                + "\n\nDil: " + plugin.language
                + "\nSürüm: " + plugin.version
                + "\nTürler: " + join(plugin.tvTypes)
                + "\nYazar: " + join(plugin.authors)
                + "\nDurum kodu: " + plugin.status
                + "\n\nDosya: " + plugin.url
                + "\n\nNot: Bu ekranda depo bilgileri gösterilir. .cs3 kodu çalıştırılmaz.";
        new AlertDialog.Builder(context).setTitle(plugin.name)
                .setMessage(details)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private static String join(List<String> values) {
        if (values == null || values.isEmpty()) return "Belirtilmemiş";
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(", ");
            out.append(value);
        }
        return out.toString();
    }

    private static void inspectAndSave(Context context, String url) {
        try {
            RemoteCatalogInspector.Result result = RemoteCatalogInspector.inspect(url);
            String kind = result.kind.name();
            String name = (result.name == null || result.name.trim().isEmpty())
                    ? hostName(url) : result.name.trim();
            new RemoteCatalogStore(context).add(url, name, kind);
            MAIN.post(() -> new AlertDialog.Builder(context)
                    .setTitle("Kaynak eklendi")
                    .setMessage(name + "\nTür: " + kind
                            + "\nManifest alanları: " + result.topLevelKeys.size()
                            + (result.kind == RemoteCatalogInspector.Kind.CLOUDSTREAM_PLUGIN_REPOSITORY
                            ? "\nPlugin listeleri: " + result.pluginLists.size()
                              + "\nCloudStream deposu tanındı ve kaydedildi. .cs3 eklentileri bu sürümde henüz çalıştırılamaz."
                            : "\nKaynak kaydedildi. İçeriklerin oynatıcıda listelenmesi ayrı bir entegrasyon gerektirir."))
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        } catch (IOException | JSONException | IllegalArgumentException ex) {
            String message = ex.getMessage() == null ? "Kaynak doğrulanamadı." : ex.getMessage();
            MAIN.post(() -> showError(context, message));
        }
    }

    private static void showError(Context context, String message) {
        new AlertDialog.Builder(context).setTitle("Kaynak işlemi başarısız")
                .setMessage(message).setPositiveButton(android.R.string.ok, null).show();
    }

    private static String hostName(String value) {
        try {
            String host = java.net.URI.create(value).getHost();
            return host == null ? "Uzak katalog" : host;
        } catch (RuntimeException ex) {
            return "Uzak katalog";
        }
    }
}

package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** UI for adding and managing user-supplied remote JSON catalog endpoints. */
public final class RemoteCatalogDialog {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RemoteCatalogDialog() { }

    public static void show(Context context) {
        new AlertDialog.Builder(context)
                .setTitle("Programa Ekle")
                .setItems(new CharSequence[]{"Yeni kaynak ekle", "Hazır depoları ekle", "Kayıtlı kaynakları yönet"},
                        (dialog, which) -> {
                            if (which == 0) addDialog(context);
                            else if (which == 1) showPresets(context);
                            else showSources(context);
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
            {"WioLand / MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"}
    };

    private static void showPresets(Context context) {
        CharSequence[] labels = new CharSequence[PRESETS.length + 1];
        labels[0] = "Tümünü ekle (" + PRESETS.length + " depo)";
        for (int i = 0; i < PRESETS.length; i++) labels[i + 1] = PRESETS[i][0];
        new AlertDialog.Builder(context).setTitle("Hazır CloudStream depoları")
                .setMessage("Bu adresler CloudStream .cs3 eklenti depolarıdır. Depo ve eklenti bilgileri okunur; .cs3 kodu bu uygulamada çalıştırılmaz.")
                .setItems(labels, (dialog, which) -> {
                    if (which == 0) {
                        addAllPresets(context);
                    } else {
                        int index = which - 1;
                        Toast.makeText(context, PRESETS[index][0] + " kontrol ediliyor…", Toast.LENGTH_SHORT).show();
                        EXECUTOR.execute(() -> inspectAndSave(context, PRESETS[index][1]));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private static void addAllPresets(Context context) {
        Toast.makeText(context, "Altı depo sırayla kontrol ediliyor…", Toast.LENGTH_LONG).show();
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
                            + "\\nZaten kayıtlı: " + duplicateCount
                            + "\\nBaşarısız: " + failedCount
                            + (error.isEmpty() ? "" : "\\n\\nİlk hata: " + error))
                    .setPositiveButton("Kayıtlı kaynakları aç", (dialog, which) -> showSources(context))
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

    private static void showSources(Context context) {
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
                .setItems(labels, (dialog, which) -> showSourceActions(context, sources.get(which)))
                .setNegativeButton(android.R.string.ok, null)
                .show();
    }

    private static void showSourceActions(Context context, RemoteCatalogStore.Source source) {
        boolean cloudStream = RemoteCatalogInspector.Kind.CLOUDSTREAM_PLUGIN_REPOSITORY.name().equals(source.kind);
        CharSequence[] actions = cloudStream
                ? new CharSequence[]{"Eklentileri görüntüle", source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"}
                : new CharSequence[]{source.enabled ? "Devre dışı bırak" : "Etkinleştir", "Sil"};
        new AlertDialog.Builder(context).setTitle(source.name)
                .setMessage(source.url + "\nTür: " + source.kind)
                .setItems(actions, (dialog, which) -> {
                    if (cloudStream && which == 0) {
                        loadPlugins(context, source);
                        return;
                    }
                    int action = cloudStream ? which - 1 : which;
                    if (action == 0) {
                        try {
                            new RemoteCatalogStore(context).setEnabled(source.id, !source.enabled);
                            showSources(context);
                        } catch (JSONException ex) {
                            showError(context, "Kaynak durumu kaydedilemedi.");
                        }
                    } else {
                        new AlertDialog.Builder(context).setTitle("Kaynağı sil?")
                                .setMessage(source.name + " kayıt listesinden çıkarılacak.")
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton("Sil", (confirm, selected) -> {
                                    new RemoteCatalogStore(context).remove(source.id);
                                    showSources(context);
                                }).show();
                    }
                })
                .setNegativeButton("Geri", (dialog, which) -> showSources(context))
                .show();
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

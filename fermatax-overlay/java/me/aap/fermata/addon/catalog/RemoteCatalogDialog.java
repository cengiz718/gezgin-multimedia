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
        CharSequence[] labels = new CharSequence[PRESETS.length];
        for (int i = 0; i < PRESETS.length; i++) labels[i] = PRESETS[i][0];
        new AlertDialog.Builder(context).setTitle("Hazır CloudStream depoları")
                .setMessage("Bu adresler CloudStream .cs3 eklenti depolarıdır. Gezgin Multimedia bunları tanıyıp kaydedebilir; eklentileri çalıştırmak için ayrı bir uyum katmanı gerekir.")
                .setItems(labels, (dialog, which) -> {
                    Toast.makeText(context, PRESETS[which][0] + " kontrol ediliyor…", Toast.LENGTH_SHORT).show();
                    EXECUTOR.execute(() -> inspectAndSave(context, PRESETS[which][1]));
                })
                .setNegativeButton(android.R.string.cancel, null).show();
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
        String toggle = source.enabled ? "Devre dışı bırak" : "Etkinleştir";
        new AlertDialog.Builder(context).setTitle(source.name)
                .setMessage(source.url + "\nTür: " + source.kind)
                .setPositiveButton(toggle, (dialog, which) -> {
                    try {
                        new RemoteCatalogStore(context).setEnabled(source.id, !source.enabled);
                        showSources(context);
                    } catch (JSONException ex) {
                        showError(context, "Kaynak durumu kaydedilemedi.");
                    }
                })
                .setNeutralButton("Sil", (dialog, which) -> new AlertDialog.Builder(context)
                        .setTitle("Kaynağı sil?")
                        .setMessage(source.name + " kayıt listesinden çıkarılacak.")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("Sil", (confirm, selected) -> {
                            new RemoteCatalogStore(context).remove(source.id);
                            showSources(context);
                        }).show())
                .setNegativeButton("Geri", (dialog, which) -> showSources(context))
                .show();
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

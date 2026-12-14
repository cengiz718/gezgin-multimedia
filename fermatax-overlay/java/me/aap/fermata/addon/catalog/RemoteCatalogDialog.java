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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small, safe UI entry point for adding a remote JSON catalog. */
public final class RemoteCatalogDialog {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RemoteCatalogDialog() { }

    public static void show(Context context) {
        final EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://...");
        new AlertDialog.Builder(context)
                .setTitle("Programa Ekle")
                .setMessage("Nuvio / Stremio uyumlu manifest veya JSON katalog adresini girin.")
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Kaynağı kontrol et ve ekle", (dialog, which) -> {
                    String url = input.getText().toString().trim();
                    if (url.isEmpty()) {
                        Toast.makeText(context, "Kaynak adresi girilmedi.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Toast.makeText(context, "Kaynak kontrol ediliyor…", Toast.LENGTH_SHORT).show();
                    EXECUTOR.execute(() -> inspectAndSave(context.getApplicationContext(), url));
                })
                .show();
    }

    private static void inspectAndSave(Context context, String url) {
        try {
            RemoteCatalogInspector.Result result = RemoteCatalogInspector.inspect(url);
            String kind = result.kind.name();
            String name = (result.name == null || result.name.trim().isEmpty())
                    ? hostName(url) : result.name.trim();
            RemoteCatalogStore store = new RemoteCatalogStore(context);
            store.add(url, name, kind);
            MAIN.post(() -> new AlertDialog.Builder(context)
                    .setTitle("Kaynak eklendi")
                    .setMessage(name + "\nTür: " + kind
                            + "\nManifest alanları: " + result.topLevelKeys.size()
                            + "\nNot: Kaynak kaydedildi; katalog içeriklerinin uygulamada listelenmesi sonraki entegrasyon adımıdır.")
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        } catch (IOException | JSONException | IllegalArgumentException ex) {
            String message = ex.getMessage() == null ? "Kaynak doğrulanamadı." : ex.getMessage();
            MAIN.post(() -> new AlertDialog.Builder(context)
                    .setTitle("Kaynak eklenemedi")
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        }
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

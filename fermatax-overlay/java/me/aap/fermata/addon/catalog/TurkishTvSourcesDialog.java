package me.aap.fermata.addon.catalog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/**
 * Curated public Turkish-language / Türkiye M3U and XMLTV references.
 * The user remains in control of adding a playlist to FermataX.
 */
public final class TurkishTvSourcesDialog {
    private static final String[][] SOURCES = {
            {"Türkiye kanalları (M3U)", "https://iptv-org.github.io/iptv/countries/tr.m3u",
                    "Türkiye'de yayın yapan kanallar için ülke listesi."},
            {"Türkçe yayınlar (M3U)", "https://iptv-org.github.io/iptv/languages/tur.m3u",
                    "Türkçe yayın yapan kanallar; Türkiye dışındaki yayınlar da bulunabilir."},
            {"Türkiye EPG – Open-EPG 1", "https://www.open-epg.com/files/turkey1.xml.gz",
                    "XMLTV rehberi. Kanal eşleşmesi için M3U içindeki tvg-id alanları uyumlu olmalıdır."},
            {"Türkiye EPG – EPGShare TR1", "https://epgshare01.online/epgshare01/epg_ripper_TR1.xml.gz",
                    "Alternatif XMLTV rehberi. EPG desteği ve kanal eşleşmesi kaynağa göre değişebilir."}
    };

    private TurkishTvSourcesDialog() { }

    public static void show(Context context) {
        CharSequence[] labels = new CharSequence[SOURCES.length];
        for (int i = 0; i < SOURCES.length; i++) labels[i] = SOURCES[i][0];
        new AlertDialog.Builder(context)
                .setTitle("Türkçe TV / EPG kaynakları")
                .setMessage("Bir kaynağı seçerek bağlantısını kopyalayın. M3U adresini FermataX'te TV / M3U oynatma listesi ekleme ekranına yapıştırın. EPG adresini ilgili listenin EPG URL ayarına girin. Kaynakların kullanılabilirliği ve yayın hakları sağlayıcıya bağlıdır.")
                .setItems(labels, (dialog, which) -> copy(context, SOURCES[which]))
                .setNegativeButton("Kapat", null)
                .show();
    }

    private static void copy(Context context, String[] source) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(context, "Pano kullanılamıyor.", Toast.LENGTH_LONG).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(source[0], source[1]));
        new AlertDialog.Builder(context)
                .setTitle("Bağlantı kopyalandı")
                .setMessage(source[0] + "\n\n" + source[2] + "\n\n" + source[1]
                        + "\n\nM3U listeleri yayınları barındırmaz; yalnızca herkese açık akış bağlantılarını listeler. Bazı kanallar bölgesel kısıtlı veya çevrimdışı olabilir.")
                .setPositiveButton("Tamam", null)
                .show();
    }
}

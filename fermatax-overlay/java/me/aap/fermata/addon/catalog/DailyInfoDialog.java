package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Weather, exchange rates and Hijri date utilities for Gezgin Multimedia. */
public final class DailyInfoDialog {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private DailyInfoDialog() { }

    public static void show(Context context) {
        new AlertDialog.Builder(context)
                .setTitle("Gezgin · Günlük Bilgiler")
                .setItems(new String[]{"Hava Durumu", "Döviz Kurları", "Hicrî Takvim", "Altın Fiyatları", "Günün Ayeti ve Hadisi"}, (d, which) -> {
                    if (which == 0) askWeatherCity(context);
                    else if (which == 1) loadRates(context);
                    else if (which == 2) loadHijri(context);
                    else if (which == 3) loadGold(context);
                    else loadDailyFaith(context);
                })
                .setNegativeButton("Kapat", null)
                .show();
    }

    private static void askWeatherCity(Context context) {
        EditText city = new EditText(context);
        city.setSingleLine(true);
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText("Adiyaman");
        city.setHint("Şehir adı");
        new AlertDialog.Builder(context).setTitle("Hava Durumu")
                .setMessage("Saatlik ve günlük tahmin için şehir adını girin.")
                .setView(city).setNegativeButton("İptal", null)
                .setPositiveButton("Getir", (d, w) -> loadWeather(context, city.getText().toString().trim()))
                .show();
    }

    private static void loadWeather(Context context, String city) {
        if (city.isEmpty()) { Toast.makeText(context, "Şehir adı girin.", Toast.LENGTH_SHORT).show(); return; }
        Toast.makeText(context, "Hava durumu alınıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                String q = URLEncoder.encode(city, "UTF-8");
                JSONObject geo = get("https://geocoding-api.open-meteo.com/v1/search?name=" + q + "&count=1&language=tr&format=json");
                JSONArray results = geo.optJSONArray("results");
                if (results == null || results.length() == 0) throw new IllegalStateException("Şehir bulunamadı.");
                JSONObject place = results.getJSONObject(0);
                double lat = place.getDouble("latitude");
                double lon = place.getDouble("longitude");
                String placeName = place.optString("name", city);
                String country = place.optString("country", "");
                JSONObject forecast = get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code"
                        + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=3&timezone=auto");
                JSONObject current = forecast.getJSONObject("current");
                JSONObject daily = forecast.getJSONObject("daily");
                StringBuilder out = new StringBuilder(placeName).append(", ").append(country)
                        .append("\nGüncel sıcaklık: ").append(current.optString("temperature_2m")).append(" °C")
                        .append("\nHissedilen: ").append(current.optString("apparent_temperature")).append(" °C")
                        .append("\nNem: %").append(current.optString("relative_humidity_2m"))
                        .append("\nRüzgâr: ").append(current.optString("wind_speed_10m")).append(" km/sa")
                        .append("\n\n3 günlük tahmin:");
                JSONArray dates = daily.getJSONArray("time");
                JSONArray highs = daily.getJSONArray("temperature_2m_max");
                JSONArray lows = daily.getJSONArray("temperature_2m_min");
                JSONArray rain = daily.getJSONArray("precipitation_probability_max");
                for (int i = 0; i < dates.length(); i++) {
                    out.append("\n").append(dates.getString(i)).append(": ")
                            .append(lows.optString(i)).append("–").append(highs.optString(i)).append(" °C, yağış %")
                            .append(rain.optString(i));
                }
                showResult(context, "Hava Durumu", out.toString());
            } catch (Exception ex) { showError(context, "Hava durumu alınamadı", ex); }
        });
    }

    private static void loadRates(Context context) {
        Toast.makeText(context, "Döviz kurları alınıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                JSONObject root = get("https://api.frankfurter.dev/v1/latest?base=TRY&symbols=USD,EUR,GBP");
                JSONObject rates = root.getJSONObject("rates");
                String date = root.optString("date", "");
                String out = "Referans: " + date + "\n\n"
                        + "1 ABD Doları: " + format(1.0 / rates.getDouble("USD")) + " TL\n"
                        + "1 Euro: " + format(1.0 / rates.getDouble("EUR")) + " TL\n"
                        + "1 İngiliz Sterlini: " + format(1.0 / rates.getDouble("GBP")) + " TL\n\n"
                        + "Kaynak: Frankfurter referans kuru. Banka, serbest piyasa ve anlık altın satış fiyatı değildir.";
                showResult(context, "Döviz Kurları", out);
            } catch (Exception ex) { showError(context, "Döviz kurları alınamadı", ex); }
        });
    }

    private static void loadHijri(Context context) {
        Toast.makeText(context, "Hicrî tarih alınıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                String date = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date());
                JSONObject root = get("https://api.aladhan.com/v1/gToH/" + date);
                JSONObject hijri = root.getJSONObject("data").getJSONObject("hijri");
                String out = "Miladî tarih: " + date + "\n"
                        + "Hicrî tarih: " + hijri.optString("date") + "\n"
                        + "Gün: " + hijri.getJSONObject("weekday").optString("ar") + "\n"
                        + "Ay: " + hijri.getJSONObject("month").optString("en") + "\n"
                        + "Yıl: " + hijri.optString("year") + "\n\n"
                        + "Hicrî tarih hesaplama kaynağı: AlAdhan.";
                showResult(context, "Hicrî Takvim", out);
            } catch (Exception ex) { showError(context, "Hicrî tarih alınamadı", ex); }
        });
    }


    private static void loadGold(Context context) {
        Toast.makeText(context, "Altın referans fiyatı alınıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                JSONObject gold = get("https://api.gold-api.com/price/XAU");
                JSONObject fx = get("https://api.frankfurter.dev/v1/latest?base=USD&symbols=TRY");
                double ounceUsd = gold.getDouble("price");
                double usdTry = fx.getJSONObject("rates").getDouble("TRY");
                double gram24 = ounceUsd * usdTry / 31.1034768;
                double gram22 = gram24 * (22.0 / 24.0);
                String out = "Piyasa referans hesabı (yaklaşık)\n\n"
                        + "24 ayar gram altın: " + format(gram24) + " TL\n"
                        + "22 ayar gram altın: " + format(gram22) + " TL\n"
                        + "Ons altın: " + format(ounceUsd) + " USD\n"
                        + "USD/TRY referansı: " + format(usdTry) + "\n\n"
                        + "Hesap: ons fiyatı × USD/TRY ÷ 31,1034768. Kuyumcu alış/satış makası, işçilik ve yerel primler dahil değildir. Yatırım veya işlem fiyatı olarak kullanmayın.";
                showResult(context, "Altın Fiyatları · Referans", out);
            } catch (Exception ex) { showError(context, "Altın fiyatı alınamadı", ex); }
        });
    }

    private static void loadDailyFaith(Context context) {
        Toast.makeText(context, "Günün ayeti hazırlanıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                JSONObject root = get("https://api.alquran.cloud/v1/ayah/random/tr.diyanet");
                JSONObject data = root.getJSONObject("data");
                JSONObject surah = data.getJSONObject("surah");
                String ayah = "GÜNÜN AYETİ\n\n" + data.optString("text")
                        + "\n\n" + surah.optString("name") + " · " + data.optString("numberInSurah") + ". ayet"
                        + "\n\nMeâl kaynağı: Diyanet Türkçe meâl servisi."
                        + "\n\nGÜNÜN HADİSİ\n\n“Ameller niyetlere göredir.”"
                        + "\n\nKaynak: Sahîh-i Buhârî, Bed'ü'l-vahy, 1. Hadis.";
                showResult(context, "Günün Ayeti ve Hadisi", ayah);
            } catch (Exception ex) { showError(context, "Günün içeriği alınamadı", ex); }
        });
    }

    private static String format(double value) {
        return String.format(Locale.getDefault(), "%.2f", value);
    }

    private static void showResult(Context context, String title, String message) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                new AlertDialog.Builder(context).setTitle(title).setMessage(message)
                        .setPositiveButton("Kapat", null).show());
    }

    private static void showError(Context context, String title, Exception ex) {
        String message = ex.getMessage() == null ? "Bağlantı hatası." : ex.getMessage();
        showResult(context, title, message + "\nİnternet bağlantısını kontrol edin.");
    }

    private static JSONObject get(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(12000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "GezginMultimedia/1.0");
        try {
            int status = c.getResponseCode();
            if (status != 200) throw new IllegalStateException("Sunucu HTTP " + status);
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder b = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                b.append(line);
                if (b.length() > 1024 * 1024) throw new IllegalStateException("Yanıt boyutu sınırı aşıldı.");
            }
            r.close();
            return new JSONObject(b.toString());
        } finally { c.disconnect(); }
    }
}

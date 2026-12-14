package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Prayer timetable and month-long imsakiye using AlAdhan Turkey calculation method 13. */
public final class PrayerTimesDialog {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private PrayerTimesDialog() { }

    public static void show(Context context) {
        EditText city = new EditText(context);
        city.setSingleLine(true);
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText("Adiyaman");
        city.setHint("İl / şehir (ör. Adiyaman)");
        new AlertDialog.Builder(context).setTitle("Namaz Vakitleri ve İmsakiye")
                .setMessage("Şehir adını girin. Vakitler Türkiye hesaplama yöntemiyle çevrimiçi alınır.")
                .setView(city)
                .setNegativeButton("Kapat", null)
                .setPositiveButton("Vakitleri getir", (d, w) -> load(context, city.getText().toString().trim()))
                .show();
    }

    private static void load(Context context, String city) {
        if (city.isEmpty()) { Toast.makeText(context, "Şehir adı girin.", Toast.LENGTH_LONG).show(); return; }
        Toast.makeText(context, "Namaz vakitleri yükleniyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                Calendar now = Calendar.getInstance();
                String today = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date());
                String encoded = URLEncoder.encode(city, "UTF-8");
                JSONObject root = get("https://api.aladhan.com/v1/timingsByCity/" + today + "?city=" + encoded + "&country=Turkey&method=13");
                JSONObject data = root.getJSONObject("data");
                JSONObject timings = data.getJSONObject("timings");
                JSONObject date = data.getJSONObject("date");
                String result = city + " · " + date.getJSONObject("gregorian").getString("date")
                        + "\nHicrî: " + date.getJSONObject("hijri").getString("date")
                        + "\n\nİmsak: " + timings.optString("Fajr")
                        + "\nGüneş: " + timings.optString("Sunrise")
                        + "\nÖğle: " + timings.optString("Dhuhr")
                        + "\nİkindi: " + timings.optString("Asr")
                        + "\nAkşam: " + timings.optString("Maghrib")
                        + "\nYatsı: " + timings.optString("Isha")
                        + "\n\nAylık imsakiye için aşağıdaki düğmeyi kullanın.";
                MAIN.post(() -> new AlertDialog.Builder(context).setTitle("Günlük Namaz Vakitleri")
                        .setMessage(result)
                        .setPositiveButton("30 günlük imsakiye", (x, y) -> loadMonth(context, city, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1))
                        .setNegativeButton("Kapat", null).show());
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? "Veri alınamadı." : ex.getMessage();
                MAIN.post(() -> new AlertDialog.Builder(context).setTitle("Vakitler yüklenemedi")
                        .setMessage(message + "\nİnternet bağlantısını ve şehir adını kontrol edin.")
                        .setPositiveButton("Tamam", null).show());
            }
        });
    }

    private static void loadMonth(Context context, String city, int year, int month) {
        Toast.makeText(context, "Aylık imsakiye hazırlanıyor…", Toast.LENGTH_SHORT).show();
        IO.execute(() -> {
            try {
                String encoded = URLEncoder.encode(city, "UTF-8");
                JSONObject root = get("https://api.aladhan.com/v1/calendarByCity/" + year + "/" + month
                        + "?city=" + encoded + "&country=Turkey&method=13");
                JSONArray days = root.getJSONArray("data");
                StringBuilder text = new StringBuilder("Tarih       İmsak   Güneş   Öğle   İkindi   Akşam   Yatsı\n");
                for (int i = 0; i < days.length(); i++) {
                    JSONObject day = days.getJSONObject(i);
                    JSONObject t = day.getJSONObject("timings");
                    String date = day.getJSONObject("date").getJSONObject("gregorian").getString("day");
                    text.append(date).append("  ").append(clean(t.optString("Fajr"))).append("  ")
                            .append(clean(t.optString("Sunrise"))).append("  ").append(clean(t.optString("Dhuhr"))).append("  ")
                            .append(clean(t.optString("Asr"))).append("  ").append(clean(t.optString("Maghrib"))).append("  ")
                            .append(clean(t.optString("Isha"))).append('\n');
                }
                String content = text.toString();
                MAIN.post(() -> new AlertDialog.Builder(context).setTitle(city + " · " + month + "/" + year + " İmsakiye")
                        .setMessage(content).setPositiveButton("Kapat", null).show());
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? "İmsakiye alınamadı." : ex.getMessage();
                MAIN.post(() -> new AlertDialog.Builder(context).setTitle("İmsakiye açılamadı")
                        .setMessage(message).setPositiveButton("Tamam", null).show());
            }
        });
    }

    private static String clean(String value) {
        int p = value.indexOf(' ');
        return p > 0 ? value.substring(0, p) : value;
    }

    private static JSONObject get(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(12000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "GezginMultimedia/1.0");
        try {
            if (c.getResponseCode() != 200) throw new IllegalStateException("Sunucu HTTP " + c.getResponseCode());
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

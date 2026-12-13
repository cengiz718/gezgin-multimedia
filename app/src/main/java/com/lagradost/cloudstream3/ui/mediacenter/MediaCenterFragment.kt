package com.lagradost.cloudstream3.ui.mediacenter

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MediaChannel(
    val name: String,
    val url: String,
    val group: String = "Genel",
    val logo: String? = null,
    val tvgId: String? = null
)

data class EpgProgramme(
    val channelId: String,
    val title: String,
    val start: String,
    val stop: String
)

/** M3U and XMLTV parsers kept separate from the existing CloudStream provider/plugin system. */
object MediaCenterParser {
    fun parseM3u(source: String): List<MediaChannel> {
        val result = mutableListOf<MediaChannel>()
        var name = ""
        var group = "Genel"
        var logo: String? = null
        var id: String? = null
        source.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#EXTINF", true)) {
                name = line.substringAfterLast(',', "İsimsiz kanal").trim()
                group = Regex("group-title=\\\"([^\\\"]*)\\\"").find(line)?.groupValues?.get(1) ?: "Genel"
                logo = Regex("tvg-logo=\\\"([^\\\"]*)\\\"").find(line)?.groupValues?.get(1)
                id = Regex("tvg-id=\\\"([^\\\"]*)\\\"").find(line)?.groupValues?.get(1)
            } else if (line.isNotEmpty() && !line.startsWith("#") &&
                (line.startsWith("http://") || line.startsWith("https://"))) {
                result += MediaChannel(name.ifBlank { line }, line, group, logo, id)
                name = ""; group = "Genel"; logo = null; id = null
            }
        }
        return result
    }

    fun parseXmlTv(xml: String): List<EpgProgramme> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(xml.reader())
        val items = mutableListOf<EpgProgramme>()
        var channel = ""; var title = ""; var start = ""; var stop = ""
        var inTitle = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "programme" -> {
                        channel = parser.getAttributeValue(null, "channel") ?: ""
                        start = parser.getAttributeValue(null, "start") ?: ""
                        stop = parser.getAttributeValue(null, "stop") ?: ""
                        title = ""
                    }
                    "title" -> inTitle = true
                }
                XmlPullParser.TEXT -> if (inTitle) title += parser.text
                XmlPullParser.END_TAG -> when (parser.name) {
                    "title" -> inTitle = false
                    "programme" -> if (channel.isNotBlank() && title.isNotBlank()) {
                        items += EpgProgramme(channel, title.trim(), start, stop)
                    }
                }
            }
            event = parser.next()
        }
        return items
    }
}

class MediaCenterFragment : Fragment() {
    private val prefs by lazy { requireContext().getSharedPreferences("gezgin_media_center", 0) }
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var channelContainer: LinearLayout
    private var channels: List<MediaChannel> = emptyList()
    private var programmes: List<EpgProgramme> = emptyList()

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        val scroll = ScrollView(context)
        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 24)
        }
        scroll.addView(content)
        content.addView(TextView(context).apply {
            text = "GEZGIN MULTIMEDIA  •  MEDYA MERKEZİ"
            textSize = 21f
            setPadding(0, 8, 0, 18)
        })
        status = TextView(context).apply { text = "M3U kanal listesi ve XMLTV EPG bağlantısı ekleyin."; textSize = 14f }
        content.addView(status)

        // User-controlled driving preferences. These are persisted locally and never
        // override Android Auto / CarPlay platform safety rules.
        content.addView(TextView(context).apply {
            text = "ARAÇ VE GÖRÜNÜM TERCİHLERİ"
            textSize = 18f
            setPadding(0, 22, 0, 8)
        })
        fun preferenceSwitch(label: String, key: String, defaultValue: Boolean, description: String) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            val toggle = androidx.appcompat.widget.SwitchCompat(context).apply {
                text = label
                textSize = 15f
                isChecked = prefs.getBoolean(key, defaultValue)
                setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
            }
            row.addView(toggle)
            row.addView(TextView(context).apply {
                text = description
                textSize = 12f
                setPadding(0, 2, 0, 0)
            })
            content.addView(row)
        }
        preferenceSwitch(
            "Sürüş modu",
            "driving_mode_enabled",
            false,
            "Sürücü isteğine bağlıdır. Araç ekranında yalnızca platformun izin verdiği ses ve medya kontrolleri gösterilir."
        )
        preferenceSwitch(
            "Araç bağlantısında otomatik aç",
            "driving_mode_auto_start",
            false,
            "Android Auto bağlantısında sürüş arayüzü tercihini etkinleştirir. Sürüş modu kapalıysa otomatik açılmaz."
        )
        preferenceSwitch(
            "Görsel animasyonlar",
            "visual_effects_enabled",
            true,
            "Hareketli geçişler ve görsel efektler için tercih."
        )
        preferenceSwitch(
            "Arayüz ses efektleri",
            "ui_sound_effects_enabled",
            true,
            "Dokunma ve menü sesleri için tercih."
        )
        channelContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(channelContainer)
        val playlist = field("M3U / M3U8 oynatma listesi URL")
        val epg = field("XMLTV EPG URL")
        content.addView(button("Kanal listesini yükle") { loadPlaylist(playlist.text.toString()) })
        content.addView(button("EPG program rehberini yükle") { loadEpg(epg.text.toString()) })
        content.addView(button("Kayıtlı listeleri göster") { renderChannels() })
        content.addView(TextView(context).apply {
            text = "\nCANLI TV  •  KANAL KATALOĞU"
            textSize = 18f
        })
        content.addView(TextView(context).apply {
            text = "ÜCRETSİZ FİLM • DİZİ • BELGESEL"
            textSize = 18f
        })
        val freePlatforms = listOf(
            "tabii • TRT canlı yayınları ve ücretsiz arşiv" to "https://www.tabii.com/tr",
            "TRT İzle • TRT program ve arşivi" to "https://www.trt.net.tr/",
            "puhutv • ücretsiz dizi ve film seçkisi" to "https://puhutv.com/",
            "YouTube • resmî film, dizi ve belgesel kanalları" to "https://www.youtube.com/",
            "atv • resmî dizi ve program arşivi" to "https://www.atv.com.tr/",
            "Kanal D • resmî dizi ve program arşivi" to "https://www.kanald.com.tr/",
            "Show TV • resmî dizi ve program arşivi" to "https://www.showtv.com.tr/",
            "NOW • resmî dizi ve program arşivi" to "https://www.nowtv.com.tr/",
            "Kanal 7 / izle7 • resmî yayın arşivi" to "https://www.izle7.com/",
            "DMAX • belgesel ve programlar" to "https://www.dmax.com.tr/",
            "TRT Çocuk • çocuk içerikleri" to "https://www.trtcocuk.net.tr/",
            "TRT Belgesel • belgesel içerikleri" to "https://www.trtbelgesel.com.tr/"
        )
        freePlatforms.forEach { (label, url) ->
            content.addView(button(label) { openPlatform(url) })
        }
        content.addView(TextView(context).apply {
            text = "Not: Ücretsiz erişim platforma ve içeriğe göre değişebilir. Bazı içerikler üyelik, reklam veya ücretli paket isteyebilir. Uygulama yalnızca resmî platformu açar; yayın bağlantılarını kopyalamaz."
            textSize = 12f
            setPadding(0, 8, 0, 12)
        })
        content.addView(TextView(context).apply {
            text = "ABONELİK GEREKTİREN PLATFORMLAR"
            textSize = 18f
        })
        content.addView(button("Netflix'i aç") { openPlatform("https://www.netflix.com/") })
        content.addView(button("Prime Video'yu aç") { openPlatform("https://www.primevideo.com/") })
        content.addView(button("Disney+'ı aç") { openPlatform("https://www.disneyplus.com/") })
        content.addView(TextView(context).apply {
            text = "TRT 1  •  TRT Haber  •  TRT Spor  •  TRT Belgesel\nKanal D  •  Show TV  •  ATV  •  NOW  •  Star TV\nTV8  •  Habertürk  •  NTV  •  CNN Türk\n\nCANLI RADYO\nTRT FM  •  TRT Nağme  •  TRT Türkü  •  Radyo 1\nPowerTürk  •  Kral FM  •  Slow Türk  •  NTV Radyo\n\nPODCAST\nRSS podcast akışı desteği sonraki aşamada eklenecek."
            textSize = 14f
            setPadding(0, 8, 0, 18)
        })
        content.addView(TextView(context).apply {
            text = "\nİSLAMİ YAŞAM • DİNİ YAYINLAR"
            textSize = 19f
        })
        val islamicSources = listOf(
            "Diyanet • Kur'an-ı Kerim ve mealler" to "https://kuran.diyanet.gov.tr/",
            "Diyanet • Hadislerle İslam" to "https://hadislerleislam.diyanet.gov.tr/",
            "Diyanet TV • canlı ve arşiv yayınları" to "https://www.diyanet.tv/",
            "Diyanet Radyo" to "https://radyo.diyanet.gov.tr/",
            "TRT Diyanet Çocuk" to "https://www.trtcocuk.net.tr/",
            "Kur'an Radio • canlı tilavet" to "https://www.youtube.com/results?search_query=Kuran+tilaveti+canli",
            "İslami sohbet ve vaaz yayınları" to "https://www.youtube.com/results?search_query=islami+sohbet+vaaz",
            "Siyer ve peygamber kıssaları" to "https://www.youtube.com/results?search_query=siyer+peygamber+kıssaları",
            "İlahiler ve ezgiler" to "https://www.youtube.com/results?search_query=ilahiler",
            "Namaz vakitleri • Adıyaman" to "https://namazvakitleri.diyanet.gov.tr/",
            "Ramazan İmsakiyesi • Diyanet resmi vakitleri" to "https://namazvakitleri.diyanet.gov.tr/",
            "Ramazan İmsakiyesi • 30 günlük çizelge" to "https://www.vakitbul.tr/imsakiye",
            "Hicri takvim ve dini günler" to "https://www.diyanet.gov.tr/"
        )
        islamicSources.forEach { (label, url) -> content.addView(button(label) { openPlatform(url.trim()) }) }
        content.addView(TextView(context).apply {
            text = "Kur'an, meal, tefsir, hadis, ilmihal, siyer, sahabe hayatı, çocuklara dini eğitim, ilahi, sohbet ve canlı dini yayınlar bu bölümde toplanır. Yayınlar ilgili kurumların resmî sayfalarından açılır."
            textSize = 12f
            setPadding(0, 4, 0, 12)
        })

        content.addView(TextView(context).apply {
            text = "GÜNCEL BİLGİLER • HABER • HAVA • PİYASA"
            textSize = 19f
        })
        val infoSources = listOf(
            "TRT Haber • son dakika haber akışı" to "https://www.trthaber.com/sondakika_articles.rss",
            "TRT Haber • ekonomi haberleri" to "https://www.trthaber.com/ekonomi_articles.rss",
            "TRT Haber • dünya haberleri" to "https://www.trthaber.com/dunya_articles.rss",
            "NTV • haber akışı" to "https://www.ntv.com.tr/son-dakika.rss",
            "CNN Türk • haber akışı" to "https://www.cnnturk.com/feed/rss/all/news",
            "Hava durumu • Adıyaman" to "https://www.mgm.gov.tr/tahmin/il-ve-ilceler.aspx?il=ADIYAMAN",
            "Hava durumu • Open-Meteo harita ve tahmin" to "https://open-meteo.com/",
            "Döviz kurları • güncel referans verileri" to "https://frankfurter.dev/tr/",
            "Altın fiyatları • canlı piyasa ekranı" to "https://www.haremaltin.com/",
            "Namaz vakitleri • Diyanet" to "https://namazvakitleri.diyanet.gov.tr/"
        )
        infoSources.forEach { (label, url) -> content.addView(button(label) { openPlatform(url) }) }
        content.addView(TextView(context).apply {
            text = "Bilgi notu: Döviz referans kurları merkez bankası kaynaklarının yayımladığı verilere dayanır; anlık banka alış-satış fiyatı değildir. Altın fiyatları piyasa ve kuyumcuya göre değişebilir. Hava tahmini ve namaz vakitleri için kaynak kurumun güncel verisi esas alınmalıdır."
            textSize = 12f
            setPadding(0, 4, 0, 16)
        })

        content.addView(TextView(context).apply {
            text = "CANLI BİLGİ PANOSU"
            textSize = 19f
        })
        val cityField = field("İl adı (varsayılan: Adıyaman)").apply { setText("Adıyaman") }
        val liveOutput = TextView(context).apply { text = "Hava, döviz ve namaz vakitlerini uygulama içinde yenileyin."; textSize = 14f }
        content.addView(button("Hava durumunu getir") {
            loadLive(liveOutput, "Hava durumu yükleniyor…") {
                val city = java.net.URLEncoder.encode(cityField.text.toString().ifBlank { "Adıyaman" }, "UTF-8")
                val geo = JSONObject(URL("https://geocoding-api.open-meteo.com/v1/search?name=" + city + "&count=1&language=tr&format=json").readText())
                val place = geo.optJSONArray("results")?.optJSONObject(0) ?: throw IllegalStateException("İl bulunamadı")
                val weather = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=" + place.getDouble("latitude") + "&longitude=" + place.getDouble("longitude") + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,precipitation&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=3&timezone=auto").readText())
                val c = weather.getJSONObject("current")
                val d = weather.getJSONObject("daily")
                var result = "📍 " + place.optString("name") + "\nSıcaklık: " + c.optDouble("temperature_2m") + " °C\nHissedilen: " + c.optDouble("apparent_temperature") + " °C\nNem: %" + c.optInt("relative_humidity_2m") + "\nRüzgâr: " + c.optDouble("wind_speed_10m") + " km/sa\nYağış: " + c.optDouble("precipitation") + " mm\n\n3 günlük tahmin:"
                for (i in 0 until minOf(3, d.getJSONArray("time").length())) {
                    result += "\n" + d.getJSONArray("time").getString(i) + ": " + d.getJSONArray("temperature_2m_min").getDouble(i) + "° / " + d.getJSONArray("temperature_2m_max").getDouble(i) + "° • Yağış % " + d.getJSONArray("precipitation_probability_max").getInt(i)
                }
                result + "\nKaynak: Open-Meteo"
            }
        })
        content.addView(button("Döviz kurlarını yenile") {
            loadLive(liveOutput, "Döviz kurları yükleniyor…") {
                val j = JSONObject(URL("https://api.frankfurter.dev/v1/latest?base=USD&symbols=TRY,EUR,GBP").readText())
                val rates = j.getJSONObject("rates")
                "USD/TRY: " + rates.optDouble("TRY") + "\nEUR/TRY: " + rates.optDouble("EUR") + "\nGBP/TRY: " + rates.optDouble("GBP") + "\nTarih: " + j.optString("date") + "\nReferans kurudur; banka alış-satış fiyatı değildir."
            }
        })
        content.addView(button("Haber başlıklarını yenile") {
            loadLive(liveOutput, "Haberler yükleniyor…") {
                readRss("https://www.trthaber.com/sondakika_articles.rss").take(12).mapIndexed { i, item -> (i + 1).toString() + ". " + item.first }.joinToString("\n\n")
            }
        })
        content.addView(button("Namaz vakitlerini getir") {
            loadLive(liveOutput, "Namaz vakitleri yükleniyor…") {
                val city = java.net.URLEncoder.encode(cityField.text.toString().ifBlank { "Adıyaman" }, "UTF-8")
                val j = JSONObject(URL("https://api.aladhan.com/v1/timingsByCity?city=" + city + "&country=Turkey&method=13").readText()).getJSONObject("data")
                val t = j.getJSONObject("timings")
                "📅 " + j.getJSONObject("date").optString("readable") + "\nİmsak: " + t.optString("Fajr") + "\nGüneş: " + t.optString("Sunrise") + "\nÖğle: " + t.optString("Dhuhr") + "\nİkindi: " + t.optString("Asr") + "\nAkşam: " + t.optString("Maghrib") + "\nYatsı: " + t.optString("Isha") + "\nAlAdhan hesaplama servisi; Diyanet resmî vakti değildir."
            }
        })
        content.addView(liveOutput)

        content.addView(TextView(context).apply { text = "PODCAST • RSS"; textSize = 19f })
        val podcastUrl = field("Podcast RSS / Atom adresi")
        val podcastList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(button("Podcast yayınlarını yükle") {
            val feed = podcastUrl.text.toString().trim()
            if (feed.isBlank()) status.text = "Podcast RSS bağlantısı girin."
            else loadLive(status, "Podcast yükleniyor…") {
                val items = readRss(feed)
                require(items.isNotEmpty()) { "Akışta yayın bulunamadı." }
                requireActivity().runOnUiThread {
                    podcastList.removeAllViews()
                    items.take(30).forEach { item -> podcastList.addView(button(item.first) { if (item.second.isNotBlank()) openPlatform(item.second) }) }
                }
                "Podcast akışından " + items.size + " yayın bulundu."
            }
        })
        content.addView(podcastList)

        content.addView(TextView(context).apply { text = "XTREAM CODES • IPTV"; textSize = 19f })
        val xtreamHost = field("Xtream sunucu adresi (https://sunucu:port)")
        val xtreamUser = field("Xtream kullanıcı adı")
        val xtreamPass = field("Xtream şifresi")
        content.addView(button("Xtream M3U listesini yükle") {
            val host = xtreamHost.text.toString().trim().trimEnd('/')
            val user = xtreamUser.text.toString().trim()
            val pass = xtreamPass.text.toString().trim()
            if (!(host.startsWith("https://") || host.startsWith("http://")) || user.isBlank() || pass.isBlank()) status.text = "Sunucu, kullanıcı adı ve şifre girin."
            else loadPlaylist(host + "/get.php?username=" + java.net.URLEncoder.encode(user, "UTF-8") + "&password=" + java.net.URLEncoder.encode(pass, "UTF-8") + "&type=m3u_plus&output=ts")
        })

        content.addView(TextView(context).apply {
            text = "HARİCİ KATALOG VE EKLENTİ KAYNAKLARI"
            textSize = 19f
            setPadding(0, 18, 0, 8)
        })
        content.addView(button("Nuvio eklenti manifestini aç") { openPlatform("https://repo.bigbullapp.com/nuvio/manifest.json") })
        content.addView(button("BigBull canlı katalog manifestini aç") { openPlatform("https://katalog.bigbullapp.com/live/manifest.json") })
        content.addView(button("BigBull rozet kataloğunu aç") { openPlatform("https://bigbullapp.github.io/badges/bigbull-badges.json") })
        content.addView(TextView(context).apply {
            text = "Bu adresler Nuvio / Stremio uyumlu manifest ve katalog kaynaklarıdır; CloudStream repo.json eklentisi değildir. Kaynakları ayrı tutuyoruz; bu sürümde doğrudan Nuvio eklenti çalıştırıcısı bulunduğu anlamına gelmez."
            textSize = 12f
            setPadding(0, 4, 0, 12)
        })
        prefs.getString("m3u", null)?.takeIf { it.isNotBlank() }?.let { loadPlaylist(it) }
        prefs.getString("epg", null)?.takeIf { it.isNotBlank() }?.let { loadEpg(it) }
        return scroll
    }


    private fun parseXmlTvTime(value: String): Long? {
        return runCatching {
            SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).parse(value.trim())?.time
        }.getOrNull()
    }

    private fun loadLive(target: TextView, loading: String, request: () -> String) {
        target.text = loading
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { request() } }
                .onSuccess { target.text = it }
                .onFailure { target.text = "Veri alınamadı: " + (it.message ?: "Bağlantı hatası") }
        }
    }

    private fun readRss(url: String): List<Pair<String, String>> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(URL(url).openStream().reader())
        val items = mutableListOf<Pair<String, String>>()
        var inItem = false
        var inTitle = false
        var inLink = false
        var title = ""
        var link = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.lowercase(Locale.ROOT)) {
                    "item", "entry" -> { inItem = true; title = ""; link = "" }
                    "title" -> if (inItem) inTitle = true
                    "link" -> if (inItem) {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank()) link = href else inLink = true
                    }
                    "enclosure", "content" -> if (inItem) {
                        val mediaUrl = parser.getAttributeValue(null, "url")
                        if (!mediaUrl.isNullOrBlank()) link = mediaUrl
                    }
                }
                XmlPullParser.TEXT -> if (inItem) {
                    if (inTitle) title += parser.text
                    if (inLink) link += parser.text
                }
                XmlPullParser.END_TAG -> when (parser.name.lowercase(Locale.ROOT)) {
                    "title" -> inTitle = false
                    "link" -> inLink = false
                    "item", "entry" -> { if (title.isNotBlank()) items += title.trim() to link.trim(); inItem = false }
                }
            }
            event = parser.next()
        }
        return items
    }

    private fun openPlatform(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            status.text = "Uygulama açılamadı: ${it.message ?: "Bilinmeyen hata"}"
        }
    }

    private fun field(hintText: String) = EditText(requireContext()).apply {
        hint = hintText
        setSingleLine(true)
        setText(prefs.getString(if (hintText.startsWith("M3U")) "m3u" else "epg", ""))
        content.addView(this)
    }

    private fun button(label: String, action: () -> Unit) = Button(requireContext()).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun loadPlaylist(raw: String) {
        val url = raw.trim()
        if (url.isBlank()) { status.text = "Önce M3U bağlantısı girin."; return }
        status.text = "Kanal listesi yükleniyor…"
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { URL(url).readText() }
            }.onSuccess { data ->
                channels = MediaCenterParser.parseM3u(data)
                prefs.edit().putString("m3u", url).apply()
                status.text = "${channels.size} kanal bulundu."
                renderChannels()
            }.onFailure { status.text = "M3U yüklenemedi: ${it.message ?: "Bağlantı hatası"}" }
        }
    }

    private fun loadEpg(raw: String) {
        val url = raw.trim()
        if (url.isBlank()) { status.text = "Önce XMLTV EPG bağlantısı girin."; return }
        status.text = "EPG rehberi yükleniyor…"
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { MediaCenterParser.parseXmlTv(URL(url).readText()) }
            }.onSuccess { data ->
                programmes = data
                prefs.edit().putString("epg", url).apply()
                status.text = "${programmes.size} program kaydı yüklendi."
                renderChannels()
            }.onFailure { status.text = "EPG yüklenemedi: ${it.message ?: "XMLTV biçimi veya bağlantı hatası"}" }
        }
    }

    private fun renderChannels() {
        channelContainer.removeAllViews()
        status.text = "${channels.size} kanal • ${programmes.size} EPG kaydı"
        channels.forEach { channel ->
            val channelPrograms = programmes.filter { it.channelId == channel.tvgId }
            val currentTime = System.currentTimeMillis()
            val current = channelPrograms.firstOrNull {
                val start = parseXmlTvTime(it.start)
                val stop = parseXmlTvTime(it.stop)
                start != null && stop != null && currentTime in start until stop
            }
            val next = channelPrograms.filter { (parseXmlTvTime(it.start) ?: Long.MIN_VALUE) > currentTime }
                .minByOrNull { parseXmlTvTime(it.start) ?: Long.MAX_VALUE }
            channelContainer.addView(TextView(requireContext()).apply {
                text = "${channel.name}\n${channel.group}" +
                    (current?.let { "\nŞimdi: ${it.title}" } ?: "\nŞu anda yayın bilgisi yok") +
                    (next?.let { "\nSırada: ${it.title} (${it.start})" } ?: "")
                textSize = 15f
                setPadding(12, 14, 12, 14)
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(channel.url), "video/*")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(Intent.createChooser(intent, "Kanalı oynat"))
                    }.onFailure {
                        status.text = "Bu yayın açılamadı: " + (it.message ?: "oynatıcı bulunamadı")
                    }
                }
            })
        }
    }
}

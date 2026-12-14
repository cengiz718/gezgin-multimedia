package com.lagradost.cloudstream3.ui.mediacenter

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.content.ActivityNotFoundException
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.net.Uri
import android.provider.DocumentsContract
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
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.player.ExtractorLinkGenerator
import com.lagradost.cloudstream3.ui.player.GeneratorPlayer
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.UIHelper.navigate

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

data class PodcastEpisode(
    val title: String,
    val mediaUrl: String,
    val pageUrl: String = ""
)

/** Lightweight black-and-gold GPS speed dial. */
class GpsSpeedDialView(context: android.content.Context) : View(context) {
    private val gold = 0xFFFFC857.toInt()
    private val muted = 0xFF9A9A9A.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var speed = 0f

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0f, 240f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height * 0.78f
        val radius = minOf(width * 0.40f, height * 0.72f)
        val bounds = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 12f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF303030.toInt()
        canvas.drawArc(bounds, 135f, 270f, false, paint)
        paint.color = gold
        paint.strokeWidth = 8f
        canvas.drawArc(bounds, 135f, 270f * speed / 240f, false, paint)
        for (i in 0..12) {
            val angle = Math.toRadians((135 + i * 22.5).toDouble())
            val inner = radius - 18f
            val outer = radius - if (i % 3 == 0) 2f else 8f
            paint.color = if (i % 3 == 0) gold else muted
            paint.strokeWidth = if (i % 3 == 0) 4f else 2f
            canvas.drawLine(cx + kotlin.math.cos(angle).toFloat() * inner,
                cy + kotlin.math.sin(angle).toFloat() * inner,
                cx + kotlin.math.cos(angle).toFloat() * outer,
                cy + kotlin.math.sin(angle).toFloat() * outer, paint)
        }
        val needle = Math.toRadians(135.0 + 270.0 * speed / 240.0)
        paint.color = gold
        paint.strokeWidth = 6f
        canvas.drawLine(cx, cy, cx + kotlin.math.cos(needle).toFloat() * (radius - 30f),
            cy + kotlin.math.sin(needle).toFloat() * (radius - 30f), paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, 10f, paint)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = 0xFFFFFFFF.toInt()
        paint.textSize = 52f
        canvas.drawText(speed.toInt().toString(), cx, cy - 12f, paint)
        paint.color = gold
        paint.textSize = 17f
        canvas.drawText("km/sa", cx, cy + 18f, paint)
        paint.color = muted
        paint.textSize = 13f
        for (i in 0..4) {
            val angle = Math.toRadians((135 + i * 67.5).toDouble())
            canvas.drawText((i * 60).toString(),
                cx + kotlin.math.cos(angle).toFloat() * (radius - 42f),
                cy + kotlin.math.sin(angle).toFloat() * (radius - 42f) + 5f, paint)
        }
    }
}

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
    private val playlistFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadPlaylistFile(uri)
    }
    private val localMediaPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openLocalMedia(uri)
    }
    private val networkTreePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                requireContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            prefs.edit().putString("network_tree_uri", uri.toString()).apply()
            showNetworkFolder(uri, null)
        }
    }
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var channelContainer: LinearLayout
    private var channels: List<MediaChannel> = emptyList()
    private var programmes: List<EpgProgramme> = emptyList()
    private var locationManager: LocationManager? = null
    private var sensorManager: SensorManager? = null
    private var ambientSensor: Sensor? = null
    private var ambientTemperatureText: TextView? = null
    private var compassText: TextView? = null
    private var lastAzimuth = 0f
    private val vehicleSensors = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_AMBIENT_TEMPERATURE -> {
                    ambientTemperatureText?.text = String.format(Locale("tr", "TR"), "Telefon çevre sensörü: %.1f °C", event.values[0])
                }
                Sensor.TYPE_ORIENTATION -> {
                    lastAzimuth = (event.values[0] + 360f) % 360f
                    compassText?.text = String.format(Locale("tr", "TR"), "Pusula: %.0f°", lastAzimuth)
                }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    private var speedListener: LocationListener? = null
    private var tripStartedAt = 0L
    private var tripDistanceMeters = 0.0
    private var maxSpeedKmh = 0f
    private var lastTripLocation: Location? = null
    private lateinit var speedometerDial: GpsSpeedDialView
    private lateinit var speedValueView: TextView
    private lateinit var tripStatsView: TextView
    private lateinit var speedStartButton: Button
    private val gpsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) startGpsSpeedometer()
        else speedValueView.text = "GPS izni verilmedi"
    }

    private fun requestGpsPermissionAndStart() {
        val ctx = context ?: return
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) startGpsSpeedometer() else gpsPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    @Suppress("MissingPermission")
    private fun startGpsSpeedometer() {
        val ctx = context ?: return
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return
        try {
            val manager = ctx.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
            locationManager = manager
            tripStartedAt = System.currentTimeMillis()
            lastTripLocation = null
            val listener = LocationListener { location ->
                val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
                lastTripLocation?.let { previous ->
                    val delta = previous.distanceTo(location).toDouble()
                    if (delta in 0.5..500.0) tripDistanceMeters += delta
                }
                lastTripLocation = location
                maxSpeedKmh = maxOf(maxSpeedKmh, speedKmh)
                speedValueView?.text = String.format(Locale("tr", "TR"), "%.0f km/sa", speedKmh)
                speedometerDial.setSpeed(speedKmh)
                val elapsed = ((System.currentTimeMillis() - tripStartedAt) / 1000L).coerceAtLeast(1L)
                val average = (tripDistanceMeters / elapsed * 3.6).toFloat()
                val mm = elapsed / 60
                val ss = elapsed % 60
                tripStatsView.text = String.format(Locale("tr", "TR"), "Ortalama: %.1f km/sa   •   En yüksek: %.0f km/sa\nMesafe: %.2f km   •   Süre: %02d:%02d", average, maxSpeedKmh, tripDistanceMeters / 1000.0, mm, ss)
            }
            speedListener = listener
            val provider = if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            manager.requestLocationUpdates(provider, 1000L, 1f, listener)
            speedStartButton.text = "GPS hız ölçümü çalışıyor"
        } catch (e: Exception) {
            speedValueView?.text = "GPS başlatılamadı"
            tripStatsView?.text = e.localizedMessage ?: "Konum sağlayıcısı kullanılamıyor."
        }
    }

    private fun stopGpsSpeedometer() {
        try { speedListener?.let { locationManager?.removeUpdates(it) } } catch (_: Exception) { }
        speedListener = null
        locationManager = null
        speedStartButton?.text = "GPS hız ölçümünü başlat"
    }

    private fun resetTripStats() {
        tripStartedAt = System.currentTimeMillis()
        tripDistanceMeters = 0.0
        maxSpeedKmh = 0f
        lastTripLocation = null
        tripStatsView?.text = "Ortalama: -- km/sa   •   En yüksek: 0 km/sa\nMesafe: 0,00 km   •   Süre: 00:00"
    }

    private fun openYandexMaps(search: String?) {
        val uri = if (search.isNullOrBlank()) {
            Uri.parse("yandexmaps://maps.yandex.com/")
        } else {
            Uri.parse("yandexmaps://maps.yandex.com/?text=" + Uri.encode(search))
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            status.text = "Yandex Maps bulunamadı; Google Maps yedek olarak açılıyor."
            openGoogleMaps(search)
        }
    }

    private fun openGoogleMaps(search: String?) {
        val encoded = Uri.encode(search.orEmpty())
        val appUri = if (search.isNullOrBlank()) {
            Uri.parse("geo:0,0")
        } else {
            Uri.parse("geo:0,0?q=$encoded")
        }
        try {
            val appIntent = Intent(Intent.ACTION_VIEW, appUri).apply {
                setPackage("com.google.android.apps.maps")
            }
            startActivity(appIntent)
        } catch (_: ActivityNotFoundException) {
            val webUri = if (search.isNullOrBlank()) {
                Uri.parse("https://www.google.com/maps")
            } else {
                Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
            }
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
                .onFailure { status.text = "Yandex ve Google Maps açılamadı." }
        }
    }

    private fun showGoogleOfflineInstructions() {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Google Maps çevrimdışı harita")
            .setMessage(
                "1. Google Maps'i açın.\n" +
                "2. Profil fotoğrafınıza dokunun.\n" +
                "3. Çevrimdışı haritalar → Kendi haritanı seç bölümüne girin.\n" +
                "4. Adıyaman veya ihtiyacınız olan bölgeyi seçip indirin.\n\n" +
                "İndirilen alanlarda temel harita ve araç rotası çevrimdışı kullanılabilir. Trafik, toplu taşıma ve alternatif rota gibi çevrimiçi bilgiler internet gerektirir."
            )
            .setNegativeButton("Kapat", null)
            .setPositiveButton("Google Maps'i aç") { _, _ -> openGoogleMaps(null) }
            .show()
    }

    private fun openYandexSearch() {
        val destination = EditText(requireContext()).apply {
            hint = "Yer, adres veya işletme adı"
            setSingleLine(true)
        }
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Yandex Maps'te ara")
            .setView(destination)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Ara") { _, _ ->
                val query = destination.text?.toString()?.trim().orEmpty()
                if (query.isNotBlank()) openYandexMaps(query)
            }
            .show()
    }

    private fun showYandexOfflineInstructions() {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Yandex çevrimdışı harita")
            .setMessage(
                "1. Yandex Maps'i açın.\n" +
                "2. Profil simgesine dokunun.\n" +
                "3. Çevrimdışı haritalar bölümüne girin.\n" +
                "4. Adıyaman veya ihtiyacınız olan bölgeyi aratıp indirin.\n\n" +
                "İndirme tamamlandıktan sonra Yandex Maps, internet bağlantısı olmadığında indirilen bölgelerde çevrimdışı harita ve araç rotası sunabilir. Trafik bilgisi ve yol olayları çevrimdışında kullanılamaz."
            )
            .setNegativeButton("Daha sonra", null)
            .setPositiveButton("Yandex Maps'i aç") { _, _ -> openYandexMaps(null) }
            .show()
    }

    private fun openOsmAnd(search: String? = null) {
        val geoUri = if (search.isNullOrBlank()) Uri.parse("geo:0,0")
            else Uri.parse("geo:0,0?q=" + Uri.encode(search))
        try {
            val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                setPackage("net.osmand")
            }
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            status.text = "OsmAnd yüklü değil; Google Play sayfası açılıyor."
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=net.osmand")))
            }.onFailure { status.text = "OsmAnd açılamadı." }
        }
    }

    private fun openOsmAndSearch() {
        val destination = EditText(requireContext()).apply {
            hint = "Adres, şehir veya hedef"
            setSingleLine(true)
        }
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("OsmAnd çevrimdışı navigasyon")
            .setView(destination)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Navigasyonu aç") { _, _ ->
                val query = destination.text?.toString()?.trim().orEmpty()
                if (query.isNotBlank()) openOsmAnd(query) else openOsmAnd()
            }
            .show()
    }

    private fun showOsmAndOfflineInstructions() {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Ücretsiz OsmAnd çevrimdışı harita")
            .setMessage(
                "1. OsmAnd uygulamasını yükleyip açın.\n" +
                "2. Menü → Haritalar ve Kaynaklar → İndirilenler bölümüne girin.\n" +
                "3. İhtiyacınız olan ülke veya bölge haritasını indirin. Ücretsiz sürümde indirme sınırları bulunabilir; uygulamadaki güncel sınırı kontrol edin.\n" +
                "4. İndirme tamamlanınca GPS ile internet olmadan adres arayıp araç rotası oluşturabilirsiniz.\n\n" +
                "Harita güncellemelerini ve hedef aramasını önceden internet varken yapmanız önerilir. Canlı trafik internet gerektirir."
            )
            .setNegativeButton("Kapat", null)
            .setPositiveButton("OsmAnd'i aç") { _, _ -> openOsmAnd() }
            .show()
    }

    private fun openOrganicMaps(search: String? = null) {
        val uri = if (search.isNullOrBlank()) Uri.parse("geo:0,0")
            else Uri.parse("geo:0,0?q=" + Uri.encode(search))
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("app.organicmaps")
            })
        } catch (_: ActivityNotFoundException) {
            status.text = "Organic Maps yüklü değil; ücretsiz indirme sayfası açılıyor."
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=app.organicmaps")))
            }.onFailure { status.text = "Organic Maps açılamadı." }
        }
    }

    private fun showOrganicMapsOfflineInstructions() {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Ücretsiz çevrimdışı navigasyon")
            .setMessage(
                "1. Organic Maps'i ücretsiz yükleyin.\n" +
                "2. Uygulamayı internet bağlantısı varken açın.\n" +
                "3. Türkiye haritasını veya kullanacağınız bölgeyi indirin.\n" +
                "4. Harita indikten sonra adres arama ve araç rotası internet olmadan çalışır.\n\n" +
                "Organic Maps resmî mağaza açıklamasına göre ücretsiz, reklamsızdır ve sınırsız çevrimdışı harita indirmeyi destekler. Harita verileri OpenStreetMap tabanlıdır."
            )
            .setNegativeButton("Kapat", null)
            .setPositiveButton("Organic Maps'i aç") { _, _ -> openOrganicMaps() }
            .show()
    }

    private fun registerVehicleSensors() {
        val ctx = context ?: return
        sensorManager = ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as SensorManager
        ambientSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)
        if (ambientSensor == null) {
            ambientTemperatureText?.text = "Telefon sıcaklık sensörü bu cihazda bulunmuyor."
        } else {
            sensorManager?.registerListener(vehicleSensors, ambientSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        @Suppress("DEPRECATION")
        val orientation = sensorManager?.getDefaultSensor(Sensor.TYPE_ORIENTATION)
        if (orientation != null) sensorManager?.registerListener(vehicleSensors, orientation, SensorManager.SENSOR_DELAY_UI)
        else compassText?.text = "Pusula sensörü bulunmuyor."
    }

    private fun unregisterVehicleSensors() {
        sensorManager?.unregisterListener(vehicleSensors)
    }

    override fun onStart() {
        super.onStart()
        registerVehicleSensors()
    }

    override fun onStop() {
        stopGpsSpeedometer()
        unregisterVehicleSensors()
        super.onStop()
    }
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
        content.addView(TextView(context).apply {
            text = "DİJİTAL ARAÇ KADRANI"
            textSize = 19f
            setPadding(0, 18, 0, 6)
        })
        speedometerDial = GpsSpeedDialView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (230 * resources.displayMetrics.density).toInt()
            )
        }
        content.addView(speedometerDial)
        speedValueView = TextView(context).apply {
            text = "0 km/sa"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 4)
        }
        content.addView(speedValueView)
        tripStatsView = TextView(context).apply {
            text = "Ortalama: -- km/sa   •   En yüksek: -- km/sa\nMesafe: 0,00 km   •   Süre: 00:00"
            textSize = 14f
            setPadding(0, 2, 0, 8)
        }
        content.addView(tripStatsView)
        speedStartButton = button("GPS hız ölçümünü başlat") { requestGpsPermissionAndStart() }
        content.addView(speedStartButton)
        content.addView(button("Yolculuk verilerini sıfırla") { resetTripStats() })
        content.addView(TextView(context).apply {
            text = "Hız, telefon GPS verisinden tahmin edilir; tünel ve zayıf sinyalde doğruluk düşebilir. Araç göstergesi veya OBD-II ölçümü değildir. Telefonu sürüş sırasında elle kullanmayın."
            textSize = 12f
            setPadding(0, 4, 0, 14)
        })
        content.addView(TextView(context).apply {
            text = "ARAÇ DURUMU VE SENSÖRLER"
            textSize = 18f
            setPadding(0, 16, 0, 6)
        })
        ambientTemperatureText = TextView(context).apply {
            text = "Telefon sıcaklık sensörü aranıyor…"
            textSize = 15f
        }
        content.addView(ambientTemperatureText)
        compassText = TextView(context).apply { text = "Pusula: --°"; textSize = 15f }
        content.addView(compassText)
        content.addView(TextView(context).apply {
            text = "Kabin ve dış ortam sıcaklığı için araçtan veri gerekir. Telefon sıcaklık sensörü varsa yalnızca telefonun bulunduğu çevreyi ölçer."
            textSize = 12f
            setPadding(0, 4, 0, 8)
        })
        content.addView(TextView(context).apply {
            text = "Yandex HARİTA VE NAVİGASYON"
            textSize = 18f
            setPadding(0, 14, 0, 6)
        })
        content.addView(button("Yandex Maps — ana harita") { openYandexMaps(null) })
        content.addView(button("Yandex Maps — yer / adres ara") { openYandexSearch() })
        content.addView(button("Yandex çevrimdışı harita indir") { showYandexOfflineInstructions() })
        content.addView(button("Google Maps — yedek harita") { openGoogleMaps(null) })
        content.addView(button("Google çevrimdışı harita indir") { showGoogleOfflineInstructions() })
        content.addView(button("Organic Maps — ücretsiz çevrimdışı navigasyon") { openOrganicMaps() })
        content.addView(button("Organic Maps — adres / hedef ara") {
            val destination = EditText(context).apply { hint = "Adres veya hedef"; setSingleLine(true) }
            androidx.appcompat.app.AlertDialog.Builder(context)
                .setTitle("Organic Maps'te hedef ara")
                .setView(destination)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Ara") { _, _ ->
                    destination.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { openOrganicMaps(it) }
                }.show()
        })
        content.addView(button("Organic Maps — ücretsiz harita indir") { showOrganicMapsOfflineInstructions() })
        content.addView(button("OsmAnd — alternatif navigasyon") { openOsmAnd() })
        content.addView(button("OsmAnd — adres / hedef ara") { openOsmAndSearch() })
        content.addView(button("OsmAnd — harita indirme") { showOsmAndOfflineInstructions() })
        content.addView(TextView(context).apply {
            text = "Öncelikli harita Yandex, yedek Google Maps'tir. Tamamen ücretsiz ve sınırsız çevrimdışı harita indirme için Organic Maps önerilir. OsmAnd alternatif olarak sunulur. Haritaları yola çıkmadan önce indirin."
            textSize = 12f
            setPadding(0, 4, 0, 14)
        })

        status = TextView(context).apply { text = "M3U kanal listesi ve XMLTV EPG bağlantısı ekleyin."; textSize = 14f }
        content.addView(status)

        channelContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(channelContainer)
        val playlist = field("M3U / M3U8 oynatma listesi URL").apply { setText(prefs.getString("m3u", "")) }
        val epg = field("XMLTV EPG URL").apply { setText(prefs.getString("epg", "")) }
        content.addView(button("Kanal listesini yükle") { loadPlaylist(playlist.text.toString()) })
        content.addView(button("Cihazdan M3U / M3U8 dosyası seç") {
            playlistFilePicker.launch(arrayOf("*/*"))
        })
        content.addView(button("EPG program rehberini yükle") { loadEpg(epg.text.toString()) })
        content.addView(button("Kayıtlı listeleri göster") { renderChannels() })
        content.addView(TextView(context).apply {
            text = "TELEFON / TABLET / USB • YEREL MEDYA"
            textSize = 18f
            setPadding(0, 18, 0, 6)
        })
        content.addView(button("Cihazdan video veya ses dosyası aç") {
            localMediaPicker.launch(arrayOf("video/*", "audio/*"))
        })
        val networkFiles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = "network_media_list"
        }
        content.addView(button("Ağ / USB klasörü seç (SMB-WebDAV sağlayıcısı desteklenirse)") {
            networkTreePicker.launch(null)
        })
        content.addView(button("Son ağ klasörünü yeniden aç") {
            val saved = prefs.getString("network_tree_uri", null)
            if (saved.isNullOrBlank()) status.text = "Önce ağ / USB klasörü seçin."
            else showNetworkFolder(Uri.parse(saved), null)
        })
        content.addView(networkFiles)
        content.addView(TextView(context).apply {
            text = "Dosya seçici Android'in güvenli belge erişimini kullanır. Uygulama tüm depolama alanını taramaz; seçtiğiniz dosyayı dahili oynatıcıda açar."
            textSize = 12f
            setPadding(0, 2, 0, 10)
        })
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
                readRss("https://www.trthaber.com/sondakika_articles.rss").take(12).mapIndexed { i, item -> (i + 1).toString() + ". " + item.title }.joinToString("\n\n")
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
                    items.take(30).forEach { item ->
                        if (item.mediaUrl.isNotBlank()) {
                            podcastList.addView(button("▶ ${item.title}") { playInApp(item.title, item.mediaUrl) })
                        } else {
                            podcastList.addView(TextView(requireContext()).apply {
                                text = "${item.title} • Bu bölümde doğrudan ses dosyası (enclosure) bulunamadı."
                                textSize = 13f
                                setPadding(8, 10, 8, 10)
                            })
                        }
                    }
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
        val addonOutput = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(button("Nuvio eklenti kataloğunu yükle") {
            loadAddonManifest("https://repo.bigbullapp.com/nuvio/manifest.json", addonOutput)
        })
        content.addView(button("BigBull canlı katalog manifestini yükle") {
            loadAddonManifest("https://katalog.bigbullapp.com/live/manifest.json", addonOutput)
        })
        content.addView(button("BigBull rozet manifestini incele") {
            loadAddonManifest("https://bigbullapp.github.io/badges/bigbull-badges.json", addonOutput)
        })
        content.addView(TextView(context).apply {
            text = "Manifestler ayrı bir eklenti alanında okunur. CloudStream'in mevcut repo ekleme ve eklenti yükleme sistemi değiştirilmez. Katalog ve yayın desteği, manifestin sunduğu Stremio uyumlu kaynaklarla sınırlıdır."
            textSize = 12f
            setPadding(0, 4, 0, 12)
        })
        content.addView(addonOutput)
        prefs.getString("m3u", null)?.takeIf { it.isNotBlank() }?.let { loadPlaylist(it) }
        prefs.getString("epg", null)?.takeIf { it.isNotBlank() }?.let { loadEpg(it) }
        return scroll
    }


    private fun addonRequest(url: String): JSONObject {
        val connection = URL(url).openConnection()
        connection.connectTimeout = 12000
        connection.readTimeout = 20000
        connection.setRequestProperty("User-Agent", "GezginMultimedia/1.0")
        return JSONObject(connection.getInputStream().bufferedReader().use { it.readText() })
    }

    private fun loadAddonManifest(manifestUrl: String, target: LinearLayout) {
        target.removeAllViews()
        target.addView(TextView(requireContext()).apply { text = "Manifest yükleniyor…"; textSize = 14f })
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { addonRequest(manifestUrl) } }
                .onSuccess { manifest ->
                    target.removeAllViews()
                    val addonName = manifest.optJSONObject("manifest")?.optString("name")
                        ?.takeIf { !it.isNullOrBlank() }
                        ?: manifest.optString("name", "Harici eklenti")
                    val version = manifest.optJSONObject("manifest")?.optString("version")
                        ?.takeIf { !it.isNullOrBlank() }
                        ?: manifest.optString("version", "Belirtilmemiş")
                    target.addView(TextView(requireContext()).apply {
                        text = "$addonName  •  Sürüm: $version"
                        textSize = 17f
                        setPadding(0, 8, 0, 8)
                    })
                    val body = manifest.optJSONObject("manifest") ?: manifest
                    val catalogs = body.optJSONArray("catalogs")
                    if (catalogs == null || catalogs.length() == 0) {
                        target.addView(TextView(requireContext()).apply {
                            text = "Manifest okundu; kullanılabilir katalog listesi bulunamadı. Bu adres bir rozet/veri JSON dosyası olabilir."
                            textSize = 13f
                        })
                    } else {
                        val base = manifestUrl.substringBeforeLast("/")
                        for (index in 0 until catalogs.length()) {
                            val catalog = catalogs.optJSONObject(index) ?: continue
                            val type = catalog.optString("type").ifBlank { "movie" }
                            val id = catalog.optString("id")
                            val name = catalog.optString("name").ifBlank { id }
                            if (id.isBlank()) continue
                            target.addView(button("Kataloğu yükle: $name") {
                                loadAddonCatalog(base, type, id, name, target)
                            })
                        }
                    }
                    status.text = "$addonName manifesti okundu."
                }
                .onFailure {
                    target.removeAllViews()
                    target.addView(TextView(requireContext()).apply {
                        text = "Manifest alınamadı: ${it.message ?: "Bağlantı veya JSON hatası"}"
                    })
                }
        }
    }

    private fun loadAddonCatalog(base: String, type: String, id: String, title: String, target: LinearLayout) {
        target.removeAllViews()
        target.addView(TextView(requireContext()).apply { text = "$title kataloğu yükleniyor…" })
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    addonRequest("$base/catalog/${Uri.encode(type)}/${Uri.encode(id)}.json")
                }
            }.onSuccess { response ->
                target.removeAllViews()
                val metas = response.optJSONArray("metas")
                if (metas == null || metas.length() == 0) {
                    target.addView(TextView(requireContext()).apply { text = "Bu katalogda içerik bulunamadı." })
                    return@onSuccess
                }
                target.addView(TextView(requireContext()).apply {
                    text = "$title • ${metas.length()} içerik"
                    textSize = 16f
                })
                for (i in 0 until metas.length()) {
                    val meta = metas.optJSONObject(i) ?: continue
                    val metaId = meta.optString("id")
                    val metaType = meta.optString("type").ifBlank { type }
                    val metaName = meta.optString("name").ifBlank { metaId }
                    if (metaId.isBlank()) continue
                    target.addView(button(metaName) {
                        loadAddonStreams(base, metaType, metaId, metaName, target)
                    })
                }
            }.onFailure {
                target.removeAllViews()
                target.addView(TextView(requireContext()).apply {
                    text = "Katalog yüklenemedi: ${it.message ?: "Sunucu hatası"}"
                })
            }
        }
    }

    private fun loadAddonStreams(base: String, type: String, id: String, title: String, target: LinearLayout) {
        target.removeAllViews()
        target.addView(TextView(requireContext()).apply { text = "$title için yayın kaynakları aranıyor…" })
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    addonRequest("$base/stream/${Uri.encode(type)}/${Uri.encode(id)}.json")
                }
            }.onSuccess { response ->
                target.removeAllViews()
                val streams = response.optJSONArray("streams")
                if (streams == null || streams.length() == 0) {
                    target.addView(TextView(requireContext()).apply {
                        text = "Bu içerik için eklenti yayın bağlantısı döndürmedi."
                    })
                    return@onSuccess
                }
                target.addView(TextView(requireContext()).apply { text = "$title • ${streams.length()} yayın kaynağı" })
                for (i in 0 until streams.length()) {
                    val stream = streams.optJSONObject(i) ?: continue
                    val url = stream.optString("url")
                    val label = stream.optString("title").ifBlank {
                        stream.optString("name").ifBlank { "Yayın ${i + 1}" }
                    }
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        target.addView(button("Oynat: $label") { playInApp(title, url) })
                    } else if (stream.has("infoHash")) {
                        target.addView(TextView(requireContext()).apply {
                            text = "$label • Torrent kaynağı (bu oynatıcıda doğrudan açılamaz)"
                        })
                    }
                }
            }.onFailure {
                target.removeAllViews()
                target.addView(TextView(requireContext()).apply {
                    text = "Yayınlar alınamadı: ${it.message ?: "Sunucu hatası"}"
                })
            }
        }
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

    /**
     * Reads RSS 2.0 and Atom feeds. Podcast playback must use the actual media
     * enclosure, not the episode's web-page link.
     */
    private fun readRss(url: String): List<PodcastEpisode> {
        val connection = URL(url).openConnection().apply {
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("User-Agent", "GezginMultimedia/1.0")
        }
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(connection.getInputStream().bufferedReader())
        val items = mutableListOf<PodcastEpisode>()
        var inItem = false
        var inTitle = false
        var inLink = false
        var title = ""
        var pageUrl = ""
        var mediaUrl = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    when (tag) {
                        "item", "entry" -> {
                            inItem = true
                            title = ""
                            pageUrl = ""
                            mediaUrl = ""
                        }
                        "title" -> if (inItem) inTitle = true
                        "link" -> if (inItem) {
                            val href = parser.getAttributeValue(null, "href")
                            val rel = parser.getAttributeValue(null, "rel")
                            if (!href.isNullOrBlank()) {
                                if (rel.equals("enclosure", true)) mediaUrl = href
                                else if (pageUrl.isBlank()) pageUrl = href
                            } else {
                                inLink = true
                            }
                        }
                        "enclosure" -> if (inItem) {
                            val candidate = parser.getAttributeValue(null, "url")
                            if (!candidate.isNullOrBlank()) mediaUrl = candidate
                        }
                        "content" -> if (inItem) {
                            val candidate = parser.getAttributeValue(null, "url")
                            val mime = parser.getAttributeValue(null, "type").orEmpty()
                            if (!candidate.isNullOrBlank() &&
                                (mime.startsWith("audio", true) || mediaUrl.isBlank())
                            ) mediaUrl = candidate
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inItem) {
                    if (inTitle) title += parser.text
                    if (inLink) pageUrl += parser.text
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    when (tag) {
                        "title" -> inTitle = false
                        "link" -> inLink = false
                        "item", "entry" -> {
                            if (title.isNotBlank()) {
                                items += PodcastEpisode(
                                    title = title.trim(),
                                    mediaUrl = mediaUrl.trim(),
                                    pageUrl = pageUrl.trim()
                                )
                            }
                            inItem = false
                        }
                    }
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
        content.addView(this)
    }

    private fun button(label: String, action: () -> Unit) = Button(requireContext()).apply {
        text = label
        isAllCaps = false
        val focused = intArrayOf(android.R.attr.state_focused)
        val normal = intArrayOf()
        backgroundTintList = ColorStateList(
            arrayOf(focused, normal),
            intArrayOf(0xFFFFC857.toInt(), 0xFF202020.toInt())
        )
        setTextColor(ColorStateList(
            arrayOf(focused, normal),
            intArrayOf(0xFF151515.toInt(), 0xFFFFC857.toInt())
        ))
        minHeight = (48 * resources.displayMetrics.density).toInt()
        setPadding(16, 8, 16, 8)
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

    private fun showNetworkFolder(treeUri: Uri, documentId: String?) {
        val rootId = documentId ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootId.isNullOrBlank()) {
            status.text = "Klasör kimliği okunamadı."
            return
        }
        val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        val rows = mutableListOf<Triple<String, String, String>>()
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            requireContext().contentResolver.query(childUri, columns, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    rows += Triple(
                        cursor.getString(idIndex),
                        cursor.getString(nameIndex) ?: "İsimsiz dosya",
                        cursor.getString(mimeIndex).orEmpty()
                    )
                }
            } ?: throw IllegalStateException("Klasör içeriği okunamadı.")
        }.onFailure {
            status.text = "Ağ klasörü açılamadı: ${it.message ?: "Sağlayıcı erişim hatası"}"
            return
        }
        val list = content.findViewWithTag<LinearLayout>("network_media_list")
            ?: LinearLayout(requireContext()).also {
                it.orientation = LinearLayout.VERTICAL
                it.tag = "network_media_list"
                content.addView(it)
            }
        list.removeAllViews()
        list.addView(TextView(requireContext()).apply {
            text = "Klasör içeriği • ${rows.size} öğe"
            textSize = 15f
            setPadding(8, 8, 8, 8)
        })
        rows.sortedWith(compareBy<Triple<String, String, String>> { it.third != DocumentsContract.Document.MIME_TYPE_DIR }.thenBy { it.second.lowercase(Locale.ROOT) })
            .forEach { (id, name, mime) ->
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    list.addView(button("📁 $name") { showNetworkFolder(treeUri, id) })
                } else if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    list.addView(button("▶ $name") { openLocalMedia(fileUri) })
                }
            }
        status.text = "Klasör yüklendi. Video ve ses dosyalarını seçerek oynatabilirsiniz."
    }

    private fun openLocalMedia(uri: Uri) {
        runCatching {
            requireContext().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val resolver = requireContext().contentResolver
        val name = runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() }
            ?: "Cihaz medyası"
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = resolver.getType(uri).orEmpty().ifBlank {
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension).orEmpty()
        }
        val isAudio = mime.startsWith("audio/") ||
            extension in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma")
        val isVideo = mime.startsWith("video/") ||
            extension in setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "mpeg", "mpg")
        if (!isVideo && !isAudio) {
            status.text = "Seçilen dosyanın türü belirlenemedi veya desteklenmiyor: $name"
            return
        }
        playInApp(name, uri.toString())
        status.text = "Yerel medya dahili oynatıcıda açılıyor: $name"
    }

    private fun loadPlaylistFile(uri: Uri) {
        status.text = "Cihazdaki oynatma listesi okunuyor…"
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    requireContext().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Dosya açılamadı.")
                }
            }.onSuccess { data ->
                val parsed = MediaCenterParser.parseM3u(data)
                if (parsed.isEmpty()) {
                    status.text = "Dosyada geçerli M3U kanal kaydı bulunamadı."
                } else {
                    channels = parsed
                    status.text = "Dosyadan ${channels.size} kanal yüklendi."
                    renderChannels()
                }
            }.onFailure {
                status.text = "M3U dosyası okunamadı: ${it.message ?: "Dosya erişim hatası"}"
            }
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

    private fun playInApp(title: String, url: String) {
        runCatching {
            val streamType = if (url.substringBefore('?').endsWith(".m3u8", true)) {
                ExtractorLinkType.M3U8
            } else {
                ExtractorLinkType.VIDEO
            }
            val link = ExtractorLink(
                source = "Gezgin Multimedia",
                name = title,
                url = url,
                referer = "",
                quality = 0,
                type = streamType
            )
            val generator = ExtractorLinkGenerator(listOf(link), emptyList())
            requireActivity().navigate(
                R.id.global_to_navigation_player,
                GeneratorPlayer.newInstance(generator, 0)
            )
        }.onFailure {
            status.text = "Dahili oynatıcı açılamadı: " + (it.message ?: "Bağlantı geçersiz")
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
                    playInApp(channel.name, channel.url)
                }
            })
        }
    }
}

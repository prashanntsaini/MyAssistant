package com.myassistant.agent

import android.content.Context
import android.content.Intent
import com.myassistant.actions.ActionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mevora 25: places around the owner. Restaurants, schools, hospitals, pharmacies, ATMs, petrol pumps and more,
 * from OpenStreetMap (Overpass). No account and no API key. Results are also sent to the Map tab as pins.
 *
 * The owner's own position comes from the phone (see [Web.here]); any other place name is looked up with Nominatim.
 */
class Places(private val context: Context, private val web: Web) {

    /** One kind of place: what the owner calls it, and the OpenStreetMap tags that mean it. */
    class Kind(val id: String, val label: String, val filters: List<Pair<String, String>>)

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(28, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(32, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val prefs get() = context.getSharedPreferences("mevora_places", Context.MODE_PRIVATE)

    /** A found place, before it becomes a map pin. */
    private class Hit(val name: String, val lat: Double, val lon: Double, val meters: Int, val bearing: String, val detail: String, val named: Boolean)

    // ---------- the owner's position ----------

    /** Coordinates and a short readable name for where the owner is, or null when the phone cannot say. */
    suspend fun myPosition(): Triple<Double, Double, String>? {
        val loc = web.here() ?: return null
        val label = areaName(loc.latitude, loc.longitude)
        return Triple(loc.latitude, loc.longitude, label)
    }

    suspend fun whereAmI(): ActionResult {
        val here = web.here() ?: return ActionResult(false, "Location not available. Ask the owner to allow Location in Setup and turn GPS on.")
        val label = areaName(here.latitude, here.longitude)
        MapState.publish(here.latitude, here.longitude, label, "", emptyList())
        return ActionResult(true, "The owner is near $label (${"%.5f".format(Locale.US, here.latitude)}, ${"%.5f".format(Locale.US, here.longitude)}, " +
            "accurate to about ${here.accuracy.toInt()} m).")
    }

    /** Looks a place name up ("Connaught Place Delhi", "Lucknow"). Null when nothing matches. */
    suspend fun geocode(place: String): Triple<Double, Double, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val body = getText("https://nominatim.openstreetmap.org/search", "q" to place, "format" to "jsonv2", "limit" to "1")
            val first = org.json.JSONArray(body).getJSONObject(0)
            Triple(first.getString("lat").toDouble(), first.getString("lon").toDouble(), shortName(first.optString("display_name", place)))
        }.getOrNull() ?: runCatching {
            val r = JSONObject(getText("https://geocoding-api.open-meteo.com/v1/search", "name" to place, "count" to "1"))
                .getJSONArray("results").getJSONObject(0)
            Triple(r.getDouble("latitude"), r.getDouble("longitude"), r.optString("name", place))
        }.getOrNull()
    }

    /** "Rohini, Delhi" for a coordinate. Remembered, so it works offline later. */
    private suspend fun areaName(lat: Double, lon: Double): String {
        val cachedLat = prefs.getFloat("lat", 999f).toDouble()
        val cachedLon = prefs.getFloat("lon", 999f).toDouble()
        val saved = prefs.getString("label", "").orEmpty()
        if (saved.isNotEmpty() && distance(lat, lon, cachedLat, cachedLon) < 400) return saved
        val label = withContext(Dispatchers.IO) {
            runCatching {
                val j = JSONObject(getText("https://nominatim.openstreetmap.org/reverse",
                    "lat" to lat.toString(), "lon" to lon.toString(), "format" to "jsonv2", "zoom" to "16", "addressdetails" to "1"))
                val a = j.optJSONObject("address")
                val parts = listOfNotNull(
                    a?.optString("suburb")?.takeIf { it.isNotBlank() } ?: a?.optString("neighbourhood")?.takeIf { it.isNotBlank() } ?: a?.optString("city_district")?.takeIf { it.isNotBlank() },
                    a?.optString("city")?.takeIf { it.isNotBlank() } ?: a?.optString("town")?.takeIf { it.isNotBlank() } ?: a?.optString("village")?.takeIf { it.isNotBlank() } ?: a?.optString("county")?.takeIf { it.isNotBlank() },
                    a?.optString("state")?.takeIf { it.isNotBlank() }
                )
                if (parts.isEmpty()) shortName(j.optString("display_name")) else parts.distinct().joinToString(", ")
            }.getOrNull()
        }
        val result = label?.takeIf { it.isNotBlank() } ?: saved.ifEmpty { "%.4f, %.4f".format(Locale.US, lat, lon) }
        prefs.edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).putString("label", result).apply()
        return result
    }

    /** The last area name the phone worked out, for the AI's background knowledge. No network, no GPS. */
    fun lastArea(): String = prefs.getString("label", "").orEmpty()

    // ---------- nearby places ----------

    /**
     * Finds [kindWord] ("restaurant", "school", "dawai ki dukaan"...) near [place], or near the owner when [place] is blank.
     * [limit] is how many lines the answer lists; the map always gets more pins.
     */
    suspend fun nearby(kindWord: String, place: String, radiusM: Int, limit: Int): ActionResult {
        val kind = match(kindWord) ?: return ActionResult(false,
            "I do not know the kind of place '$kindWord'. Supported: ${kinds.joinToString { it.id }}. Use web_search for anything else.")
        val centre = if (place.isBlank()) {
            myPosition() ?: return ActionResult(false, "Location not available. Ask the owner to allow Location in Setup and turn GPS on, or name an area.")
        } else {
            geocode(place) ?: return ActionResult(false, "Could not find '$place'. Ask for a clearer area or city name.")
        }
        val (lat, lon, label) = centre
        var radius = radiusM.coerceIn(200, 10_000)
        var hits = query(kind, lat, lon, radius) ?: return ActionResult(false, "The map server is busy. Try again in a minute.")
        // Too few: look wider once, up to 5 km, so a quiet area still gets an answer.
        if (hits.size < 3 && radius < 5_000) {
            radius = min(5_000, radius * 3)
            hits = query(kind, lat, lon, radius) ?: hits
        }
        if (hits.isEmpty()) return ActionResult(true, "No ${kind.label} found within $radius m of $label on OpenStreetMap. The map data may be incomplete here; try web_search.")

        // Named places first (unnamed ones only fill the end), each group nearest first.
        val ordered = hits.sortedBy { if (it.named) it.meters else it.meters + 100_000 }
        MapState.publish(lat, lon, label, kind.id, ordered.take(25).map { MapPin(it.name, it.lat, it.lon, kind.id, it.meters, it.detail) })

        val shown = ordered.take(limit.coerceIn(1, 15))
        val text = StringBuilder("${kind.label.replaceFirstChar { it.uppercase() }} within $radius m of $label (${hits.size} found, nearest first):")
        shown.forEachIndexed { i, h ->
            text.append("\n${i + 1}. ${h.name}: ${distanceWords(h.meters)} ${h.bearing}")
            if (h.detail.isNotBlank()) text.append(", ${h.detail}")
        }
        text.append("\nThe pins are on the Map tab.")
        return ActionResult(true, text.toString())
    }

    /** Brings the Map tab to the front. */
    fun openMapScreen() {
        MapState.requestOpen()
        runCatching {
            val intent = Intent(context, com.myassistant.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            context.startActivity(intent)
        }
    }

    /** Shows the map: on the owner, on a named place, or on a fresh search. */
    suspend fun showMap(place: String, kindWord: String): ActionResult {
        if (kindWord.isNotBlank()) {
            val result = nearby(kindWord, place, 1500, 8)
            if (result.ok) openMapScreen()
            return result
        }
        val centre = if (place.isBlank()) myPosition() else geocode(place)
        centre ?: return ActionResult(false, if (place.isBlank()) "Location not available. Allow Location in Setup." else "Could not find '$place'.")
        MapState.publish(centre.first, centre.second, centre.third, "", emptyList())
        openMapScreen()
        return ActionResult(true, "Map opened on ${centre.third}.")
    }

    private suspend fun query(kind: Kind, lat: Double, lon: Double, radius: Int): List<Hit>? = withContext(Dispatchers.IO) {
        val around = "(around:$radius,${"%.6f".format(Locale.US, lat)},${"%.6f".format(Locale.US, lon)})"
        val body = kind.filters.joinToString("") { (key, values) -> "nwr[\"$key\"~\"^($values)$\"]$around;" }
        val overpass = "[out:json][timeout:25];($body);out center tags 400;"
        var json: JSONObject? = null
        for (server in servers) {
            json = runCatching {
                val request = Request.Builder().url(server).header("User-Agent", UA)
                    .post(FormBody.Builder().add("data", overpass).build()).build()
                http.newCall(request).execute().use {
                    check(it.isSuccessful) { "HTTP ${it.code}" }
                    JSONObject(it.body?.string().orEmpty())
                }
            }.getOrNull()
            if (json != null) break
        }
        val elements = json?.optJSONArray("elements") ?: return@withContext null
        val seen = HashSet<String>()
        val out = ArrayList<Hit>()
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            val pLat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
            val pLon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
            val name = tags.optString("name").ifBlank { tags.optString("name:en") }.ifBlank { tags.optString("brand") }
            val named = name.isNotBlank()
            val shownName = if (named) name else "(unnamed ${kind.id})"
            // A building drawn twice (point plus outline) is listed once.
            if (named && !seen.add(name.lowercase() + "|" + "%.3f,%.3f".format(Locale.US, pLat, pLon))) continue
            val details = listOfNotNull(
                tags.optString("cuisine").takeIf { it.isNotBlank() }?.replace(";", ", ")?.replace("_", " "),
                tags.optString("opening_hours").takeIf { it.isNotBlank() }?.let { "open $it" },
                (tags.optString("phone").ifBlank { tags.optString("contact:phone") }).takeIf { it.isNotBlank() }?.let { "phone $it" },
                tags.optString("addr:street").takeIf { it.isNotBlank() }
            ).joinToString("; ").take(160)
            val d = distance(lat, lon, pLat, pLon).toInt()
            out.add(Hit(shownName, pLat, pLon, d, compass(lat, lon, pLat, pLon), details, named))
        }
        out
    }

    // ---------- plumbing ----------

    private fun getText(url: String, vararg query: Pair<String, String>): String {
        val u = url.toHttpUrl().newBuilder()
        query.forEach { u.addQueryParameter(it.first, it.second) }
        val request = Request.Builder().url(u.build()).header("User-Agent", UA).header("Accept-Language", "en").build()
        return http.newCall(request).execute().use {
            check(it.isSuccessful) { "HTTP ${it.code}" }
            it.body?.string().orEmpty()
        }
    }

    private fun shortName(display: String) = display.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", ")

    companion object {
        private const val UA = "Mevora/1.0 (Android personal assistant; contact: owner)"
        private val servers = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

        val kinds: List<Kind> = listOf(
            Kind("restaurant", "restaurants", listOf("amenity" to "restaurant|fast_food|food_court")),
            Kind("cafe", "cafes and tea shops", listOf("amenity" to "cafe")),
            Kind("school", "schools", listOf("amenity" to "school")),
            Kind("college", "colleges and universities", listOf("amenity" to "college|university")),
            Kind("hospital", "hospitals and clinics", listOf("amenity" to "hospital|clinic|doctors")),
            Kind("pharmacy", "medical stores", listOf("amenity" to "pharmacy")),
            Kind("atm", "ATMs and banks", listOf("amenity" to "atm|bank")),
            Kind("petrol", "petrol pumps", listOf("amenity" to "fuel")),
            Kind("market", "markets and shops", listOf("shop" to "supermarket|convenience|mall|department_store", "amenity" to "marketplace")),
            Kind("hotel", "hotels and guest houses", listOf("tourism" to "hotel|guest_house|hostel")),
            Kind("temple", "temples, mosques and churches", listOf("amenity" to "place_of_worship")),
            Kind("park", "parks and gardens", listOf("leisure" to "park|garden")),
            Kind("police", "police stations", listOf("amenity" to "police"))
        )

        /** Spoken words (English and Hinglish) for each kind. The more specific kinds come first. */
        private val words: List<Pair<String, List<String>>> = listOf(
            "pharmacy" to listOf("pharmacy", "chemist", "medical store", "medical shop", "dawai", "dawa", "davai"),
            "hospital" to listOf("hospital", "aspatal", "haspatal", "clinic", "doctor", "nursing home"),
            "college" to listOf("college", "university", "vishwavidyalaya", "mahavidyalaya", "coaching"),
            "school" to listOf("school", "vidyalaya", "pathshala"),
            "cafe" to listOf("cafe", "coffee", "chai", "tea shop", "tea stall"),
            "restaurant" to listOf("restaurant", "restro", "dhaba", "food", "khana", "khane", "eat", "dinner", "lunch", "biryani", "pizza", "fast food", "hotel to eat"),
            "atm" to listOf("atm", "bank", "cash"),
            "petrol" to listOf("petrol", "fuel", "diesel", "gas station", "cng"),
            "market" to listOf("market", "bazaar", "bazar", "mall", "supermarket", "grocery", "kirana", "shop", "store"),
            "hotel" to listOf("hotel", "guest house", "guesthouse", "hostel", "lodge", "stay"),
            "temple" to listOf("temple", "mandir", "masjid", "mosque", "church", "gurudwara", "gurdwara"),
            "park" to listOf("park", "garden", "bagicha"),
            "police" to listOf("police", "thana", "thane")
        )

        fun match(raw: String): Kind? {
            val t = " " + raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim() + " "
            for ((id, list) in words) {
                if (list.any { t.contains(" $it ") || t.contains(" ${it}s ") || t.contains(" ${it}es ") }) return kinds.first { it.id == id }
            }
            return kinds.firstOrNull { t.contains(" ${it.id} ") }
        }

        fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2 * r * asin(min(1.0, sqrt(a)))
        }

        fun compass(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
            val y = sin(Math.toRadians(lon2 - lon1)) * cos(Math.toRadians(lat2))
            val x = cos(Math.toRadians(lat1)) * sin(Math.toRadians(lat2)) - sin(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * cos(Math.toRadians(lon2 - lon1))
            val deg = (Math.toDegrees(atan2(y, x)) + 360) % 360
            return listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((deg + 22.5) / 45).toInt() % 8]
        }

        fun distanceWords(m: Int) = if (m < 1000) "$m m" else "%.1f km".format(Locale.US, m / 1000.0)
    }
}

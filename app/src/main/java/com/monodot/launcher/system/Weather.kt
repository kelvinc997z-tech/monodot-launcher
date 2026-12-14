package com.monodot.launcher.system

import com.monodot.launcher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

data class Weather(
    val city: String,
    val tempC: Double,
    val highC: Double,
    val lowC: Double,
    val sky: Sky,
    val isDay: Boolean,
    val fetchedAt: Long,
)

/** A place the weather can be for, as the geocoder found it. */
data class Place(val name: String, val region: String, val country: String, val lat: Double, val lon: Double) {
    val label: String get() = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
    val where: String get() = listOf(region, country).filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")
}

sealed interface WeatherState {
    data object NeedsCity : WeatherState
    data object Loading : WeatherState
    data class Ready(val weather: Weather) : WeatherState
    data class Failed(val message: String) : WeatherState
}

/** Current weather from Open-Meteo (free, no key), for the city typed in the weather widget options. */
class WeatherRepo(private val prefs: Prefs) {
    private val _state = MutableStateFlow<WeatherState>(WeatherState.NeedsCity)
    val state: StateFlow<WeatherState> = _state
    private val mutex = Mutex()

    init {
        loadCache()?.let { _state.value = WeatherState.Ready(it) }
    }

    suspend fun refresh(force: Boolean = false) = mutex.withLock {
        val city = prefs.weatherCity.trim()
        if (city.isEmpty()) { _state.value = WeatherState.NeedsCity; return@withLock }
        val cur = (_state.value as? WeatherState.Ready)?.weather
        if (!force && cur != null && cur.city.equals(city, true) && System.currentTimeMillis() - cur.fetchedAt < 30 * 60_000L) return@withLock
        if (cur == null || !cur.city.equals(city, true)) _state.value = WeatherState.Loading
        val result = runCatching { withContext(Dispatchers.IO) { fetch(city) } }
        result.onSuccess { w ->
            _state.value = WeatherState.Ready(w)
            saveCache(w)
        }.onFailure { e ->
            if (cur == null || !cur.city.equals(city, true)) {
                _state.value = WeatherState.Failed(e.message ?: "Couldn't load the weather")
            }
        }
    }

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Monodot-Launcher")
        try {
            if (c.responseCode != 200) error("Weather service error ${c.responseCode}")
            return JSONObject(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(city: String): Weather {
        var lat = prefs.weatherLat.toDouble()
        var lon = prefs.weatherLon.toDouble()
        var name = city
        val cachedFor = prefs.sp.getString("weather_geo_city", null)
        if (lat.isNaN() || lon.isNaN() || !city.equals(cachedFor, true)) {
            val q = URLEncoder.encode(city, "UTF-8")
            val geo = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&format=json")
            val r = geo.optJSONArray("results")?.optJSONObject(0) ?: error("City not found")
            lat = r.getDouble("latitude"); lon = r.getDouble("longitude")
            name = r.optString("name", city)
            prefs.weatherLat = lat.toFloat(); prefs.weatherLon = lon.toFloat()
            val label = listOf(name, r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", ")
            prefs.sp.edit().putString("weather_geo_city", city).putString("weather_geo_name", name).putString("weather_place", label).apply()
        } else {
            name = prefs.sp.getString("weather_geo_name", city) ?: city
        }
        val f = get(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1"
        )
        val cur = f.getJSONObject("current")
        val daily = f.getJSONObject("daily")
        return Weather(
            city = city,
            tempC = cur.getDouble("temperature_2m"),
            highC = daily.getJSONArray("temperature_2m_max").getDouble(0),
            lowC = daily.getJSONArray("temperature_2m_min").getDouble(0),
            sky = skyFor(cur.getInt("weather_code")),
            isDay = cur.optInt("is_day", 1) == 1,
            fetchedAt = System.currentTimeMillis(),
        ).also { if (name.isNotBlank()) prefs.sp.edit().putString("weather_display", name).apply() }
    }

    /** Places that match what was typed, so you can pick the right one. */
    suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val arr = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&format=json").optJSONArray("results")
            ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Place(o.optString("name"), o.optString("admin1"), o.optString("country"), o.getDouble("latitude"), o.getDouble("longitude"))
        }
    }

    /** Use this exact place from now on. */
    fun choose(p: Place) {
        prefs.weatherLat = p.lat.toFloat(); prefs.weatherLon = p.lon.toFloat()
        prefs.sp.edit()
            .putString("weather_geo_city", p.name).putString("weather_geo_name", p.name)
            .putString("weather_place", p.label).putString("weather_display", p.name)
            .apply()
        prefs.weatherCity = p.name
    }

    /** The place the weather is for now, if it has been found. */
    val chosen: Place?
        get() {
            val lat = prefs.weatherLat.toDouble(); val lon = prefs.weatherLon.toDouble()
            val city = prefs.weatherCity.trim()
            if (lat.isNaN() || lon.isNaN() || city.isEmpty()) return null
            if (!city.equals(prefs.sp.getString("weather_geo_city", null), true)) return null
            val label = prefs.sp.getString("weather_place", null) ?: city
            val parts = label.split(", ")
            return Place(parts.first(), parts.drop(1).dropLast(1).joinToString(", "), if (parts.size > 1) parts.last() else "", lat, lon)
        }

    val displayCity: String get() = prefs.sp.getString("weather_display", null) ?: prefs.weatherCity

    private fun skyFor(code: Int) = when (code) {
        0 -> Sky.CLEAR
        1, 2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }

    private fun saveCache(w: Weather) {
        val o = JSONObject().apply {
            put("city", w.city); put("t", w.tempC); put("hi", w.highC); put("lo", w.lowC)
            put("sky", w.sky.name); put("day", w.isDay); put("at", w.fetchedAt)
        }
        prefs.sp.edit().putString("weather_cache", o.toString()).apply()
    }

    private fun loadCache(): Weather? = runCatching {
        val o = JSONObject(prefs.sp.getString("weather_cache", null) ?: return null)
        Weather(
            o.getString("city"), o.getDouble("t"), o.getDouble("hi"), o.getDouble("lo"),
            Sky.valueOf(o.getString("sky")), o.getBoolean("day"), o.getLong("at"),
        )
    }.getOrNull()
}

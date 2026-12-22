package com.oneui.auto.voiture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.util.Log
import com.oneui.auto.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * La météo, seulement si on l'a activée dans l'appli du téléphone. Elle vient d'open-meteo.com (gratuit, sans compte) :
 * on ne lui envoie qu'une position arrondie à une dizaine de kilomètres, rien d'autre.
 */
object CielActuel {
    private const val CHOIX = "meteo"
    private fun reglages(c: Context) = c.getSharedPreferences("reglages", Context.MODE_PRIVATE)
    fun active(c: Context) = EssaiVoix.position != null || (reglages(c).getBoolean(CHOIX, false) && permise(c))
    fun permise(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun choisir(c: Context, oui: Boolean) = reglages(c).edit().putBoolean(CHOIX, oui).apply()

    /** À appeler hors du fil principal. Null si la météo est éteinte, sans position ou sans réseau. */
    fun lire(c: Context): Meteo? {
        if (!active(c)) return null
        return try {
            val p = position(c) ?: return null
            val corps = mapOf(
                "latitude" to "%.1f".format(Locale.US, p.first), "longitude" to "%.1f".format(Locale.US, p.second), "current" to "temperature_2m,weather_code,is_day",
                "hourly" to "temperature_2m,weather_code,is_day", "daily" to "temperature_2m_max,temperature_2m_min", "forecast_days" to "2", "timezone" to "auto",
            ).entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
            val h = URL("https://api.open-meteo.com/v1/forecast").openConnection() as HttpURLConnection
            h.connectTimeout = 8000; h.readTimeout = 8000; h.requestMethod = "POST"; h.doOutput = true   // position dans le corps, pas dans l'adresse
            h.outputStream.use { it.write(corps.toByteArray()) }
            comprendre(JSONObject(h.inputStream.use { it.readBytes().decodeToString() }), ville(c, p))
        } catch (t: Throwable) { Log.w("OneUIAuto", "météo : $t"); null }
    }

    private fun comprendre(j: JSONObject, ville: String): Meteo {
        val a = j.getJSONObject("current"); val h = j.getJSONObject("hourly"); val jour = j.getJSONObject("daily")
        val temps = h.getJSONArray("time"); val maintenant = a.getString("time").substring(0, 13)
        val debut = (0 until temps.length()).firstOrNull { temps.getString(it).startsWith(maintenant) } ?: 0
        val nuit = a.getInt("is_day") == 0; val code = a.getInt("weather_code")
        return Meteo(
            ville, a.getDouble("temperature_2m").roundToInt(), nom(code, nuit), jour.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(), jour.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(), nuit,
            (debut + 1..debut + 6).filter { it < temps.length() }.map { i ->
                Meteo.Heure(temps.getString(i).substring(11, 13).toInt(), h.getJSONArray("temperature_2m").getDouble(i).roundToInt(), h.getJSONArray("is_day").getInt(i) == 0, h.getJSONArray("weather_code").getInt(i))
            }, code,
        )
    }

    /** Dernière position connue ; on la garde, car en voiture l'appli n'a pas toujours le droit de la demander. */
    @SuppressLint("MissingPermission")
    fun position(c: Context): Pair<Double, Double>? {
        EssaiVoix.position?.let { return it }
        val r = reglages(c)
        val l: Location? = try { c.getSystemService(LocationManager::class.java).run { getProviders(true).mapNotNull { p -> getLastKnownLocation(p) }.maxByOrNull { it.time } } } catch (_: Throwable) { null }
        // arrondie dès ici : la position exacte n'est ni gardée, ni donnée au service qui trouve le nom de la ville
        fun rond(v: Double) = Math.round(v * 10) / 10.0
        if (l != null) r.edit().putFloat("lat", rond(l.latitude).toFloat()).putFloat("lon", rond(l.longitude).toFloat()).apply()
        return if (l != null) rond(l.latitude) to rond(l.longitude) else if (r.contains("lat")) rond(r.getFloat("lat", 0f).toDouble()) to rond(r.getFloat("lon", 0f).toDouble()) else null
    }

    @Suppress("DEPRECATION")
    private fun ville(c: Context, p: Pair<Double, Double>): String = try { Geocoder(c, Locale.FRANCE).getFromLocation(p.first, p.second, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea } } catch (_: Throwable) { null } ?: "Ici"

    private fun nom(code: Int, nuit: Boolean) = when (code) {
        0, 1 -> if (nuit) "Ciel dégagé" else "Ensoleillé"
        2 -> if (nuit) "Peu nuageux" else "Éclaircies"
        3 -> "Nuageux"
        45, 48 -> "Brouillard"
        in 51..57 -> "Bruine"
        in 61..67 -> "Pluie"
        in 80..82 -> "Averses"
        in 71..77, 85, 86 -> "Neige"
        in 95..99 -> "Orage"
        else -> "Nuageux"
    }

    /** Pictogramme du ciel ; sur le verre clair du jour, les nuages sont plus foncés pour rester visibles. */
    fun picto(code: Int, nuit: Boolean, clair: Boolean): Int = when (code) {
        0, 1 -> if (nuit) R.drawable.m_lune else R.drawable.m_soleil
        2 -> if (nuit) (if (clair) R.drawable.mj_nuit else R.drawable.m_nuit) else if (clair) R.drawable.mj_eclaircies else R.drawable.m_eclaircies
        45, 48 -> if (clair) R.drawable.mj_brume else R.drawable.m_brume
        in 51..67, in 80..82 -> if (clair) R.drawable.mj_pluie else R.drawable.m_pluie
        in 71..77, 85, 86 -> if (clair) R.drawable.mj_neige else R.drawable.m_neige
        in 95..99 -> if (clair) R.drawable.mj_orage else R.drawable.m_orage
        else -> if (clair) R.drawable.mj_nuage else R.drawable.m_nuage
    }

    /** « Il fait 7 degrés, averses. Maximum 9, minimum 4. » */
    fun phrase(m: Meteo) = "Il fait ${m.degres} degrés, ${m.ciel.lowercase(Locale.FRANCE)}. Maximum ${m.max}, minimum ${m.min}."
    fun heure(): String = Calendar.getInstance().let { "Il est ${it.get(Calendar.HOUR_OF_DAY)} heures ${it.get(Calendar.MINUTE).takeIf { m -> m > 0 } ?: ""}".trim() }
}

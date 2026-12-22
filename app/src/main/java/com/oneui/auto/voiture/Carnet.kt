package com.oneui.auto.voiture

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class Contact(val nom: String, val numero: String, val type: String, val photo: ImageBitmap?)

/** Un appel du journal. [sens] : CallLog.Calls.INCOMING_TYPE, OUTGOING_TYPE, MISSED_TYPE… */
class Recent(val nom: String, val numero: String, val sens: Int, val duree: Long, val quand: Long, val photo: ImageBitmap?) {
    val manque get() = sens == CallLog.Calls.MISSED_TYPE || sens == CallLog.Calls.REJECTED_TYPE
}

/** Contacts et journal d'appels du téléphone. Tout se lit hors du fil principal ; vide tant que l'autorisation manque. */
object Carnet {
    private val CHAMPS = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.PHOTO_URI)

    /** Les favoris, complétés par les personnes le plus souvent appelées. */
    fun favoris(ctx: Context, combien: Int = 8): List<Contact> {
        val l = lire(ctx, "${Phone.STARRED}=1", null, Phone.DISPLAY_NAME).toMutableList()
        if (l.size < combien) {
            val connus = l.mapTo(HashSet()) { it.nom }
            val carnet = lire(ctx, null, null, null, sansPhoto = true).mapTo(HashSet()) { it.nom }   // le journal donne aussi des noms inventés par l'opérateur
            for (r in recents(ctx, 200).filter { it.numero.isNotEmpty() && it.nom in carnet }.groupBy { it.nom }.values.sortedByDescending { it.size }) {
                if (l.size >= combien) break
                val p = r.first()
                if (connus.add(p.nom)) l += Contact(p.nom, p.numero, "Mobile", p.photo)
            }
        }
        return l.take(combien)
    }

    /** Recherche sans tenir compte des accents ni des majuscules (le nom vient souvent de la dictée). */
    fun chercher(ctx: Context, texte: String, combien: Int = 8): List<Contact> {
        val mots = simple(texte).split(' ').filter { it.isNotEmpty() }
        if (mots.isEmpty()) return emptyList()
        return lire(ctx, null, null, Phone.DISPLAY_NAME, sansPhoto = true).filter { c -> simple(c.nom).let { n -> mots.all { it in n } } }.take(combien)
            .map { c -> lire(ctx, "${Phone.NUMBER}=?", arrayOf(c.numero), null).firstOrNull() ?: c }
    }

    fun numeroDe(ctx: Context, nom: String): String? = lire(ctx, "${Phone.DISPLAY_NAME}=?", arrayOf(nom), null, sansPhoto = true).firstOrNull()?.numero

    fun photoDe(ctx: Context, nom: String): ImageBitmap? = lire(ctx, "${Phone.DISPLAY_NAME}=? AND ${Phone.PHOTO_URI} IS NOT NULL", arrayOf(nom), null).firstOrNull()?.photo

    fun recents(ctx: Context, combien: Int = 20): List<Recent> = try {
        val c = CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "${combien * 2}").build()
        val l = ArrayList<Recent>(); val photos = HashMap<String, ImageBitmap?>()
        ctx.contentResolver.query(
            c, arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE, CallLog.Calls.CACHED_PHOTO_URI),
            null, null, "${CallLog.Calls.DATE} DESC",
        )?.use {
            while (it.moveToNext() && l.size < combien) {
                val num = it.getString(1).orEmpty()
                if (l.lastOrNull()?.let { d -> d.numero == num && d.sens == it.getInt(2) } == true) continue   // plusieurs fois de suite : une seule ligne
                val uri = it.getString(5)
                l += Recent(it.getString(0)?.ifEmpty { null } ?: num.ifEmpty { "Numéro masqué" }, num, it.getInt(2), it.getLong(3), it.getLong(4),
                    uri?.let { u -> photos.getOrPut(u) { image(ctx, u) } })
            }
        }
        l
    } catch (_: Throwable) { emptyList() }

    fun appeler(ctx: Context, numero: String) {
        if (numero.isBlank()) return
        if (EssaiVoix.sansAppel) { Log.i("OneUIAuto", "essai : ici, l'appel partirait"); return }
        try { ctx.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", numero, null), Bundle()) }
        catch (t: Throwable) { Log.w("OneUIAuto", "appeler : $t") }
    }

    private fun lire(ctx: Context, filtre: String?, valeurs: Array<String>?, ordre: String?, sansPhoto: Boolean = false): List<Contact> = try {
        val l = ArrayList<Contact>(); val vus = HashSet<Long>()
        ctx.contentResolver.query(Phone.CONTENT_URI, CHAMPS, filtre, valeurs, ordre)?.use {
            while (it.moveToNext()) {
                if (!vus.add(it.getLong(0))) continue
                val nom = it.getString(1) ?: continue; val num = it.getString(2) ?: continue
                l += Contact(nom, num, Phone.getTypeLabel(ctx.resources, it.getInt(3), it.getString(4)).toString(), if (sansPhoto) null else image(ctx, it.getString(5)))
            }
        }
        l
    } catch (_: Throwable) { emptyList() }

    private fun image(ctx: Context, uri: String?): ImageBitmap? = try {
        uri?.let { u -> ctx.contentResolver.openInputStream(u.toUri())?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }
    } catch (_: Throwable) { null }

    private fun simple(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.FRANCE).trim()
}

/** « 14:02 », « Hier », « lundi » puis « 3 déc. ». */
fun quand(ms: Long, maintenant: Long = System.currentTimeMillis()): String {
    fun jour(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val ecart = Math.round((jour(maintenant) - jour(ms)) / 86_400_000.0).toInt()
    fun f(modele: String) = SimpleDateFormat(modele, Locale.FRANCE).format(Date(ms))
    return when {
        ecart <= 0 -> f("HH:mm")
        ecart == 1 -> "Hier"
        ecart < 7 -> f("EEEE").replaceFirstChar { it.uppercase() }
        else -> f("d MMM")
    }
}

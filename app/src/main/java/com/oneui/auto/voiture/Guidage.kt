package com.oneui.auto.voiture

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Prochaine manœuvre, lue dans la notification de navigation de Maps ou de Waze. */
data class Guidage(
    val distance: String, val unite: String, val rue: String,
    val reste: String? = null, val duree: String? = null, val arrivee: String? = null,
    val fleche: ImageBitmap? = null,
) {
    companion object {
        /** Guidage reçu d'Android Auto (Maps comme Waze). [fleche] : celle de la notification, si Android Auto n'en donne pas. */
        fun deLaVoiture(b: android.os.Bundle, fleche: ImageBitmap?): Guidage? {
            val etat = b.getInt("nav_status", 1); val rue = b.getString("turn_event_road").orEmpty().trim().ifEmpty { manoeuvre(b) }
            val m = b.getInt("turn_distance", -1); val e3 = b.getInt("turn_distance_e3", -1)
            if (etat == 0 || etat == 2 || rue.isEmpty()) return null          // pas de guidage en cours
            fun nombre(v: Float) = if (v >= 10 || v == Math.round(v).toFloat()) "${Math.round(v)}" else "%.1f".format(java.util.Locale.FRANCE, v)
            val (d, u) = when {
                e3 >= 0 && b.getInt("turn_unit") in 1..7 -> nombre(e3 / 1000f) to arrayOf("", "m", "km", "km", "mi", "mi", "ft", "yd")[b.getInt("turn_unit")]
                m >= 1000 -> nombre(m / 1000f) to "km"
                m >= 0 -> "${if (m > 100) m / 50 * 50 else m / 10 * 10}" to "m"
                else -> "" to ""
            }
            val image = b.getByteArray("turn_image")?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            val s = b.getInt("sec_to_dest", -1)
            return Guidage(d, u, rue, duree = if (s >= 60) (if (s >= 3600) "${s / 3600} h ${s % 3600 / 60}" else "${s / 60} min") else null, arrivee = HEURE.find(b.getString("formatted_eta").orEmpty())?.value, fleche = image ?: fleche)
        }

        /** Une manœuvre sans nom de rue (demi-tour, rond-point…), en mots. */
        private fun manoeuvre(b: android.os.Bundle): String {
            val cote = when (b.getInt("turn_event_side")) { 1 -> "à gauche"; 2 -> "à droite"; else -> "" }
            return when (b.getInt("turn_event")) {
                3, 4, 5 -> if (cote.isEmpty()) "Tourne" else "Tourne $cote"
                6 -> "Demi-tour"; 7, 8, 9 -> if (cote.isEmpty()) "Suis la voie" else "Reste $cote"; 10 -> "Insère-toi"
                11, 12, 13 -> "Rond-point"; 14 -> "Tout droit"; 16, 17 -> "Ferry"; 19 -> "Arrivée"; else -> ""
            }
        }

        private val DISTANCE = Regex("""(\d+(?:[.,]\d+)?)\s?(km|m|mi|ft|yd)\b""", RegexOption.IGNORE_CASE)
        private val DUREE = Regex("""\d+\s?h(?:\s?\d+)?(?:\s?min)?|\d+\s?min""", RegexOption.IGNORE_CASE)
        private val HEURE = Regex("""\b\d{1,2}:\d{2}\b""")
        private val BORDS = charArrayOf(' ', '-', '–', '—', '·', '•', ',', ' ', ' ')

        /** Les trois lignes de la notification, dans n'importe quel ordre, ou null si ce n'est pas du guidage. */
        fun lire(titre: String?, texte: String?, bas: String?, fleche: ImageBitmap? = null): Guidage? {
            fun propre(s: String?) = s?.replace(' ', ' ')?.replace(' ', ' ')?.trim().orEmpty()
            val t = propre(titre); val x = propre(texte); val b = propre(bas)
            val dansTitre = DISTANCE.find(t)
            val d = dansTitre ?: DISTANCE.find(x)
                // en voiture, Maps n'écrit que « Prendre à droite sur Rte du Lac » et l'heure d'arrivée
                ?: return HEURE.find(b)?.takeIf { t.isNotEmpty() }?.let { Guidage("", "", t, arrivee = it.value, duree = DUREE.find(b)?.value?.trim(), fleche = fleche) }
            val ligne = if (dansTitre != null) t else x
            val autre = if (dansTitre != null) x else t
            val rue = ligne.removeRange(d.range).trim(*BORDS).ifEmpty { autre }
            return Guidage(
                d.groupValues[1], d.groupValues[2], rue,
                DISTANCE.find(b)?.value, DUREE.find(b)?.value?.trim(), HEURE.find(b)?.value, fleche,
            )
        }
    }
}

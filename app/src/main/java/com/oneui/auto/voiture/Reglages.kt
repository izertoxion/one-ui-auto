package com.oneui.auto.voiture

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import java.io.File
import kotlin.math.max

/** Choix faits dans l'appli du téléphone. L'écran de la voiture les suit en direct (même appli, même mémoire). */
object Reglages {
    enum class Theme { Auto, Nuit, Jour }

    private var p: SharedPreferences? = null
    /** Applis de l'encoche, dans l'ordre ; vide = choix automatique. */
    var encoche by mutableStateOf<List<String>>(emptyList()); private set
    var theme by mutableStateOf(Theme.Auto); private set
    /** Lire les messages à voix haute dès qu'ils arrivent. */
    var lireMessages by mutableStateOf(false); private set
    /** Change à chaque nouveau fond d'écran ; 0 = celui d'origine. */
    var fond by mutableIntStateOf(0); private set
    /** Tous les fonds gardés, du plus récent au plus ancien : on peut y revenir quand on veut. */
    var fonds by mutableStateOf<List<Int>>(emptyList()); private set
    /** Assombrissement du haut et du bas de l'écran quand la photo y est claire, pour que l'heure et les boutons se lisent. */
    var voileHaut by mutableFloatStateOf(0f); private set
    var voileBas by mutableFloatStateOf(0f); private set

    fun charger(c: Context) {
        if (p != null) return
        val s = c.applicationContext.getSharedPreferences("reglages", Context.MODE_PRIVATE); p = s
        encoche = s.getString("encoche", "").orEmpty().split(',').filter { it.isNotEmpty() }
        theme = try { Theme.valueOf(s.getString("theme", "Auto")!!) } catch (_: Throwable) { Theme.Auto }
        lireMessages = s.getBoolean("lire", false); son = s.getFloat("son", 1f)
        fond = s.getInt("fond", 0); voileHaut = s.getFloat("voileHaut", 0f); voileBas = s.getFloat("voileBas", 0f)
        dossier(c).mkdirs()
        // avant la galerie, il n'y avait qu'une photo : elle devient la première
        if (fond != 0 && !fichier(c, fond, false).exists()) for (flou in listOf(false, true)) File(c.filesDir, if (flou) "fond-flou.webp" else "fond.webp").renameTo(fichier(c, fond, flou))
        if (fond != 0 && s.getString("voiles-$fond", null) == null) s.edit { putString("voiles-$fond", "$voileHaut,$voileBas") }
        lister(c)
        if (fond != 0 && fond !in fonds) fondOrigine()
    }

    fun choisirEncoche(l: List<String>) { encoche = l; p?.edit { putString("encoche", l.joinToString(",")) } }
    fun choisirTheme(t: Theme) { theme = t; p?.edit { putString("theme", t.name) }; EcranVoitureService.envoyerTheme() }
    /** Volume de la musique dans la voiture, de 0 à 1 (par rapport au volume de la voiture). */
    var son by mutableFloatStateOf(1f); private set
    fun choisirSon(v: Float) { son = if (v < .04f) 0f else v.coerceAtMost(1f); p?.edit { putFloat("son", son) }; EcranVoitureService.envoyerSon() }
    /** À chaque branchement : jamais muet, sinon on croirait que le son est en panne. */
    fun reprendreSon() { if (son < .3f) son = .3f }
    fun choisirLecture(oui: Boolean) { lireMessages = oui; p?.edit { putBoolean("lire", oui) } }

    /** Les lecteurs dont la recherche à la voix ne marche pas ; on réessaie à leur prochaine mise à jour. */
    private fun version(c: Context, paquet: String) = paquet + ":" + try { c.packageManager.getPackageInfo(paquet, 0).longVersionCode } catch (_: Throwable) { 0 }
    fun rateRecherche(c: Context, paquet: String) = version(c, paquet) in p?.getStringSet("sansRecherche", null).orEmpty()
    fun noterRate(c: Context, paquet: String) { p?.edit { putStringSet("sansRecherche", p?.getStringSet("sansRecherche", null).orEmpty() + version(c, paquet)) } }

    // ---- fonds d'écran : chaque photo est gardée, avec sa version floutée pour le verre, calculée une seule fois
    private fun dossier(c: Context) = File(c.filesDir, "fonds")
    private fun fichier(c: Context, id: Int, flou: Boolean) = File(dossier(c), if (flou) "$id-flou.webp" else "$id.webp")
    private fun lister(c: Context) { fonds = dossier(c).list().orEmpty().mapNotNull { it.removeSuffix(".webp").toIntOrNull() }.filter { fichier(c, it, true).exists() }.sortedDescending() }
    fun imageFond(c: Context, flou: Boolean): ImageBitmap? = fond.let { if (it == 0) null else try { BitmapFactory.decodeFile(fichier(c, it, flou).path)?.asImageBitmap() } catch (_: Throwable) { null } }
    /** Le fond en petit, pour la page de réglages. */
    fun vignette(c: Context, id: Int): ImageBitmap? = try { BitmapFactory.decodeFile(fichier(c, id, false).path, BitmapFactory.Options().apply { inSampleSize = 3 })?.asImageBitmap() } catch (_: Throwable) { null }

    /** Revient à un fond gardé. */
    fun reprendreFond(id: Int) {
        val v = p?.getString("voiles-$id", null).orEmpty().split(',').mapNotNull { it.toFloatOrNull() }
        voileHaut = v.getOrElse(0) { 0f }; voileBas = v.getOrElse(1) { 0f }; fond = id; garderFond()
    }
    fun supprimerFond(c: Context, id: Int) {
        if (fond == id) fondOrigine()
        fichier(c, id, false).delete(); fichier(c, id, true).delete(); p?.edit { remove("voiles-$id") }; lister(c)
    }

    fun fondOrigine() { fond = 0; voileHaut = 0f; voileBas = 0f; garderFond() }

    /** Ajoute une photo aux fonds gardés et la met à l'écran. Hors du fil principal ; vrai si la photo a pu être lue. */
    fun choisirFond(c: Context, photo: Uri): Boolean = try {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, photo)) { d, i, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val e = max(1920f / i.size.width, 1080f / i.size.height)
            if (e < 1f) d.setTargetSize((i.size.width * e).toInt(), (i.size.height * e).toInt())
        }
        val id = maxOf((System.currentTimeMillis() / 1000).toInt(), (fonds.firstOrNull() ?: 0) + 1)
        ecrire(fichier(c, id, false), b, 90)
        val petit = Bitmap.createScaledBitmap(b, 480, max(1, 480 * b.height / b.width), true)
        ecrire(fichier(c, id, true), flouter(petit), 95)
        p?.edit { putString("voiles-$id", "${voile(petit, 0f, .12f)},${voile(petit, .86f, 1f)}") }
        lister(c); reprendreFond(id); true
    } catch (t: Throwable) { Log.w("OneUIAuto", "fond d'écran : $t"); false }

    private fun garderFond() { p?.edit { putInt("fond", fond); putFloat("voileHaut", voileHaut); putFloat("voileBas", voileBas) } }
    private fun ecrire(f: File, b: Bitmap, q: Int) = f.outputStream().use { b.compress(Bitmap.CompressFormat.WEBP_LOSSY, q, it) }

    /** 0 si la bande est sombre, jusqu'à .5 si elle est blanche. */
    private fun voile(b: Bitmap, de: Float, a: Float): Float {
        var s = 0f; var n = 0
        for (y in (b.height * de).toInt() until (b.height * a).toInt().coerceAtLeast(1) step 2) for (x in 0 until b.width step 4) { s += android.graphics.Color.luminance(b.getPixel(x, y)); n++ }
        return ((s / max(1, n) - .18f) * 1.1f).coerceIn(0f, .5f)
    }

    /** Flou doux (trois passes de moyenne) et couleurs renforcées, comme le verre de la maquette. */
    private fun flouter(source: Bitmap): Bitmap {
        val w = source.width; val h = source.height; val px = IntArray(w * h); source.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { passe(px, w, h, 11, true); passe(px, w, h, 11, false) }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.setPixels(px, 0, w, 0, 0, w, h)
        val r = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(r).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.45f) }) })
        return r
    }

    private fun passe(p: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val n = if (horizontal) w else h; val lignes = if (horizontal) h else w; val pas = if (horizontal) 1 else w; val t = IntArray(n); val d = 2 * r + 1
        for (l in 0 until lignes) {
            val o = if (horizontal) l * w else l
            var rr = 0; var gg = 0; var bb = 0
            for (k in -r..r) { val c = p[o + k.coerceIn(0, n - 1) * pas]; rr += c shr 16 and 255; gg += c shr 8 and 255; bb += c and 255 }
            for (i in 0 until n) {
                t[i] = -0x1000000 or (rr / d shl 16) or (gg / d shl 8) or (bb / d)
                val a = p[o + (i - r).coerceIn(0, n - 1) * pas]; val z = p[o + (i + r + 1).coerceIn(0, n - 1) * pas]
                rr += (z shr 16 and 255) - (a shr 16 and 255); gg += (z shr 8 and 255) - (a shr 8 and 255); bb += (z and 255) - (a and 255)
            }
            for (i in 0 until n) p[o + i * pas] = t[i]
        }
    }
}

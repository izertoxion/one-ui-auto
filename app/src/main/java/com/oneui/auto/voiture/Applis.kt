package com.oneui.auto.voiture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.telecom.TelecomManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Une appli de l'encoche, avec sa vraie icône. */
class Appli(val paquet: String, val nom: String, val icone: ImageBitmap, /** Son service pour la voiture, s'il faut le lancer. */ val composant: String? = null, val navigation: Boolean = false, /** Un lecteur de musique : il s'ouvre dans notre écran Musique. */ val musique: Boolean = false)

object Applis {
    const val MAPS = "com.google.android.apps.maps"
    const val WAZE = "com.waze"
    /** Lecteurs de musique, du plus au moins prioritaire ; l'encoche garde les deux premiers installés. */
    val MUSIQUES = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "moe.rukamori.archivetune.nightly", "moe.rukamori.archivetune",
        "com.convx.music", "app.symfonik.music.player", "deezer.android.app", "com.apple.android.music")
    val MESSAGES = setOf("com.whatsapp", "com.samsung.android.messaging", "com.google.android.apps.messaging", "org.telegram.messenger", "com.facebook.orca")

    /** Les applis de l'encoche, dans l'ordre ; seules celles qui sont installées apparaissent. */
    fun charger(ctx: Context, choisies: List<String> = Reglages.encoche): List<Appli> {
        val pm = ctx.packageManager
        val telephone = try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage } catch (_: Throwable) { null }
        val musiques = MUSIQUES.filter { p -> try { pm.getApplicationInfo(p, 0).enabled } catch (_: Throwable) { false } }.take(2)
        return choisies.ifEmpty { listOf(MAPS, WAZE) + musiques + listOfNotNull(telephone, "com.whatsapp") }.distinct().mapNotNull { p ->
            try { Appli(p, pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(), icone(ctx, p), musique = p in lecteurs(ctx)) } catch (_: Throwable) { null }
        }
    }

    /** Pour revenir à l'écran d'origine de la voiture, sans débrancher. */
    const val QUITTER = "quitter"
    const val COMPOSANT_QUITTER = "com.google.android.projection.gearhead/com.google.android.projection.gearhead.oem.OEMExitService"

    /** Le service « voiture » d'une appli : celui de la bibliothèque Car App (Waze…), sinon celui des applis de navigation de Google. */
    fun composantAuto(ctx: Context, paquet: String): String? {
        if (paquet == MAPS) return "$MAPS/com.google.android.apps.gmm.car.GmmCarProjectionService"
        val i = android.content.Intent("androidx.car.app.CarAppService").setPackage(paquet)
        return ctx.packageManager.queryIntentServices(i, 0).firstOrNull()?.serviceInfo?.let { android.content.ComponentName(it.packageName, it.name).flattenToString() }
    }

    /** Les lecteurs de musique qui se déclarent pour Android Auto. */
    private fun lecteurs(ctx: Context): Set<String> = ctx.packageManager.run {
        queryIntentServices(android.content.Intent("android.media.browse.MediaBrowserService"), 0).mapNotNull { it.serviceInfo?.packageName }.distinct().filter { p ->
            try { getApplicationInfo(p, android.content.pm.PackageManager.GET_META_DATA).metaData?.containsKey("com.google.android.gms.car.application") == true } catch (_: Throwable) { false }
        }.toSet()
    }

    private val EXCLUES = setOf("com.google.android.projection.gearhead", "com.google.android.googlequicksearchbox", "com.android.bluetooth",
        "com.samsung.android.app.interpreter", "com.samsung.android.bixby.agent", "com.samsung.android.messaging", "com.oneui.auto")

    /** Les applis utilisables en voiture : téléphone et messages (nos écrans), puis toutes celles qui ont une version Android Auto. */
    fun voiture(ctx: Context): List<Appli> {
        val pm = ctx.packageManager
        fun services(action: String, categorie: String? = null) = pm.queryIntentServices(android.content.Intent(action).apply { if (categorie != null) addCategory(categorie) }, 0).mapNotNull { it.serviceInfo }
        val composants = LinkedHashMap<String, String>()
        for (s in services("androidx.car.app.CarAppService")) composants.putIfAbsent(s.packageName, android.content.ComponentName(s.packageName, s.name).flattenToString())
        // lecteurs de musique : seulement ceux qui se déclarent pour Android Auto
        val lecteurs = lecteurs(ctx)
        for (s in services("android.media.browse.MediaBrowserService")) if (s.packageName in lecteurs) composants.putIfAbsent(s.packageName, android.content.ComponentName(s.packageName, s.name).flattenToString())
        composants[MAPS] = composantAuto(ctx, MAPS)!!
        val musiques = composants.keys.filter { it in MUSIQUES }.toSet()
        val declarees = services("androidx.car.app.CarAppService", "androidx.car.app.category.NAVIGATION").mapTo(HashSet()) { it.packageName }
        val navigations = declarees + MAPS - MUSIQUES.toSet()
        val telephone = try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage } catch (_: Throwable) { null }
        return (listOfNotNull(telephone, "com.whatsapp") + composants.keys.sortedBy { when (it) { MAPS -> 0; WAZE -> 1; in MUSIQUES, in lecteurs -> 2; in navigations -> 3; else -> 4 } }).distinct().filter { it !in EXCLUES }.mapNotNull { p ->
            try { pm.getApplicationInfo(p, 0).let { i -> if (!i.enabled) null else Appli(p, pm.getApplicationLabel(i).toString(), icone(ctx, p),
                // un lecteur de musique qui se déclare « navigation » prendrait la place de Maps : lui passe par notre écran Musique
                composants[p]?.takeIf { !(p in musiques && p in declarees) }, p in navigations, p in lecteurs && (p in MUSIQUES || p !in declarees)) } } catch (_: Throwable) { null }
        }
    }

    /** Samsung met en veille profonde les applis peu utilisées : Android Auto les refuse tant qu'on ne les a pas rouvertes. */
    fun endormie(ctx: Context, paquet: String) = try { !ctx.packageManager.getApplicationInfo(paquet, 0).enabled } catch (_: Throwable) { false }

    /** Les [combien] applis qui tiennent dans l'encoche : sur un écran étroit, on retire d'abord le 2e lecteur de musique, puis Waze. */
    fun tenir(l: List<Appli>, combien: Int): List<Appli> {
        val r = l.toMutableList()
        while (r.size > combien) {
            val musiques = r.filter { it.paquet in MUSIQUES }
            r.remove(musiques.getOrNull(1) ?: r.firstOrNull { it.paquet == WAZE } ?: r.last())
        }
        return r
    }

    /** Vraie icône de l'appli, découpée avec l'arrondi Samsung (superellipse 3,6 mesurée sur One UI). */
    fun icone(ctx: Context, paquet: String, t: Int = 192): ImageBitmap {
        val d = ctx.packageManager.getApplicationIcon(paquet)
        val b = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (d is AdaptiveIconDrawable) {
            // les calques font 108 dp dont 72 visibles : on dessine une fois et demie plus grand que l'icône
            for (calque in listOfNotNull(d.background, d.foreground)) {
                calque.setBounds(-t / 4, -t / 4, t + t / 4, t + t / 4); calque.draw(c)
            }
        } else { d.setBounds(0, 0, t, t); d.draw(c) }
        // icône au fond presque noir : on l'éclaircit un peu, sinon elle disparaît dans l'encoche
        val bords = listOf(t / 2 to 6, 6 to t / 2, t - 7 to t / 2, t / 2 to t - 7).map { (x, y) -> b.getPixel(x, y) }
        if (bords.all { android.graphics.Color.alpha(it) > 200 && android.graphics.Color.luminance(it) < .02f }) c.drawColor(0xFF2A2C30.toInt(), PorterDuff.Mode.SCREEN)
        val masque = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
        Canvas(masque).drawPath(superellipse(t / 2f), Paint(Paint.ANTI_ALIAS_FLAG))
        c.drawBitmap(masque, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return b.asImageBitmap()
    }

    private fun superellipse(r: Float, n: Double = 3.6) = Path().apply {
        for (i in 0 until 240) {
            val a = 2 * Math.PI * i / 240
            val x = r + r * (sign(cos(a)) * abs(cos(a)).pow(2 / n)).toFloat()
            val y = r + r * (sign(sin(a)) * abs(sin(a)).pow(2 / n)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

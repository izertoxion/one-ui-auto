package com.oneui.auto.voiture

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Mesures de l'écran de la voiture, en unités de dessin. Tout s'y adapte : petit écran 7 pouces, 16/9, très large, vertical.
 * L'unité dépend de la taille réelle de l'écran : un petit écran montre les mêmes choses en plus gros, un grand en montre plus.
 */
class Gabarit(val l: Float, val h: Float) {
    val vertical = h > l * 1.05f
    /** Colonne des widgets à droite de la carte. */
    val colonne = (l * .322f).coerceIn(300f, 440f)
    /** Place des widgets : largeur à droite de la carte, ou hauteur dessous sur un écran vertical. */
    fun widgets(meteo: Boolean) = if (!vertical) colonne else (if (h > 1000) 250f else 220f) + (if (meteo && h > 1150) 254f else 0f)
    /** Écran étroit : les boutons des coins se serrent, pour laisser la place aux applis (les quatre restent toujours là). */
    val coinsReduits = l < 760f
    val coin = if (coinsReduits) 112f else 154f
    /** Combien d'applis tiennent dans l'encoche. */
    val applis = ((l - 2 * (coin + 24f) - 32f) / 62f).toInt().coerceIn(2, 8)
    fun panneau(largeur: Float) = min(largeur, l - 44f)

    companion object {
        /** Combien de pixels vaut une unité : le petit côté de l'écran fait 560 unités sur un petit écran, 720 sur un écran courant, plus sur un grand. */
        fun unite(largeur: Int, hauteur: Int, densite: Float): Float {
            val petit = min(largeur, hauteur).toFloat(); val dp = petit / densite
            return petit / (if (dp <= 720f) 560f + (dp - 480f).coerceAtLeast(0f) * (160f / 240f) else min(720f + (dp - 720f) * .5f, 900f))
        }
    }
}
val LocalGabarit = compositionLocalOf { Gabarit(1280f, 720f) }

enum class Ecran { Accueil, Musique, Appels, Messages, Applis, Auto }

/** Une appli ouverte par-dessus l'accueil. Elle grandit depuis [origine] (son icône, ou le widget touché) et y retourne. */
class Fenetre(val ecran: Ecran, val origine: Rect, val icone: ImageBitmap?, val rayon: Float, val auto: Appli? = null) {
    val p = Animatable(0f)
    var ferme by mutableStateOf(false)
    /** Complètement ouverte : ce qu'il y a dessous n'a plus besoin d'être dessiné. */
    var posee by mutableStateOf(false)
}

/** Les fenêtres ouvertes et leurs mouvements. Tout peut être interrompu : on repart d'où on en est. */
class Fenetres(private val portee: CoroutineScope) {
    val liste = mutableStateListOf<Fenetre>()
    val ancres = Ancres()
    val devant get() = liste.lastOrNull { !it.ferme }
    // sans rebond : en dépassant de sa place, la fenêtre mordait sur le fond d'écran et ça ressemblait à une ombre
    private val ressort = spring<Float>(dampingRatio = 1f, stiffness = 340f, visibilityThreshold = .0008f)

    fun ouvrir(e: Ecran, origine: Rect, icone: ImageBitmap?, rayon: Float, auto: Appli? = null) {
        if (e == Ecran.Accueil) return accueil()
        if (devant?.ecran == e && devant?.auto?.paquet == auto?.paquet) return
        val f = Fenetre(e, origine, icone, rayon, auto)
        liste.add(f)
        portee.launch { f.p.animateTo(1f, ressort); if (!f.ferme) { f.posee = true; liste.removeAll { it !== f && liste.indexOf(it) < liste.indexOf(f) } } }
    }

    fun accueil() {
        for (f in liste.filter { !it.ferme }) {
            f.ferme = true; f.posee = false
            if (f !== liste.last()) { liste.remove(f); continue }
            portee.launch { f.p.animateTo(0f, spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = .006f)); liste.remove(f) }
        }
    }

    fun depart(e: Ecran) { if (e != Ecran.Accueil && liste.isEmpty()) liste.add(Fenetre(e, Rect.Zero, null, 0f).also { f -> f.posee = true; portee.launch { f.p.snapTo(1f) } }) }
}

/** Endroits repérés à l'écran, pour faire voler une image de l'un à l'autre. Dans une fenêtre, ils sont pris par rapport à elle, sans son mouvement. */
class Ancres { val lieux = mutableStateMapOf<String, Rect>(); var fenetre: LayoutCoordinates? = null }
val LocalAncres = compositionLocalOf<Ancres?> { null }
val LocalFenetre = compositionLocalOf<Fenetre?> { null }

/** Rectangle d'un élément par rapport à l'écran de la voiture. [coin] : où cet écran est posé (aperçu sur le téléphone). */
fun LayoutCoordinates.dansEcran(coin: Offset) = boundsInRoot().translate(-coin)

const val HAUT = 44f
const val BAS = 84f
const val BORD = 16f

/**
 * Dessine une fenêtre pendant son mouvement : le contenu garde sa vraie taille, on le réduit et on le découpe pour qu'il tienne
 * dans le rectangle du moment. L'icône fond dans le contenu au début.
 */
@Composable
fun BoxScope.FenetreAnimee(f: Fenetre, ancres: Ancres, contenu: @Composable () -> Unit) {
    val marges = Modifier.padding(start = BORD.dp, end = BORD.dp, top = HAUT.dp, bottom = BAS.dp).fillMaxSize()
    fun DrawScope.ou(): Pair<Rect, Float> = etape(f, size, Offset(BORD * density, HAUT * density), 28f * density)
    Box(marges.graphicsLayer {
        val t = f.p.value
        clip = true
        if (t == 1f) { shape = RoundedCornerShape(28.dp); return@graphicsLayer }
        val (r, rayon) = etape(f, size, Offset(BORD * density, HAUT * density), 28f * density)
        val s = max(r.width / size.width, r.height / size.height).coerceAtLeast(.01f)
        transformOrigin = TransformOrigin(0f, 0f); scaleX = s; scaleY = s
        translationX = r.center.x - s * size.width / 2; translationY = r.center.y - s * size.height / 2
        alpha = ((t - .05f) / .25f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }   // fondu fini avant l'arrivée : jamais deux textes l'un sur l'autre
        val (l, h) = r.width / s to r.height / s; val c = rayon / s
        shape = Decoupe(RoundRect(Rect(Offset((size.width - l) / 2, (size.height - h) / 2), Size(l, h)), CornerRadius(c)))
    }) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { ancres.fenetre = it }) { CompositionLocalProvider(LocalFenetre provides f, LocalAncres provides ancres, content = contenu) }
    }
    f.icone?.let { image ->
        Canvas(marges) {
            val a = 1f - ((f.p.value - .12f) / .3f).coerceIn(0f, 1f)
            if (a <= 0f) return@Canvas
            val (r, rayon) = ou(); val c = max(r.width, r.height)
            clipPath(Path().apply { addRoundRect(RoundRect(r, CornerRadius(rayon))) }) {
                drawImage(image, dstOffset = IntOffset((r.center.x - c / 2).roundToInt(), (r.center.y - c / 2).roundToInt()), dstSize = IntSize(c.roundToInt(), c.roundToInt()), alpha = a, filterQuality = FilterQuality.Medium)
            }
        }
    }
    // la pochette vole du widget au lecteur (et retour)
    if (f.ecran == Ecran.Musique && f.icone == null && !f.posee) PochetteVolante(f, ancres)
}

private class Decoupe(private val r: RoundRect) : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(r) }

private fun etape(f: Fenetre, taille: Size, coin: Offset, rayonFin: Float): Pair<Rect, Float> {
    val t = f.p.value
    return lerp(f.origine.translate(-coin), Rect(Offset.Zero, taille), t) to (f.rayon + (rayonFin - f.rayon) * t).coerceAtLeast(0f)
}

/** Pochette affichée pendant le vol ; les deux vraies sont cachées tant qu'elle bouge. */
@Composable
private fun BoxScope.PochetteVolante(f: Fenetre, ancres: Ancres) {
    val image = LocalPochette.current ?: return
    Canvas(Modifier.fillMaxSize()) {
        val de = ancres.lieux["widget"] ?: return@Canvas
        val vers = (ancres.lieux["lecteur"] ?: return@Canvas).translate(Offset(BORD * density, HAUT * density))
        val r = lerp(de, vers, f.p.value); val c = (20f + 8f * f.p.value) * density
        // recadrée comme dans les deux écrans : elle remplit son cadre sans se déformer
        val e = max(r.width / image.width, r.height / image.height); val l = image.width * e; val h = image.height * e
        clipPath(Path().apply { addRoundRect(RoundRect(r, CornerRadius(c))) }) {
            drawImage(image, dstOffset = IntOffset((r.center.x - l / 2).roundToInt(), (r.center.y - h / 2).roundToInt()), dstSize = IntSize(l.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Medium)
        }
    }
}
val LocalPochette = compositionLocalOf<ImageBitmap?> { null }

/** Vrai tant que la pochette est en vol entre le widget et le lecteur. */
fun Fenetre?.enVol() = this != null && ecran == Ecran.Musique && icone == null && !posee

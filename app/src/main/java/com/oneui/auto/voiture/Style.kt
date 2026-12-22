package com.oneui.auto.voiture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.oneui.auto.R
import kotlin.math.max
import kotlin.math.roundToInt

/** Couleurs de la maquette v4. */
object Teintes {
    val widget = Color(0x6B141820)
    val guidage = Color(0xDB0E121A)
    val fenetre = Color(0xB3090C0F)
    val encoche = Color(0xFF050608)
    val rouge = Color(0xFFFF3B30)
    val fort = Color.White
    val moyen = Color.White.copy(alpha = .72f)
    val doux = Color.White.copy(alpha = .55f)
    val trait = Color.White.copy(alpha = .16f)
    val rond = Color.White.copy(alpha = .12f)
}

private fun inter(poids: Int) = Font(
    R.font.inter, FontWeight(poids),
    variationSettings = FontVariation.Settings(FontVariation.weight(poids), FontVariation.Setting("opsz", 32f)),
)
private val Police = FontFamily(inter(300), inter(400), inter(500), inter(600), inter(700))

/** Style de texte : taille en sp (1 sp = 1 px de la maquette), espacement en em, chiffres à largeur fixe. */
fun texte(taille: Number, poids: Int = 500, couleur: Color = Teintes.fort, espacement: Number = -.01f, interligne: Float = 1.2f) = TextStyle(
    color = couleur, fontSize = taille.toFloat().sp, fontWeight = FontWeight(poids), fontFamily = Police, fontFeatureSettings = "tnum",
    letterSpacing = espacement.toFloat().em, lineHeight = interligne.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * Jour : les widgets et les fenêtres en verre passent en clair, comme la maquette. Le haut et le bas de l'écran (posés sur le fond),
 * l'encoche et la musique restent foncés. [LocalModeJour] : la voiture est en mode jour ; [LocalJour] : on est dans une zone claire.
 */
val LocalModeJour = compositionLocalOf { false }
val LocalJour = compositionLocalOf { false }
@Composable fun ZoneClaire(contenu: @Composable () -> Unit) {
    val jour = LocalModeJour.current
    // au passage jour/nuit on refait la zone entière : les listes et les blocs mesurés ne suivraient pas tous le changement de couleur
    key(jour) { CompositionLocalProvider(LocalJour provides jour, content = contenu) }
}
/** Contenu posé sur une couleur vive ou foncée : il reste blanc même dans une zone claire. */
@Composable fun SurCouleur(contenu: @Composable () -> Unit) = CompositionLocalProvider(LocalJour provides false, content = contenu)

private val ENCRE_JOUR = Color(0xFF101216)
/** Les blancs (même transparents) deviennent de l'encre dans une zone claire ; les vraies couleurs ne changent pas. */
private fun Color.selon(jour: Boolean) = if (jour && red > .99f && green > .99f && blue > .99f) ENCRE_JOUR.copy(alpha = if (alpha > .99f) 1f else alpha * .94f) else this
@Composable fun encre() = Color.White.selon(LocalJour.current)
/** Voile posé sur le verre : blanc la nuit, noir léger le jour. */
@Composable fun voile(a: Float) = if (LocalJour.current) Color.Black.copy(alpha = a * .62f) else Color.White.copy(alpha = a)

@Composable
fun Texte(t: String, style: TextStyle, modifier: Modifier = Modifier, lignes: Int = 1) =
    // chiffres à largeur fixe seulement s'il y en a : sur les mots à tiret, ce réglage écarte les lettres
    BasicText(t, modifier, style.copy(color = style.color.selon(LocalJour.current), fontFeatureSettings = if (t.any { it.isDigit() } && '-' !in t) "tnum" else null), maxLines = lignes, overflow = TextOverflow.Ellipsis)

@Composable
fun Picto(id: Int, taille: Dp, modifier: Modifier = Modifier, couleur: Color? = Teintes.fort) =
    Image(painterResource(id), null, modifier.size(taille), colorFilter = couleur?.let { ColorFilter.tint(it.selon(LocalJour.current)) })

/** Image qui couvre tout l'écran sans se déformer, décalée de [origine] (position de celui qui dessine). */
fun DrawScope.couvrir(image: ImageBitmap, ecran: Size, origine: Offset = Offset.Zero) {
    val e = max(ecran.width / image.width, ecran.height / image.height)
    val l = image.width * e; val h = image.height * e
    drawImage(
        image, dstOffset = IntOffset(((ecran.width - l) / 2 - origine.x).roundToInt(), ((ecran.height - h) / 2 - origine.y).roundToInt()),
        dstSize = IntSize(l.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Medium,
    )
}

/** Le fond déjà flouté, la taille de l'écran et où il est posé, pour les vitres. */
class Fond(val flou: ImageBitmap, val ecran: Size) { var coin by mutableStateOf(Offset.Zero) }
val LocalFond = compositionLocalOf<Fond?> { null }

/** Verre dépoli : le même fond d'écran, flouté d'avance, dessiné à sa place exacte derrière la vitre (aucun flou à calculer en roulant). */
@Composable
fun Modifier.verre(rayon: Dp): Modifier {
    val fond = LocalFond.current; val teinte = if (LocalJour.current) Color.White.copy(alpha = .68f) else Teintes.widget
    var place by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { place = it.positionInRoot() }
        .clip(RoundedCornerShape(rayon))
        .drawBehind { fond?.let { couvrir(it.flou, it.ecran, place - it.coin) }; drawRect(teinte) }
}

/** Le même verre pour une fenêtre : sa place finale est connue, on ne la mesure pas pendant le mouvement. */
@Composable
fun Modifier.verreFenetre(): Modifier {
    val fond = LocalFond.current; val teinte = if (LocalJour.current) Color.White.copy(alpha = .86f) else Teintes.fenetre
    return drawBehind { fond?.let { couvrir(it.flou, it.ecran, Offset(BORD * density, HAUT * density)) }; drawRect(teinte) }
}

/** Bouton : s'enfonce légèrement sous le doigt. */
@Composable
fun Modifier.appui(nom: String, action: () -> Unit): Modifier {
    var bas by remember { mutableStateOf(false) }
    val e by animateFloatAsState(if (bas) .92f else 1f, spring(dampingRatio = .6f, stiffness = 900f), label = "appui")
    val faire by rememberUpdatedState(action)
    return semantics { contentDescription = nom; role = Role.Button; onClick { faire(); true } }
        .graphicsLayer { scaleX = e; scaleY = e }
        .pointerInput(Unit) {
            detectTapGestures(onPress = { bas = true; try { tryAwaitRelease() } finally { bas = false } }, onTap = { faire() })
        }
}

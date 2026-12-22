package com.oneui.auto.voiture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Ce que l'encoche montre au-dessus des applis : sa taille (dp) et son contenu. Tout ce qui arrive sort d'ici. */
class Panneau(val cle: String, val largeur: Float, val hauteur: Float, val contenu: @Composable () -> Unit)

private const val BANDE = 68f       // hauteur au repos
private const val EVASE = 18f       // raccord creux avec le bord de l'écran

/**
 * L'encoche noire du bas, avec les applis. Quand un [panneau] est demandé, elle grandit comme un ressort
 * (mêmes réglages que la maquette), puis le contenu apparaît ; à la fermeture, l'inverse.
 * [hauteur] est rendue pour que le reste de l'écran (limitation de vitesse) puisse s'écarter.
 */
@Composable
fun Encoche(donnees: Donnees, panneau: Panneau?, ouvrir: (Appli, Rect) -> Unit, modifier: Modifier = Modifier): Languette {
    val g = LocalGabarit.current
    val applis = Applis.tenir(donnees.applis, g.applis)
    val n = applis.size
    val repos = if (n == 0) 200f else n * 50f + (n - 1) * 12f + 44f
    val ressort = spring<Float>(dampingRatio = .79f, stiffness = 210f, visibilityThreshold = .1f)
    val l = animateFloatAsState(panneau?.largeur?.let { g.panneau(it) }?.coerceAtLeast(repos) ?: repos, ressort, label = "largeur")
    val h = animateFloatAsState(panneau?.hauteur ?: BANDE, ressort, label = "hauteur")

    val places = remember { HashMap<String, Rect>() }
    // l'ancien contenu reste le temps de s'effacer sous le nouveau
    val montres = remember { mutableStateListOf<Panneau>() }
    LaunchedEffect(panneau) { if (panneau != null) { montres.removeAll { it.cle == panneau.cle }; montres.add(panneau) } }

    Box(modifier.fillMaxWidth().height(260.dp)) {
        Box(Modifier.fillMaxWidth().height(260.dp).drawBehind { drawPath(forme(size.width / 2, size.height, l.value.dp.toPx(), h.value.dp.toPx(), density), Teintes.encoche) })
        for (p in montres) key(p.cle) {
            val actuel = p.cle == panneau?.cle
            val place by remember(p, actuel) { derivedStateOf { actuel && abs(h.value - p.hauteur) < 46f } }
            val visible by animateFloatAsState(if (place) 1f else 0f, tween(if (place) 170 else 90), label = "contenu")
            LaunchedEffect(actuel) { if (!actuel) { delay(200); montres.remove(p) } }
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = BANDE.dp).width(g.panneau(p.largeur).dp).height((p.hauteur - BANDE).dp)
                    .graphicsLayer { alpha = visible; translationY = (1 - visible) * 14.dp.toPx() },
                Alignment.Center,
            ) { p.contenu() }
        }
        Row(Modifier.align(Alignment.BottomCenter).height(BANDE.dp).padding(top = 2.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            for (a in applis) Box(Modifier.size(50.dp).onGloballyPositioned { places[a.paquet] = it.boundsInRoot() }.appui(a.nom) { ouvrir(a, places[a.paquet] ?: Rect.Zero) }) {
                Image(a.icone, null, Modifier.size(50.dp))
                Pastille(donnees.pastille(a), Modifier.align(Alignment.TopEnd).offset(6.dp, (-5).dp))
            }
        }
    }
    return remember(l, h) { Languette(l, h) }
}

/** Taille de l'encoche à chaque instant, pour que le reste de l'écran s'écarte. */
class Languette(val largeur: State<Float>, val hauteur: State<Float>)

@Composable
fun Pastille(n: Int, modifier: Modifier) {
    if (n > 0) Box(modifier.defaultMinSize(18.dp, 18.dp).background(Teintes.rouge, CircleShape).padding(horizontal = 4.dp), Alignment.Center) {
        SurCouleur { Texte(if (n > 99) "99+" else "$n", texte(11, 700)) }
    }
}

/** Languette : coins du haut ronds, raccords creux en bas (l'encoche d'un iPhone, à l'envers). */
private fun forme(milieu: Float, bas: Float, l: Float, h: Float, d: Float) = Path().apply {
    val f = EVASE * d
    val r = (22f + ((h / d - BANDE) / 80f).coerceIn(0f, 1f) * 14f) * d
    val g = milieu - l / 2; val dr = milieu + l / 2; val y = bas - h
    moveTo(g - f, bas)
    cubicTo(g - f * .45f, bas, g, bas - f * .45f, g, bas - f)
    lineTo(g, y + r)
    arcTo(Rect(g, y, g + 2 * r, y + 2 * r), 180f, 90f, false)
    lineTo(dr - r, y)
    arcTo(Rect(dr - 2 * r, y, dr, y + 2 * r), 270f, 90f, false)
    lineTo(dr, bas - f)
    cubicTo(dr, bas - f * .45f, dr + f * .45f, bas, dr + f, bas)
    close()
}

/** Réglage du volume dans l'encoche. */
fun panneauVolume(donnees: Donnees) = Panneau("volume", 424f, 136f) {
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 26.dp, top = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Picto(if (donnees.volume <= 0f) R.drawable.p_son_coupe else R.drawable.p_son, 30.dp)
        Box(
            Modifier.weight(1f).height(48.dp).pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown()
                    donnees.regler(d.position.x / size.width)
                    horizontalDrag(d.id) { it.consume(); donnees.regler(it.position.x / size.width) }
                }
            }, Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Teintes.trait)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(donnees.volume).background(Teintes.fort, CircleShape))
            }
        }
    }
}

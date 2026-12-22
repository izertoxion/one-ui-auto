package com.oneui.auto.voiture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Le titre tel que l'écran le montre, partagé par le widget et le lecteur (voir [rememberMorceau]). */
val LocalMorceau = compositionLocalOf<Musique?> { null }

/** Les lecteurs donnent souvent le nouveau titre avant sa pochette : on attend un instant, pour que tout change d'un seul mouvement. */
@Composable
fun rememberMorceau(m: Musique?): Musique? {
    var vu by remember { mutableStateOf(m) }
    LaunchedEffect(m?.cle, m?.empreinte) {
        val avant = vu
        if (avant != null && m?.cle != avant.cle && (m?.pochette == null || m.empreinte == avant.empreinte)) delay(450)
        vu = m
    }
    return if (m != null && m.cle == vu?.cle && m.empreinte == vu?.empreinte) m else vu
}

private val DOUX = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** La pochette : la nouvelle arrive du côté où l'on va et passe par-dessus l'ancienne, qui recule et s'assombrit. */
@Composable
fun ImagePochette(m: Musique?) = AnimatedContent(
    m, Modifier.fillMaxSize(), contentKey = { it?.cle to (it?.empreinte ?: 0) }, label = "pochette",
    transitionSpec = {
        val a = initialState; val b = targetState
        if (a == null || b == null || a.cle == b.cle) fadeIn(tween(350)).togetherWith(fadeOut(tween(350)))
        else {
            val pas = spring<IntOffset>(dampingRatio = .95f, stiffness = 190f)
            slideInHorizontally(pas) { it * b.sens }.togetherWith(slideOutHorizontally(pas) { -it * b.sens * 2 / 5 }).apply { targetContentZIndex = 1f }
        }
    },
) { x ->
    val place = transition.animateFloat({ spring(dampingRatio = .95f, stiffness = 190f) }, label = "recul") { when (it) { EnterExitState.PreEnter -> -1f; EnterExitState.Visible -> 0f; EnterExitState.PostExit -> 1f } }
    Box(Modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape).drawWithContent { drawContent(); if (place.value > 0f) drawRect(Color.Black, alpha = (place.value * .55f).coerceIn(0f, .55f)) }) {
        val image = x?.pochette
        if (image != null) Image(image, null, Modifier.fillMaxSize().graphicsLayer { val e = 1f + .16f * (-place.value).coerceIn(0f, 1f); scaleX = e; scaleY = e }, contentScale = ContentScale.Crop)
        else if (x != null) Box(Modifier.fillMaxSize().background(Color(0xFF2A2D33)), Alignment.Center) { Picto(R.drawable.p_lecture, 34.dp, couleur = Color(0x66FFFFFE)) }
    }
}

/** Un texte du titre en cours : il suit la pochette, avec un léger [retard] d'une ligne à l'autre. */
@Composable
fun LigneMorceau(m: Musique?, retard: Int, modifier: Modifier = Modifier, contenu: @Composable (Musique?) -> Unit) = AnimatedContent(
    m, modifier.fillMaxWidth(), contentKey = { it?.cle }, contentAlignment = Alignment.TopStart, label = "ligne",
    transitionSpec = {
        val s = targetState?.sens ?: 1; val saut = (40 * s)
        (slideInHorizontally(tween(460, retard, DOUX)) { saut * 2 } + fadeIn(tween(280, retard + 90)))
            .togetherWith(slideOutHorizontally(tween(220, retard / 2)) { -saut } + fadeOut(tween(150, retard / 2))).using(SizeTransform(clip = false) { _, _ -> snap() })
    },
) { x -> Box(Modifier.fillMaxWidth()) { contenu(x) } }

/** « Suivant » ou « précédent » : le dessin part dans sa direction et revient. */
@Composable
fun BoutonSaut(sens: Int, picto: Dp, largeur: Dp, hauteur: Dp, action: () -> Unit) {
    val portee = rememberCoroutineScope(); val x = remember { Animatable(0f) }
    Box(Modifier.size(largeur, hauteur).appui(if (sens > 0) "Titre suivant" else "Titre précédent") {
        action(); portee.launch { x.animateTo(10f * sens, tween(90)); x.animateTo(0f, spring(dampingRatio = .5f, stiffness = 420f)) }
    }, Alignment.Center) { Picto(if (sens > 0) R.drawable.p_suivant else R.drawable.p_precedent, picto, Modifier.graphicsLayer { translationX = x.value * density }) }
}

/** Lecture et pause se changent l'un en l'autre. */
@Composable
fun PictoLecture(joue: Boolean, taille: Dp, couleur: Color = Teintes.fort) = AnimatedContent(
    joue, transitionSpec = { (scaleIn(spring(dampingRatio = .6f, stiffness = 600f), .5f) + fadeIn(tween(110))).togetherWith(scaleOut(tween(110), .6f) + fadeOut(tween(90))) }, label = "lecture",
) { Picto(if (it) R.drawable.p_pause else R.drawable.p_lecture, taille, couleur = couleur) }

private fun duree(ms: Long): String { val s = ms.coerceAtLeast(0) / 1000; return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

/**
 * Barre d'avancement du titre, avec le temps écoulé et ce qu'il reste. On la touche ou on la glisse pour aller où l'on veut :
 * elle grossit sous le doigt, montre le temps visé, et le titre y saute quand on lâche.
 */
@Composable
fun Avancement(d: Donnees, epaisseur: Dp = 6.dp) {
    val m = LocalMorceau.current; val total = m?.duree ?: 0L
    val part = if (total > 0) (d.position.toFloat() / total).coerceIn(0f, 1f) else 0f
    var doigt by remember { mutableStateOf<Float?>(null) }
    val tenu by animateFloatAsState(if (doigt != null) 1f else 0f, spring(dampingRatio = .75f, stiffness = 500f), label = "tenu")
    val barre = remember { Animatable(part) }
    LaunchedEffect(part, doigt) {
        val x = doigt
        // chaque seconde elle avance d'un rien ; pour un nouveau titre, elle court jusqu'à sa place
        if (x != null) barre.snapTo(x) else if (abs(part - barre.value) > .02f) barre.animateTo(part, spring(dampingRatio = 1f, stiffness = 280f)) else barre.snapTo(part)
    }
    val aller by rememberUpdatedState { x: Float -> if (total > 0) { val ms = (x * total).toLong(); d.position = ms; d.allerA(ms) } }
    val geste = if (m?.glissable != true) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val a = awaitFirstDown(); a.consume()
            fun ou(x: Float) = (x / size.width).coerceIn(0f, 1f)
            doigt = ou(a.position.x)
            try { if (horizontalDrag(a.id) { it.consume(); doigt = ou(it.position.x) }) doigt?.let { aller(it) } } finally { doigt = null }
        }
    }
    Column(geste.semantics(mergeDescendants = true) { contentDescription = "Avancement du titre"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { aller(it); true } }) {
        Box(Modifier.fillMaxWidth().height(22.dp), Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(epaisseur * (1f + 1.2f * tenu)).clip(CircleShape).background(voile(.24f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(barre.value.coerceIn(0f, 1f)).background(encre(), CircleShape))
            }
        }
        val ms = doigt?.let { (it * total).toLong() } ?: d.position
        val style = texte(13, if (doigt != null) 700 else 500, if (doigt != null) Teintes.fort else Teintes.doux)
        Row {
            Texte(if (m == null) "" else duree(ms), style, Modifier.weight(1f))
            Texte(if (total <= 0) "" else "-" + duree(total - ms), style)
        }
    }
}

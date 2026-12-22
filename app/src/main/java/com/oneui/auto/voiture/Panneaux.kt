package com.oneui.auto.voiture

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val VERT = Color(0xFF2FC65A)
private val VERT_VIF = Color(0xFF3DDC6B)
internal val BLEU = Color(0xFF0A84FF)
private val ENCRE = Color(0xFF0B0D10)
private val GRIS = Color.White.copy(alpha = .1f)
private val DECALAGES = floatArrayOf(.11f, .55f, .33f, .88f, .22f, .66f, .44f)

/** Photo de profil ronde ; l'initiale seulement s'il n'y a pas de photo. */
@Composable
fun Profil(nom: String, photo: ImageBitmap?, taille: Dp, appli: ImageBitmap? = null) = Box(Modifier.size(taille)) {
    Box(Modifier.fillMaxSize().clip(CircleShape).background(voile(.14f)), Alignment.Center) {
        val lettre = nom.firstOrNull { it.isLetter() }?.uppercase()
        when {
            photo != null -> Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            lettre != null -> Texte(lettre, texte(taille.value * .42f, 500))
            else -> Picto(R.drawable.p_contact, taille * .5f)
        }
    }
    if (appli != null) Image(appli, null, Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(taille * .38f))
}

@Composable
internal fun Rond(id: Int, nom: String, taille: Dp, picto: Dp, fond: Color, encre: Color = Color.White, largeur: Dp = taille, tourne: Float = 0f, action: () -> Unit) =
    Box(Modifier.appui(nom, action).size(largeur, taille).background(fond, CircleShape), Alignment.Center) { Picto(id, picto, Modifier.rotate(tourne), encre) }

/** Petites barres qui bougent pendant qu'on parle. */
@Composable
internal fun Onde(barres: Int, hauteur: Dp, ecart: Dp, couleur: Color) {
    val t = rememberInfiniteTransition(label = "onde").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "onde")
    Box(Modifier.size(3.dp * barres + ecart * (barres - 1), hauteur).drawBehind {
        for (i in 0 until barres) {
            val h = size.height * (.25f + .75f * ((sin(2 * PI * (t.value + DECALAGES[i % 7])).toFloat() + 1) / 2))
            drawRoundRect(couleur, Offset(i * (3.dp + ecart).toPx(), (size.height - h) / 2), Size(3.dp.toPx(), h), CornerRadius(1.5f.dp.toPx()))
        }
    })
}

@Composable
internal fun Rangee(marge: Dp = 38.dp, contenu: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = marge, end = marge, top = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically, contenu)

fun panneauAppelEntrant(a: Appel, appli: ImageBitmap?) = Panneau("entrant ${a.cle}", 632f, 200f) {
    Rangee {
        Profil(a.nom, a.photo, 76.dp, appli)
        Column(Modifier.weight(1f)) {
            Texte(a.nom, texte(30, 700, espacement = -.02f, interligne = 1.15f))
            Texte("Appel entrant", texte(18, 500, Color.White.copy(alpha = .62f)), Modifier.padding(top = 4.dp))
        }
        Rond(R.drawable.p_telephone, "Refuser", 76.dp, 39.dp, Teintes.rouge, tourne = 135f, action = a.raccrocher)
        Rond(R.drawable.p_telephone, "Répondre", 76.dp, 39.dp, VERT, action = a.repondre)
    }
}

/** On a coupé le micro nous-mêmes : à remettre dès que l'appel est fini (Android ne le fait pas). */
private var microCoupe = false
fun remettreMicro(ctx: Context) { if (microCoupe) { ctx.getSystemService(AudioManager::class.java).isMicrophoneMute = false; microCoupe = false } }

fun panneauAppelEnCours(a: Appel) = Panneau("encours ${a.cle}", 424f, 146f) {
    val ctx = LocalContext.current
    val son = remember { ctx.getSystemService(AudioManager::class.java) }
    var muet by remember { mutableStateOf(microCoupe) }     // ce qu'on a demandé ; au décrochage, le téléphone coupe parfois le micro un instant
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { t = System.currentTimeMillis(); delay(500) } }
    Rangee(22.dp) {
        Profil(a.nom, a.photo, 48.dp)
        Row(Modifier.weight(1f), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false)) {
                Texte(a.nom, texte(20, 500, interligne = 1.15f))
                val s = a.depuis?.let { (t - it).coerceAtLeast(0) / 1000 }
                Texte(if (s == null) "Appel…" else (if (s >= 3600) "${s / 3600}:" else "") + "%02d:%02d".format(s / 60 % 60, s % 60), texte(16, 500, VERT_VIF))
            }
            if (a.depuis != null && a.nom.length <= 9) Onde(6, 22.dp, 3.dp, VERT_VIF)
        }
        Rond(R.drawable.p_micro, if (muet) "Réactiver le micro" else "Couper le micro", 52.dp, 26.dp, if (muet) Color.White else GRIS, if (muet) ENCRE else Color.White) {
            muet = !muet; microCoupe = muet; son.isMicrophoneMute = muet
        }
        Rond(R.drawable.p_telephone, "Raccrocher", 52.dp, 30.dp, Teintes.rouge, largeur = 72.dp, tourne = 135f, action = a.raccrocher)
    }
}

fun panneauMessage(m: Message, appli: ImageBitmap?, parle: () -> Boolean, ecouter: () -> Unit, repondre: () -> Unit) = Panneau("message ${m.cle} ${m.quand}", 728f, 200f) {
    Rangee {
        Profil(m.nom, m.photo, 72.dp, appli)
        Column(Modifier.weight(1f)) {
            Texte(m.nom, texte(22, 700, espacement = -.015f))
            Texte((m.auteur?.let { "$it : " } ?: "") + m.texte, texte(19, 500, Color.White.copy(alpha = .82f), interligne = 1.3f), Modifier.padding(top = 3.dp), 2)
        }
        Box(Modifier.appui("Écouter le message", ecouter).size(68.dp).background(GRIS, CircleShape), Alignment.Center) {
            if (parle()) Onde(5, 26.dp, 4.dp, Color.White) else Picto(R.drawable.p_son, 34.dp)
        }
        if (m.repondre != null) Rond(R.drawable.p_micro, "Répondre en dictant", 68.dp, 36.dp, Color.White, ENCRE, action = repondre)
    }
}

/** Réponse dictée : rien ne part sans appuyer sur Envoyer. */
fun panneauDictee(dit: () -> String, fini: () -> Boolean, erreur: () -> String?, envoyer: () -> Unit, recommencer: () -> Unit, annuler: () -> Unit) = Panneau("dictee", 632f, 160f) {
    Rangee {
        val pret = fini(); val rate = erreur(); val mots = dit()
        if (!pret && rate == null) Onde(7, 30.dp, 4.dp, BLEU)
        Texte(
            rate ?: mots.ifEmpty { "Je t'écoute" }, texte(if (mots.length > 26) 19 else 23, 500, if (mots.isEmpty()) Color.White.copy(alpha = .5f) else Color.White),
            Modifier.weight(1f), 2,
        )
        Rond(R.drawable.p_croix, "Annuler", 56.dp, 24.dp, GRIS, action = annuler)
        if (pret || rate != null) Rond(R.drawable.p_micro, "Recommencer", 56.dp, 28.dp, GRIS, action = recommencer)
        if (pret) Rond(R.drawable.p_envoyer, "Envoyer", 56.dp, 28.dp, BLEU, action = envoyer)
    }
}

/** Petit mot d'explication, quand quelque chose ne peut pas se faire. */
fun panneauInfo(texte: String, icone: ImageBitmap?) = Panneau("info $texte", 560f, 146f) {
    Rangee(30.dp) {
        if (icone != null) Image(icone, null, Modifier.size(46.dp))
        Texte(texte, texte(19, 500, interligne = 1.3f), Modifier.weight(1f), 2)
    }
}

fun panneauEnvoye(nom: String, reussi: Boolean) = Panneau("envoye", 404f, 136f) {
    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(if (reussi) VERT else Teintes.rouge, CircleShape), Alignment.Center) {
            Picto(if (reussi) R.drawable.p_coche else R.drawable.p_croix, 20.dp)
        }
        Texte(if (reussi) "Envoyé à $nom" else "Message non envoyé", texte(20, 500))
    }
}

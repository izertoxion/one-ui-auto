package com.oneui.auto.voiture

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Barre fine du haut : température, heure, réseau et batterie. [guider] : la carte n'est pas visible, on rappelle la prochaine rue ici. */
@Composable
fun BarreHaut(d: Donnees, guider: Boolean = false) = Box(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 24.dp)) {
    Row(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)), Alignment.Center) {
            d.moi?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Picto(R.drawable.p_contact, 16.dp)
        }
        d.meteo?.let { Texte("${it.degres}°", texte(16, 600)) }
        AnimatedVisibility(guider && d.guidage != null, enter = fadeIn(tween(220)) + expandHorizontally(tween(280)), exit = fadeOut(tween(120)) + shrinkHorizontally(tween(220))) {
            d.guidage?.let { g -> PetitGuidage(g) }
        }
    }
    Texte(SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(d.maintenant)), texte(17, 700), Modifier.align(Alignment.Center))
    Row(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (d.wifi) Picto(R.drawable.p_wifi, 23.dp)
        Picto(RESEAU[d.reseau.coerceIn(0, 4)], 18.dp)
        if (d.batterie >= 0) Box(Modifier.size(34.dp, 20.dp).clip(CircleShape).background(Color.White.copy(alpha = .45f)), Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(d.batterie / 100f).background(Color.White))
            Texte("${d.batterie}", texte(13, 700, Color(0xFF0B0D10)))
        }
    }
}

/** « ↱ 300 m  Quai des Célestins », sur une ligne. */
@Composable
private fun PetitGuidage(g: Guidage) = Row(Modifier.widthIn(max = (LocalGabarit.current.l * .5f - 190f).coerceAtLeast(90f).dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    if (g.fleche != null) Image(g.fleche, null, Modifier.size(24.dp)) else Picto(R.drawable.p_droite, 22.dp)
    if (g.distance.isNotEmpty()) Texte("${g.distance} ${g.unite}", texte(17, 700))
    Texte(g.rue, texte(16, 500, Teintes.moyen), Modifier.weight(1f, fill = false))
}
private val RESEAU = intArrayOf(R.drawable.p_reseau_0, R.drawable.p_reseau_1, R.drawable.p_reseau_2, R.drawable.p_reseau_3, R.drawable.p_reseau_4)

/**
 * L'accueil : la carte, et à côté la musique et la météo. [grand] : de 0 (carte et widgets) à 1 (carte sur tout le panneau) ;
 * la carte s'étire pendant que les widgets glissent dehors. [ecart] = de combien l'encoche dépasse, pour la limitation de vitesse.
 */
@Composable
fun Accueil(d: Donnees, carteGoogle: Boolean, grand: () -> Float, carte: @Composable () -> Unit, poignee: @Composable () -> Unit, ecart: () -> Float, ouvrirMusique: () -> Unit, modifier: Modifier = Modifier) {
    val g = LocalGabarit.current
    Layout({
        Carte(d, carteGoogle, carte, ecart, Modifier)
        ZoneClaire { Widgets(d, g, ouvrirMusique) }
        poignee()
    }, modifier) { m, c ->
        val p = grand().coerceIn(0f, 1f); val w = c.maxWidth; val h = c.maxHeight; val e = (if (g.vertical) 14.dp else 16.dp).roundToPx()
        val place = g.widgets(d.meteo != null).dp.roundToPx()
        val cache = ((place + e) * (1 - p)).roundToInt()
        // les widgets gardent leur taille : ils glissent, ils ne s'écrasent pas
        val widgets = m[1].measure(if (g.vertical) Constraints.fixed(w, place) else Constraints.fixed(place, h))
        val vue = m[0].measure(if (g.vertical) Constraints.fixed(w, h - cache) else Constraints.fixed(w - cache, h))
        val prise = m[2].measure(Constraints())
        layout(w, h) {
            vue.place(0, 0)
            if (p < 1f) widgets.placeWithLayer(if (g.vertical) 0 else w - cache + e, if (g.vertical) h - cache + e else 0) { alpha = 1f - p * p; val s = 1f - .06f * p; scaleX = s; scaleY = s }
            // au milieu de l'espace entre les deux ; carte en grand : dans la marge du bord de l'écran
            if (g.vertical) prise.place((w - prise.width) / 2, h - cache + e / 2 - prise.height / 2) else prise.place(w - cache + e / 2 - prise.width / 2, (h - prise.height) / 2)
        }
    }
}

@Composable
private fun Widgets(d: Donnees, g: Gabarit, ouvrirMusique: () -> Unit) {
    if (g.vertical) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Musique(d, ouvrirMusique, Modifier.weight(1f).fillMaxWidth())
        if (g.h > 1150) d.meteo?.let { WidgetMeteo(it, Modifier.height(240.dp).fillMaxWidth()) }
    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Musique(d, ouvrirMusique, Modifier.weight(300f).fillMaxWidth())
        d.meteo?.let { WidgetMeteo(it, Modifier.weight(280f).fillMaxWidth()) }
    }
}

/** Le widget musique dans la place qu'on lui donne : pochette en grand si c'est haut, en vignette à gauche sinon. */
@Composable
private fun Musique(d: Donnees, ouvrir: () -> Unit, modifier: Modifier) { val ancres = LocalAncres.current; val fond = LocalFond.current; BoxWithConstraints(modifier.onGloballyPositioned { ancres?.lieux?.set("musique", it.dansEcran(fond?.coin ?: Offset.Zero)) }) {
    if (maxHeight > 340.dp && maxHeight > maxWidth * 1.05f) GrandeMusique(d, ouvrir, Modifier.fillMaxSize()) else WidgetMusique(d, maxHeight < 262.dp, ouvrir, Modifier.fillMaxSize())
} }

@Composable
private fun Carte(d: Donnees, carteGoogle: Boolean, carte: @Composable () -> Unit, ecart: () -> Float, modifier: Modifier) =
        Box(modifier.clip(RoundedCornerShape(28.dp))) {
            carte()
            // la carte de Google affiche déjà la prochaine rue et la limitation
            if (!carteGoogle) d.guidage?.let { CarteGuidage(it, Modifier.padding(16.dp)) }
            if (!carteGoogle) d.limite?.let { v ->
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).offset { IntOffset(0, -(ecart().dp.toPx()).roundToInt()) }
                        .size(56.dp).background(Color.White, CircleShape).border(6.dp, Color(0xFFE5332A), CircleShape), Alignment.Center,
                ) { Texte("$v", texte(21, 700, Color(0xFF111317))) }
            }
        }

@Composable
private fun CarteGuidage(g: Guidage, modifier: Modifier) =
    Column(modifier.width(300.dp).clip(RoundedCornerShape(20.dp)).background(Teintes.guidage).padding(18.dp, 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (g.fleche != null) Image(g.fleche, null, Modifier.size(52.dp), colorFilter = ColorFilter.tint(Color.White)) else Picto(R.drawable.p_droite, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Row {
                    Texte(g.distance, texte(36, 700, espacement = -.035f, interligne = 1.05f), Modifier.alignByBaseline())
                    Texte(g.unite, texte(20, 600, interligne = 1.05f), Modifier.alignByBaseline().padding(start = 3.dp))
                }
                Texte(g.rue, texte(17, 600), Modifier.padding(top = 2.dp))
            }
        }
        if (g.reste != null || g.duree != null || g.arrivee != null) {
            Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(voile(.16f)))
            Row {
                Texte(listOfNotNull(g.reste, g.duree).joinToString("   "), texte(15, 500, Teintes.moyen), Modifier.weight(1f))
                g.arrivee?.let { Texte("Arrivée ", texte(15, 500, Teintes.moyen)); Texte(it, texte(15, 700)) }
            }
        }
    }

@Composable
private fun WidgetMusique(d: Donnees, petit: Boolean, ouvrir: () -> Unit, modifier: Modifier) = Column(modifier.verre(28.dp).padding(if (petit) 18.dp else 24.dp)) {
    val m = LocalMorceau.current
    Row(Modifier.appui("Ouvrir la musique", ouvrir), verticalAlignment = Alignment.CenterVertically) {
        Pochette(d, Modifier.size(if (petit) 80.dp else 116.dp), 18.dp)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            LigneMorceau(m, 0) { Texte(it?.titre ?: "Aucune musique", texte(23, 700, espacement = -.015f), Modifier.basicMarquee(Int.MAX_VALUE)) }
            LigneMorceau(m, 50, Modifier.padding(top = 4.dp)) { Texte(it?.artiste ?: if (it == null) "Lance un titre" else "", texte(17, 500, Teintes.moyen)) }
            if (!petit) m?.paquet?.let { p ->
                d.applis.firstOrNull { it.paquet == p }?.let { a ->
                    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Image(a.icone, null, Modifier.size(20.dp)); Texte(a.nom, texte(14, 500, Teintes.doux))
                    }
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Progression(d)
    Spacer(Modifier.weight(.35f))
    Commandes(d)
}

/** La musique seule dans la colonne : la pochette prend toute la largeur. */
@Composable
private fun GrandeMusique(d: Donnees, ouvrir: () -> Unit, modifier: Modifier) = Column(modifier.verre(28.dp).padding(24.dp)) {
    val m = LocalMorceau.current
    Pochette(d, Modifier.weight(1f).fillMaxWidth().appui("Ouvrir la musique", ouvrir), 20.dp)
    LigneMorceau(m, 0, Modifier.padding(top = 14.dp)) { Texte(it?.titre ?: "Aucune musique", texte(23, 700, espacement = -.015f), Modifier.basicMarquee(Int.MAX_VALUE)) }
    LigneMorceau(m, 50, Modifier.padding(top = 2.dp, bottom = 4.dp)) { Texte(it?.artiste ?: if (it == null) "Lance un titre" else "", texte(17, 500, Teintes.moyen)) }
    Progression(d)
    Commandes(d)
}

/** Pochette du widget : elle s'efface quand celle qui vole vers le lecteur prend sa place. */
@Composable
private fun Pochette(d: Donnees, modifier: Modifier, rayon: Dp) {
    val ancres = LocalAncres.current; val fond = LocalFond.current; val fenetre = LocalFenetre.current
    Box(modifier.onGloballyPositioned { ancres?.lieux?.set("widget", it.dansEcran(fond?.coin ?: Offset.Zero)) }.graphicsLayer { alpha = if (fenetre.enVol()) 0f else 1f }
        .clip(RoundedCornerShape(rayon)).background(voile(.12f))) { ImagePochette(LocalMorceau.current) }
}

@Composable
private fun Progression(d: Donnees) = Avancement(d, 4.dp)

@Composable
private fun Commandes(d: Donnees) {
    val m = d.musique
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        val c = d.commandes
        BoutonSaut(-1, 38.dp, 68.dp, 56.dp) { c?.precedent() }
        Box(Modifier.size(68.dp, 56.dp).appui(if (m?.joue == true) "Pause" else "Lecture") { c?.lectureOuPause() }, Alignment.Center) { PictoLecture(m?.joue == true, 44.dp) }
        BoutonSaut(1, 38.dp, 68.dp, 56.dp) { c?.suivant() }
    }
}

@Composable
fun BoutonPicto(id: Int, nom: String, picto: Dp, largeur: Dp, hauteur: Dp, action: () -> Unit) =
    Box(Modifier.size(largeur, hauteur).appui(nom, action), Alignment.Center) { Picto(id, picto) }

@Composable
private fun WidgetMeteo(m: Meteo, modifier: Modifier) = BoxWithConstraints(modifier) { val heures = maxHeight > 225.dp; Column(Modifier.fillMaxSize().verre(28.dp).padding(24.dp)) {
    val clair = LocalJour.current
    Row {
        Column(Modifier.weight(1f)) {
            Texte(m.ville, texte(17, 600))
            Texte("${m.degres}°", texte(64, 400, espacement = -.045f, interligne = 1.1f))
        }
        Column(horizontalAlignment = Alignment.End) {
            Image(androidx.compose.ui.res.painterResource(CielActuel.picto(m.code, m.nuit, clair)), null, Modifier.size(60.dp, 47.dp))
            Texte(m.ciel, texte(15, 500, Teintes.moyen), Modifier.padding(top = 2.dp))
            Texte("Max ${m.max}°  Min ${m.min}°", texte(15, 500, Teintes.moyen), Modifier.padding(top = 2.dp))
        }
    }
    if (!heures) return@Column
    Spacer(Modifier.weight(1f))
    Box(Modifier.fillMaxWidth().height(1.dp).background(voile(.16f)))
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (h in m.heures.take(5)) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Texte("${h.heure} h", texte(15, 500, Teintes.moyen))
            Image(androidx.compose.ui.res.painterResource(CielActuel.picto(h.code, h.nuit, clair)), null, Modifier.padding(vertical = 5.dp).size(35.dp, 28.dp))
            Texte("${h.degres}°", texte(18, 700))
        }
    }
} }

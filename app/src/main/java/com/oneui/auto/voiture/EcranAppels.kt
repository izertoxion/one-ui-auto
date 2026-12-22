package com.oneui.auto.voiture

import android.provider.CallLog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val SOUS = Color.White.copy(alpha = .62f)
@Composable internal fun vertAppel() = if (LocalJour.current) Color(0xFF159A43) else Color(0xFF3DDC6B)
@Composable private fun rougeDoux() = if (LocalJour.current) Color(0xFFD5352B) else Color(0xFFFF6B61)

/** Téléphone : favoris (ou recherche à la voix, ou clavier) à gauche, appels récents à droite. */
@Composable
fun EcranAppels(d: Donnees) {
    val ctx = LocalContext.current
    var clavier by remember { mutableStateOf(false) }
    var recherche by remember { mutableStateOf(false) }
    var trouves by remember { mutableStateOf<List<Contact>>(emptyList()) }
    val voix = d.voix
    LaunchedEffect(Unit) { d.lireCarnet() }
    LaunchedEffect(recherche, voix.dit) { trouves = if (recherche && voix.dit.isNotEmpty()) withContext(Dispatchers.IO) { Carnet.chercher(ctx, voix.dit) } else emptyList() }
    DisposableEffect(Unit) { onDispose { voix.arreter() } }
    fun fermerRecherche() { voix.arreter(); recherche = false }

    Volets(.5f, { m ->
        Column(m, Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.weight(1f).height(56.dp).appui("Rechercher un contact à la voix") { clavier = false; recherche = true; voix.ecouter() }
                        .background(voile(.1f), CircleShape).padding(horizontal = 20.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Picto(R.drawable.p_recherche, 22.dp, couleur = if (recherche) Color.White else SOUS)
                    val mots = voix.dit
                    Texte(if (!recherche) "Rechercher un contact" else voix.erreur ?: mots.ifEmpty { "Dis un nom" }, texte(18, 500, if (recherche && mots.isNotEmpty()) Color.White else SOUS), Modifier.weight(1f))
                }
                val ferme = recherche || clavier
                Box(Modifier.appui(if (ferme) "Fermer" else "Clavier") { if (recherche) fermerRecherche() else clavier = !clavier }.size(56.dp).background(voile(.1f), CircleShape), Alignment.Center) {
                    Picto(if (ferme) R.drawable.p_croix else R.drawable.p_clavier, if (ferme) 24.dp else 22.dp)
                }
            }
            AnimatedContent(clavier, Modifier.weight(1f), { (fadeIn(tween(200, 60)) + scaleIn(tween(260, 40), .96f)).togetherWith(fadeOut(tween(120))) }, label = "clavier") { c -> Column(Modifier.fillMaxSize()) {
            if (c) Clavier(Modifier.weight(1f)) { Carnet.appeler(ctx, it) }
            else {
                val liste = if (recherche) trouves else d.favoris
                when {
                    liste.isNotEmpty() -> Contacts(liste, Modifier.weight(1f)) { if (recherche) fermerRecherche(); Carnet.appeler(ctx, it.numero) }
                    recherche -> Vide(if (voix.dit.isEmpty()) "Par exemple « Maman »" else "Aucun contact à ce nom")
                    else -> Vide("Ajoute des favoris dans Contacts pour les retrouver ici")
                }
            }
            } }
        }
    }, { m ->
        Column(m.clip(RoundedCornerShape(24.dp)).background(voile(.055f)).padding(start = 4.dp, end = 12.dp, top = 20.dp)) {
            Texte("Récents", texte(24, 700, espacement = -.015f), Modifier.padding(start = 20.dp, bottom = 8.dp))
            if (d.recents.isEmpty()) Vide("Aucun appel récent")
            else LazyColumn { items(d.recents) { LigneRecent(it) { Carnet.appeler(ctx, it.numero) } } }
        }
    })
}

/** Deux volets côte à côte, ou l'un sous l'autre sur un écran vertical. [part] : place du premier. */
@Composable
internal fun Volets(part: Float, premier: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    val g = LocalGabarit.current; val marge = if (g.h < 640 && !g.vertical) 16.dp else 24.dp
    val m = Modifier.fillMaxSize().verreFenetre().padding(marge)
    if (g.vertical) Column(m, Arrangement.spacedBy(marge)) { premier(Modifier.weight(part).fillMaxWidth()); second(Modifier.weight(1f - part).fillMaxWidth()) }
    else Row(m, Arrangement.spacedBy(marge)) { premier(Modifier.weight(part).fillMaxHeight()); second(Modifier.weight(1f - part).fillMaxHeight()) }
}

@Composable
internal fun ColumnScope.Vide(t: String) = Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Alignment.Center) { Texte(t, texte(18, 500, SOUS), lignes = 2) }

/** Autant de contacts qu'il en tient vraiment, toujours assez gros pour le doigt. */
@Composable
private fun Contacts(l: List<Contact>, modifier: Modifier, appeler: (Contact) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val lignes = ((maxHeight.value + 12) / 102).toInt().coerceIn(1, 6); val colonnes = (maxWidth.value / 205).toInt().coerceIn(1, 3)
    val photo = ((maxHeight.value + 12) / lignes - 12 - 28).coerceIn(44f, if (maxWidth.value / colonnes < 250) 50f else 64f).dp
    val bord = if (colonnes > 1 && maxWidth < 560.dp) 14.dp else 20.dp
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (i in 0 until lignes) Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            for (j in 0 until colonnes) {
                val c = l.getOrNull(i * colonnes + j)
                if (c == null) Spacer(Modifier.weight(1f))
                else Row(
                    Modifier.weight(1f).fillMaxHeight().appui("Appeler ${c.nom}") { appeler(c) }.clip(RoundedCornerShape(24.dp)).background(voile(.07f)).padding(horizontal = bord),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Profil(c.nom, c.photo, photo)
                    Column { Texte(c.nom, texte(if (photo < 60.dp) 19 else 22, 500)); Texte(c.type, texte(15, 500, SOUS), Modifier.padding(top = 2.dp)) }
                }
            }
        }
    }
}

@Composable
private fun LigneRecent(r: Recent, appeler: () -> Unit) = Row(Modifier.fillMaxWidth().height(78.dp).padding(start = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    val sortant = r.sens == CallLog.Calls.OUTGOING_TYPE
    Picto(if (r.manque) R.drawable.p_manque else if (sortant) R.drawable.p_sortant else R.drawable.p_entrant, 22.dp, couleur = if (r.manque) rougeDoux() else Teintes.doux)
    Column(Modifier.weight(1f)) {
        Texte(r.nom, texte(20, 500, if (r.manque) rougeDoux() else Color.White))
        Texte(if (r.manque) "Appel manqué" else if (r.duree < 60) "${r.duree} s" else "${r.duree / 60} min", texte(15, 500, SOUS), Modifier.padding(top = 2.dp))
    }
    Texte(quand(r.quand), texte(15, 500, SOUS))
    if (r.numero.isNotBlank()) Box(Modifier.appui("Appeler ${r.nom}", appeler).size(52.dp).background(voile(.1f), CircleShape), Alignment.Center) { Picto(R.drawable.p_telephone, 26.dp, couleur = vertAppel()) }
    else Spacer(Modifier.size(52.dp))
}

/** Clavier pour composer un numéro. Sans beaucoup de hauteur, le bouton d'appel monte à côté du numéro. */
@Composable
private fun Clavier(modifier: Modifier, appeler: (String) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val serre = maxHeight < 400.dp
    var n by remember { mutableStateOf("") }
    @Composable fun Appel(m: Modifier) = Box(Modifier.appui("Appeler") { if (n.isNotEmpty()) appeler(n) }.then(m).background(if (n.isEmpty()) voile(.07f) else Color(0xFF2FC65A), CircleShape), Alignment.Center) { if (n.isEmpty()) Picto(R.drawable.p_telephone, 30.dp) else SurCouleur { Picto(R.drawable.p_telephone, 30.dp) } }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Texte(n.chunked(2).joinToString(" ").ifEmpty { "Compose un numéro" }, texte(if (n.isEmpty()) 20 else 30, 500, if (n.isEmpty()) SOUS else Color.White), Modifier.weight(1f))
            if (n.isNotEmpty()) Box(Modifier.appui("Effacer") { n = n.dropLast(1) }.size(52.dp), Alignment.Center) { Picto(R.drawable.p_croix, 24.dp, couleur = SOUS) }
            if (serre) Appel(Modifier.size(84.dp, 54.dp))
        }
        for (rang in listOf("123", "456", "789", "*0#")) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            for (t in rang) Box(Modifier.weight(1f).fillMaxHeight().appui("$t") { if (n.length < 20) n += t }.clip(RoundedCornerShape(20.dp)).background(voile(.07f)), Alignment.Center) { Texte("$t", texte(if (serre) 26 else 30, 500)) }
        }
        if (!serre) Appel(Modifier.size(200.dp, 60.dp))
    }
}

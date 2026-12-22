package com.oneui.auto.voiture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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

/** Une ligne de discussion. [auteur] est null pour un message envoyé d'ici ou par moi. */
class Ligne(val texte: String, val auteur: String?, val quand: Long)

/** Une discussion connue par ses notifications : elle reste ici même quand la notification a disparu du téléphone. */
class Conversation(val cle: String, val paquet: String) {
    var dernier by mutableStateOf<Message?>(null)
    var nonLu by mutableStateOf(false)
    val lignes = mutableStateListOf<Ligne>()

    fun ajouter(m: Message) {
        dernier = m
        for (l in m.lignes) if (lignes.none { it.texte == l.texte && kotlin.math.abs(it.quand - l.quand) < 60_000 && (it.auteur == null) == (l.auteur == null) }) lignes += l
        if (lignes.zipWithNext().any { (a, b) -> a.quand > b.quand }) lignes.sortBy { it.quand }
        while (lignes.size > 40) lignes.removeAt(0)
    }
}

private val BLEU_ENVOYE = Color(0xFF0A84FF)

/** Messages : les discussions à gauche, celle qui est ouverte à droite, avec réponses rapides et dictée. */
@Composable
fun EcranMessages(d: Donnees) {
        val liste = d.conversations.sortedByDescending { it.dernier?.quand ?: 0L }
        val ouverte = liste.firstOrNull { it.cle == d.ouverte } ?: liste.firstOrNull()
        LaunchedEffect(ouverte, ouverte?.dernier) { ouverte?.nonLu = false }
    Volets(if (LocalGabarit.current.vertical) .38f else .36f, { v ->
        Column(v) {
            Texte("Messages", texte(24, 700, espacement = -.015f), Modifier.padding(start = 16.dp, top = 4.dp, bottom = 14.dp))
            if (liste.isEmpty()) Vide("Tes discussions arriveront ici avec les prochains messages")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(liste, key = { it.cle }) { c -> Box(Modifier.animateItem()) { LigneConversation(d, c, c === ouverte) { d.ouverte = c.cle } } }
            }
        }
    }, { v ->
        AnimatedContent(ouverte, v.clip(RoundedCornerShape(24.dp)).background(voile(.055f)), { (fadeIn(tween(220, 40)) + slideInHorizontally(tween(300, 20)) { it / 14 }).togetherWith(fadeOut(tween(120))) }, label = "discussion") { c ->
            Column(Modifier.fillMaxSize().padding(20.dp, 18.dp, 20.dp, 20.dp)) {
                val m = c?.dernier
                if (c == null || m == null) Vide("Aucune discussion ouverte") else Discussion(d, c, m, Modifier.weight(1f))
            }
        }
    })
}

@Composable
private fun LigneConversation(d: Donnees, c: Conversation, active: Boolean, ouvrir: () -> Unit) {
    val m = c.dernier ?: return
    Row(
        Modifier.fillMaxWidth().height(88.dp).appui(m.nom, ouvrir).clip(RoundedCornerShape(24.dp)).background(if (active) voile(.1f) else Color.Transparent).padding(horizontal = 16.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Profil(m.nom, m.photo, 60.dp, d.icone(m.paquet))
        Column(Modifier.weight(1f)) {
            Texte(m.nom, texte(20, 500))
            val l = c.lignes.lastOrNull()
            Texte((if (l?.auteur == null && l != null) "Toi : " else "") + (l?.texte ?: m.texte), texte(15, 500, if (c.nonLu) Color.White else SOUS), Modifier.padding(top = 3.dp))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Texte(quand(c.lignes.lastOrNull()?.quand ?: m.quand), texte(15, 500, Teintes.doux))
            if (c.nonLu) Box(Modifier.size(12.dp).background(BLEU_ENVOYE, CircleShape))
        }
    }
}

@Composable
private fun Discussion(d: Donnees, c: Conversation, m: Message, modifier: Modifier) = Column(modifier) {
    val ctx = LocalContext.current
    val numero by produceState<String?>(null, m.nom) { value = if (m.groupe) null else withContext(Dispatchers.IO) { Carnet.numeroDe(ctx, m.nom) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Texte(m.nom, texte(26, 700, espacement = -.015f))
            Texte(d.nomAppli(m.paquet), texte(15, 500, SOUS))
        }
        numero?.let { n ->
            Box(Modifier.appui("Appeler ${m.nom}") { Carnet.appeler(ctx, n) }.size(56.dp).background(voile(.1f), CircleShape), Alignment.Center) { Picto(R.drawable.p_telephone, 28.dp, couleur = vertAppel()) }
        }
    }
    val etat = rememberLazyListState()
    LaunchedEffect(c.cle, c.lignes.size) { if (c.lignes.isNotEmpty()) etat.scrollToItem(c.lignes.size - 1) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), etat, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        items(c.lignes.size) { i ->
            val l = c.lignes[i]; val avant = c.lignes.getOrNull(i - 1)
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), if (l.auteur == null) Alignment.End else Alignment.Start) {
                if (avant == null || l.quand - avant.quand > 10 * 60_000) Texte(quand(l.quand), texte(15, 500, Teintes.doux), Modifier.align(Alignment.CenterHorizontally))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f, fill = false).widthIn(max = 500.dp).background(if (l.auteur == null) BLEU_ENVOYE else voile(.13f), RoundedCornerShape(26.dp)).padding(20.dp, 14.dp)) {
                        val t = @Composable { Texte((if (m.groupe && l.auteur != null) "${l.auteur} : " else "") + l.texte, texte(21, 500, interligne = 1.3f), lignes = 8) }
                        if (l.auteur == null) SurCouleur(t) else t()
                    }
                    if (l.auteur != null && i == c.lignes.lastIndex) Box(Modifier.appui("Écouter le message") { if (d.voix.parle) d.voix.taire() else d.voix.lire("${l.auteur} : ${l.texte}") }.size(56.dp).background(voile(.1f), CircleShape), Alignment.Center) { Picto(R.drawable.p_son, 29.dp) }
                }
            }
        }
    }
    if (m.repondre != null) {
        Row(Modifier.padding(bottom = 12.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            val rapides = listOfNotNull("Oui, je m'en occupe", d.guidage?.arrivee?.let { "J'arrive à $it" } ?: "Je suis sur la route", "Je t'appelle")
            for (t in rapides) Box(Modifier.appui("Envoyer $t") { d.envoyer(m, t) }.height(52.dp).background(voile(.1f), CircleShape).padding(horizontal = 20.dp), Alignment.Center) { Texte(t, texte(18, 500)) }
        }
        Row(Modifier.fillMaxWidth().height(68.dp).appui("Dicter une réponse") { d.reponse = m }.background(voile(.1f), CircleShape).padding(start = 26.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Texte("Dicter une réponse à ${m.nom}", texte(20, 500, SOUS), Modifier.weight(1f))
            Box(Modifier.size(52.dp).background(encre(), CircleShape), Alignment.Center) { val i = if (LocalJour.current) Color.White else Color(0xFF0B0D10); SurCouleur { Picto(R.drawable.p_micro, 29.dp, couleur = i) } }
        }
    }
}

package com.oneui.auto.voiture

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Le bouton micro : on parle, il comprend (voir [Commandes]) et il agit. Tout se passe dans l'encoche.
 * [ouvrir] ouvre une appli par son nom, [accueil] ramène à la carte.
 */
class Assistant(private val ctx: Context, private val d: Donnees, private val portee: CoroutineScope, private val ouvrir: (Appli) -> Unit, private val accueil: () -> Unit) {
    var ecoute by mutableStateOf(false)
        private set
    /** Nom exactement égal à celui qu'on a dit : l'appel part tout seul après un décompte. Sinon il faut toucher, pour ne jamais appeler quelqu'un d'autre. */
    var sur by mutableStateOf(false)
        private set
    /** Personnes trouvées pour un appel. */
    var choix by mutableStateOf<List<Contact>>(emptyList())
        private set

    fun demarrer() {
        if (d.appel != null) return dire("Termine ton appel avant de me parler.")      // le micro de la voiture sert à l'appel
        d.info = null; choix = emptyList(); ecoute = true; d.voix.ecouter() }
    fun fermer() { if (ecoute) d.voix.arreter(); ecoute = false; choix = emptyList() }

    fun comprendre(phrase: String) {
        ecoute = false; d.voix.arreter()
        when (val o = Commandes.comprendre(phrase)) {
            null -> dire("Je n'ai pas compris « $phrase ».")
            is Ordre.Appeler -> portee.launch {
                val numero = o.qui.filter { it.isDigit() || it == '+' }
                val l = if (numero.length >= 3 && o.qui.none { it.isLetter() }) listOf(Contact(o.qui, numero, "Numéro", null)) else withContext(Dispatchers.IO) { proches(o.qui).flatMap { Carnet.chercher(ctx, it, 3) }.distinctBy { it.nom }.sortedBy { if (Commandes.simple(it.nom) in proches(o.qui).map(Commandes::simple)) 0 else 1 } }
                // un nom exactement égal l'emporte sur les autres (« Maman » face à « Maman de Paul »)
                val exact = l.filter { Commandes.simple(it.nom) == Commandes.simple(o.qui) }
                sur = exact.size == 1 || numero.length >= 3
                choix = exact.ifEmpty { l.take(3) }
                if (choix.isEmpty()) dire("« ${o.qui} » n'est pas dans tes contacts.")
            }
            is Ordre.Aller -> { EcranVoitureService.aller(o.ou); accueil(); dire("Recherche de « ${o.ou} »", EcranVoitureService.navigation) }
            is Ordre.Jouer -> appliNommee(o.quoi)?.let(ouvrir) ?: portee.launch { jouer(o.quoi) }
            is Ordre.Ouvrir -> appliNommee(o.quoi)?.let(ouvrir) ?: dire("Je ne trouve pas « ${o.quoi} » dans tes applis de voiture.")
            is Ordre.Ecrire -> {
                val m = d.conversations.filter { it.dernier?.repondre != null }.maxByOrNull { c -> ressemble(c.dernier!!.nom, o.qui) * 1e13 + c.dernier!!.quand }?.dernier?.takeIf { ressemble(it.nom, o.qui) > 0 }
                when {
                    m == null -> dire("Je peux répondre à quelqu'un qui t'a écrit, mais je ne vois pas de message de « ${o.qui} ».")
                    else -> { d.brouillon = o.texte; d.reponse = m }          // toujours relu avant d'être envoyé
                }
            }
            is Ordre.Volume -> d.regler(o.valeur ?: (d.volume + o.pas))
            Ordre.Pause -> d.musique?.let { if (it.joue) d.commandes?.lectureOuPause() }
            Ordre.Lecture -> d.musique.let { if (it == null) dire("Aucun lecteur de musique ouvert.") else if (!it.joue) d.commandes?.lectureOuPause() }
            Ordre.Suivant -> d.commandes?.suivant()
            Ordre.Precedent -> d.commandes?.precedent()
            Ordre.LireMessages -> {
                val l = d.conversations.filter { it.nonLu }.sortedBy { it.dernier?.quand }
                if (l.isEmpty()) dire("Aucun nouveau message.", parle = true)
                else { d.voix.lire(l.joinToString(". ") { c -> "${c.dernier?.nom} : ${c.dernier?.texte}" }); l.forEach { c -> c.nonLu = false; c.dernier?.marquerLu?.invoke() }; dire(if (l.size == 1) "Message de ${l[0].dernier?.nom}" else "${l.size} messages") }
            }
            Ordre.Heure -> dire(CielActuel.heure(), parle = true)
            Ordre.Temps -> d.meteo.let { if (it == null) dire("Active la météo dans One UI Auto, sur ton téléphone.") else dire(CielActuel.phrase(it), parle = true) }
            Ordre.Accueil -> accueil()
        }
    }

    /** Le lecteur cherche lui-même ; s'il ne sait pas faire ou s'il rate, on cherche dans ses listes (et on s'en souvient). */
    private suspend fun jouer(quoi: String) {
        val m = d.commandes; val p = m?.voulu() ?: d.applis.firstOrNull { it.musique }?.paquet ?: return dire("Aucun lecteur de musique ouvert.")
        Reglages.charger(ctx)
        if (m != null && p == m.paquet && !Reglages.rateRecherche(ctx, p) && m.chercher(quoi)) {
            dire("Je mets « $quoi ».", p)
            for (i in 0 until 20) {
                delay(400)
                if (i >= 4 && m.joue) return
                if (i >= 7 && m.arrete()) break
            }
            if (m.joue) return
            Reglages.noterRate(ctx, p)
        }
        dire("Je cherche « $quoi »…", p)
        val t = d.bibliotheque.trouver(p, quoi) ?: return dire("${d.nomAppli(p)} n'a rien trouvé pour « $quoi ».", p)
        dire("Je mets « ${t.titre} ».", p); d.commandes?.lancer(p, t.lecteur, t.id)
        delay(8000); t.lien.disconnect()
    }

    /** « Maman » peut être enregistrée « Mama » ou « Mère ». */
    private fun proches(qui: String): List<String> {
        val groupes = listOf(listOf("maman", "mama", "mere", "mum", "yemma"), listOf("papa", "baba", "pere", "dad", "yabba"))
        val s = Commandes.simple(qui)
        return listOf(qui) + groupes.firstOrNull { s in it }.orEmpty().filter { it != s }
    }

    private fun dire(texte: String, paquet: String? = null, parle: Boolean = false) { d.info = texte to paquet?.let(d::icone); if (parle) d.voix.lire(texte) }

    private fun appliNommee(nom: String): Appli? {
        val s = Commandes.simple(nom)
        val alias = when { Regex("carte|maps|google maps").matches(s) -> Applis.MAPS; Regex("(?:mes )?messages?|whatsapp").matches(s) -> "com.whatsapp"; else -> null }
        val l = d.applisVoiture + d.applis
        return l.firstOrNull { it.paquet == alias } ?: if (Regex("telephone|(?:mes )?(?:appels|contacts)").matches(s)) l.firstOrNull { d.estTelephone(it.paquet) }
        else l.firstOrNull { Commandes.simple(it.nom) == s } ?: l.firstOrNull { s.length > 3 && Commandes.simple(it.nom).startsWith(s) }
    }

    private fun ressemble(nom: String, demande: String): Int { val n = Commandes.simple(nom); val q = Commandes.simple(demande); return if (n == q) 2 else if (q.isNotEmpty() && (n.startsWith(q) || n.split(' ').any { it == q })) 1 else 0 }
}

/** On écoute : les mots s'écrivent au fur et à mesure. */
fun panneauEcoute(a: Assistant, voix: Voix) = Panneau("ecoute", 632f, 160f) {
    LaunchedEffect(EssaiVoix.phrase) { EssaiVoix.phrase?.let { voix.simuler(it); EssaiVoix.phrase = null } }
    LaunchedEffect(voix.fini) { if (voix.fini && voix.dit.isNotEmpty()) a.comprendre(voix.dit) }
    LaunchedEffect(voix.dit, voix.erreur) { kotlinx.coroutines.delay(if (voix.erreur != null) 3500 else 10_000); if (voix.erreur != null) a.fermer() else voix.tropLong() }
    Rangee {
        val rate = voix.erreur; val mots = voix.dit
        if (rate == null) Onde(7, 30.dp, 4.dp, BLEU)
        Column(Modifier.weight(1f)) {
            Texte(rate ?: mots.ifEmpty { "Je t'écoute" }, texte(if (mots.length > 26) 19 else 23, 500), lignes = 2)
            if (mots.isEmpty()) Texte("« Appelle Maman », « va à la gare », « mets du Werenoi »", texte(15, 500, Color.White.copy(alpha = .55f)), Modifier.padding(top = 4.dp))
        }
        if (rate != null) Rond(R.drawable.p_micro, "Recommencer", 56.dp, 28.dp, Color.White.copy(alpha = .1f)) { a.demarrer() }
        Rond(R.drawable.p_croix, "Annuler", 56.dp, 24.dp, Color.White.copy(alpha = .1f)) { a.fermer() }
    }
}

/** L'assistant de Google (bouton du volant) parle et écoute : lui n'a pas d'écran chez nous, juste ce témoin. */
fun panneauGoogle() = Panneau("google", 424f, 136f) {
    Rangee(26.dp) { Onde(7, 28.dp, 4.dp, BLEU); Texte("Assistant Google", texte(20, 500), Modifier.weight(1f)) }
}

/** Une personne : si c'est sûrement elle, l'appel part après trois secondes, le temps de dire non ; sinon on attend un appui. */
fun panneauVersAppel(a: Assistant, c: Contact, appeler: (Contact) -> Unit) = Panneau("vers ${c.numero}", 632f, 200f) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (a.sur) { p.animateTo(1f, tween(3000, easing = LinearEasing)); a.fermer(); appeler(c) } else { kotlinx.coroutines.delay(12_000); a.fermer() } }
    Rangee {
        Profil(c.nom, c.photo, 76.dp)
        Column(Modifier.weight(1f)) {
            Texte(c.nom, texte(30, 700, espacement = -.02f, interligne = 1.15f))
            Texte(if (a.sur) "Appel dans un instant" else "Appeler cette personne ?", texte(18, 500, Color.White.copy(alpha = .62f)), Modifier.padding(top = 4.dp))
        }
        Rond(R.drawable.p_croix, "Annuler", 76.dp, 30.dp, Color.White.copy(alpha = .12f)) { a.fermer() }
        Box(Modifier.size(84.dp).drawBehind {
            drawArc(Color(0xFF2FC65A), -90f, 360f * p.value, false, Offset(1.5.dp.toPx(), 1.5.dp.toPx()), Size(81.dp.toPx(), 81.dp.toPx()), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }, Alignment.Center) { Rond(R.drawable.p_telephone, "Appeler maintenant", 70.dp, 36.dp, Color(0xFF2FC65A)) { a.fermer(); appeler(c) } }
    }
}

/** Plusieurs personnes portent ce nom : on choisit. */
fun panneauChoix(a: Assistant, l: List<Contact>, appeler: (Contact) -> Unit) = Panneau("choix ${l.size} ${l.first().numero}", 728f, 200f) {
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(12_000); a.fermer() }
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        for (c in l) Column(Modifier.weight(1f).appui("Appeler ${c.nom}") { a.fermer(); appeler(c) }.background(Color.White.copy(alpha = .08f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(10.dp, 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Profil(c.nom, c.photo, 52.dp); Texte(c.nom, texte(17, 500), Modifier.padding(top = 8.dp))
        }
        Box(Modifier.appui("Annuler") { a.fermer() }.size(56.dp).background(Color.White.copy(alpha = .1f), CircleShape), Alignment.Center) { Picto(R.drawable.p_croix, 24.dp) }
    }
}

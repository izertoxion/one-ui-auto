package com.oneui.auto

import com.oneui.auto.voiture.Commandes
import com.oneui.auto.voiture.Guidage
import com.oneui.auto.voiture.Ordre

/** Vérifie la lecture des notifications de navigation : am start -n com.oneui.auto/.ApercuActivity --ez verifs true */
fun verifierGuidage(): String {
    fun l(t: String?, x: String?, b: String?) = Guidage.lire(t, x, b)?.let { listOf(it.distance, it.unite, it.rue, it.reste, it.duree, it.arrivee) }
    fun v(rue: String, quoi: Int, cote: Int, m: Int, etat: Int = 1) = Guidage.deLaVoiture(android.os.Bundle().apply { putString("turn_event_road", rue); putInt("turn_event", quoi); putInt("turn_event_side", cote); putInt("turn_distance", m); putInt("nav_status", etat) }, null)
        ?.let { listOf(it.distance, it.unite, it.rue, it.reste, it.duree, it.arrivee) }
    val essais = listOf(
        l("300 m", "Quai des Célestins", "19 min · 7,2 km · Arrivée à 14:51") to listOf("300", "m", "Quai des Célestins", "7,2 km", "19 min", "14:51"),
        l("1,2 km - Avenue Berthelot", null, "1 h 5 min · 84 km · 16:02") to listOf("1,2", "km", "Avenue Berthelot", "84 km", "1 h 5 min", "16:02"),
        l("Avenue Berthelot", "150 m", null) to listOf("150", "m", "Avenue Berthelot", null, null, null),
        l("Prendre à droite sur Rte du Lac", null, "Arrivée à 21:06") to listOf("", "", "Prendre à droite sur Rte du Lac", null, null, "21:06"),
        v("", 6, 3, 30) to listOf("30", "m", "Demi-tour", null, null, null), v("", 4, 1, 1200) to listOf("1,2", "km", "Tourne à gauche", null, null, null),
        v("Rte du Lac", 4, 2, 160) to listOf("150", "m", "Rte du Lac", null, null, null), v("", 0, 0, 0) to null, v("Rte du Lac", 4, 2, 160, 2) to null,
        l("Google Maps", "Recherche du GPS", null) to null,
    )
    val rates = essais.filter { it.first != it.second }
    return if (rates.isEmpty()) "guidage : ${essais.size} essais bons" else "guidage RATÉ : $rates"
}

fun verifierCommandes(): String {
    val essais = listOf(
        "Appelle Maman" to Ordre.Appeler("Maman"), "tu peux appeler Thomas s'il te plaît" to Ordre.Appeler("Thomas"), "téléphone à Léa" to Ordre.Appeler("Léa"), "Appelle le 01 99 00 12 34" to Ordre.Appeler("01 99 00 12 34"),
        "Va à la gare de Lyon" to Ordre.Aller("gare de Lyon"), "emmène-moi à Annecy" to Ordre.Aller("Annecy"), "Itinéraire vers l'aéroport" to Ordre.Aller("l'aéroport"), "on va chez Maman" to Ordre.Aller("Maman"),
        "Mets du Werenoi" to Ordre.Jouer("Werenoi"), "joue Boston Celtics" to Ordre.Jouer("Boston Celtics"), "lance Waze" to Ordre.Jouer("Waze"), "Ouvre Waze" to Ordre.Ouvrir("Waze"),
        "pause" to Ordre.Pause, "mets en pause" to Ordre.Pause, "mets la musique" to Ordre.Lecture, "reprends" to Ordre.Lecture, "musique suivante" to Ordre.Suivant, "suivant" to Ordre.Suivant, "titre précédent" to Ordre.Precedent,
        "mets le son à 40" to Ordre.Volume(.4f, 0f), "monte le son" to Ordre.Volume(null, .15f), "baisse le volume" to Ordre.Volume(null, -.15f), "plus fort" to Ordre.Volume(null, .15f),
        "lis mes messages" to Ordre.LireMessages, "réponds à Léa que j'arrive" to Ordre.Ecrire("Léa", "j'arrive"), "réponds à Karim" to Ordre.Ecrire("Karim", null), "Envoie un message à Léa : je suis en retard" to Ordre.Ecrire("Léa", "je suis en retard"),
        "quelle heure est-il ?" to Ordre.Heure, "il fait quel temps" to Ordre.Temps, "la météo" to Ordre.Temps, "accueil" to Ordre.Accueil, "bla bla" to null,
    )
    val rates = essais.mapNotNull { (p, o) -> Commandes.comprendre(p).let { if (it == o) null else "« $p » donne $it" } }
    return if (rates.isEmpty()) "commandes : ${essais.size} essais bons" else "commandes RATÉES : $rates"
}

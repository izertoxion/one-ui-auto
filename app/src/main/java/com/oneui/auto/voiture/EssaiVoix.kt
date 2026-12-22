package com.oneui.auto.voiture

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Réglages d'essai, posés seulement par la version de test (récepteur Essais). */
object EssaiVoix {
    /** Phrase donnée à l'assistant sans micro. */
    var phrase by mutableStateOf<String?>(null)
    /** Vrai : on n'appelle personne pour de bon, on l'écrit juste dans le journal. */
    var sansAppel = false
    /** Position à la place de la vraie, pour essayer la météo sans l'activer. */
    var position: Pair<Double, Double>? = null
}

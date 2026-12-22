package com.oneui.auto.voiture

import java.text.Normalizer
import java.util.Locale

/** Ce qu'on peut demander à la voix. */
sealed interface Ordre {
    data class Appeler(val qui: String) : Ordre
    data class Aller(val ou: String) : Ordre
    data class Jouer(val quoi: String) : Ordre
    data class Ouvrir(val quoi: String) : Ordre
    /** Écrire à quelqu'un ; sans [texte], on passe à la dictée. */
    data class Ecrire(val qui: String, val texte: String?) : Ordre
    /** [valeur] de 0 à 1, ou bien [pas] en plus ou en moins. */
    data class Volume(val valeur: Float?, val pas: Float) : Ordre
    data object Pause : Ordre
    data object Lecture : Ordre
    data object Suivant : Ordre
    data object Precedent : Ordre
    data object LireMessages : Ordre
    data object Heure : Ordre
    data object Temps : Ordre
    data object Accueil : Ordre
}

/** Comprend les phrases courantes en français, sur le téléphone, sans rien envoyer nulle part. */
object Commandes {
    private val POLITESSE = Regex("^(?:ok|alors|bon|euh|stp|s'il te plait|(?:est[- ]ce que )?(?:tu peux|peux[- ]tu|tu pourrais|j'aimerais|je voudrais|je veux))[ ,]+(?:que tu )?")
    private val MERCI = Regex("[ ,]+(?:s'il te plait|stp|merci)$")

    // l'ordre compte : du plus précis au plus vague
    private val APPELER = Regex("^(?:appel(?:le|er|ez)(?:[- ]moi)?|telephoner?(?: a)?|pass(?:e|er) un (?:appel|coup de fil) a|compos(?:e|er)(?: le)?) (.+)$")
    private val LIRE = Regex("^(?:lis|lire|ecoute|lis[- ]moi)(?:[- ]moi)? (?:mes|les|le|mon)(?: derniers?| nouveaux?)? ?messages?$")
    private val ECRIRE = Regex("^(?:repond(?:s|re)?|envoi(?:e|er)(?: un message)?|ecri(?:s|re)(?: un message)?|di(?:s|re))(?: a| au) (.+?)(?:(?:,| :| que| de lui dire que?| pour lui dire que?) (.+))?$")
    private val PAUSE = Regex("^(?:(?:mets?|mettre)(?: en| sur)?(?: la musique en)? pause|pause|stop|arret(?:e|er)(?: la musique)?|coup(?:e|er) la musique)$")
    private val LECTURE = Regex("^(?:lecture|play|repren(?:d|ds|dre)(?: la musique| la lecture)?|(?:re)?met(?:s|tre)? (?:la |de la )?musique|lance (?:la |de la )?musique)$")
    private val SUIVANT = Regex("^(?:(?:la |le )?(?:musique|titre|chanson|morceau)? ?suivante?|pass(?:e|er)(?: (?:la|cette) (?:musique|chanson))?(?: au suivant)?|chang(?:e|er) (?:de )?(?:musique|chanson|titre))$")
    private val PRECEDENT = Regex("^(?:(?:la |le )?(?:musique|titre|chanson|morceau)? ?precedente?|(?:remets?|reviens a) (?:la |le )?(?:musique|chanson|titre) d'avant)$")
    private val SON = Regex("^(.*?)\\b(?:le )?(?:son|volume)\\b(?:.*? a )?(\\d{1,3})?.*$")
    private val PLUS = Regex("^(?:(?:mets? |met )?plus fort|monte|augmente)$")
    private val MOINS = Regex("^(?:(?:mets? |met )?moins fort|baisse|diminue)$")
    private val HEURE = Regex("^(?:il est quelle heure|quelle heure (?:est[- ]il|il est)|l'heure|donne[- ]moi l'heure)$")
    private val TEMPS = Regex("^(?:quel temps (?:fait[- ]il|il fait)|il fait quel temps|(?:la )?meteo|donne[- ]moi la meteo|quelle temperature (?:fait[- ]il|il fait)|il fait combien)(?: dehors| aujourd'hui)?$")
    private val ACCUEIL = Regex("^(?:(?:retourne |reviens |va |affiche )?(?:a |a l'|l')?accueil|ferme(?: tout| ca)?)$")
    private val ALLER = Regex("^(?:(?:on va|va|aller|emmene[- ]moi|conduis[- ]moi|amene[- ]moi|ramene[- ]moi|guide[- ]moi|navigu(?:e|er)|navigation|direction|itineraire|route)(?: pour aller| jusqu'| jusque)?(?: vers| pour| a| au| aux| en| chez)?|comment aller(?: a| au| aux| chez)?) (.+)$")
    private val OUVRIR = Regex("^(?:ouvr(?:e|ir)|affich(?:e|er)|montr(?:e|er)|demarr(?:e|er))(?:[- ]moi)?(?: l'appli(?:cation)?)? (.+)$")
    private val JOUER = Regex("^(?:(?:mets?|mettre|jou(?:e|er)|lanc(?:e|er)|ecout(?:e|er)|fais[- ]moi ecouter|passe)(?:[- ]moi)?)(?: du| de la| des| de l'| un peu de| le titre| la chanson| la musique de?| l'album| le son)? ?(.+)$")

    /** Minuscules et sans accents, lettre pour lettre : les positions restent celles de la phrase d'origine. */
    fun simple(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.FRANCE).replace('’', '\'')

    fun comprendre(phrase: String): Ordre? {
        var p = phrase.trim().trimEnd('.', '!', '?', ' '); var s = simple(p)
        if (s.length != p.length) p = s
        while (true) { val m = POLITESSE.find(s) ?: break; p = p.substring(m.value.length); s = s.substring(m.value.length) }
        MERCI.find(s)?.let { p = p.substring(0, it.range.first); s = s.substring(0, it.range.first) }
        fun Regex.mot(n: Int = 1): String? = find(s)?.groups?.get(n)?.let { p.substring(it.range.first, it.range.last + 1).trim().ifEmpty { null } }

        APPELER.mot()?.let { return Ordre.Appeler(it.replace(Regex("^(?:à|a|au|le|la) ", RegexOption.IGNORE_CASE), "")) }
        if (LIRE.matches(s)) return Ordre.LireMessages
        ECRIRE.mot()?.let { return Ordre.Ecrire(it, ECRIRE.mot(2)) }
        if (PAUSE.matches(s)) return Ordre.Pause
        if (LECTURE.matches(s)) return Ordre.Lecture
        if (s.isNotBlank() && SUIVANT.matches(s)) return Ordre.Suivant
        if (PRECEDENT.matches(s)) return Ordre.Precedent
        if (PLUS.matches(s)) return Ordre.Volume(null, .15f)
        if (MOINS.matches(s)) return Ordre.Volume(null, -.15f)
        if (HEURE.matches(s)) return Ordre.Heure
        if (TEMPS.matches(s)) return Ordre.Temps
        if (ACCUEIL.matches(s)) return Ordre.Accueil
        if (Regex("\\b(?:le son|volume)\\b").containsMatchIn(s)) SON.find(s)?.let { m ->
            val verbe = m.groupValues[1]; val n = m.groupValues[2].toIntOrNull()
            if (n != null) return Ordre.Volume((n / 100f).coerceIn(0f, 1f), 0f)
            if (Regex("coupe|enleve").containsMatchIn(verbe)) return Ordre.Volume(0f, 0f)
            if (Regex("monte|augmente|plus").containsMatchIn(verbe)) return Ordre.Volume(null, .15f)
            if (Regex("baisse|diminue|moins").containsMatchIn(verbe)) return Ordre.Volume(null, -.15f)
        }
        ALLER.mot()?.let { return Ordre.Aller(it.replace(Regex("^(?:à la|à l'|à|au|aux|la|le) ?(?=\\S)", RegexOption.IGNORE_CASE), "").ifEmpty { it }) }
        OUVRIR.mot()?.let { return Ordre.Ouvrir(it) }
        JOUER.mot()?.let { return Ordre.Jouer(it) }
        return null
    }
}

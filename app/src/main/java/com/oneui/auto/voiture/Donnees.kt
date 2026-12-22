package com.oneui.auto.voiture

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.media.MediaDescription
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Musique en cours, telle que l'écran la montre (copie Compose de Medias). */
data class Musique(
    val titre: String,
    val artiste: String?,
    val paquet: String?,
    val album: String?,
    val suivantTitre: String?,
    val suivantArtiste: String?,
    val suivantImage: ImageBitmap?,
    val pochette: ImageBitmap?,
    val joue: Boolean,
    val duree: Long,
    val haut: Color, val bas: Color, val accent: Color, val clair: Color, val tresClair: Color,
    val file: List<Titre> = emptyList(), val aleatoire: Boolean? = null, val repeter: Boolean? = null,
    /** D'où arrive ce titre : 1 = le suivant, -1 = le précédent. [empreinte] : reconnaît la pochette, pour ne pas rejouer l'animation quand c'est la même image. */
    val sens: Int = 1, val empreinte: Int = 0, /** On peut avancer ou reculer dans le titre. */ val glissable: Boolean = false,
) {
    val cle get() = titre to artiste
}
/** Un morceau de la file ; [adresse] : sa vignette sur internet, si l'appli ne donne pas l'image elle-même. */
class Titre(val id: Long, val titre: String, val artiste: String?, val image: ImageBitmap?, val adresse: String? = null)

/** Tout ce que nos écrans affichent, lu en direct sur le téléphone. */
open class Donnees(private val ctx: Context) {
    var maintenant by mutableLongStateOf(System.currentTimeMillis())
    var batterie by mutableIntStateOf(-1)
    var wifi by mutableStateOf(false)
    var musique by mutableStateOf<Musique?>(null)
    var position by mutableLongStateOf(0L)

    /** Réseau mobile, de 0 à 4 barres. */
    var reseau by mutableIntStateOf(0)
    /** Volume de la musique dans la voiture (celui du téléphone n'a pas d'effet sur elle). */
    open val volume: Float get() = Reglages.son
    var applis by mutableStateOf<List<Appli>>(emptyList())
    var manques by mutableIntStateOf(0)
    /** Photo de son profil dans Contacts, s'il en a mis une. */
    var moi by mutableStateOf<ImageBitmap?>(null)
    var meteo by mutableStateOf<Meteo?>(null)
    /** Limitation de vitesse, si quelque chose nous la donne (Maps l'affiche lui-même sur sa carte). */
    var limite by mutableStateOf<Int?>(null)

    private var tour = 0

    /** Pastille rouge d'une appli : messages non lus, ou appels manqués pour le téléphone. */
    open fun pastille(a: Appli): Int = maxOf(EcouteurNotifs.nonLus[a.paquet] ?: 0, if (a.paquet == telephone) manques else 0)
    open val guidage: Guidage? get() = EcranVoitureService.guidage?.let { Guidage.deLaVoiture(it, EcouteurNotifs.guidage?.fleche) } ?: EcouteurNotifs.guidage
    open val appel: Appel? get() = EcouteurNotifs.appel
    open val message: Message? get() = EcouteurNotifs.message
    fun messageVu() { EcouteurNotifs.message = null }

    val voix by lazy { Voix(ctx) }
    /** Le message auquel on est en train de répondre à la voix. */
    var reponse by mutableStateOf<Message?>(null)
    /** Mot d'explication à montrer dans l'encoche, avec l'icône de l'appli concernée. */
    var info by mutableStateOf<Pair<String, ImageBitmap?>?>(null)
    var envoye by mutableStateOf<Pair<String, Boolean>?>(null)
    /** Texte déjà dicté avec la commande (« réponds à Léa que j'arrive ») : on le montre, il reste à l'envoyer. */
    var brouillon: String? = null
    open suspend fun lireMeteo() { withContext(Dispatchers.IO) { CielActuel.lire(ctx) }?.let { meteo = it } ?: run { if (!CielActuel.active(ctx)) meteo = null } }
    open val conversations: List<Conversation> get() = EcouteurNotifs.conversations
    /** La discussion ouverte dans l'écran Messages. */
    var ouverte by mutableStateOf<String?>(null)

    /** Envoie une réponse et la range dans la discussion ; l'encoche dit si c'est parti. */
    fun envoyer(m: Message, texte: String) {
        val ok = m.repondre?.invoke(texte) == true
        if (ok) conversations.firstOrNull { it.cle == m.cle }?.run { lignes += Ligne(texte, null, System.currentTimeMillis()); nonLu = false }
        envoye = m.nom to ok
    }
    open fun nomAppli(paquet: String): String = applis.firstOrNull { it.paquet == paquet }?.nom
        ?: try { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(paquet, 0)).toString() } } catch (_: Throwable) { "" }

    open suspend fun lireEncoche() { applis = withContext(Dispatchers.IO) { Applis.charger(ctx) } }
    var applisVoiture by mutableStateOf<List<Appli>>(emptyList())
    open suspend fun lireApplisVoiture() { val l = withContext(Dispatchers.IO) { Applis.voiture(ctx) }; if (l.map { it.paquet } != applisVoiture.map { it.paquet }) applisVoiture = l }

    var favoris by mutableStateOf<List<Contact>>(emptyList())
    var recents by mutableStateOf<List<Recent>>(emptyList())
    open suspend fun lireCarnet() {
        recents = withContext(Dispatchers.IO) { Carnet.recents(ctx) }
        favoris = withContext(Dispatchers.IO) { Carnet.favoris(ctx, 12) }
    }
    open fun estTelephone(paquet: String) = Arrivees.estTelephone(ctx, paquet)
    private val icones = HashMap<String, ImageBitmap?>()
    /** Icône de l'appli d'où vient un appel ou un message. */
    open fun icone(paquet: String): ImageBitmap? = applis.firstOrNull { it.paquet == paquet }?.icone
        ?: icones.getOrPut(paquet) { try { Applis.icone(ctx, paquet) } catch (_: Throwable) { null } }
    private val telephone by lazy { try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage } catch (_: Throwable) { null } }

    open fun regler(v: Float) {
        Reglages.choisirSon(v)
    }

    private var medias: Medias? = null

    open fun demarrer() {
        if (medias == null) medias = Medias(ctx) { lireMusique() }
        lireMusique()
    }

    fun arreter() {
        voix.fermer(); bibliotheque.fermer()
        medias?.arreter()
        medias = null
    }

    val commandes get() = medias
    open fun allerA(ms: Long) { medias?.aller(ms) }
    /** Les listes (playlists, titres récents…) des lecteurs de musique. */
    val bibliotheque by lazy { Bibliotheque(ctx) }
    open fun parcourable(paquet: String) = Bibliotheque.service(ctx, paquet) != null

    fun lireMoi(): ImageBitmap? = try {
        ctx.contentResolver.query(ContactsContract.Profile.CONTENT_URI, arrayOf(ContactsContract.Profile.PHOTO_URI), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.let { u -> ctx.contentResolver.openInputStream(u.toUri())?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }
    } catch (_: Throwable) { null }

    private fun compterManques(): Int = try {
        ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID),
            "${CallLog.Calls.TYPE}=${CallLog.Calls.MISSED_TYPE} AND ${CallLog.Calls.NEW}=1", null, null)?.use { it.count } ?: 0
    } catch (_: Throwable) { 0 }   // autorisation pas encore donnée

    /** Petite image d'un morceau de la file : jointe, ou à ouvrir chez l'appli de musique (gardée en mémoire). */
    private val vignettes = HashMap<String, ImageBitmap?>()
    private fun vignette(d: MediaDescription): ImageBitmap? = d.iconBitmap?.asImageBitmap() ?: d.iconUri?.takeIf { it.scheme == "content" }?.let { u ->
        if (vignettes.size > 60) vignettes.clear()
        vignettes.getOrPut(u.toString()) {
            try { ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }?.asImageBitmap() } catch (_: Throwable) { null }
        }
    }

    private var image: Pair<android.graphics.Bitmap, ImageBitmap>? = null
    private fun lireMusique() {
        val m = medias ?: return
        val avant = musique
        if (m.pochette == null) image = null else if (image?.first !== m.pochette) image = m.pochette to m.pochette.asImageBitmap()
        musique = if (!m.present()) null else Musique(
            titre = m.titre, artiste = m.artiste, paquet = m.paquet, album = m.album,
            suivantTitre = m.suivantTitre, suivantArtiste = m.suivantArtiste, suivantImage = m.suivantImage?.asImageBitmap(),
            pochette = image?.second, joue = m.joue, duree = m.duree,
            haut = Color(m.haut), bas = Color(m.bas), accent = Color(m.accent), clair = Color(m.clair), tresClair = Color(m.tresClair),
            file = m.file.map { Titre(it.queueId, it.description.title?.toString() ?: "", it.description.subtitle?.toString(), vignette(it.description), it.description.iconUri?.toString()?.takeIf { u -> u.startsWith("https://") }) },
            aleatoire = m.aleatoireActif(), repeter = m.repeterActif(), empreinte = m.empreinte, glissable = m.glissable(),
            sens = if (avant != null && avant.titre == m.titre && avant.artiste == m.artiste) avant.sens else m.prendreSens(),
        )
        position = m.positionMaintenant()
    }

    /** Ce qui change toutes les secondes : heure, avancement, batterie, réseau, applis de la barre de Google. */
    open fun seconde() {
        maintenant = System.currentTimeMillis()
        medias?.let { position = it.positionMaintenant() }
        try {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
                val n = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val max = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                batterie = if (n < 0) -1 else Math.round(100f * n / maxOf(1, max))
            }
        } catch (_: Throwable) {}
        try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val nc = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            wifi = nc?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } catch (_: Throwable) {}
        try { reseau = ctx.getSystemService(TelephonyManager::class.java)?.signalStrength?.level ?: 0 } catch (_: Throwable) {}
        if (tour++ % 10 == 0) manques = compterManques()
    }
}

/** Temps qu'il fait, et heures à venir. */
data class Meteo(val ville: String, val degres: Int, val ciel: String, val max: Int, val min: Int, val nuit: Boolean, val heures: List<Heure>, val code: Int = 3) {
    data class Heure(val heure: Int, val degres: Int, val nuit: Boolean, val code: Int = if (nuit) 2 else 3)
}

@Composable
fun rememberDonnees(creer: (Context) -> Donnees = ::Donnees): Donnees {
    val ctx = LocalContext.current
    val d = remember { creer(ctx) }
    LaunchedEffect(Unit) {
        d.moi = withContext(Dispatchers.IO) { d.lireMoi() }
    }
    LaunchedEffect(Reglages.encoche) { d.lireEncoche() }
    LaunchedEffect(Unit) { d.lireApplisVoiture(); while (true) { d.lireMeteo(); delay(if (d.meteo == null) 60_000 else 20 * 60_000) } }
    DisposableEffect(Unit) {
        d.demarrer()
        onDispose { d.arreter() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            d.seconde()
            delay(1000)
        }
    }
    return d
}

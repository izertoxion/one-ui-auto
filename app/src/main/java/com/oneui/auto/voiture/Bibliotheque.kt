package com.oneui.auto.voiture

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URL
import kotlin.coroutines.resume

/**
 * Ce qu'un lecteur de musique propose en voiture (playlists, titres récents, albums…). Chaque lecteur fait pour Android Auto
 * publie cette liste ; on la lit directement chez lui.
 */
class Bibliotheque(private val ctx: Context) {
    class Element(val id: String, val titre: String, val detail: String?, val dossier: Boolean, val image: ImageBitmap?, val adresse: String?, val groupe: String?)
    class Dossier(val id: String, val titre: String?) {
        /** null tant que le lecteur n'a pas répondu. */
        var elements by mutableStateOf<List<Element>?>(null)
        val place = LazyGridState()
    }

    var paquet by mutableStateOf<String?>(null)
        private set
    /** Le lecteur ne veut pas montrer sa liste, ou ne répond pas. */
    var refus by mutableStateOf(false)
        private set
    /** Les dossiers ouverts, du premier au plus profond. */
    val pile = mutableStateListOf<Dossier>()
    private var lien: MediaBrowser? = null
    private val fil = Handler(Looper.getMainLooper())
    private val abandon = Runnable { if (pile.lastOrNull()?.elements == null) refus = true }

    fun ouvrir(p: String) {
        if (p == paquet && !refus && lien?.isConnected == true) return
        fermer(); paquet = p
        val s = service(ctx, p) ?: run { refus = true; return }
        lateinit var b: MediaBrowser
        b = MediaBrowser(ctx, s, object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() { if (lien === b) entrer(Dossier(b.root, null)) }
            override fun onConnectionFailed() { if (lien === b) refus = true }
            override fun onConnectionSuspended() { if (lien === b) { fermer() } }
        }, Bundle().apply { putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true); putInt("androidx.media.utils.extras.CUSTOM_BROWSER_ACTION_LIMIT", 0) })
        lien = b
        try { b.connect() } catch (t: Throwable) { Log.w("OneUIAuto", "bibliothèque de $p : $t"); refus = true }
        fil.postDelayed(abandon, 9000)
    }

    fun entrer(e: Element) = entrer(Dossier(e.id, e.titre))
    private fun entrer(d: Dossier) {
        pile += d
        val b = lien ?: return
        b.subscribe(d.id, object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parent: String, l: List<MediaBrowser.MediaItem>) {
                val r = l.mapNotNull { i ->
                    val x = i.description; val titre = x.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    Element(i.mediaId ?: return@mapNotNull null, titre, x.subtitle?.toString()?.takeIf { it.isNotBlank() }, i.isBrowsable && !i.isPlayable || i.isBrowsable, x.iconBitmap?.asImageBitmap(), x.iconUri?.toString(),
                        x.extras?.getString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT"))
                }
                // un seul dossier à la racine : on entre directement dedans
                if (pile.firstOrNull() === d && d.titre == null && r.size == 1 && r[0].dossier && d.elements == null) { pile.remove(d); entrer(Dossier(r[0].id, null)); return }
                d.elements = r
            }
            override fun onError(parent: String) { if (d.elements == null) d.elements = emptyList() }
        })
    }

    /** Remonte d'un dossier ; faux si on est déjà au premier. */
    fun retour(): Boolean {
        if (pile.size < 2) return false
        val d = pile.removeAt(pile.lastIndex)
        if (pile.none { it.id == d.id }) try { lien?.unsubscribe(d.id) } catch (_: Throwable) {}
        return true
    }

    fun jouer(e: Element, medias: Medias?) {
        val b = lien?.takeIf { it.isConnected } ?: return
        medias?.lancer(paquet, MediaController(ctx, b.sessionToken), e.id)
    }

    fun fermer() {
        fil.removeCallbacks(abandon)
        val b = lien; lien = null
        try { b?.disconnect() } catch (_: Throwable) {}
        pile.clear(); paquet = null; refus = false
    }

    /**
     * Cherche « [quoi] » dans les listes d'un lecteur qui ne sait pas chercher lui-même : un titre, un artiste, un album ou une playlist.
     * On regarde les premiers dossiers, sur deux niveaux, puis on rend de quoi lancer le meilleur résultat.
     */
    suspend fun trouver(p: String, quoi: String): Trouve? {
        val s = service(ctx, p) ?: return null
        val mots = Commandes.simple(quoi).split(' ').filter { it.isNotEmpty() && it !in VIDES }.ifEmpty { return null }
        val b = withTimeoutOrNull(6000) { suspendCancellableCoroutine<MediaBrowser?> { suite ->
            lateinit var x: MediaBrowser
            x = MediaBrowser(ctx, s, object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() { if (suite.isActive) suite.resume(x) }
                override fun onConnectionFailed() { if (suite.isActive) suite.resume(null) }
            }, null)
            try { x.connect() } catch (_: Throwable) { suite.resume(null) }
        } } ?: return null
        suspend fun contenu(id: String): List<MediaBrowser.MediaItem> = withTimeoutOrNull(3000) { suspendCancellableCoroutine { suite ->
            b.subscribe(id, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parent: String, l: List<MediaBrowser.MediaItem>) { if (suite.isActive) suite.resume(l) }
                override fun onError(parent: String) { if (suite.isActive) suite.resume(emptyList()) }
            })
        } }.orEmpty().also { try { b.unsubscribe(id) } catch (_: Throwable) {} }
        fun note(i: MediaBrowser.MediaItem): Int {
            val t = Commandes.simple(i.description.title?.toString().orEmpty()); val tout = "$t ${Commandes.simple(i.description.subtitle?.toString().orEmpty())}".split(' ')
            return when { t == mots.joinToString(" ") || t == Commandes.simple(quoi) -> 4; mots.any { m -> tout.none { it == m } } -> 0; mots.all { it in t.split(' ') } -> 3; else -> 2 }
        }
        var mieux: MediaBrowser.MediaItem? = null; var n = 0
        withTimeoutOrNull(9000) {
            var niveau = listOf(b.root)
            repeat(3) {
                val suivants = ArrayList<String>()
                for (id in niveau.take(14)) for (i in contenu(id)) {
                    val x = note(i); if (x > n) { n = x; mieux = i }
                    if (n == 4) return@withTimeoutOrNull
                    if (i.isBrowsable) i.mediaId?.let { suivants += it }
                }
                niveau = suivants
            }
        }
        // une playlist ou un album : on lance son premier titre
        val m = mieux?.let { i -> if (i.isPlayable) i else contenu(i.mediaId!!).firstOrNull { it.isPlayable } }
        return if (m?.mediaId == null) { b.disconnect(); null } else Trouve(m.mediaId!!, mieux!!.description.title.toString(), MediaController(ctx, b.sessionToken), b)
    }
    class Trouve(val id: String, val titre: String, val lecteur: MediaController, /** À refermer une fois la musique partie. */ val lien: MediaBrowser)

    companion object {
        private val VIDES = setOf("de", "du", "des", "la", "le", "les", "l", "d", "par", "et", "un", "une", "playlist", "album", "titre", "chanson", "musique")
        /** Le service où un lecteur publie sa liste, s'il en a un. */
        fun service(ctx: Context, paquet: String): ComponentName? = try {
            ctx.packageManager.queryIntentServices(android.content.Intent("android.media.browse.MediaBrowserService").setPackage(paquet), 0).firstOrNull()?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
        } catch (_: Throwable) { null }
    }
}

/**
 * La liste d'un lecteur, sur toute la fenêtre Musique. [fermer] revient au titre en cours (absent quand rien n'est lancé) ;
 * [secours] ouvre la version d'Android Auto quand le lecteur refuse de montrer sa liste.
 */
@Composable
fun EcranBibliotheque(d: Donnees, b: Bibliotheque, paquet: String, fermer: (() -> Unit)?, secours: (() -> Unit)?) {
    LaunchedEffect(paquet) { b.ouvrir(paquet) }
    val dossier = b.pile.lastOrNull()
    Column(Modifier.fillMaxSize().padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 12.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (b.pile.size > 1 || fermer != null) BoutonPicto(R.drawable.p_retour, "Retour", 30.dp, 64.dp, 64.dp) { if (!b.retour()) fermer?.invoke() } else Box(Modifier.size(16.dp))
            d.icone(paquet)?.let { Image(it, null, Modifier.size(34.dp)) }
            Texte(dossier?.titre ?: d.nomAppli(paquet), texte(26, 700, espacement = -.02f), Modifier.padding(start = 14.dp).weight(1f))
        }
        AnimatedContent(
            if (b.refus) null else dossier, Modifier.weight(1f).fillMaxWidth(), label = "dossier",
            transitionSpec = {
                val sens = if (targetState != null && initialState != null && b.pile.indexOf(initialState) < 0) -1 else 1
                (slideInHorizontally(spring(dampingRatio = .9f, stiffness = 340f)) { sens * it / 5 } + fadeIn(tween(200, 40)))
                    .togetherWith(slideOutHorizontally(spring(dampingRatio = .9f, stiffness = 340f)) { -sens * it / 5 } + fadeOut(tween(120)))
            },
        ) { x ->
            val l = x?.elements
            when {
                x == null && b.refus -> Vide("${d.nomAppli(paquet)} ne montre pas sa liste ici.", secours)
                l == null -> Attente()
                l.isEmpty() -> Vide("Rien à écouter ici pour l'instant.", null)
                else -> Liste(x, l) { e -> if (e.dossier) b.entrer(e) else { b.jouer(e, d.commandes); fermer?.invoke() } }
            }
        }
    }
}

@Composable
private fun Liste(x: Bibliotheque.Dossier, l: List<Bibliotheque.Element>, choisir: (Bibliotheque.Element) -> Unit) = LazyVerticalGrid(
    GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), x.place, contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 24.dp),
    horizontalArrangement = Arrangement.spacedBy(28.dp),
) {
    l.forEachIndexed { i, e ->
        if (e.groupe != null && l.getOrNull(i - 1)?.groupe != e.groupe) item(span = { GridItemSpan(maxLineSpan) }, contentType = 0) {
            Texte(e.groupe, texte(19, 700, espacement = -.015f), Modifier.padding(top = if (i == 0) 4.dp else 20.dp, bottom = 6.dp))
        }
        item(contentType = 1) { Ligne(e) { choisir(e) } }
    }
}

@Composable
private fun Ligne(e: Bibliotheque.Element, action: () -> Unit) = Row(Modifier.fillMaxWidth().height(82.dp).appui(e.titre, action), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)).background(Teintes.rond), Alignment.Center) {
        val v = e.image?.let { Vignette(it, false) } ?: e.adresse?.let { rememberVignette(it) }
        when {
            v == null -> Picto(if (e.dossier) R.drawable.p_liste else R.drawable.p_lecture, 26.dp, couleur = Teintes.doux)
            v.picto -> Image(v.image, null, Modifier.size(30.dp), colorFilter = ColorFilter.tint(Color.White))
            else -> Image(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
    Column(Modifier.padding(start = 14.dp).weight(1f)) {
        Texte(e.titre, texte(19, 600, espacement = -.015f))
        e.detail?.let { Texte(it, texte(15, 500, Teintes.moyen), Modifier.padding(top = 2.dp)) }
    }
    if (e.dossier) Picto(R.drawable.p_suite, 22.dp, Modifier.padding(start = 8.dp), Teintes.doux)
}

@Composable
private fun Attente() {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(700); long = true }      // une réponse rapide n'a pas besoin de mot d'attente
    Box(Modifier.fillMaxSize(), Alignment.Center) { if (long) Texte("Chargement…", texte(20, 500, Teintes.moyen)) }
}

@Composable
private fun Vide(mot: String, secours: (() -> Unit)?) = Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Texte(mot, texte(21, 500, Teintes.moyen), lignes = 2)
    if (secours != null) Box(Modifier.padding(top = 22.dp).appui("Ouvrir sa version Android Auto", secours).background(Color.White, CircleShape).padding(horizontal = 28.dp, vertical = 18.dp)) {
        Texte("Ouvrir sa version Android Auto", texte(19, 600, Color(0xFF15181D)))
    }
}

/** Une petite image donnée par un lecteur ; [picto] : un dessin d'une seule couleur, à teinter. */
class Vignette(val image: ImageBitmap, val picto: Boolean)
private val vignettes = object : LinkedHashMap<String, Vignette>(64, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Vignette>?) = size > 120 }

/** Image d'un morceau ou d'un dossier, d'où qu'elle vienne (internet, l'appli de musique, ses dessins) ; gardée en mémoire. */
@Composable
fun rememberVignette(adresse: String): Vignette? {
    val ctx = LocalContext.current
    val v by produceState(synchronized(vignettes) { vignettes[adresse] }, adresse) {
        value = synchronized(vignettes) { vignettes[adresse] } ?: withContext(Dispatchers.IO) {
            try { charger(ctx, adresse)?.also { synchronized(vignettes) { vignettes[adresse] = it } } } catch (_: Throwable) { null }
        }
    }
    return v
}

private fun charger(ctx: Context, adresse: String): Vignette? {
    val u = Uri.parse(adresse)
    if (u.scheme == "android.resource") {
        // dessin rangé dans l'appli de musique : par numéro ou par nom
        val r = ctx.packageManager.getResourcesForApplication(u.authority ?: return null); val s = u.pathSegments
        val id = s.lastOrNull()?.toIntOrNull() ?: r.getIdentifier(s.last(), s.first(), u.authority)
        val x = r.getDrawable(id, null); val photo = x is android.graphics.drawable.BitmapDrawable
        val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); x.setBounds(0, 0, 120, 120); x.draw(Canvas(b))
        return Vignette(b.asImageBitmap(), !photo)
    }
    val o = if (u.scheme == "https" || u.scheme == "http") URL(adresse).openConnection().apply { connectTimeout = 5000; readTimeout = 5000 }.getInputStream().use { it.readBytes() }
        else ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: return null
    val t = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(o, 0, o.size, t)
    val b = BitmapFactory.decodeByteArray(o, 0, o.size, BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(t.outWidth, t.outHeight) / 160) }) ?: return null
    return Vignette(b.asImageBitmap(), false)
}

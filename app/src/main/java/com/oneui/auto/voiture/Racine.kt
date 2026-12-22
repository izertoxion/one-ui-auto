package com.oneui.auto.voiture

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.oneui.auto.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Carte de Google, dessinée par Android Auto sous notre écran : on laisse un trou pour la voir. */
@Composable
private fun CarteGoogle(trou: (Rect?) -> Unit) {
    DisposableEffect(Unit) { onDispose { trou(null) } }
    Box(Modifier.fillMaxSize().onGloballyPositioned { trou(it.boundsInRoot()) }.drawBehind { drawRect(Color.Transparent, blendMode = BlendMode.Clear) })
}

/** Ce que l'encoche montre, du plus urgent au moins urgent : appel qui sonne, réponse dictée, message, volume, appel en cours. */
@Composable
private fun panneauCourant(d: Donnees, volume: Boolean, assistant: Assistant, muette: Boolean): Panneau? {
    val ctx = LocalContext.current
    val voix = d.voix
    val a = d.appel; val m = d.message; val r = d.reponse; val e = d.envoye
    LaunchedEffect(r) { if (r != null) { d.messageVu(); d.brouillon?.let { voix.proposer(it); d.brouillon = null } ?: voix.ecouter() } }
    val sonne = a?.sonne == true

    // lecture automatique, si on l'a choisie (jamais pendant un appel)
    LaunchedEffect(m) { if (m != null && Reglages.lireMessages && !muette && a == null) { delay(500); voix.lire("${m.auteur ?: m.nom} : ${m.texte}") } }
    LaunchedEffect(m, voix.parle) { if (m != null && !voix.parle) { delay(9000); d.messageVu() } }
    LaunchedEffect(r, voix.dit, voix.erreur) { if (r != null) { delay(10_000); voix.tropLong() } }
    LaunchedEffect(e) { if (e != null) { delay(1500); d.envoye = null } }
    LaunchedEffect(a == null) { if (a == null) remettreMicro(ctx) }
    val info = d.info
    LaunchedEffect(info) { if (info != null) { delay(4200); d.info = null } }
    LaunchedEffect(sonne) { if (sonne) { assistant.fermer(); voix.arreter(); voix.taire(); d.reponse = null } }   // un appel coupe la dictée

    return when {
        a != null && sonne -> remember(a) { panneauAppelEntrant(a, if (d.estTelephone(a.paquet)) null else d.icone(a.paquet)) }
        r != null -> remember(r) {
            fun fermer() { voix.arreter(); d.reponse = null }
            panneauDictee({ voix.dit }, { voix.fini }, { voix.erreur }, { d.envoyer(r, voix.dit); fermer() }, voix::ecouter, ::fermer)
        }
        assistant.ecoute -> remember(assistant) { panneauEcoute(assistant, voix) }
        assistant.choix.size == 1 -> remember(assistant.choix) { panneauVersAppel(assistant, assistant.choix[0]) { Carnet.appeler(ctx, it.numero) } }
        assistant.choix.isNotEmpty() -> remember(assistant.choix) { panneauChoix(assistant, assistant.choix) { Carnet.appeler(ctx, it.numero) } }
        e != null -> remember(e) { panneauEnvoye(e.first, e.second) }
        m != null -> remember(m) {
            panneauMessage(
                m, d.icone(m.paquet), { voix.parle },
                { if (voix.parle) voix.taire() else { voix.lire("${m.auteur ?: m.nom} : ${m.texte}"); m.marquerLu?.invoke() } },
                { d.reponse = m },
            )
        }
        info != null -> remember(info) { panneauInfo(info.first, info.second) }
        EcranVoitureService.assistantGoogle -> remember { panneauGoogle() }
        volume -> remember { panneauVolume(d) }
        a != null -> remember(a) { panneauAppelEnCours(a) }
        else -> null
    }
}

/**
 * L'écran de la voiture, quelle que soit sa forme (voir [Gabarit]). L'accueil est toujours dessous ; les applis s'ouvrent
 * par-dessus en grandissant depuis l'endroit touché (voir [Fenetres]).
 */
@Composable
fun Racine(donnees: Donnees = rememberDonnees(), panneauDepart: Panneau? = null, depart: Ecran = Ecran.Accueil, jour: Boolean? = null, muette: Boolean = false, carte: (@Composable () -> Unit)? = null) =
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val l = constraints.maxWidth; val h = constraints.maxHeight
        val u = Gabarit.unite(l, h, LocalDensity.current.density)
        val g = remember(l, h, u) { Gabarit(l / u, h / u) }
        val contexte = LocalContext.current
        remember { Reglages.charger(contexte) }
        val origine = ImageBitmap.imageResource(R.drawable.fond); val origineFlou = ImageBitmap.imageResource(R.drawable.fond_verre)
        val miens by produceState<Pair<ImageBitmap, ImageBitmap>?>(null, Reglages.fond) { value = withContext(Dispatchers.IO) { Reglages.imageFond(contexte, false)?.let { f -> Reglages.imageFond(contexte, true)?.let { f to it } } } }
        val fond = miens?.first ?: origine; val flou = miens?.second ?: origineFlou
        val vitre = remember(l, h, flou) { Fond(flou, Size(l.toFloat(), h.toFloat())) }
        val portee = rememberCoroutineScope()
        val ctx = LocalContext.current
        val fenetres = remember { Fenetres(portee).also { it.depart(depart) } }
        val morceau = rememberMorceau(donnees.musique)
        CompositionLocalProvider(
            LocalDensity provides Density(u, 1f), LocalFond provides vitre, LocalGabarit provides g,
            LocalAncres provides fenetres.ancres, LocalMorceau provides morceau, LocalPochette provides morceau?.pochette,
            LocalModeJour provides (jour ?: when (Reglages.theme) { Reglages.Theme.Auto -> !EcranVoitureService.nuit; Reglages.Theme.Jour -> true; Reglages.Theme.Nuit -> false }),
        ) {
            var volume by remember { mutableStateOf(false) }
            var aOuvrir by remember { mutableStateOf<Appli?>(null) }      // demandée à la voix
            val assistant = remember { Assistant(ctx, donnees, portee, { aOuvrir = it }, { fenetres.accueil() }) }
            LaunchedEffect(volume, donnees.volume) { if (volume) { delay(2600); volume = false } }
            val panneau = panneauDepart ?: panneauCourant(donnees, volume, assistant, muette)
            Box(Modifier.fillMaxSize().onGloballyPositioned { vitre.coin = it.positionInRoot() }.drawBehind {
                couvrir(fond, size)
                // photo claire : le haut et le bas s'assombrissent un peu, pour lire l'heure et les boutons
                if (Reglages.voileHaut > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = Reglages.voileHaut), Color.Transparent), 0f, 90f * density), size = size.copy(height = 90f * density))
                if (Reglages.voileBas > 0f) { val b = 150f * density; drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = Reglages.voileBas + .1f)), size.height - b, size.height), Offset(0f, size.height - b), size.copy(height = b)) }
            }) {
                var encoche: Languette? by remember { mutableStateOf(null) }
                var trou by remember { mutableStateOf<Rect?>(null) }
                // rebranché aussitôt débranché, Google Maps reste bloqué une vingtaine de secondes et Android Auto renonce : on la relance
                if (carte == null) LaunchedEffect(EcranVoitureService.carteVue) {
                    if (!EcranVoitureService.carteVue) { delay(9000); while (true) { Applis.composantAuto(ctx, EcranVoitureService.navigation)?.let { EcranVoitureService.lancer(it) }; delay(7000) } }
                }
                // une appli ouverte au milieu fait dormir la carte : en la quittant, on rappelle la navigation
                val auto = fenetres.devant?.ecran == Ecran.Auto
                var venaitAuto by remember { mutableStateOf(false) }
                LaunchedEffect(auto) {
                    if (!auto && venaitAuto) { delay(120); Applis.composantAuto(ctx, EcranVoitureService.navigation)?.let { EcranVoitureService.lancer(it) } }
                    venaitAuto = auto
                }
                val ouvert = fenetres.devant != null
                var grande by remember { mutableStateOf(false) }
                val grand = remember { Animatable(0f) }                      // suit le doigt sur la poignée, puis finit en ressort
                LaunchedEffect(grande) { grand.animateTo(if (grande) 1f else 0f, spring(dampingRatio = .88f, stiffness = 260f)) }
                var lancee by remember { mutableStateOf<Appli?>(null) }     // navigation qu'on vient de lancer, pas encore à l'écran
                LaunchedEffect(lancee, EcranVoitureService.navigation) { lancee?.let { delay(if (EcranVoitureService.navigation == it.paquet) 700 else 6000); lancee = null } }
                if (carte == null) LaunchedEffect(trou, panneau?.cle, fenetres.devant, grande, g) {
                    val plein = panneau?.let { val x = l / 2f; val d = g.panneau(it.largeur) * u / 2; floatArrayOf(x - d, h - it.hauteur * u, x + d, h.toFloat()) }
                    // la poignée déborde un peu sur la carte
                    val poignee = trou?.let { if (g.vertical) floatArrayOf(it.center.x - 60 * u, it.bottom - 10 * u, it.center.x + 60 * u, it.bottom) else floatArrayOf(it.right - 10 * u, it.center.y - 60 * u, it.right, it.center.y + 60 * u) } ?: FloatArray(0)
                    // la place finale tout de suite (pas image par image) : la carte se recadre pendant que nos widgets glissent
                    val cache = if (grande) 0f else (g.widgets(donnees.meteo != null) + if (g.vertical) 14f else 16f) * u
                    val dessous = panneau?.let { (it.hauteur - 68f) * u } ?: 0f
                    EcranVoitureService.zones(
                        if (auto) floatArrayOf(BORD * u, HAUT * u, l - BORD * u, h - BAS * u) else trou?.takeIf { !ouvert }?.let { floatArrayOf(it.left, it.top, it.right, it.bottom) },
                        (if (auto) FloatArray(0) else poignee) + (plein ?: FloatArray(0)),
                        if (g.vertical) floatArrayOf(0f, 0f, 0f, maxOf(cache, dessous), dessous) else floatArrayOf(0f, 0f, cache, dessous, dessous), auto)
                }
                /** Ouvre une appli là où elle doit l'être : nos écrans, la carte, ou sa version Android Auto au milieu. */
                fun ouvrirAppli(a: Appli, place: Rect, rayon: Float) {
                    fun ouvrir(e: Ecran, auto: Appli? = null) = fenetres.ouvrir(e, place, a.icone, rayon, auto)
                    when {
                        a.paquet == Applis.MAPS || a.paquet == Applis.WAZE || a.navigation -> {
                            // déjà à l'écran : on agrandit ou on réduit ; sinon on la lance à la place de l'autre
                            if (EcranVoitureService.navigation != a.paquet && EcranVoitureService.module != null) {
                                val c = a.composant ?: Applis.composantAuto(ctx, a.paquet)
                                if (c != null) { lancee = a; EcranVoitureService.lancer(c) }
                                else donnees.info = (if (Applis.endormie(ctx, a.paquet)) "${a.nom} est en veille. Ouvre-la une fois sur ton téléphone." else "${a.nom} n'existe pas pour la voiture.") to a.icone
                            }
                            else if (!ouvert) grande = !grande
                            fenetres.accueil()
                        }
                        donnees.estTelephone(a.paquet) -> ouvrir(Ecran.Appels)
                        a.paquet in Applis.MESSAGES -> { donnees.conversations.filter { it.paquet == a.paquet }.maxByOrNull { it.dernier?.quand ?: 0L }?.let { donnees.ouverte = it.cle }; ouvrir(Ecran.Messages) }
                        // un autre lecteur joue déjà : on montre la liste de celui-ci, pour y choisir quelque chose
                        a.musique || a.paquet in Applis.MUSIQUES || a.paquet == donnees.musique?.paquet -> {
                            val autre = donnees.musique?.let { it.joue && it.paquet != a.paquet } == true && donnees.parcourable(a.paquet)
                            donnees.commandes?.passerA(a.paquet); ouvrir(Ecran.Musique, a.takeIf { autre })
                        }
                        a.composant != null -> ouvrir(Ecran.Auto, a)
                    }
                }
                LaunchedEffect(aOuvrir) { aOuvrir?.let { ouvrirAppli(it, Rect(Offset(l / 2f, h - 34f * u), 25f * u), 15f * u); aOuvrir = null } }
                if (fenetres.liste.none { it.posee }) {
                    CompositionLocalProvider(LocalFenetre provides fenetres.liste.lastOrNull()) {
                        Accueil(donnees, carte == null, { grand.value }, {
                            if (carte == null) CarteGoogle { trou = it } else carte()
                            Lancement(lancee ?: if (carte == null && !EcranVoitureService.carteVue) donnees.applis.firstOrNull { it.paquet == EcranVoitureService.navigation } else null)
                        }, { Poignee(g.vertical, g.widgets(donnees.meteo != null), grand, { grande }) { if (grande == it) portee.launch { grand.animateTo(if (it) 1f else 0f, spring(dampingRatio = .88f, stiffness = 260f)) } else grande = it } }, { ((encoche?.hauteur?.value ?: 68f) - 68f).coerceAtLeast(0f) },
                            { fenetres.ancres.lieux["musique"]?.let { fenetres.ouvrir(Ecran.Musique, it, null, 28f * u) } },
                            Modifier.padding(start = BORD.dp, end = BORD.dp, top = HAUT.dp, bottom = BAS.dp).fillMaxSize())
                    }
                    // l'accueil s'assombrit derrière l'appli qui s'ouvre (la carte aussi : on peint par-dessus le trou). Seulement là où elle le recouvrira :
                    // sur les bords, le fond d'écran foncerait puis s'éclaircirait d'un coup, comme une ombre
                    Box(Modifier.padding(start = BORD.dp, end = BORD.dp, top = HAUT.dp, bottom = BAS.dp).fillMaxSize().clip(RoundedCornerShape(28.dp)).drawBehind { val t = fenetres.liste.maxOfOrNull { it.p.value } ?: 0f; if (t > 0f) drawRect(Color.Black, alpha = (t * .45f).coerceIn(0f, .45f)) })
                }
                for (f in fenetres.liste) key(f) {
                    FenetreAnimee(f, fenetres.ancres) {
                        when (f.ecran) {
                            Ecran.Musique -> EcranMusique(donnees, f.auto?.paquet) { p -> donnees.applisVoiture.firstOrNull { it.paquet == p }?.takeIf { it.composant != null }?.let { a -> fenetres.ouvrir(Ecran.Auto, f.origine, a.icone, f.rayon, a) } }
                            Ecran.Appels -> ZoneClaire { EcranAppels(donnees) }
                            Ecran.Messages -> ZoneClaire { EcranMessages(donnees) }
                            Ecran.Applis -> ZoneClaire { EcranApplis(donnees, { EcranVoitureService.lancer(Applis.COMPOSANT_QUITTER); fenetres.accueil() }) { a, place -> ouvrirAppli(a, place.translate(-vitre.coin), 25f * u) } }
                            Ecran.Auto -> f.auto?.let { EcranAuto(donnees, f, it, carte == null) }
                            Ecran.Accueil -> {}
                        }
                    }
                }
                BarreHaut(donnees, ouvert)
                // les boutons des coins s'effacent si l'encoche ouverte arrive jusqu'à eux (écran étroit)
                val largeurCoin = if (g.coinsReduits) 52.dp else 64.dp; val bordCoin = if (g.coinsReduits) 8.dp else 18.dp; val ecartCoin = if (g.coinsReduits) 0.dp else 6.dp
                var placeApplis by remember { mutableStateOf(Rect.Zero) }
                val coins by remember(g) { derivedStateOf { (g.l - (encoche?.largeur?.value ?: 0f)) / 2 - 18 > g.coin } }
                val vus = animateFloatAsState(if (coins) 1f else 0f, tween(140), label = "coins")
                Row(Modifier.align(Alignment.BottomStart).padding(start = bordCoin, bottom = 4.dp).graphicsLayer { alpha = vus.value }, Arrangement.spacedBy(ecartCoin)) {
                    BoutonPicto(R.drawable.p_accueil, "Accueil", 36.dp, largeurCoin, 60.dp) { if (coins) { volume = false; fenetres.accueil() } }
                    Box(Modifier.onGloballyPositioned { placeApplis = it.dansEcran(vitre.coin) }) { BoutonPicto(R.drawable.p_applis, "Toutes les applications", 35.dp, largeurCoin, 60.dp) { if (coins) if (fenetres.devant?.ecran == Ecran.Applis) fenetres.accueil() else fenetres.ouvrir(Ecran.Applis, placeApplis, null, 20f * u) } }
                }
                Row(Modifier.align(Alignment.BottomEnd).padding(end = bordCoin, bottom = 4.dp).graphicsLayer { alpha = vus.value }, Arrangement.spacedBy(ecartCoin)) {
                    BoutonPicto(R.drawable.p_son, "Volume", 32.dp, largeurCoin, 60.dp) { if (coins) volume = !volume }
                    BoutonPicto(R.drawable.p_micro, "Assistant vocal", 31.dp, largeurCoin, 60.dp) { if (coins) if (assistant.ecoute) assistant.fermer() else assistant.demarrer() }
                }
                encoche = Encoche(donnees, panneau, { a, place -> ouvrirAppli(a, place.translate(-vitre.coin), 15f * u) }, Modifier.align(Alignment.BottomCenter))
            }
        }
    }

/**
 * Poignée entre la carte et les widgets, comme l'écran partagé de Samsung : on la glisse pour donner plus ou moins de place
 * à la carte, ou on la touche pour passer de l'un à l'autre.
 */
@Composable
private fun Poignee(vertical: Boolean, course: Float, grand: Animatable<Float, AnimationVector1D>, grande: () -> Boolean, choisir: (Boolean) -> Unit) {
    val portee = rememberCoroutineScope()
    var tenue by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (tenue) 1f else 0f, spring(dampingRatio = .7f, stiffness = 500f), label = "poignee")
    val fin by rememberUpdatedState(choisir); val etat by rememberUpdatedState(grande)
    Box(
        Modifier.semantics { contentDescription = "Taille de la carte"; role = Role.Button; onClick { fin(!etat()); true } }
            .pointerInput(vertical, course) {
                awaitEachGesture {
                    val d = awaitFirstDown(); tenue = true
                    var dernier = d; var v = 0f; var bouge = 0f
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                        if (!e.pressed) { e.consume(); break }
                        val x = if (vertical) e.position.y - dernier.position.y else e.position.x - dernier.position.x
                        bouge += abs(x); v = v * .6f + x * .4f
                        if (bouge > viewConfiguration.touchSlop / 2) { val p = (grand.value + x / (course * density)).coerceIn(0f, 1f); portee.launch { grand.snapTo(p) } }
                        dernier = e; e.consume()
                    }
                    tenue = false
                    if (bouge <= viewConfiguration.touchSlop) fin(!etat()) else fin(if (abs(v) > 2f) v > 0 else grand.value > .5f)
                }
            }.size(if (vertical) 120.dp else 36.dp, if (vertical) 36.dp else 120.dp), Alignment.Center,
    ) { Box(Modifier.size(if (vertical) (44 + 12 * t).dp else 5.dp, if (vertical) 5.dp else (44 + 12 * t).dp).background(Color.White.copy(alpha = .6f + .4f * t), CircleShape)) }
}

/** Pendant qu'une navigation démarre : son icône au milieu de la carte, puis elle s'efface sur l'appli prête. */
@Composable
private fun Lancement(appli: Appli?) = AnimatedContent(appli, transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(420))) }, label = "lancement") { a ->
    if (a != null) {
        val p = remember { Animatable(.6f) }
        LaunchedEffect(Unit) { p.animateTo(1f, spring(dampingRatio = .6f, stiffness = 260f)) }
        Box(Modifier.fillMaxSize().background(Color(0xFF11151C)), Alignment.Center) { Image(a.icone, null, Modifier.size(96.dp).graphicsLayer { scaleX = p.value; scaleY = p.value }) }
    } else Box(Modifier.fillMaxSize())
}

/** Cycle de vie toujours « au premier plan » pour un affichage sans Activity (écran de la voiture). */
class Proprio : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registre = LifecycleRegistry(this)
    private val sauvegarde = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registre
    override val savedStateRegistry: SavedStateRegistry get() = sauvegarde.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    init {
        sauvegarde.performAttach()
        sauvegarde.performRestore(null)
        registre.currentState = Lifecycle.State.RESUMED
    }

    fun detruire() {
        registre.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

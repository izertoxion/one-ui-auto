package com.oneui.auto.telephone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.oneui.auto.MainActivity
import com.oneui.auto.R
import com.oneui.auto.voiture.EcranVoitureService
import com.oneui.auto.voiture.Racine
import com.oneui.auto.voiture.Reglages
import com.oneui.auto.voiture.Texte
import com.oneui.auto.voiture.texte
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarScrim
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.GridViewFill
import io.github.suqi8.coui.kmp.icon.extended.Home
import io.github.suqi8.coui.kmp.icon.extended.Image
import io.github.suqi8.coui.kmp.nav.core.NavBackStack
import io.github.suqi8.coui.kmp.nav.core.NavDisplay
import io.github.suqi8.coui.kmp.nav.core.NavKey
import io.github.suqi8.coui.kmp.nav.core.navBackStackOf
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.COUIThemeColors
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import kotlinx.coroutines.delay

/** Les pages empilées : les trois onglets ensemble, et « À propos » par-dessus. */
enum class Page : NavKey { Onglets, APropos }

/** Les onglets de la barre du bas. */
enum class Onglet(val nom: String, val icone: ImageVector, val pleine: ImageVector = icone) {
    Accueil("Accueil", COUIIcons.Home), Fonds("Fonds", COUIIcons.Image), Encoche("Encoche", COUIIcons.GridView, COUIIcons.GridViewFill)
}

private val GardePages = listSaver<NavBackStack, String>({ p -> p.map { (it as Page).name } }, { l -> navBackStackOf(*l.map { Page.valueOf(it) }.toTypedArray()) })

/**
 * L'appli du téléphone, dessinée avec COUI (https://github.com/suqi8/coui) : claire ou foncée comme le téléphone, dans le vert du logo.
 * L'écran de la voiture, lui, garde son propre style (voir [com.oneui.auto.voiture]).
 */
@Composable
fun Telephone(a: MainActivity) {
    val controle = remember { ThemeController(ColorSchemeMode.System, themeColor = COUIThemeColors.GreenDefault) }
    COUITheme(controle) {
        val pages = rememberSaveable(saver = GardePages) { navBackStackOf(Page.Onglets) }
        val retour: () -> Unit = { if (pages.size > 1) pages.removeAt(pages.lastIndex) }
        NavDisplay(backStack = pages, modifier = Modifier.fillMaxSize().background(COUITheme.colorScheme.backgroundWithCard), onBack = retour) {
            entry<Page> { p ->
                when (p) {
                    Page.Onglets -> Onglets(a, seule = pages.size == 1) { if (pages.size == 1) pages.add(Page.APropos) }
                    Page.APropos -> PageAPropos(a, retour)
                }
            }
        }
    }
}

/**
 * Les trois onglets, côte à côte (on glisse de l'un à l'autre), sous la barre flottante de ColorOS 17 en verre dépoli.
 * [seule] : aucune page par-dessus ; le geste retour ramène alors à l'accueil avant de quitter l'appli.
 */
@Composable
private fun Onglets(a: MainActivity, seule: Boolean, aPropos: () -> Unit) {
    val etat = rememberMainPagerState(rememberPagerState { Onglet.entries.size })
    LaunchedEffect(etat.pagerState.currentPage) { etat.syncPage() }
    BackHandler(seule && etat.selectedPage != 0) { etat.animateToPage(0) }
    val vitre = rememberPageBackdrop()                 // ce que la barre floute : les pages qui passent dessous
    val fond = COUITheme.colorScheme.backgroundWithCard
    Scaffold(Modifier.fillMaxSize(), bottomBar = {
        // l'effet complet de COUI ajoute un reflet clair dessous et un liseré lumineux autour : sur fond noir, un halo sale. On ne garde que le verre dépoli.
        val sombre = COUITheme.colorScheme.isDark
        val verre = rememberMaterialBackdropProvider(vitre)?.materialBackdrop(FloatingNavigationBarDefaults.backdropSpec(sombre), RectangleShape) ?: Modifier
        val teintes = FloatingNavigationBarDefaults.itemColors(selectedColor = COUITheme.colorScheme.primary)
        FloatingNavigationBar(backgroundModifier = verre, materialEffect = false, shadowElevation = if (sombre) 0.dp else FloatingNavigationBarDefaults.ShadowElevation) {
            for (o in Onglet.entries) FloatingNavigationBarItem(etat.selectedPage == o.ordinal, { etat.animateToPage(o.ordinal) }, o.icone, o.nom, selectedIcon = o.pleine,
                badge = if (o == Onglet.Accueil && a.maj >= 0 && !a.toutAutorise()) 0 else null, colors = teintes)
        }
    }) { marges ->
        Box(Modifier.fillMaxSize().then(if (vitre != null) Modifier.layerBackdrop(vitre) else Modifier)) {
            CompositionLocalProvider(LocalBasDePage provides marges.calculateBottomPadding()) {
                HorizontalPager(etat.pagerState, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { i ->
                    when (Onglet.entries[i]) {
                        Onglet.Accueil -> PageAccueil(a, aPropos)
                        Onglet.Fonds -> PageFonds(a)
                        Onglet.Encoche -> PageEncoche(a)
                    }
                }
            }
            FloatingNavigationBarScrim(Modifier.align(Alignment.BottomCenter), fond)
        }
    }
}

// ---- petits éléments partagés

/** Une carte de réglages, avec les marges de ColorOS. */
@Composable
fun Groupe(modifier: Modifier = Modifier, contenu: CardListGroupScope.() -> Unit) = Card(modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) { CardListGroup(content = contenu) }

/** Icône au début d'une ligne. */
@Composable
fun IconeLigne(image: ImageVector) = Icon(image, null, Modifier.size(24.dp), COUITheme.colorScheme.primary)

/** Valeur à droite d'une ligne. */
@Composable
fun Valeur(t: String) = Text(t, style = COUITheme.textStyles.bodyS, color = COUITheme.colorScheme.labelSecondary, maxLines = 1)

/** Le logo, dans sa forme Samsung (mêmes dessins que l'icône de l'appli). */
@Composable
fun Logo(taille: Dp, modifier: Modifier = Modifier) = Box(modifier.size(taille).clip(RoundedCornerShape(taille * .28f)), Alignment.Center) {
    for (id in intArrayOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) Image(painterResource(id), null, Modifier.requiredSize(taille * 1.5f))
}

/** Branché ou pas, d'un coup d'œil. */
@Composable
fun Etat(modifier: Modifier = Modifier) {
    var connecte by remember { mutableStateOf(EcranVoitureService.connecte) }
    LaunchedEffect(Unit) { while (true) { connecte = EcranVoitureService.connecte; delay(1000) } }
    val c = if (connecte) COUITheme.colorScheme.success else COUITheme.colorScheme.labelSecondary
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(c, CircleShape))
        Text(if (connecte) "Branché à la voiture" else "En attente de la voiture", style = COUITheme.textStyles.bodyM, color = c)
    }
}

/** L'écran de voiture en direct (1280 x 720 à 160 dpi), réduit pour tenir dans la largeur du téléphone, sans dépasser la moitié de sa hauteur. */
@Composable
fun Apercu(modifier: Modifier = Modifier) {
    val large = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * .5f * 16 / 9
    Box(modifier.fillMaxWidth(), Alignment.Center) { EcranReduit(Modifier.widthIn(max = large)) }
}

@Composable
private fun EcranReduit(modifier: Modifier) = BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
    val echelle = maxWidth.value / 1280f
    Box(Modifier.fillMaxWidth().height((720f * echelle).dp), Alignment.TopStart) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * echelle, 1f)) {
            Box(Modifier.requiredSize(1280.dp, 720.dp)) {
                Racine(jour = if (Reglages.theme == Reglages.Theme.Auto && !EcranVoitureService.connecte) false else null, muette = true, carte = { Box(Modifier.fillMaxSize().background(Color(0xFF151B26)), Alignment.Center) { Texte("La carte s'affiche dans la voiture", texte(20, 500, Color.White.copy(alpha = .4f))) } })
            }
        }
    }
}

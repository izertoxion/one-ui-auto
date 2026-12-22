package com.oneui.auto.voiture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Toutes les applis utilisables en voiture : les nôtres et celles qui ont une version Android Auto. */
@Composable
fun EcranApplis(d: Donnees, quitter: () -> Unit, ouvrir: (Appli, Rect) -> Unit) = Box(Modifier.fillMaxSize().verreFenetre()) {
    LaunchedEffect(Unit) { d.lireApplisVoiture() }
    val places = remember { HashMap<String, Rect>() }
    LazyVerticalGrid(
        GridCells.Adaptive(136.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(28.dp, 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(d.applisVoiture, key = { it.paquet }) { a ->
            Column(Modifier.animateItem().fillMaxWidth().appui(a.nom) { ouvrir(a, places[a.paquet] ?: Rect.Zero) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).onGloballyPositioned { places[a.paquet] = it.boundsInRoot() }) {
                    Image(a.icone, null, Modifier.fillMaxSize())
                    Pastille(d.pastille(a), Modifier.align(Alignment.TopEnd).offset(6.dp, (-5).dp))
                }
                Texte(a.nom, texte(17, 500).copy(textAlign = TextAlign.Center), Modifier.padding(top = 10.dp))
            }
        }
        item(Applis.QUITTER) {
            Column(Modifier.fillMaxWidth().appui("Revenir à l'écran de la voiture", quitter).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).background(voile(.12f), androidx.compose.foundation.shape.RoundedCornerShape(27.dp)), Alignment.Center) { Picto(com.oneui.auto.R.drawable.p_voiture, 42.dp) }
                Texte("Voiture", texte(17, 500).copy(textAlign = TextAlign.Center), Modifier.padding(top = 10.dp))
            }
        }
    }
}

/**
 * Une appli dans sa version Android Auto, dessinée par Android Auto sous notre écran : on laisse un trou sur toute la fenêtre.
 * En attendant qu'elle soit prête (et pendant les mouvements), on montre son icône.
 */
@Composable
fun EcranAuto(d: Donnees, f: Fenetre, a: Appli, reel: Boolean) {
    var prete by remember { mutableStateOf(false) }
    LaunchedEffect(a) {
        if (!reel) { delay(900); prete = true; return@LaunchedEffect }
        val avant = EcranVoitureService.activite
        EcranVoitureService.lancer(a.composant ?: return@LaunchedEffect)
        // une nouvelle fenêtre arrive ; si l'appli était déjà ouverte, rien ne change et on la montre quand même
        withTimeoutOrNull(if (avant != 0) 2500 else 9000) { while (EcranVoitureService.activite == avant || EcranVoitureService.activite == 0) delay(80) }
        if (EcranVoitureService.activite == 0) d.info = "${a.nom} ne répond pas dans Android Auto." to a.icone
        else { delay(350); prete = true }
    }
    val cache by animateFloatAsState(if (prete && f.posee && !f.ferme) 0f else 1f, tween(if (f.ferme) 60 else 320), label = "attente")
    Box(Modifier.fillMaxSize().drawBehind { if (reel) drawRect(Color.Transparent, blendMode = BlendMode.Clear) else drawRect(Color(0xFF11151C)) }) {
        if (cache > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = cache }.background(Color(0xFF11151C)), Alignment.Center) { Image(a.icone, null, Modifier.size(96.dp)) }
    }
}

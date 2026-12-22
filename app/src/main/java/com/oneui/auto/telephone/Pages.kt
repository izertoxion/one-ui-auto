package com.oneui.auto.telephone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.oneui.auto.BuildConfig
import com.oneui.auto.MainActivity
import com.oneui.auto.R
import com.oneui.auto.voiture.Appli
import com.oneui.auto.voiture.Applis
import com.oneui.auto.voiture.CielActuel
import com.oneui.auto.voiture.Reglages
import com.oneui.auto.voiture.appui
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Add
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.CloudFill
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Messages
import io.github.suqi8.coui.kmp.icon.extended.Mic
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.icon.extended.Phone
import io.github.suqi8.coui.kmp.icon.extended.Theme
import io.github.suqi8.coui.kmp.icon.extended.VolumeUp
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.AppInfoPreference
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.CheckboxPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.PressFeedbackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Première page : l'écran de la voiture en direct, puis les réglages rangés par thème. */
@Composable
fun PageAccueil(a: MainActivity, aPropos: () -> Unit) = CouiPage("One UI Auto", wide = isWideWindow()) {
    item(key = "etat") { Etat(Modifier.padding(start = 18.dp, bottom = 14.dp)) }
    item(key = "apercu") { Apercu(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) }
    if (a.maj >= 0 && !a.toutAutorise()) item(key = "autorisations") {
        PreferenceCategory("À autoriser")
        Groupe {
            item { Autorisation("Notifications", "Musique, messages, appels et guidage", COUIIcons.Messages, a.accesNotifications(), a::demanderNotifications) }
            item { Autorisation("Appels et contacts", "Décrocher, appeler, photos des contacts", COUIIcons.Phone, a.acces(a.appels), a::demanderAppels) }
            item { Autorisation("Micro", "Dicter une réponse et parler à la voiture", COUIIcons.Mic, a.acces(a.micro), a::demanderMicro) }
        }
    }
    item(key = "apparence") {
        PreferenceCategory("Apparence dans la voiture")
        Groupe {
            item {
                BasicComponent(title = "Couleurs", summary = "Auto suit la voiture : clair le jour, foncé la nuit. La carte change aussi.", startAction = { IconeLigne(COUIIcons.Theme) }, bottomAction = {
                    SegmentButton(Reglages.Theme.entries.map { it.name }, Reglages.theme.ordinal, { Reglages.choisirTheme(Reglages.Theme.entries[it]) }, Modifier.fillMaxWidth().padding(top = 12.dp), responsiveWidthEnabled = false)
                })
            }
        }
    }
    item(key = "infos") {
        PreferenceCategory("Voix et infos")
        Groupe {
            item { SwitchPreference(Reglages.lireMessages, Reglages::choisirLecture, "Lire les messages", summary = "À voix haute, dès qu'ils arrivent", startAction = { IconeLigne(COUIIcons.VolumeUp) }) }
            item {
                var meteo by remember(a.maj) { mutableStateOf(CielActuel.active(a)) }
                LaunchedEffect(meteo) { if (meteo) CielActuel.position(a) }
                SwitchPreference(meteo, {
                    CielActuel.choisir(a, it)
                    if (it && !CielActuel.permise(a)) a.demanderPosition() else meteo = CielActuel.active(a)
                }, "Météo", summary = "Envoie ta position, arrondie à une dizaine de kilomètres, à open-meteo.com", startAction = { IconeLigne(COUIIcons.CloudFill) })
            }
        }
    }
    item(key = "apropos") { Groupe { item { ArrowPreference("À propos", startAction = { IconeLigne(COUIIcons.Info) }, onClick = aPropos, endActions = { Valeur(BuildConfig.VERSION_NAME) }) } } }
}

@Composable
private fun Autorisation(titre: String, detail: String, icone: androidx.compose.ui.graphics.vector.ImageVector, ok: Boolean, demander: () -> Unit) =
    BasicComponent(title = titre, summary = detail, startAction = { IconeLigne(icone) }, onClick = if (ok) null else demander, endActions = {
        if (ok) Icon(COUIIcons.Ok, "Autorisé", Modifier.size(22.dp), COUITheme.colorScheme.success)
        else TextButton("Autoriser", demander, minHeight = 36.dp, textStyle = COUITheme.textStyles.buttonS, colors = ButtonDefaults.textButtonColorsPrimary())
    })

// ---- fonds d'écran

/** Le fond affiché en ce moment dans la voiture. */
@Composable
private fun FondChoisi(a: MainActivity, modifier: Modifier) {
    val origine = ImageBitmap.imageResource(R.drawable.fond)
    val mien by produceState<ImageBitmap?>(null, Reglages.fond) { value = Reglages.fond.let { id -> if (id == 0) null else withContext(Dispatchers.IO) { Reglages.vignette(a, id) } } }
    Image(mien ?: origine, null, modifier, contentScale = ContentScale.Crop)
}

/** Le fond d'origine, toutes les photos gardées, et de quoi en ajouter ; l'aperçu du haut change tout de suite. */
@Composable
fun PageFonds(a: MainActivity) {
    val portee = rememberCoroutineScope()
    var charge by remember { mutableStateOf(false) }
    var aSupprimer by remember { mutableIntStateOf(0) }
    var demande by remember { mutableStateOf(false) }
    val choix = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { photos ->
        if (photos.isNotEmpty()) { charge = true; portee.launch { withContext(Dispatchers.IO) { photos.asReversed().forEach { Reglages.choisirFond(a, it) } }; charge = false } }
    }
    val large = isWideWindow(); val colonnes = if (large) 4 else 2
    CouiPage("Fonds d'écran", wide = large, overlays = {
        OverlayDialog(demande, title = "Supprimer cette photo ?", summary = "Elle est retirée de One UI Auto. L'originale reste dans ta galerie.", onDismissRequest = { demande = false }) {
            DialogButtonBar(negative = DialogButtonBarAction("Garder") { demande = false }, positive = null, neutral = DialogButtonBarAction("Supprimer") { demande = false; Reglages.supprimerFond(a, aSupprimer) })
        }
    }) {
        item(key = "apercu") { Apercu(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) }
        item(key = "titre") { PreferenceCategory("Mes fonds") }
        val rangs = (listOf(-1, 0) + Reglages.fonds).chunked(colonnes)
        items(rangs.size, key = { "rang$it" }) { i ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
                val rang = rangs[i]
                for (id in rang) key(id) {
                    when (id) {
                        -1 -> Tuile(if (charge) "Un instant…" else "Ajouter des photos", false, Modifier.weight(1f), { if (!charge) choix.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            if (charge) InfiniteProgressIndicator(Modifier.align(Alignment.Center)) else Icon(COUIIcons.Add, null, Modifier.align(Alignment.Center).size(30.dp), COUITheme.colorScheme.primary)
                        }
                        0 -> Tuile("D'origine", Reglages.fond == 0, Modifier.weight(1f), Reglages::fondOrigine) { Image(ImageBitmap.imageResource(R.drawable.fond), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        else -> {
                            val image by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { Reglages.vignette(a, id) } }
                            Tuile(if (Reglages.fond == id) "À l'écran" else "Photo gardée", Reglages.fond == id, Modifier.weight(1f), { Reglages.reprendreFond(id) }) {
                                image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                Box(Modifier.align(Alignment.TopEnd).appui("Supprimer") { aSupprimer = id; demande = true }.size(44.dp), Alignment.Center) {
                                    Box(Modifier.size(26.dp).background(Color.Black.copy(alpha = .5f), CircleShape), Alignment.Center) { Icon(COUIIcons.Close, null, Modifier.size(15.dp), Color.White) }
                                }
                            }
                        }
                    }
                }
                repeat(colonnes - rang.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Une image à choisir : elle s'enfonce sous le doigt, et celle qui est à l'écran porte un cadre et une coche. */
@Composable
private fun Tuile(nom: String, choisie: Boolean, modifier: Modifier, action: () -> Unit, contenu: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val cadre by animateFloatAsState(if (choisie) 1f else 0f, spring(dampingRatio = .8f, stiffness = 500f), label = "cadre")
    Card(cornerRadius = 20.dp, pressFeedbackType = PressFeedbackType.Sink, onClick = action) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            contenu()
            if (cadre > 0f) Box(Modifier.fillMaxSize().border((3f * cadre).dp, COUITheme.colorScheme.primary, RoundedCornerShape(20.dp)))
            androidx.compose.animation.AnimatedVisibility(choisie, Modifier.align(Alignment.BottomEnd).padding(10.dp), enter = scaleIn(spring(dampingRatio = .55f, stiffness = 500f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
                Box(Modifier.size(26.dp).background(COUITheme.colorScheme.primary, CircleShape), Alignment.Center) { Icon(COUIIcons.Ok, null, Modifier.size(17.dp), Color.White) }
            }
        }
    }
    // le nom se touche aussi, sans avoir à viser l'image
    Text(nom, Modifier.fillMaxWidth().clickable(null, null, role = Role.Button, onClick = action).padding(vertical = 8.dp), style = COUITheme.textStyles.bodyS, color = if (choisie) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary, textAlign = TextAlign.Center)
}

// ---- applis de l'encoche

private const val MAX_ENCOCHE = 6

/** L'encoche telle qu'elle est dans la voiture, sur le vrai fond, et la liste des applis à y mettre. */
@Composable
fun PageEncoche(a: MainActivity) {
    val toutes by produceState<List<Appli>>(emptyList()) { value = withContext(Dispatchers.IO) { (Applis.voiture(a) + Applis.charger(a, emptyList())).distinctBy { it.paquet } } }
    val auto by produceState<List<String>>(emptyList()) { value = withContext(Dispatchers.IO) { Applis.charger(a, emptyList()).map { it.paquet } } }
    val choisies = Reglages.encoche.ifEmpty { auto }.filter { p -> toutes.any { it.paquet == p } }
    fun retirer(p: String) { if (choisies.size > 1) Reglages.choisirEncoche(choisies - p) }
    CouiPage("Applis de l'encoche", wide = isWideWindow()) {
        item(key = "encoche") {
            Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp)), Alignment.BottomCenter) {
                FondChoisi(a, Modifier.fillMaxSize())
                Row(Modifier.padding(horizontal = 14.dp).background(Color(0xFF050608), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(horizontal = 12.dp).height(72.dp), Arrangement.Center, Alignment.CenterVertically) {
                    for (p in choisies) toutes.firstOrNull { it.paquet == p }?.let { x -> key(p) {
                        Box(Modifier.weight(1f, fill = false).padding(horizontal = 4.dp).widthIn(max = 46.dp).aspectRatio(1f).appui("Retirer ${x.nom}") { retirer(p) }) { Image(x.icone, null, Modifier.fillMaxSize()) }
                    } }
                }
            }
        }
        item(key = "liste") {
            PreferenceCategory("Applis", endWidget = { Box(Modifier.padding(end = 16.dp)) { Valeur("${choisies.size} sur $MAX_ENCOCHE") } })
            if (toutes.isEmpty()) Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { InfiniteProgressIndicator() }
            else Groupe {
                for (x in toutes) item(key = x.paquet) {
                    val dedans = x.paquet in choisies
                    CheckboxPreference(x.nom, dedans, { oui -> if (oui) { if (choisies.size < MAX_ENCOCHE) Reglages.choisirEncoche(choisies + x.paquet) } else retirer(x.paquet) },
                        startAction = { Image(x.icone, null, Modifier.size(36.dp)) }, enabled = dedans || choisies.size < MAX_ENCOCHE)
                }
            }
        }
        if (Reglages.encoche.isNotEmpty()) item(key = "auto") {
            Groupe { item { BasicComponent(title = "Remettre le choix automatique", titleColor = BasicComponentDefaults.titleColor(COUITheme.colorScheme.primary), onClick = { Reglages.choisirEncoche(emptyList()) }) } }
        }
    }
}

// ---- à propos

@Composable
fun PageAPropos(a: MainActivity, retour: () -> Unit) = CouiPage("À propos", onBack = retour, wide = isWideWindow()) {
    item(key = "logo") {
        val module = remember { try { a.packageManager.getPackageInfo("dev.izer.oneuiauto", 0).versionName } catch (_: Throwable) { null } }
        AppInfoPreference("One UI Auto", "Version ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth().padding(bottom = 16.dp), icon = { Logo(72.dp) })
        Groupe {
            item { BasicComponent(title = "Appli", endActions = { Valeur(BuildConfig.VERSION_NAME) }) }
            item { BasicComponent(title = "Câble dans Android Auto", endActions = { Valeur(module ?: "Pas installé") }) }
        }
    }
    item(key = "merci") {
        PreferenceCategory("Avec l'aide de")
        Groupe {
            item { BasicComponent(title = "COUI", summary = "Le style de cette appli, par suqi8", endActions = { Valeur("Apache 2.0") }) }
            item { BasicComponent(title = "Open-Meteo", summary = "La météo", endActions = { Valeur("CC BY 4.0") }) }
            item { BasicComponent(title = "Inter", summary = "La police de l'écran de voiture, par Rasmus Andersson", endActions = { Valeur("SIL OFL") }) }
        }
    }
}

package com.oneui.auto.voiture

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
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
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.oneui.auto.R
import kotlinx.coroutines.delay

/**
 * Le lecteur en grand : pochette, titre, commandes et les morceaux qui suivent. Sur un écran vertical, tout s'empile.
 * « Parcourir » ouvre la liste du lecteur ; [liste] : commencer par celle de ce lecteur-là. [secours] : sa version Android Auto.
 */
@Composable
fun EcranMusique(d: Donnees, liste: String? = null, secours: ((String) -> Unit)? = null) = Box(Modifier.fillMaxSize().background(Color(0xFF14171C))) {
    val m = LocalMorceau.current
    var parcourir by remember { mutableStateOf(liste) }
    // les couleurs du nouveau titre se posent par-dessus les anciennes, sans passer par le noir
    AnimatedContent(m, Modifier.fillMaxSize(), contentKey = { it?.empreinte ?: 0 }, label = "couleurs",
        transitionSpec = { fadeIn(tween(1000)).togetherWith(fadeOut(tween(1, 1000))).apply { targetContentZIndex = 1f } }) { FondDilue(it?.pochette, Modifier.fillMaxSize()) }
    // rien de lancé : la liste tout de suite (après un court instant, un lecteur qu'on réveille retrouve souvent son dernier titre)
    var vide by remember { mutableStateOf(false) }
    LaunchedEffect(m == null) { if (m == null) { delay(1300); vide = true } else vide = false }
    val seul = if (vide && m == null) (d.commandes?.voulu() ?: d.applis.firstOrNull { it.musique }?.paquet)?.takeIf { d.parcourable(it) } else null
    val montre = parcourir ?: seul
    AnimatedContent(montre, transitionSpec = {
        val sens = if (targetState != null) 1 else -1
        (slideInHorizontally(spring(dampingRatio = .9f, stiffness = 340f)) { sens * it / 6 } + fadeIn(tween(220, 60))).togetherWith(slideOutHorizontally(spring(dampingRatio = .9f, stiffness = 340f)) { -sens * it / 6 } + fadeOut(tween(140)))
    }, label = "liste") { p ->
        if (p != null) EcranBibliotheque(d, d.bibliotheque, p, if (m == null) null else ({ parcourir = null }), secours?.let { { it(p) } })
        else GrandLecteur(d) { m?.paquet?.let { parcourir = it } }
    }
    LaunchedEffect(m?.paquet, m?.joue) { if (m?.joue == true && vide) parcourir = null }
}

@Composable
private fun GrandLecteur(d: Donnees, parcourir: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val m = LocalMorceau.current
    val l = maxWidth; val h = maxHeight
    if (h > l * .95f) Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GrandePochette(d, Modifier.size(minOf(l - 64.dp, h * .42f)))
        Spacer(Modifier.height(20.dp))
        Lecteur(d, 38, Modifier.fillMaxWidth(), parcourir)
        if (!m?.file.isNullOrEmpty()) ASuivre(d, m.file, Modifier.padding(top = 24.dp).weight(1f).fillMaxWidth())
    } else {
        val marge = (l * .035f).coerceIn(20.dp, 44.dp)
        Row(Modifier.fillMaxSize().padding(start = marge, top = 24.dp, end = 28.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            GrandePochette(d, Modifier.size(minOf(h - 48.dp, l * .34f, if (h > 640.dp) 520.dp else 420.dp)))
            Lecteur(d, if (h < 480.dp) 34 else 46, Modifier.padding(start = marge, end = if (l < 1080.dp) 12.dp else 32.dp).weight(1f), parcourir)
            // la liste n'apparaît que si elle ne serre pas le reste
            if (l >= 1080.dp && !m?.file.isNullOrEmpty()) ASuivre(d, m.file, Modifier.width(300.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun GrandePochette(d: Donnees, modifier: Modifier) {
    val ancres = LocalAncres.current; val fenetre = LocalFenetre.current
    Box(modifier.onGloballyPositioned { c -> ancres?.fenetre?.takeIf { it.isAttached }?.let { ancres.lieux["lecteur"] = it.localBoundingBoxOf(c, false) } }
        .graphicsLayer { alpha = if (fenetre.enVol()) 0f else 1f }.clip(RoundedCornerShape(28.dp)).background(Teintes.rond)) { ImagePochette(LocalMorceau.current) }
}

@Composable
private fun Lecteur(d: Donnees, titre: Int, modifier: Modifier, parcourir: () -> Unit) = Column(modifier) {
    val m = LocalMorceau.current
    m?.paquet?.let { p ->
        val liste = remember(p) { d.parcourable(p) }
        Row(Modifier.padding(bottom = if (liste) 10.dp else 14.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            d.icone(p)?.let { Image(it, null, Modifier.size(24.dp)) }
            Texte(d.nomAppli(p), texte(16, 600, Teintes.moyen), Modifier.weight(1f))
            if (liste) Row(Modifier.appui("Parcourir", parcourir).height(52.dp).background(Teintes.rond, CircleShape).padding(start = 16.dp, end = 20.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Picto(R.drawable.p_liste, 24.dp); Texte("Parcourir", texte(17, 600))
            }
        }
    }
    LigneMorceau(m, 0) { Texte(it?.titre ?: "Aucune musique", texte(titre, 700, espacement = -.03f, interligne = 1.1f), Modifier.basicMarquee(Int.MAX_VALUE)) }
    LigneMorceau(m, 50, Modifier.padding(top = 8.dp)) { Texte(it?.artiste ?: if (it == null) "Lance un titre" else "", texte(if (titre < 40) 20 else 24, 500, Color.White.copy(alpha = .75f))) }
    if (m?.album != null) LigneMorceau(m, 100, Modifier.padding(top = 4.dp)) { x -> Texte(x?.album.orEmpty(), texte(17, 500, Teintes.doux)) }
    Spacer(Modifier.height(if (titre < 46) 16.dp else 32.dp))
    Avancement(d)
    Spacer(Modifier.height(14.dp))
    val c = d.commandes
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        // aléatoire et répéter n'existent que si l'appli de musique les propose
        Option(R.drawable.p_aleatoire, "Lecture aléatoire", m?.aleatoire) { c?.basculerAleatoire() }
        BoutonSaut(-1, 46.dp, 72.dp, 72.dp) { c?.precedent() }
        Box(Modifier.appui(if (m?.joue == true) "Pause" else "Lecture") { c?.lectureOuPause() }.size(76.dp).background(Color.White, CircleShape), Alignment.Center) {
            PictoLecture(m?.joue == true, 38.dp, Color(0xFF15181D))
        }
        BoutonSaut(1, 46.dp, 72.dp, 72.dp) { c?.suivant() }
        Option(R.drawable.p_repeter, "Répéter", m?.repeter) { c?.basculerRepeter() }
    }
}

@Composable
private fun ASuivre(d: Donnees, file: List<Titre>, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = .22f)).padding(18.dp, 20.dp, 18.dp, 0.dp)) {
    Texte("À suivre", texte(20, 700, espacement = -.02f), Modifier.padding(bottom = 8.dp))
    val place = rememberLazyListState()
    // titre suivant, précédent ou nouvelle liste : on reste en haut, et les lignes glissent à leur nouvelle place
    val tete = file.firstOrNull()?.id; var avant by remember { mutableStateOf(tete) }
    SideEffect { if (avant != tete) { avant = tete; place.requestScrollToItem(0) } }
    LazyColumn(state = place) { items(file, key = { it.id }) { t -> LigneTitre(t, Modifier.animateItem()) { d.commandes?.jouer(t.id) } } }
}

@Composable
private fun Option(id: Int, nom: String, actif: Boolean?, action: () -> Unit) = Box(Modifier.size(56.dp), Alignment.Center) {
    if (actif != null) Box(Modifier.fillMaxSize().appui(nom, action), Alignment.Center) { Picto(id, 32.dp, couleur = if (actif) Color.White else Color.White.copy(alpha = .5f)) }
}

@Composable
private fun LigneTitre(t: Titre, modifier: Modifier, action: () -> Unit) = Row(modifier.fillMaxWidth().height(74.dp).appui(t.titre, action), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Teintes.rond), Alignment.Center) {
        val image = t.image ?: t.adresse?.let { rememberVignette(it)?.image }
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Picto(R.drawable.p_lecture, 22.dp, couleur = Teintes.doux)
    }
    Column(Modifier.padding(start = 12.dp)) {
        Texte(t.titre, texte(17, 600, espacement = -.015f))
        t.artiste?.let { Texte(it, texte(14, 500, Teintes.moyen), Modifier.padding(top = 2.dp)) }
    }
}

/**
 * Fond vivant : les couleurs de la pochette réduites à 4 x 4 points, déformées et mélangées très lentement.
 * On doit à peine les reconnaître (réglages validés sur la maquette).
 */
@Composable
private fun FondDilue(pochette: ImageBitmap?, modifier: Modifier) {
    if (pochette == null) return
    val nuanceur = remember(pochette) {
        var b: Bitmap = pochette.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        while (b.width > 16) b = Bitmap.createScaledBitmap(b, b.width / 2, maxOf(4, b.height / 2), true)   // réduit par moitiés : vraies moyennes
        b = Bitmap.createScaledBitmap(b, 4, 4, true)
        RuntimeShader(DILUE).apply { setInputShader("img", BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }) }
    }
    val temps = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val debut = withFrameNanos { it }
        while (true) withFrameNanos { val t = (it - debut) / 1e9f; if (t - temps.floatValue > .045f) temps.floatValue = t }   // une vingtaine d'images par seconde suffit
    }
    Box(modifier.drawBehind {
        nuanceur.setFloatUniform("res", size.width, size.height)
        nuanceur.setFloatUniform("t", temps.floatValue)
        drawRect(ShaderBrush(nuanceur))
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .35f)), center.copy(x = size.width * .3f, y = size.height * .4f), size.width))
    })
}

private const val DILUE = """
uniform shader img; uniform float2 res; uniform float t;
float h(float2 p){ float3 a = fract(p.xyx * 0.1031); a += dot(a, a.yzx + 33.33); return fract((a.x + a.y) * a.z); }   // sans sinus : le classique laisse des traits droits sur ce GPU
float n(float2 p){ float2 i = floor(p), f = fract(p); f = f*f*(3.0-2.0*f);
  return mix(mix(h(i), h(i+float2(1,0)), f.x), mix(h(i+float2(0,1)), h(i+float2(1,1)), f.x), f.y); }
float fbm(float2 p){ float s = 0.0, a = 0.55; for (int i = 0; i < 3; i++) { s += a*n(p); p = p*2.03 + float2(1.7, 9.2); a *= 0.5; } return s; }
float3 lire(float2 q){ float ar = res.x/res.y; float2 c = q - 0.5; if (ar > 1.0) c.y /= ar; else c.x *= ar;
  c = clamp(c + 0.5, 0.0, 1.0) * 4.0 - 0.5; float2 i = floor(c), f = c - i; f = f*f*f*(f*(f*6.0-15.0)+10.0);   // passage doux entre les 4 x 4 couleurs, sans arêtes
  return float3(img.eval(i + f + 0.5).rgb); }
half4 main(float2 xy){
  float2 uv = xy / res; float v = t * 0.1; float def = 0.8;
  float2 w1 = float2(fbm(uv*1.6 + float2(v, -v*0.7)), fbm(uv*1.6 + float2(-v*0.8, v) + 4.3)) - 0.5;
  float2 q = uv + w1*def;
  float2 w2 = float2(fbm(q*2.4 + float2(v*1.3, v*0.4) + 1.9), fbm(q*2.4 - float2(v*0.6, v*1.1) + 7.7)) - 0.5;
  q += w2*def*0.45;
  float3 c = lire(q) + lire(q + float2(0.14, 0.0)) + lire(q - float2(0.14, 0.0)) + lire(q + float2(0.0, 0.14)) + lire(q - float2(0.0, 0.14));
  c /= 5.0;
  float2 q2 = uv + float2(fbm(uv*1.1 - float2(v*0.9, v*0.5) + 11.0), fbm(uv*1.1 + float2(v*0.4, -v) + 3.0))*def*1.4 - def*0.7;
  c = mix(c, lire(q2.yx), 0.45 + 0.25*sin(v*1.7));
  c = clamp((c - 0.5)*0.75 + 0.5, 0.0, 1.0);
  float g = dot(c, float3(0.299, 0.587, 0.114));
  float grain = (fract(52.9829189 * fract(dot(xy, float2(0.06711056, 0.00583715)))) - 0.5) / 160.0;   // casse les paliers de couleur sur les tons sombres
  return half4(half3(mix(float3(g), c, 0.75) * 0.5 + grain), 1.0);
}
"""

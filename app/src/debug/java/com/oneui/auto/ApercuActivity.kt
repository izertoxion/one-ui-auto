package com.oneui.auto

import android.content.Context
import android.os.Bundle
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.oneui.auto.voiture.Appli
import com.oneui.auto.voiture.Donnees
import com.oneui.auto.voiture.Guidage
import com.oneui.auto.voiture.Meteo
import com.oneui.auto.voiture.Musique
import com.oneui.auto.voiture.Racine
import com.oneui.auto.voiture.panneauDictee
import com.oneui.auto.voiture.panneauEnvoye
import com.oneui.auto.voiture.panneauVolume

/** Données de la maquette : am start -n com.oneui.auto/.ApercuActivity [--ez reel true] [--es panneau volume] */
class Demo(private val c: Context) : Donnees(c) {
    private fun image(id: Int): ImageBitmap = android.graphics.BitmapFactory.decodeResource(c.resources, id).asImageBitmap()
    init {
        maintenant = java.util.Calendar.getInstance().apply { set(2026, 11, 11, 14, 32, 0) }.timeInMillis
        batterie = 86; wifi = true; reseau = 3; limite = 50; position = 72_000
        applis = listOf("com.google.android.apps.maps" to R.drawable.demo_carte_icone, "com.waze" to R.drawable.demo_route, "com.spotify.music" to R.drawable.demo_musique,
            "com.google.android.apps.youtube.music" to R.drawable.demo_radio, "telephone" to R.drawable.demo_telephone, "com.whatsapp" to R.drawable.demo_messages).map { (n, i) -> Appli(n, if (n == "com.spotify.music") "Musique" else n, image(i)) }
        musique = Musique("Premier jour", "Les Exemples", "com.spotify.music", "Album de démonstration", null, null, null, image(R.drawable.demo_pochette), true, 200_000,
            Color.Black, Color.Black, Color.White, Color.White, Color.White,
            listOf("Autre rive" to "Les Exemples", "Fin de journée" to "Les Exemples", "Route de nuit" to "Démo", "Bord de mer" to "Démo", "Pluie fine" to "Démo", "Un titre vraiment très long pour essayer" to "Démo")
                .mapIndexed { i, (t, a) -> com.oneui.auto.voiture.Titre(i.toLong(), t, a, if (i < 2) image(R.drawable.demo_pochette) else null) }, true, false, empreinte = 1, glissable = true)
        meteo = Meteo("Lyon", 6, "Nuageux", 8, 2, false, listOf(Meteo.Heure(15, 6, false, 0), Meteo.Heure(16, 6, false, 2), Meteo.Heure(17, 5, false, 61), Meteo.Heure(18, 4, true, 95), Meteo.Heure(19, 3, true, 71)))
    }
    private fun personne(nom: String) = com.oneui.auto.voiture.Contact(nom, "0199001234", "Mobile", null)
    override suspend fun lireCarnet() {
        val t = System.currentTimeMillis(); val h = 3_600_000L
        favoris = listOf("Maman", "Léa", "Papa", "Karim", "Inès", "Thomas", "Sarah", "Garage du Centre").map(::personne)
        recents = listOf(Triple("Léa", 3, 0L), Triple("Garage du Centre", 1, 190L), Triple("Maman", 1, 720L), Triple("Karim", 2, 250L), Triple("Papa", 1, 130L), Triple("Inès", 2, 480L))
            .mapIndexed { i, (n, s, d) -> com.oneui.auto.voiture.Recent(n, "0199001234", s, d, t - i * i * 5 * h, null) }
    }
    override val conversations = run {
        val t = System.currentTimeMillis()
        fun l(x: String, qui: String?, m: Int) = com.oneui.auto.voiture.Ligne(x, qui, t - m * 60_000L)
        fun c(nom: String, vararg x: com.oneui.auto.voiture.Ligne) = com.oneui.auto.voiture.Conversation(nom, "com.whatsapp").apply {
            ajouter(com.oneui.auto.voiture.Message(nom, "com.whatsapp", nom, nom, x.last().texte, null, x.last().quand, { true }, null, lignes = x.toList())) }
        listOf(
            c("Léa", l("Tu rentres vers quelle heure ?", "Léa", 40), l("Vers 15 h, je suis sur la route", null, 38), l("Tu peux prendre du pain en rentrant ? Il n'en reste plus du tout.", "Léa", 2)),
            c("Karim", l("Ce soir 21 h, ça te va ?", "Karim", 90)).apply { nonLu = true }, c("Maman", l("Bisous, rentre bien", "Maman", 200)), c("Inès", l("Merci pour hier soir !", "Inès", 4000)),
        )
    }
    override fun nomAppli(paquet: String) = "Musique"
    override fun estTelephone(paquet: String) = paquet == "telephone"
    override val guidage = Guidage("300", "m", "Quai des Célestins", "7,2 km", "19 min", "14:51")
    override fun pastille(a: Appli) = when (a.paquet) { "telephone" -> 1; "com.whatsapp" -> 2; else -> 0 }
    override suspend fun lireApplisVoiture() { applisVoiture = applis.map { Appli(it.paquet, when (it.paquet) { "telephone" -> "Téléphone"; "com.whatsapp" -> "WhatsApp"; "com.waze" -> "Waze"; "com.google.android.apps.maps" -> "Maps"; "com.spotify.music" -> "Spotify"; else -> "YT Music" }, it.icone, if (it.paquet.contains("spotify") || it.paquet.contains("youtube")) "x/y" else null) } }
    override suspend fun lireMeteo() {}
    override suspend fun lireEncoche() {}
    override fun demarrer() {}
    override fun parcourable(paquet: String) = true
    override fun seconde() {}
    override fun regler(v: Float) = com.oneui.auto.voiture.Reglages.choisirSon(v)
    override fun allerA(ms: Long) { android.util.Log.i("OneUIAuto", "essai : aller à $ms ms") }
    /** Change de titre comme le ferait un lecteur : le nom d'abord, la pochette un peu après. */
    fun changer(sens: Int) {
        val m = musique!!; val autre = m.titre == "Premier jour"
        val f = if (sens > 0) m.file.drop(1) else listOf(com.oneui.auto.voiture.Titre(99, "Avant", "Les Exemples", null)) + m.file
        musique = m.copy(titre = if (autre) "Autre rive" else "Premier jour", album = if (autre) "Suite" else "Album de démonstration", sens = sens, file = f)
        position = 1000
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ musique = musique!!.copy(pochette = image(if (autre) R.drawable.demo_clair else R.drawable.demo_pochette), empreinte = if (autre) 2 else 1) }, 180)
    }
}

class ApercuActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        if (intent.getBooleanExtra("verifs", false)) android.util.Log.i("OneUIAuto", verifierGuidage() + " ; " + verifierCommandes())
        val reel = intent.getBooleanExtra("reel", false)
        setContent {
            if (reel) Racine() else {
                val d = androidx.compose.runtime.remember { Demo(this) }
                if (intent.getBooleanExtra("suite", false)) androidx.compose.runtime.LaunchedEffect(Unit) { while (true) for (s in listOf(1, -1)) { kotlinx.coroutines.delay(2500); d.changer(s) } }
                Taille(intent.getStringExtra("taille")) { Racine(d, when (intent.getStringExtra("panneau")) {
                    "volume" -> panneauVolume(d)
                    "dictee" -> panneauDictee({ "Oui, j'en prends en passant." }, { true }, { null }, {}, {}, {})
                    "envoye" -> panneauEnvoye("Léa", true)
                    else -> null
                }, com.oneui.auto.voiture.Ecran.valueOf(intent.getStringExtra("ecran") ?: "Accueil"), intent.getBooleanExtra("jour", false)) {
                    Image(painterResource(R.drawable.demo_carte), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } }
            }
        }
    }
}

/** Un écran de voiture de la taille demandée (largeur x hauteur @ dpi), réduit pour tenir sur le téléphone. */
@androidx.compose.runtime.Composable
private fun Taille(t: String?, contenu: @androidx.compose.runtime.Composable () -> Unit) {
    val (l, h, dpi) = Regex("(\\d+)x(\\d+)@(\\d+)").find(t ?: "")?.destructured?.let { (a, b, c) -> Triple(a.toInt(), b.toInt(), c.toInt()) } ?: return contenu()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), androidx.compose.ui.Alignment.Center) {
        val e = minOf(constraints.maxWidth / l.toFloat(), constraints.maxHeight / h.toFloat())
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dpi / 160f * e, 1f)) {
            androidx.compose.ui.layout.Layout({ androidx.compose.foundation.layout.Box { contenu() } }) { m, c ->
                val p = m.first().measure(androidx.compose.ui.unit.Constraints.fixed((l * e).toInt(), (h * e).toInt()))
                layout(p.width, p.height) { p.place(0, 0) }
            }
        }
    }
}

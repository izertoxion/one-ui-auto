package com.oneui.auto.voiture

import android.app.Presentation
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Le « câble » côté appli. Le module One UI Auto (dans Android Auto) se branche ici :
 *  1 DEMARRER (surface, largeur, hauteur, dpi) : on crée un écran virtuel à nous qui dessine dans cette surface,
 *    et on y affiche nos écrans de voiture (Racine) ;
 *  2 TOUCHER (MotionEvent, sans réponse) : un appui de la voiture, rejoué dans nos écrans ;
 *  3 ARRETER : on libère tout ;
 *  4 ABONNER (binder) : la partie d'Android Auto qui trie les appuis veut connaître nos zones (voir [zones]) ;
 *  5 NAVIGATION (paquet, visible, numéro de l'appli ouverte, assistant de Google actif) : quelle appli de navigation est à l'écran ;
 *  6 JOUR_NUIT (1 = nuit) ;
 *  7 GUIDAGE (Bundle de Navigation) : prochaine manœuvre ;
 *  8 NAV_CHOISIE (paquet) : la navigation choisie dans Android Auto au branchement.
 * Seul Android Auto (ou l'appli elle-même) peut appeler ce service.
 */
class EcranVoitureService : Service() {
    companion object {
        const val DESCRIPTEUR = "com.oneui.auto.ecran"
        const val DEMARRER = 1
        const val TOUCHER = 2
        const val ARRETER = 3
        const val ABONNER = 4
        const val NAVIGATION = 5
        const val JOUR_NUIT = 6
        const val GUIDAGE = 7
        const val NAV_CHOISIE = 8
        const val AA = "com.google.android.projection.gearhead"
        @Volatile var connecte = false
        /** Le module dans Android Auto (pour lui demander de lancer une appli). */
        @Volatile var module: IBinder? = null

        @Volatile private var abonne: IBinder? = null
        private var trou: FloatArray? = null
        private var pleins = FloatArray(0)

        private var cache = FloatArray(5)
        private var appli = false

        /**
         * 11 : le [trou] où l'on voit la carte (pixels), et ce qui est [pleins] par-dessus : les appuis dans le trou vont à Google, sauf sur les pleins.
         * [cache] : combien de la carte nos widgets cachent à gauche, en haut, à droite et en bas (Maps et Waze s'y ajustent), puis ce que l'encoche cache d'une appli.
         * [appli] : montrer l'appli Android Auto ouverte par-dessus la carte.
         */
        fun zones(trou: FloatArray?, pleins: FloatArray, cache: FloatArray, appli: Boolean) {
            if (this.trou.contentEquals(trou) && this.pleins.contentEquals(pleins) && this.cache.contentEquals(cache) && this.appli == appli) return
            this.trou = trou; this.pleins = pleins; this.cache = cache; this.appli = appli
            envoyerZones()
        }

        /** La navigation affichée par Android Auto (Maps ou Waze), dite par le module ; change quand sa fenêtre apparaît. */
        var navigation by mutableStateOf(Applis.MAPS)
            private set
        /** Une carte est-elle vraiment affichée ? Faux tant que Maps (ou Waze) n'a rien dessiné, ou si elle a planté. */
        var carteVue by mutableStateOf(false)
            private set
        /** Numéro de la fenêtre de la dernière appli Android Auto prête à être montrée ; 0 s'il n'y en a pas. */
        var activite by mutableIntStateOf(0)
            private set
        /** Waze et les autres sont dessinées par Android Auto à leur place : il ne dit que « moi », on se souvient donc de ce qu'on a lancé. */
        private var lancee: String? = null
        private fun envoyerZones() {
            val b = abonne ?: return
            val p = Parcel.obtain()
            try {
                p.writeInterfaceToken(DESCRIPTEUR); p.writeFloatArray(trou); p.writeFloatArray(pleins); p.writeFloatArray(cache); p.writeInt(if (appli) 1 else 0)
                b.transact(11, p, null, IBinder.FLAG_ONEWAY)
            } catch (t: Throwable) { Log.w("OneUIAuto", "zones : $t") } finally { p.recycle() }
        }

        /** 17 : les couleurs choisies (automatique, nuit, jour) : les cartes de Maps et de Waze les suivent aussi. */
        fun envoyerTheme() {
            val b = abonne ?: return
            val p = Parcel.obtain()
            try { p.writeInterfaceToken(DESCRIPTEUR); p.writeInt(Reglages.theme.ordinal); b.transact(17, p, null, IBinder.FLAG_ONEWAY) }
            catch (t: Throwable) { Log.w("OneUIAuto", "couleurs : $t") } finally { p.recycle() }
        }

        /** 16 : la force de la musique envoyée à la voiture. L'oreille entend mal les petites différences dans le fort : on monte au carré. */
        fun envoyerSon() {
            val b = abonne ?: return
            val p = Parcel.obtain(); val v = Reglages.son
            try { p.writeInterfaceToken(DESCRIPTEUR); p.writeFloat(v * v); b.transact(16, p, null, IBinder.FLAG_ONEWAY) }
            catch (t: Throwable) { Log.w("OneUIAuto", "son : $t") } finally { p.recycle() }
        }

        /** L'assistant de Google écoute ou répond (bouton vocal du volant). Son écran est caché, on le dit dans l'encoche. */
        var assistantGoogle by mutableStateOf(false)
            private set

        /** 14 : le son du micro de la voiture (16 kHz, mono, 16 bits), ou null s'il n'y en a pas. À appeler hors du fil principal. */
        fun micro(): android.os.ParcelFileDescriptor? {
            val b = module ?: return null
            val p = Parcel.obtain(); val r = Parcel.obtain()
            return try {
                p.writeInterfaceToken(DESCRIPTEUR)
                if (!b.transact(14, p, r, 0)) return null
                r.readException(); if (r.readInt() == 1) android.os.ParcelFileDescriptor.CREATOR.createFromParcel(r) else null
            } catch (t: Throwable) { Log.w("OneUIAuto", "micro : $t"); null } finally { p.recycle(); r.recycle() }
        }
        /** 15 : on a fini d'écouter. */
        fun finMicro() { val b = module ?: return; val p = Parcel.obtain(); try { p.writeInterfaceToken(DESCRIPTEUR); b.transact(15, p, null, IBinder.FLAG_ONEWAY) } catch (_: Throwable) {} finally { p.recycle() } }

        /** 13 : cherche une destination dans la navigation de la voiture. */
        fun aller(ou: String) {
            val b = module ?: return
            val p = Parcel.obtain()
            try { p.writeInterfaceToken(DESCRIPTEUR); p.writeString(ou); b.transact(13, p, null, IBinder.FLAG_ONEWAY) }
            catch (t: Throwable) { Log.w("OneUIAuto", "aller : $t") } finally { p.recycle() }
        }
        /** La voiture est en mode nuit (phares allumés, ou réglage d'Android Auto). */
        var nuit by mutableStateOf(true)
            internal set

        /** Ce que Maps ou Waze dit à Android Auto : prochaine manœuvre, arrivée. */
        var guidage by mutableStateOf<Bundle?>(null)
            private set

        /** 12 : lance la version Android Auto d'une appli ([composant] : son service pour la voiture). */
        fun lancer(composant: String) {
            val b = module ?: return
            lancee = composant.substringBefore('/')
            val p = Parcel.obtain()
            try { p.writeInterfaceToken(DESCRIPTEUR); p.writeString(composant); b.transact(12, p, null, IBinder.FLAG_ONEWAY) }
            catch (t: Throwable) { Log.w("OneUIAuto", "lancer : $t") } finally { p.recycle() }
        }
    }

    private val principal = Handler(Looper.getMainLooper())
    private var ecran: VirtualDisplay? = null
    private var presentation: EcranVoiture? = null

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (!autorise()) {
                Log.w("OneUIAuto", "appel refusé (uid ${Binder.getCallingUid()})")
                return false
            }
            data.enforceInterface(DESCRIPTEUR)
            when (code) {
                DEMARRER -> {
                    val surface = Surface.CREATOR.createFromParcel(data)
                    val l = data.readInt(); val h = data.readInt(); val dpi = data.readInt()
                    val m = try { data.readStrongBinder() } catch (_: Throwable) { null }
                    principal.post { arreter(); module = m; demarrer(surface, l, h, dpi) }
                    reply?.writeNoException()
                }
                TOUCHER -> {
                    val e = MotionEvent.CREATOR.createFromParcel(data)
                    principal.post { toucher(e) }
                }
                ARRETER -> principal.post { arreter() }
                NAV_CHOISIE -> { val n = data.readString(); principal.post { if (n != null) { lancee = n; if (navigation == AA || !carteVue) navigation = n } } }
                GUIDAGE -> { val b = data.readBundle(javaClass.classLoader); principal.post { if (b != null) guidage = b } }
                JOUR_NUIT -> { val n = data.readInt() == 1; principal.post { nuit = n } }
                NAVIGATION -> { val n = data.readString(); val vue = data.readInt() == 1; val act = data.readInt(); val ass = data.readInt() == 1; principal.post { activite = act; assistantGoogle = ass; if (n != null) navigation = if (n == AA) lancee ?: n else n; carteVue = vue } }
                ABONNER -> { val b = data.readStrongBinder(); principal.post { abonne = b; envoyerZones(); Reglages.reprendreSon(); envoyerSon(); envoyerTheme() } }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    private fun autorise(): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        return packageManager.getPackagesForUid(uid)?.contains(AA) == true
    }

    override fun onBind(intent: Intent): IBinder { Reglages.charger(this); return binder }

    override fun onUnbind(intent: Intent): Boolean {
        principal.post { arreter() }
        return false
    }

    override fun onDestroy() {
        arreter()
        super.onDestroy()
    }

    private fun demarrer(surface: Surface, largeur: Int, hauteur: Int, dpi: Int) {
        try {
            val dm = getSystemService(DisplayManager::class.java)
            val vd = dm.createVirtualDisplay("OneUIAuto", largeur, hauteur, dpi, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
            ecran = vd
            presentation = EcranVoiture(this, vd.display).also { it.show() }
            connecte = true
            Log.i("OneUIAuto", "écran de voiture branché : ${largeur}x$hauteur, $dpi dpi")
        } catch (t: Throwable) {
            Log.e("OneUIAuto", "écran de voiture impossible", t)
            arreter()
        }
    }

    private fun toucher(e: MotionEvent) {
        try { presentation?.window?.decorView?.dispatchTouchEvent(e) } catch (t: Throwable) { Log.w("OneUIAuto", "appui : $t") }
        e.recycle()
    }

    private fun arreter() {
        module = null; guidage = null
        try { presentation?.dismiss() } catch (_: Throwable) {}
        presentation = null
        try { ecran?.release() } catch (_: Throwable) {}
        ecran = null
        connecte = false
    }
}

/** Nos écrans de voiture, affichés sur l'écran virtuel (une « présentation » Android, sans Activity). */
class EcranVoiture(ctx: Context, display: Display) : Presentation(ctx, display) {
    private val proprio = Proprio()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        // transparente : la carte de Google, dessinée dessous par Android Auto, se voit par le trou laissé dans Racine
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        window?.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        val vue = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(proprio))
            setContent { Racine() }
        }
        setContentView(vue, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Compose cherche son cycle de vie sur la racine de la fenêtre
        window?.decorView?.let { racine ->
            for (v in listOf<View>(racine, vue)) {
                v.setViewTreeLifecycleOwner(proprio)
                v.setViewTreeSavedStateRegistryOwner(proprio)
                v.setViewTreeViewModelStoreOwner(proprio)
            }
        }
    }

    override fun onStop() {
        proprio.detruire()
        super.onStop()
    }
}

package dev.izer.oneuiauto

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import de.robv.android.xposed.XposedBridge

/**
 * Le « câble invisible » : Android Auto ne fait plus que transporter l'image et les appuis.
 * Cette vue occupe la fenêtre de fond d'Android Auto (tout l'écran de la voiture). Elle se branche sur l'appli
 * One UI Auto (com.oneui.auto, service EcranVoitureService), lui donne une surface où dessiner tous nos écrans,
 * et lui renvoie chaque appui. Sans l'appli, l'écran reste noir.
 */
class Cable(ctx: Context) : FrameLayout(ctx), SurfaceHolder.Callback, ServiceConnection {
    companion object {
        const val DESCRIPTEUR = "com.oneui.auto.ecran"
        const val DEMARRER = 1
        const val TOUCHER = 2
        const val ARRETER = 3
        const val APPLI = "com.oneui.auto"

        @JvmStatic
        fun creer(base: Context): View = Cable(base).also { actuel = java.lang.ref.WeakReference(it) }
        private var actuel = java.lang.ref.WeakReference<Cable>(null)

        /** 7 : prochaine manœuvre et heure d'arrivée (voir Navigation). */
        @JvmStatic
        fun guidage(b: android.os.Bundle) { actuel.get()?.let { c -> c.post { c.envoyer(7, { it.writeBundle(b) }, oneway = true) } } }
    }

    private val surfaceView = SurfaceView(ctx)

    /** Ce que l'appli demande au module : 12 = lancer la version Android Auto d'une appli, 13 = aller quelque part, 14 = ouvrir le micro de la voiture, 15 = le fermer. */
    private val retour = object : android.os.Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == 14) {
                data.enforceInterface(DESCRIPTEUR)
                val p = Micro.ouvrir(context)
                reply?.writeNoException()
                if (p == null) reply?.writeInt(0) else { reply?.writeInt(1); reply?.let { p.writeToParcel(it, android.os.Parcelable.PARCELABLE_WRITE_RETURN_VALUE) } }
                return true
            }
            if (code == 15) { android.os.Handler(android.os.Looper.getMainLooper()).post { Micro.fermer() }; return true }
            if (code == 12 || code == 13) {
                try {
                    data.enforceInterface(DESCRIPTEUR)
                    data.readString()?.let { if (code == 12) Interface.lancer(it) else Interface.aller(it) }
                } catch (t: Throwable) { XposedBridge.log("OneUIAuto: retour de l'appli : $t") }
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }
    private var service: IBinder? = null
    private var holder: SurfaceHolder? = null
    private var branche = false
    private var secours = false

    init {
        surfaceView.setZOrderOnTop(true)   // la surface est tout l'écran : au-dessus de la fenêtre, rien à cacher
        surfaceView.holder.setFormat(android.graphics.PixelFormat.TRANSLUCENT)   // l'appli laisse un trou pour la carte de Google
        surfaceView.holder.addCallback(this)
        addView(surfaceView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (service == null && !secours) {
            val ok = try {
                context.bindService(Intent("com.oneui.auto.ECRAN_VOITURE").setPackage(APPLI), this,
                    // Android Auto nous prête ses droits « au premier plan » : micro et position en roulant
                    Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT or Context.BIND_INCLUDE_CAPABILITIES)
            } catch (t: Throwable) {
                XposedBridge.log("OneUIAuto: branchement impossible : $t"); false
            }
            if (!ok) passerAuSecours("appli One UI Auto introuvable")
        }
    }

    override fun onDetachedFromWindow() {
        envoyer(ARRETER, null, oneway = true)
        try { context.unbindService(this) } catch (_: Throwable) {}
        service = null
        branche = false
        super.onDetachedFromWindow()
    }

    /** Sans l'appli : écran noir (rien de Google). */
    private fun passerAuSecours(pourquoi: String) {
        if (secours) return
        secours = true
        XposedBridge.log("OneUIAuto: $pourquoi, écran noir")
        removeAllViews()
        setBackgroundColor(android.graphics.Color.BLACK)   // écran noir plutôt que Google
    }

    // ---- service de l'appli
    override fun onServiceConnected(name: ComponentName, b: IBinder) {
        service = b
        XposedBridge.log("OneUIAuto: branché à l'appli One UI Auto")
        demarrer()
    }

    override fun onServiceDisconnected(name: ComponentName) {
        service = null
        branche = false
    }

    // ---- surface
    override fun surfaceCreated(h: SurfaceHolder) { holder = h }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) { holder = h; demarrer() }
    override fun surfaceDestroyed(h: SurfaceHolder) {
        holder = null
        envoyer(ARRETER, null, oneway = true)
        branche = false
    }

    private fun demarrer() {
        val h = holder ?: return
        if (service == null || secours) return
        val l = surfaceView.width; val ht = surfaceView.height
        if (l <= 0 || ht <= 0) return
        val dpi = resources.displayMetrics.densityDpi
        branche = envoyer(DEMARRER, { p ->
            h.surface.writeToParcel(p, 0)
            p.writeInt(l); p.writeInt(ht); p.writeInt(dpi)
            p.writeStrongBinder(retour)
        }, oneway = false)
        XposedBridge.log("OneUIAuto: surface ${l}x$ht ($dpi dpi) donnée à l'appli : $branche")
        nuit = null; direNuit()
        Interface.navigationChoisie()?.let { n -> envoyer(8, { it.writeString(n) }, oneway = true) }
        Navigation.redire()
    }

    private var nuit: Boolean? = null

    /** 6 : la voiture est-elle en mode nuit ? (Android Auto le met dans la configuration de sa fenêtre.) */
    fun direNuit() {
        val n = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        if (branche && n != nuit && envoyer(6, { it.writeInt(if (n) 1 else 0) }, oneway = true)) nuit = n
    }
    override fun onConfigurationChanged(c: android.content.res.Configuration?) { super.onConfigurationChanged(c); direNuit() }

    private fun envoyer(code: Int, contenu: ((Parcel) -> Unit)?, oneway: Boolean): Boolean {
        val b = service ?: return false
        val data = Parcel.obtain()
        val reponse = if (oneway) null else Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTEUR)
            contenu?.invoke(data)
            val ok = b.transact(code, data, reponse, if (oneway) IBinder.FLAG_ONEWAY else 0)
            reponse?.readException()
            ok
        } catch (t: Throwable) {
            XposedBridge.log("OneUIAuto: câble ($code) : $t"); false
        } finally {
            data.recycle(); reponse?.recycle()
        }
    }

    // ---- appuis : tout ce qui touche l'écran part vers l'appli
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (secours) return super.dispatchTouchEvent(e)
        if (branche) envoyer(TOUCHER, { p -> e.writeToParcel(p, 0) }, oneway = true)
        return true
    }
}

package com.oneui.auto.voiture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * Écouteur de notifications de l'appli. L'autoriser une fois (Réglages > Notifications > Accès aux notifications)
 * donne : la musique en cours (Medias), les pastilles de messages non lus et le guidage de Maps ou Waze.
 */
class EcouteurNotifs : NotificationListenerService() {
    companion object {
        /** Conversations non lues par appli. */
        val nonLus = mutableStateMapOf<String, Int>()
        var guidage by mutableStateOf<Guidage?>(null)
            private set
        var appel by mutableStateOf<Appel?>(null)
            internal set
        /** Le dernier message arrivé, tant qu'il est affiché dans l'encoche. */
        var message by mutableStateOf<Message?>(null)
        /** Discussions vues depuis le démarrage, avec ce que les notifications en disent. */
        val conversations = mutableStateListOf<Conversation>()

        internal fun ranger(m: Message) {
            val c = conversations.firstOrNull { it.cle == m.cle } ?: Conversation(m.cle, m.paquet).also { conversations.add(it) }
            val avant = c.lignes.lastOrNull()?.quand ?: 0L
            c.ajouter(m)
            c.nonLu = if (m.deMoi) false else c.nonLu || m.quand > avant
            while (conversations.size > 20) conversations.minByOrNull { it.dernier?.quand ?: 0L }?.let { conversations.remove(it) }
        }
    }

    override fun onListenerConnected() {
        relire()
        try { activeNotifications?.forEach { n -> Arrivees.message(this, n)?.let { ranger(it); vus[it.cle] = it.quand } } } catch (t: Throwable) { Log.w("OneUIAuto", "discussions : $t") }
    }
    override fun onNotificationPosted(n: StatusBarNotification?) {
        relire()
        val m = try { n?.let { Arrivees.message(this, it) } } catch (t: Throwable) { Log.w("OneUIAuto", "message : $t"); null } ?: return
        ranger(m)
        if (m.deMoi) return
        // un message déjà annoncé (l'appli met sa notification à jour) ou ancien ne ressort pas
        if (m.quand <= (vus[m.cle] ?: 0L) || System.currentTimeMillis() - m.quand > 60_000) return
        vus[m.cle] = m.quand
        message = m
    }
    private val vus = HashMap<String, Long>()
    override fun onNotificationRemoved(n: StatusBarNotification?) = relire()
    override fun onListenerDisconnected() { nonLus.clear(); guidage = null; appel = null; message = null }

    private fun relire() {
        try {
            val l = activeNotifications ?: return
            val n = l.filter { it.notification.category == Notification.CATEGORY_MESSAGE && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                .groupingBy { it.packageName }.eachCount()
            (nonLus.keys - n.keys).forEach { nonLus.remove(it) }
            nonLus.putAll(n)
            val a = l.mapNotNull { Arrivees.appel(this, it) }
            if (appel?.cle != "essai") appel = a.firstOrNull { it.sonne } ?: a.firstOrNull()
            guidage = l.firstOrNull { it.packageName in setOf(Applis.MAPS, Applis.WAZE) && it.notification.category == Notification.CATEGORY_NAVIGATION }?.notification?.let(::lireGuidage)
        } catch (t: Throwable) { Log.w("OneUIAuto", "notifications : $t") }
    }

    private fun lireGuidage(n: Notification): Guidage? {
        val e = n.extras
        fun s(cle: String) = e.getCharSequence(cle)?.toString()
        val fleche = try { n.getLargeIcon()?.loadDrawable(this)?.toBitmap()?.asImageBitmap() } catch (_: Throwable) { null }
        return Guidage.lire(s(Notification.EXTRA_TITLE), s(Notification.EXTRA_TEXT), s(Notification.EXTRA_SUB_TEXT), fleche)
    }
}

package com.oneui.auto.voiture

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.provider.ContactsContract
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri

/** Un appel (téléphone, WhatsApp…), qui sonne ou en cours. */
class Appel(
    val cle: String, val paquet: String, val nom: String, val photo: ImageBitmap?, val sonne: Boolean,
    /** Début de la conversation, ou null si ça n'a pas encore décroché. */
    val depuis: Long?,
    val repondre: () -> Unit, val raccrocher: () -> Unit,
)

/** Un message qui vient d'arriver. [repondre] est null si l'appli ne permet pas de répondre depuis la notification. */
class Message(
    val cle: String, val paquet: String, val nom: String, val auteur: String?, val texte: String, val photo: ImageBitmap?, val quand: Long,
    val repondre: ((String) -> Boolean)?, val marquerLu: (() -> Unit)?,
    val groupe: Boolean = false, val deMoi: Boolean = false, val lignes: List<Ligne> = emptyList(),
)

/** Lecture des notifications d'appel et de message. Les photos de profil viennent de l'appli elle-même (WhatsApp les joint). */
object Arrivees {
    private val OUI = Regex("répondre|accepter|décrocher|answer|accept", RegexOption.IGNORE_CASE)
    private val NON = Regex("refuser|rejeter|décliner|raccrocher|terminer|decline|reject|hang ?up|end call", RegexOption.IGNORE_CASE)

    fun appel(ctx: Context, s: StatusBarNotification): Appel? {
        val n = s.notification
        if (n.category != Notification.CATEGORY_CALL) return null
        val e = n.extras
        val oui = e.getParcelable(Notification.EXTRA_ANSWER_INTENT, PendingIntent::class.java) ?: n.action(OUI)
        val non = e.getParcelable(Notification.EXTRA_DECLINE_INTENT, PendingIntent::class.java)
            ?: e.getParcelable(Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java) ?: n.action(NON)
        // le Téléphone Samsung annonce tous ses appels « en cours » : c'est son texte (« Appel entrant ») ou l'état du téléphone qui dit s'il sonne
        val tel = estTelephone(ctx, s.packageName)
        val sonne = if (tel && (telephoneSonne(ctx) ?: ENTRANT.containsMatchIn(e.getCharSequence(Notification.EXTRA_TEXT) ?: ""))) true else when (e.getInt(Notification.EXTRA_CALL_TYPE, 0)) {
            Notification.CallStyle.CALL_TYPE_INCOMING, Notification.CallStyle.CALL_TYPE_SCREENING -> true
            Notification.CallStyle.CALL_TYPE_ONGOING -> false
            else -> oui != null
        }
        if (!sonne && non == null) return null   // simple rappel, pas un appel
        val qui = e.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)
        val chrono = (tel || e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) && n.`when` > 0
        val nom = (qui?.name ?: e.getCharSequence(Notification.EXTRA_TITLE) ?: "Inconnu").toString()
        return Appel(
            s.key, s.packageName, nom,
            photo(ctx, qui, n.getLargeIcon()) ?: if (tel) Carnet.photoDe(ctx, nom) else null, sonne, if (!sonne && chrono) n.`when` else null,
            { if (oui != null && !tel) envoyer(ctx, oui) else telecom(ctx) { @Suppress("DEPRECATION", "MissingPermission") acceptRingingCall() } },
            { if (non != null && !tel) envoyer(ctx, non) else telecom(ctx) { @Suppress("DEPRECATION", "MissingPermission") endCall() } },
        )
    }

    private val ENTRANT = Regex("entrant|incoming|eingehend|entrante|in arrivo", RegexOption.IGNORE_CASE)
    private val TELEPHONES = setOf("com.samsung.android.incallui", "com.android.incallui", "com.google.android.dialer", "com.samsung.android.dialer")
    fun estTelephone(ctx: Context, paquet: String) = paquet in TELEPHONES || paquet == try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage } catch (_: Throwable) { null }

    /** Vrai si un appel classique sonne ; null si l'on n'a pas le droit de le savoir. */
    private fun telephoneSonne(ctx: Context): Boolean? =
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) null
        else try { @Suppress("DEPRECATION") (ctx.getSystemService(android.telephony.TelephonyManager::class.java).callState == android.telephony.TelephonyManager.CALL_STATE_RINGING) } catch (_: Throwable) { null }

    fun message(ctx: Context, s: StatusBarNotification): Message? {
        val n = s.notification; val e = n.extras
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val liste = e.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
            ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }
        if (liste.isNullOrEmpty() && n.category != Notification.CATEGORY_MESSAGE) return null
        val dernier = liste?.maxByOrNull { it.timestamp }
        val moi = e.getParcelable(Notification.EXTRA_MESSAGING_PERSON, Person::class.java)
        val qui = dernier?.senderPerson
        // pas d'auteur, ou moi : c'est ma propre réponse, à ranger dans la discussion mais pas à annoncer
        fun commeMoi(p: Person?) = p == null || (moi != null && p.name?.toString() == moi.name?.toString() && p.key == moi.key)
        // Snapchat et TikTok ne remplissent pas l'auteur : si tout semble venir de moi, c'est que rien ne vient de moi
        val toutMoi = liste.orEmpty().all { commeMoi(it.senderPerson) }
        fun estMoi(p: Person?) = !toutMoi && commeMoi(p)
        val deMoi = dernier != null && estMoi(qui)
        val texte = (dernier?.text ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
            .ifEmpty { if (dernier?.dataUri != null) "Photo" else return null }
        val groupe = e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val titre = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE))?.toString()
        val nom = if (groupe) titre ?: "Groupe" else (if (deMoi || toutMoi) titre ?: qui?.name?.toString() else qui?.name?.toString() ?: titre) ?: return null
        val actions = n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions
        val reponse = actions.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val lu = actions.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }
        return Message(
            s.key, s.packageName, nom, if (groupe) qui?.name?.toString() else null, texte, photo(ctx, qui, n.getLargeIcon()), dernier?.timestamp ?: s.postTime,
            reponse?.let { a -> { t -> repondre(ctx, a, t) } }, lu?.actionIntent?.let { i -> { envoyer(ctx, i) } },
            groupe, deMoi,
            if (liste.isNullOrEmpty()) listOf(Ligne(texte, nom, s.postTime))
            else liste.sortedBy { it.timestamp }.mapNotNull { x ->
                val t = x.text?.toString()?.trim().orEmpty().ifEmpty { if (x.dataUri != null) "Photo" else return@mapNotNull null }
                Ligne(t, if (estMoi(x.senderPerson)) null else if (toutMoi) nom else x.senderPerson?.name?.toString() ?: nom, x.timestamp)
            },
        )
    }

    private fun Notification.action(mots: Regex) = actions.orEmpty().firstOrNull { mots.containsMatchIn(it.title ?: "") }?.actionIntent

    private fun repondre(ctx: Context, a: Notification.Action, texte: String): Boolean {
        val r = Bundle(); a.remoteInputs.forEach { r.putCharSequence(it.resultKey, texte) }
        val i = Intent(); RemoteInput.addResultsToIntent(a.remoteInputs, i, r)
        return envoyer(ctx, a.actionIntent, i)
    }

    private fun envoyer(ctx: Context, p: PendingIntent, i: Intent? = null): Boolean = try {
        val o = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 34) o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        p.send(ctx, 0, i, null, null, null, o.toBundle()); true
    } catch (t: Throwable) { Log.w("OneUIAuto", "action de notification : $t"); false }

    private fun telecom(ctx: Context, f: TelecomManager.() -> Unit) {
        try { ctx.getSystemService(TelecomManager::class.java)?.f() } catch (t: Throwable) { Log.w("OneUIAuto", "téléphone : $t") }
    }

    /** Photo jointe à la personne, sinon la grande image de la notification, sinon celle du contact. */
    private fun photo(ctx: Context, p: Person?, grande: Icon?): ImageBitmap? = image(ctx, p?.icon) ?: image(ctx, grande) ?: p?.uri?.let { contact(ctx, it) }

    private fun image(ctx: Context, i: Icon?): ImageBitmap? = try {
        i?.loadDrawable(ctx)?.let { it.toBitmap(it.intrinsicWidth.coerceIn(1, 320), it.intrinsicHeight.coerceIn(1, 320)).asImageBitmap() }
    } catch (_: Throwable) { null }

    private fun contact(ctx: Context, uri: String): ImageBitmap? = try {
        val u = uri.toUri()
        val c = if (u.scheme == "tel") ContactsContract.PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(u.schemeSpecificPart).build() else u
        ctx.contentResolver.query(c, arrayOf(ContactsContract.Contacts.PHOTO_URI), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.let { x -> ctx.contentResolver.openInputStream(x.toUri())?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }
    } catch (_: Throwable) { null }
}

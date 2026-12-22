package com.oneui.auto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import com.oneui.auto.voiture.Appel
import com.oneui.auto.voiture.EcouteurNotifs
import com.oneui.auto.voiture.EssaiVoix
import com.oneui.auto.voiture.Ligne
import com.oneui.auto.voiture.Message

/**
 * Fausses notifications pour essayer l'encoche sans voiture ni vrai appel (version de test seulement) :
 * am broadcast -n com.oneui.auto/.Essais -a message|groupe|repondre|appel|encours|fin
 * Sans l'autorisation d'afficher des notifications (vrai téléphone), mêmes essais mis directement à l'écran :
 * -a faux-message|faux-groupe|faux-appel|faux-fin [--es nom Léa --es texte "…" --es paquet com.whatsapp]
 */
class Essais : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("essais", "Essais", NotificationManager.IMPORTANCE_HIGH))
        fun action(nom: String, modifiable: Boolean = false) = PendingIntent.getBroadcast(c, nom.hashCode(), Intent(c, Essais::class.java).setAction(nom),
            PendingIntent.FLAG_UPDATE_CURRENT or if (modifiable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
        fun base() = Notification.Builder(c, "essais").setSmallIcon(R.drawable.p_telephone)
        val lea = Person.Builder().setName("Léa").setKey("lea").setIcon(Icon.createWithBitmap(portrait(c))).build()
        val maman = Person.Builder().setName("Maman").setKey("maman").setImportant(true).build()
        val moi = Person.Builder().setName("Moi").setKey("moi").build()
        Log.i("OneUIAuto", "essai : ${i.action} ${RemoteInput.getResultsFromIntent(i)?.getCharSequence("texte") ?: ""}")
        if (i.action?.startsWith("faux-") == true) return faux(c, i)
        when (i.action) {
            "message", "groupe" -> nm.notify(1, base().setCategory(Notification.CATEGORY_MESSAGE).setStyle(
                Notification.MessagingStyle(moi).setGroupConversation(i.action == "groupe").setConversationTitle(if (i.action == "groupe") "Famille" else null)
                    .addMessage("Tu peux prendre du pain en rentrant ? Il n'en reste plus du tout.", System.currentTimeMillis(), lea),
            ).addAction(Notification.Action.Builder(null, "Répondre", action("reponse", true)).addRemoteInput(RemoteInput.Builder("texte").build()).build())
                .addAction(Notification.Action.Builder(null, "Lu", action("lu")).setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()).build())
            "appel" -> nm.notify(2, base().setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(action("rien"), true)
                .setStyle(Notification.CallStyle.forIncomingCall(maman, action("fin"), action("encours"))).build())
            "encours" -> nm.notify(2, base().setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(action("rien"), true).setWhen(System.currentTimeMillis())
                .setShowWhen(true).setUsesChronometer(true).setStyle(Notification.CallStyle.forOngoingCall(maman, action("fin"))).build())
            "fin" -> nm.cancel(2)
            "lancer" -> com.oneui.auto.voiture.EcranVoitureService.lancer(i.getStringExtra("composant")!!)
            "sans-appel" -> { EssaiVoix.sansAppel = true; Log.i("OneUIAuto", "essai : appels réels coupés") }
            "meteo" -> EssaiVoix.position = 48.9 to 2.4   // Paris
            "tel-compte" -> FauxTelephone.installer(c)
            "tel-appel" -> FauxTelephone.sonner(c)
            "tel-fin" -> FauxTelephone.retirer(c)
            "fond" -> Thread { com.oneui.auto.voiture.Reglages.charger(c); Log.i("OneUIAuto", "essai, fond : " + com.oneui.auto.voiture.Reglages.choisirFond(c, android.net.Uri.parse("android.resource://${c.packageName}/${R.drawable.demo_clair}")) + " voiles ${com.oneui.auto.voiture.Reglages.voileHaut} ${com.oneui.auto.voiture.Reglages.voileBas}") }.start()
            "fond-origine" -> com.oneui.auto.voiture.Reglages.fondOrigine()
            "theme" -> com.oneui.auto.voiture.Reglages.choisirTheme(com.oneui.auto.voiture.Reglages.Theme.valueOf(i.getStringExtra("texte") ?: "Auto"))
            "encoche" -> com.oneui.auto.voiture.Reglages.choisirEncoche(i.getStringExtra("texte").orEmpty().split(',').filter { it.isNotEmpty() })
            "lire" -> com.oneui.auto.voiture.Reglages.choisirLecture(i.getStringExtra("texte") == "oui")
            "dire" -> EssaiVoix.phrase = i.getStringExtra("texte")
            "repondre" -> Log.i("OneUIAuto", "envoi : ${com.oneui.auto.voiture.EcouteurNotifs.message?.repondre?.invoke("Oui, j'en prends en passant.")}")
            "reponse", "lu" -> nm.cancel(1)
        }
    }

    private fun faux(c: Context, i: Intent) {
        val nom = i.getStringExtra("nom") ?: if (i.action == "faux-appel") "Maman" else "Léa"; val t = System.currentTimeMillis()
        val paquet = i.getStringExtra("paquet") ?: "com.whatsapp"
        val photo = if (i.getBooleanExtra("photo", true)) portrait(c).asImageBitmap() else null
        when (i.action) {
            "faux-message", "faux-groupe" -> {
                val g = i.action == "faux-groupe"; val texte = i.getStringExtra("texte") ?: "Tu peux prendre du pain en rentrant ? Il n'en reste plus du tout."
                val m = Message("essai $nom", paquet, if (g) "Famille" else nom, if (g) nom else null, texte, photo, t, { x -> Log.i("OneUIAuto", "essai, réponse à $nom : $x"); true }, { Log.i("OneUIAuto", "essai, lu") },
                    groupe = g, lignes = listOf(Ligne(texte, nom, t)))
                EcouteurNotifs.ranger(m); EcouteurNotifs.message = m
            }
            "faux-appel" -> {
                fun finir() { Log.i("OneUIAuto", "essai, raccroché"); EcouteurNotifs.appel = null }
                EcouteurNotifs.appel = Appel("essai", paquet, nom, photo, true, null, {
                    Log.i("OneUIAuto", "essai, décroché")
                    EcouteurNotifs.appel = Appel("essai", paquet, nom, photo, false, System.currentTimeMillis(), {}, ::finir)
                }, ::finir)
            }
            "faux-fin" -> { EcouteurNotifs.appel = null; EcouteurNotifs.message = null; EcouteurNotifs.conversations.removeAll { it.cle.startsWith("essai ") } }
        }
    }

    /** Une image carrée, à la place d'une photo de profil. */
    private fun portrait(c: Context): Bitmap {
        val f = BitmapFactory.decodeResource(c.resources, R.drawable.fond, BitmapFactory.Options().apply { inScaled = false; inSampleSize = 4 })
        return Bitmap.createBitmap(f, f.width / 2, f.height / 3, 160, 160)
    }
}

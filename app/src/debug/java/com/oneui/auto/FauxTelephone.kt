package com.oneui.auto

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log

/**
 * Une « carte SIM » imaginaire (version de test seulement) : elle fait sonner le vrai Téléphone Samsung sans réseau ni correspondant.
 * am broadcast … -a tel-compte, puis cmd telecom set-phone-account-enabled com.oneui.auto/com.oneui.auto.FauxTelephone essai 0, puis -a tel-appel ; à la fin -a tel-fin.
 * Le numéro 01 99 00 12 34 fait partie de ceux réservés aux films : il n'appartient à personne.
 */
class FauxTelephone : ConnectionService() {
    companion object {
        const val NUMERO = "0199001234"
        private fun compte(c: Context) = PhoneAccountHandle(ComponentName(c, FauxTelephone::class.java), "essai")
        fun installer(c: Context) = c.getSystemService(TelecomManager::class.java).registerPhoneAccount(
            PhoneAccount.builder(compte(c), "Essai One UI Auto").setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER).addSupportedUriScheme("tel").build())
        fun sonner(c: Context) = c.getSystemService(TelecomManager::class.java).addNewIncomingCall(compte(c), Bundle().apply { putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("tel", NUMERO, null)) })
        fun retirer(c: Context) { courant?.finir(); c.getSystemService(TelecomManager::class.java).unregisterPhoneAccount(compte(c)) }
        private var courant: Appel? = null
    }

    class Appel : Connection() {
        override fun onAnswer() { Log.i("OneUIAuto", "faux téléphone : décroché"); setActive() }
        override fun onReject() { Log.i("OneUIAuto", "faux téléphone : refusé"); finir(DisconnectCause.REJECTED) }
        override fun onDisconnect() { Log.i("OneUIAuto", "faux téléphone : raccroché"); finir() }
        fun finir(cause: Int = DisconnectCause.LOCAL) { setDisconnected(DisconnectCause(cause)); destroy(); courant = null }
    }

    override fun onCreateIncomingConnection(p: PhoneAccountHandle?, r: ConnectionRequest?) = Appel().apply {
        setAddress(r?.address ?: Uri.fromParts("tel", NUMERO, null), TelecomManager.PRESENTATION_ALLOWED)
        setCallerDisplayName("Appel d'essai", TelecomManager.PRESENTATION_ALLOWED); setInitializing(); setRinging(); courant = this
    }
}

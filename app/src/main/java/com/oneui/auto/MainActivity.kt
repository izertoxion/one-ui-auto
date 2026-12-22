package com.oneui.auto

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.oneui.auto.telephone.Telephone
import com.oneui.auto.voiture.EcouteurNotifs
import com.oneui.auto.voiture.Reglages

/** L'appli du téléphone : aperçu en direct de la voiture, autorisations à donner une fois, et réglages. Ses pages sont dans [com.oneui.auto.telephone]. */
class MainActivity : ComponentActivity() {
    /** Change à chaque retour dans l'appli : les autorisations ont pu être données entre-temps. */
    var maj by mutableIntStateOf(0)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        Reglages.charger(this)
        setContent { Telephone(this) }
    }

    override fun onResume() { super.onResume(); maj++ }

    // ---- autorisations
    val appels = arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS)
    val micro = arrayOf(Manifest.permission.RECORD_AUDIO)
    fun acces(p: Array<String>) = p.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    fun accesNotifications(): Boolean = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(ComponentName(this, EcouteurNotifs::class.java).flattenToString())

    fun toutAutorise() = accesNotifications() && acces(appels) && acces(micro)

    fun demanderNotifications() = startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    fun demanderAppels() = requestPermissions(appels + Manifest.permission.READ_PHONE_STATE, 1)
    fun demanderMicro() = requestPermissions(micro, 2)
    fun demanderPosition() = requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 3)
}

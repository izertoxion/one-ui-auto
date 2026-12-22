package com.oneui.auto.voiture

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Lire un message à voix haute, et dicter la réponse. À utiliser depuis le fil principal. */
class Voix(private val ctx: Context) {
    var parle by mutableStateOf(false)
        private set
    var dit by mutableStateOf("")
        private set
    var fini by mutableStateOf(false)
        private set
    var erreur by mutableStateOf<String?>(null)
        private set

    private val son = ctx.getSystemService(AudioManager::class.java)
    private val attributs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributs).build()
    private var tts: TextToSpeech? = null
    private var micro: SpeechRecognizer? = null

    fun lire(texte: String) {
        parle = true
        tts?.let { return dire(it, texte) }
        tts = TextToSpeech(ctx) { r ->
            val m = tts
            if (r != TextToSpeech.SUCCESS || m == null) { parle = false; return@TextToSpeech }
            m.language = Locale.FRANCE
            m.setAudioAttributes(attributs)
            m.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) = finLecture()
                @Deprecated("Deprecated in Java") override fun onError(id: String?) = finLecture()
            })
            dire(m, texte)
        }
    }

    /** Pour les essais : une phrase comme si elle venait d'être dite. */
    internal fun simuler(t: String) { arreter(); dit = t; fini = true }

    private fun dire(t: TextToSpeech, texte: String) { son.requestAudioFocus(focus); t.speak(texte, TextToSpeech.QUEUE_FLUSH, null, "message") }
    private fun finLecture() { parle = false; son.abandonAudioFocusRequest(focus) }
    fun taire() { if (parle) { tts?.stop(); finLecture() } }

    /** Un texte déjà connu, à relire avant l'envoi. */
    fun proposer(t: String) { arreter(); taire(); erreur = null; dit = t; fini = true }

    fun ecouter() {
        taire(); dit = ""; fini = false; erreur = null
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { erreur = "Dictée indisponible"; return }
        val n = ++tour
        // le micro de la voiture d'abord (il est devant le conducteur) ; sans lui, celui du téléphone
        Thread {
            val source = EcranVoitureService.micro()
            fil.post { if (n == tour) commencer(source) else { source?.close(); EcranVoitureService.finMicro() } }
        }.start()
    }

    private val fil = android.os.Handler(android.os.Looper.getMainLooper())
    private var tour = 0
    /** Plus rien de nouveau depuis un moment : on a fini de parler (le micro de la voiture, lui, ne s'arrête pas tout seul). */
    private val silence = Runnable { if (micro != null && !fini && dit.isNotEmpty()) { try { micro?.stopListening() } catch (_: Throwable) {}; fil.postDelayed({ if (micro != null && !fini && dit.isNotEmpty()) tropLong() }, 900) } }
    private var source: android.os.ParcelFileDescriptor? = null

    private fun commencer(s: android.os.ParcelFileDescriptor?) {
        micro?.destroy(); source = s
        Log.i("OneUIAuto", if (s != null) "dictée : micro de la voiture" else "dictée : micro du téléphone")
        micro = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(Ecoute())
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (s != null) i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, s).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
            startListening(i)
        }
    }

    private inner class Ecoute : RecognitionListener {
        private fun noter(b: Bundle?) {
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.let { if (it.isNotEmpty()) { if (it != dit) { fil.removeCallbacks(silence); fil.postDelayed(silence, 1700) }; dit = it } }
        }
        override fun onPartialResults(b: Bundle?) = noter(b)
        override fun onResults(b: Bundle?) { noter(b); if (dit.isEmpty()) erreur = "Je n'ai rien entendu" else fini = true }
        override fun onError(code: Int) {
            Log.i("OneUIAuto", "dictée : erreur $code")
            if (dit.isNotEmpty()) { fini = true; return }
            erreur = when (code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Micro non autorisé"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Pas de réseau"
                else -> "Je n'ai rien entendu"
            }
        }
        override fun onReadyForSpeech(b: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, b: Bundle?) {}
    }

    /** Aucune réponse du service de dictée : on rend la main au lieu d'attendre sans fin. */
    fun tropLong() { if (!fini && erreur == null) { arreter(); if (dit.isEmpty()) erreur = "Je n'ai rien entendu" else fini = true } }
    fun arreter() {
        tour++; fil.removeCallbacks(silence)
        micro?.destroy(); micro = null
        if (source != null) { try { source?.close() } catch (_: Throwable) {}; source = null; EcranVoitureService.finMicro() }
    }
    fun fermer() { arreter(); taire(); tts?.shutdown(); tts = null }
}

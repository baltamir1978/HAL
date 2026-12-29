package es.altamirano.hal.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Oír: el reconocedor de voz del sistema, el que funciona en el propio móvil si lo hay (sin mandar
 * el audio a ningún sitio). Sale de `SystemSpeech` de JarvisDroid. En GrapheneOS sin Google no hay
 * ninguno: ahí tocará Whisper, como en Jarvis.
 */
object Ears {
    fun available(context: Context): Boolean =
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context) || SpeechRecognizer.isRecognitionAvailable(context)

    private fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

    /**
     * Escucha y devuelve lo dicho (null si nada). En el hilo principal, como exige Android. [stop] se
     * mira cada poco: cuando da true se le dice que deje de escuchar y resuelva.
     */
    suspend fun listen(context: Context, stop: () -> Boolean, onLevel: (Float) -> Unit): String? = coroutineScope {
        val recognizer = if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        val watch = launch { while (true) { delay(100); if (stop()) { recognizer.stopListening(); break } } }
        try {
            suspendCancellableCoroutine { cont ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        if (cont.isActive) cont.resume(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                    }
                    override fun onError(error: Int) { if (cont.isActive) cont.resume(null) }
                    // De -2 a 10 dB, más o menos: se lleva a 0..1 para el halo del botón.
                    override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                recognizer.startListening(intent())
            }
        } finally {
            watch.cancel()
            onLevel(0f)
            recognizer.destroy()
        }
    }
}

/** Hablar: el sintetizador del sistema, en español. Si el móvil no tiene ninguno, [say] no hace nada. */
class Mouth(context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private var done: CompletableDeferred<Unit>? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { done?.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { done?.complete(Unit) }
            override fun onError(utteranceId: String?, errorCode: Int) { done?.complete(Unit) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { done?.complete(Unit) }
        })
    }

    /** Dice [text] y espera a que acabe (o a que lo corten con [hush]). */
    suspend fun say(text: String) {
        if (text.isBlank() || !ready.await()) return
        tts.language = Locale.forLanguageTag("es-ES")
        val wait = CompletableDeferred<Unit>().also { done = it }
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hal") != TextToSpeech.SUCCESS) return
        wait.await()
    }

    fun hush() {
        tts.stop()
        done?.complete(Unit)
    }

    fun close() = tts.shutdown()
}

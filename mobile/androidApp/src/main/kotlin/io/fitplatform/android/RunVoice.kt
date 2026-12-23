package io.fitplatform.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.fitplatform.shared.record.RunVoice
import java.util.Locale

/** The phone's own speech, on the way music and directions go: headphones too. Music goes quiet while it speaks. */
class AndroidRunVoice(private val context: Context) : RunVoice {
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    private var speech: TextToSpeech? = null
    private var ready = false

    /** Said once the speech is up, which takes a moment the first time. */
    private var first: Triple<String, Boolean, String>? = null

    override fun say(text: String, hype: Boolean, language: String) {
        val tts = speech ?: TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) first?.let { (t, h, l) -> say(t, h, l) } else speech = null
            first = null
        }.also { speech = it }
        if (!ready) {
            first = Triple(text, hype, language)
            return
        }
        tts.setAudioAttributes(attributes)
        tts.language = listOf(language, NEAR).map(Locale::forLanguageTag).firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE } ?: Locale.US
        if (hype && language == "en-US") tts.voices?.filter { !it.isNetworkConnectionRequired }?.let { here -> DEEP.firstNotNullOfOrNull { name -> here.firstOrNull { it.name == name } } }?.let { tts.voice = it }
        tts.setPitch(if (hype) 0.6f else 1f)
        tts.setSpeechRate(if (hype) 1.1f else 1f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = rest()

            @Deprecated("The older call")
            override fun onError(id: String?) = rest()
        })
        audio.requestAudioFocus(focus)
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "cue")
    }

    override fun buzz(times: Int) {
        // Long enough to feel through a pocket.
        val pattern = longArrayOf(0) + LongArray(times * 2 - 1) { if (it % 2 == 0) 350 else 200 }
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)?.vibrate(
            VibrationEffect.createWaveform(pattern, -1), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
        )
    }

    override fun quiet() {
        first = null
        speech?.shutdown()
        speech = null
        ready = false
        rest()
    }

    private fun rest() {
        if (speech?.isSpeaking != true) audio.abandonAudioFocusRequest(focus)
    }

    private companion object {
        /** A phone without an Albanian voice: an Italian one reads it closest to how it is written. */
        const val NEAR = "it-IT"

        /** Google's men's voices, deepest first; without one, the phone's usual voice goes deeper. */
        val DEEP = listOf("en-us-x-iom-local", "en-us-x-iol-local", "en-us-x-tpd-local")
    }
}

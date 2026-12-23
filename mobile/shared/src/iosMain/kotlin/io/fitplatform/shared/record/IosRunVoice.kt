package io.fitplatform.shared.record

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDuckOthers
import platform.AVFAudio.AVAudioSessionCategoryOptionInterruptSpokenAudioAndMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionModeVoicePrompt
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesisVoiceGender
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.setActive
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate
import platform.darwin.NSObject

/** The iPhone's own voices. Music goes quiet while one speaks. */
@OptIn(ExperimentalForeignApi::class)
class IosRunVoice : RunVoice {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var buzzing: Job? = null
    private val session get() = AVAudioSession.sharedInstance()
    private val delegate = Delegate { if (!synth.speaking) rest() }
    private val synth: AVSpeechSynthesizer by lazy { AVSpeechSynthesizer().also { it.delegate = delegate } }
    private val deep by lazy {
        AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>()
            .firstOrNull { it.language == "en-US" && it.gender == AVSpeechSynthesisVoiceGender.AVSpeechSynthesisVoiceGenderMale } ?: AVSpeechSynthesisVoice.voiceWithLanguage("en-US")
    }

    override fun say(text: String, hype: Boolean, language: String) {
        session.setCategory(
            AVAudioSessionCategoryPlayback, AVAudioSessionModeVoicePrompt,
            AVAudioSessionCategoryOptionDuckOthers or AVAudioSessionCategoryOptionInterruptSpokenAudioAndMixWithOthers, null,
        )
        session.setActive(true, null)
        synth.speakUtterance(
            AVSpeechUtterance(string = text).apply {
                voice = if (hype && language == "en-US") deep else AVSpeechSynthesisVoice.voiceWithLanguage(language) ?: AVSpeechSynthesisVoice.voiceWithLanguage(NEAR)
                volume = 1f
                if (hype) {
                    pitchMultiplier = 0.6f
                    rate = AVSpeechUtteranceDefaultSpeechRate * 1.08f
                }
            },
        )
    }

    override fun buzz(times: Int) {
        buzzing?.cancel()
        buzzing = scope.launch {
            repeat(times) {
                AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
                delay(BUZZ_MS)
            }
        }
    }

    override fun quiet() {
        buzzing?.cancel()
        if (synth.speaking) synth.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        rest()
    }

    private fun rest() {
        session.setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
    }

    private class Delegate(private val onDone: () -> Unit) : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) = onDone()
    }

    private companion object {
        const val BUZZ_MS = 600L

        /** iPhones have no Albanian voice: an Italian one reads it closest to how it is written. */
        const val NEAR = "it-IT"
    }
}

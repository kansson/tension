package expo.modules.trainer

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Says short things aloud, such as a rep's count, with the phone's own text to speech: in Swedish
 * when that is the device's language and in English otherwise, as the app's own text. It speaks on
 * the media stream without taking audio focus, as the rep sound does, so music keeps its volume.
 */
internal class Speaker(context: Context) {
  private var ready = false
  private var pending: String? = null
  private val speech: TextToSpeech = TextToSpeech(context, ::onInit)

  private fun onInit(status: Int) {
    if (status != TextToSpeech.SUCCESS) return
    speech.language = if (Locale.getDefault().language == "sv") Locale.forLanguageTag("sv-SE") else Locale.US
    speech.setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    )
    ready = true
    pending?.let(::say)
  }

  /** Says [text], cutting off whatever it was still saying. */
  fun say(text: String) {
    if (text.isEmpty()) return
    // Speech takes a moment to start; what was asked for meanwhile is said once it has.
    if (!ready) {
      pending = text
      return
    }
    pending = null
    speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE)
  }

  fun release() {
    speech.stop()
    speech.shutdown()
  }

  private companion object {
    const val UTTERANCE = "speaker"
  }
}

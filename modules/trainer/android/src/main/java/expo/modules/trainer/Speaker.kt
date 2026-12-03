package expo.modules.trainer

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Says short things aloud, such as a rep's count, with the phone's own text to speech: in Swedish
 * when that is the device's language and in English otherwise, as the app's own text. It speaks on
 * the media volume, in the rep sound's [Loudness] session when [sessionId] is not 0; [onDone] is
 * told once the latest thing said has ended, on a thread of its own.
 */
internal class Speaker(context: Context, private val sessionId: Int, private val onDone: () -> Unit) {
  private var ready = false
  private var pending: Pair<String, Float>? = null
  private var said = 0

  @Volatile private var latest: String? = null
  private val speech: TextToSpeech = TextToSpeech(context, ::onInit)

  private fun onInit(status: Int) {
    if (status != TextToSpeech.SUCCESS) return
    speech.language = if (Locale.getDefault().language == "sv") Locale.forLanguageTag("sv-SE") else Locale.US
    speech.setAudioAttributes(repAudioAttributes(AudioAttributes.CONTENT_TYPE_SPEECH))
    speech.setOnUtteranceProgressListener(
      object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}

        override fun onDone(utteranceId: String?) = ended(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = ended(utteranceId)

        override fun onError(utteranceId: String?, errorCode: Int) = ended(utteranceId)

        // A count cut off by the next one is not the latest, so it does not end anything.
        override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
      }
    )
    ready = true
    pending?.let { (text, volume) -> say(text, volume) }
  }

  private fun ended(utteranceId: String?) {
    if (utteranceId != null && utteranceId == latest) onDone()
  }

  /**
   * Says [text] at [volume], a share of the media volume from 0 to 1, cutting off whatever it was
   * still saying.
   */
  fun say(text: String, volume: Float) {
    if (text.isEmpty()) return
    // Speech takes a moment to start; what was asked for meanwhile is said once it has.
    if (!ready) {
      pending = text to volume
      return
    }
    pending = null
    val id = "speaker-${++said}"
    latest = id
    val params = Bundle().apply {
      putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
      if (sessionId > 0) putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, sessionId)
    }
    speech.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
  }

  fun release() {
    latest = null
    speech.stop()
    speech.shutdown()
  }
}

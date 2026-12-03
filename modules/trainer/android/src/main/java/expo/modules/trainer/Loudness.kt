package expo.modules.trainer

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.util.Log

/**
 * The audio session the rep sound plays in, the chime and the spoken count alike, with a loudness
 * enhancer on it: it lifts them above the media volume when asked, limiting their peaks so they do
 * not clip.
 */
internal class Loudness(context: Context) {
  /** 0 when Android gave no session; the sound then plays in its own, without the lift. */
  val sessionId: Int =
    context.getSystemService(AudioManager::class.java)?.generateAudioSessionId()?.takeIf { it > 0 } ?: 0

  private var enhancer: LoudnessEnhancer? =
    if (sessionId == 0) {
      null
    } else {
      try {
        LoudnessEnhancer(sessionId)
      } catch (error: Exception) {
        // Without it the sound still plays, at the media volume.
        Log.w("Trainer", "Could not make the rep sound louder", error)
        null
      }
    }

  /** Lifts the rep sound by [millibels] above its volume; 0 leaves it as it is. */
  fun boost(millibels: Int) {
    val enhancer = enhancer ?: return
    try {
      enhancer.setTargetGain(millibels)
      enhancer.enabled = millibels > 0
    } catch (error: Exception) {
      Log.w("Trainer", "Could not make the rep sound louder", error)
      release()
    }
  }

  fun release() {
    enhancer?.release()
    enhancer = null
  }
}

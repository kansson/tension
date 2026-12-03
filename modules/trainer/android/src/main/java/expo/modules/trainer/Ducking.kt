package expo.modules.trainer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/** How the rep sound plays: on the media volume, as a navigation app's spoken directions do. */
internal fun repAudioAttributes(content: Int): AudioAttributes =
  AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    .setContentType(content)
    .build()

/**
 * Lowers other apps' audio, such as music, while the rep sound plays, so the chime and the count
 * are heard over it; the music keeps playing and comes back up once let go.
 */
internal class Ducking(context: Context) {
  private val audio = context.getSystemService(AudioManager::class.java)
  private val request =
    AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
      .setAudioAttributes(repAudioAttributes(AudioAttributes.CONTENT_TYPE_SPEECH))
      // A call or another app taking the audio leaves nothing to undo: the rep sound is short.
      .setOnAudioFocusChangeListener {}
      .build()
  private var held = false

  fun hold() {
    if (held) return
    held = audio?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
  }

  fun release() {
    if (!held) return
    audio?.abandonAudioFocusRequest(request)
    held = false
  }
}

package expo.modules.trainer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The short chime played for each rep, synthesised once and replayed from memory so it lands with
 * the rep. It plays on the media stream without taking audio focus, so music keeps playing under it.
 */
internal class RepSound {
  private var track: AudioTrack? = null

  fun play() {
    try {
      val track = track ?: create().also { track = it }
      track.stop()
      track.reloadStaticData()
      track.play()
    } catch (error: Exception) {
      // A sound that cannot play must not get in the way of the set.
      Log.w("Trainer", "Could not play the rep sound", error)
      release()
    }
  }

  fun release() {
    track?.release()
    track = null
  }

  private fun create(): AudioTrack {
    val samples = chime()
    val bytes = samples.size * 2
    return AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setSampleRate(SAMPLE_RATE)
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build()
      )
      .setTransferMode(AudioTrack.MODE_STATIC)
      .setBufferSizeInBytes(bytes)
      .build()
      .also { it.write(samples, 0, samples.size) }
  }

  /** A soft bell: a fundamental and a quieter fifth above it, struck quickly and left to ring out. */
  private fun chime(): ShortArray {
    val count = (SAMPLE_RATE * DURATION_S).toInt()
    val attack = SAMPLE_RATE * 0.004
    return ShortArray(count) { i ->
      val t = i.toDouble() / SAMPLE_RATE
      val envelope = minOf(1.0, i / attack) * exp(-t / 0.07)
      val tone = sin(2 * PI * PITCH_HZ * t) + 0.35 * sin(2 * PI * PITCH_HZ * 1.5 * t) + 0.12 * sin(2 * PI * PITCH_HZ * 3 * t)
      (tone / 1.47 * envelope * VOLUME * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private companion object {
    const val SAMPLE_RATE = 44_100
    const val DURATION_S = 0.35

    /** E6: high enough to cut through music and the trainer's motor, low enough not to grate. */
    const val PITCH_HZ = 1318.5
    const val VOLUME = 0.6
  }
}

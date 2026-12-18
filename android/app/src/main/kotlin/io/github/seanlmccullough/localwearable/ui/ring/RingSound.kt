package io.github.seanlmccullough.localwearable.ui.ring

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal const val SAMPLE_RATE = 22_050

/** The sound of [RingSpin] on a table: a metallic hum that pulses once per turn. Made from scratch. */
internal fun ringSpinSound(): ShortArray {
    val spin = RingSpin()
    val noise = Random(1)
    var turn = 0.0
    var hiss = 0.0
    val samples = ShortArray((RingSpin.DURATION * SAMPLE_RATE).toInt())
    for (i in samples.indices) {
        if (i % STEP == 0) spin.advance(STEP / SAMPLE_RATE.toFloat())
        turn += spin.turnsPerSecond / SAMPLE_RATE
        val seconds = i / SAMPLE_RATE.toDouble()
        val pulse = (0.5 + 0.5 * cos(2 * PI * turn)).pow(3)
        hiss += 0.35 * (noise.nextDouble(-1.0, 1.0) - hiss)
        val ring = PARTIALS.sumOf { (hertz, level) -> level * sin(2 * PI * hertz * seconds) }
        // Louder as it speeds up, then cut off the moment it lies flat.
        val loudness = (spin.turnsPerSecond / 9.0).coerceAtMost(1.0).pow(0.6)
        val ending = 1 - exp(-(RingSpin.DURATION - seconds) * 30)
        samples[i] = ((0.75 * ring + 0.6 * hiss) * (0.15 + 0.85 * pulse) * loudness * ending * 0.35 * Short.MAX_VALUE).toInt().toShort()
    }
    return samples
}

private const val STEP = 64
private val PARTIALS = listOf(1_480.0 to 0.45, 2_630.0 to 0.3, 4_170.0 to 0.15)

private val spinSound by lazy { ringSpinSound() }

/**
 * Plays until cancelled, which includes the ring being stopped or the screen going away.
 *
 * @param elapsed seconds since the ring started, to join in at the right place
 */
internal suspend fun playRingSpin(
    context: Context,
    elapsed: () -> Float,
) {
    val track = withContext(Dispatchers.Default) { ringSpinTrack(context) } ?: return
    try {
        track.setPlaybackHeadPosition((elapsed() * SAMPLE_RATE).toInt().coerceAtMost(spinSound.size - 1))
        track.play()
        awaitCancellation()
    } finally {
        track.release()
    }
}

/** Null when the phone is on silent or vibrate, or can't play it. */
private fun ringSpinTrack(context: Context): AudioTrack? {
    if (context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return null
    val samples = spinSound
    val track =
        AudioTrack
            .Builder()
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            ).setAudioFormat(
                AudioFormat
                    .Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            ).setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
            .build()
    if (track.write(samples, 0, samples.size) != samples.size) {
        track.release()
        return null
    }
    return track
}

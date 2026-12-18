package io.github.seanlmccullough.localwearable.ui.ring

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

internal const val SAMPLE_RATE = 32_000

/** Rough spots around the rim. Each makes a tick as the ring rolls over it. */
private const val ROUGH_SPOTS = 36

/** How long the last ring of the metal takes to die away. */
private const val TAIL_SECONDS = 0.9

/** A way the ring or the table can vibrate after a knock. Two multiplications per sample. */
private class Resonance(
    hertz: Double,
    decaySeconds: Double,
    private val level: Double,
) {
    private val fade = exp(-1 / (decaySeconds * SAMPLE_RATE))
    private val a = 2 * fade * cos(2 * PI * hertz / SAMPLE_RATE)
    private val b = -fade * fade
    private val gain = sin(2 * PI * hertz / SAMPLE_RATE)
    private var previous = 0.0
    private var beforeThat = 0.0

    fun next(knock: Double): Double {
        val value = a * previous + b * beforeThat + gain * knock
        beforeThat = previous
        previous = value
        return value * level
    }
}

/**
 * The sound of [RingSpin], worked out from how it moves: every time the point of contact passes a
 * rough spot, it knocks the ring and the table, and they ring. Slow at first, so you hear single
 * clinks, then a rattle, then a buzz whose pitch climbs with the ring's own speed.
 */
internal fun ringSpinSound(): ShortArray {
    val random = Random(7)
    // Every turn repeats the same spots, which is what gives the rattle its rhythm and pitch.
    // Two are much bigger, as on a coin that is never quite true.
    val spots = DoubleArray(ROUGH_SPOTS) { 0.12 + 0.22 * random.nextDouble() }
    spots[0] = 1.0
    spots[ROUGH_SPOTS * 5 / 9] = 0.6

    // A free ring's bending notes are in the ratio 1 : 2.83 : 5.42, which is why metal clinks
    // instead of humming. Lower and longer than a small ring's, because this one is heavy.
    val metal = listOf(Resonance(1_750.0, 0.16, 0.55), Resonance(4_950.0, 0.09, 0.34), Resonance(9_490.0, 0.045, 0.16))
    val table = listOf(Resonance(170.0, 0.035, 0.7), Resonance(410.0, 0.022, 0.4))

    // So heavily damped that it has no note of its own. It carries the pitch of the knocks
    // themselves, which is the part that climbs into the final zip.
    val scrape = listOf(Resonance(900.0, 0.0009, 2.2), Resonance(2_600.0, 0.0006, 2.0))
    val everything = metal + table + scrape

    val spinSamples = (RingSpin.DURATION * SAMPLE_RATE).toInt()
    val sound = DoubleArray(spinSamples + (TAIL_SECONDS * SAMPLE_RATE).toInt())
    var spot = 0L
    for (i in sound.indices) {
        var knock = 0.0
        if (i < spinSamples) {
            val moment = RingSpin.at(i / SAMPLE_RATE.toDouble())
            val reached = floor(moment.turns * ROUGH_SPOTS).toLong()
            // Speed of the contact point along the table, as a share of the rim's.
            val rolling = sqrt(1 - moment.sineOfLean * moment.sineOfLean)
            val strength = (0.10 + 0.90 * rolling) * sqrt(moment.turnsPerSecond)
            while (spot < reached) {
                spot++
                knock += spots[(spot % ROUGH_SPOTS).toInt()] * strength
            }
        } else if (i == spinSamples) {
            knock = 6.0 // The last gap closes and the whole rim meets the table.
        }
        sound[i] = everything.sumOf { it.next(knock) }
    }
    val loudest = sound.maxOf { abs(it) }
    // Gentle compression, so the first clinks can be heard without the ending being too loud.
    return ShortArray(sound.size) { (tanh(6 * sound[it] / loudest) * 0.8 * Short.MAX_VALUE).toInt().toShort() }
}

internal val spinSound by lazy { ringSpinSound() }

/**
 * Ready to play, or null when the phone is on silent or vibrate, or can't play it.
 *
 * Leaves out the first [skip] samples instead of seeking past them, because phones disagree on
 * whether the playing position they report then counts from the start or from where it was moved to.
 */
internal fun ringSpinTrack(
    context: Context,
    samples: ShortArray,
    skip: Int,
): AudioTrack? {
    val count = samples.size - skip
    if (count <= 0) return null
    if (context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return null
    val track =
        try {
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
                .setBufferSizeInBytes(count * Short.SIZE_BYTES)
                .build()
        } catch (_: UnsupportedOperationException) {
            return null
        }
    if (track.write(samples, skip, count) != count) {
        track.release()
        return null
    }
    return track
}

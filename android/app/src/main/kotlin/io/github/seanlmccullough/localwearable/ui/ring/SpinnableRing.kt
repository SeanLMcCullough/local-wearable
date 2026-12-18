package io.github.seanlmccullough.localwearable.ui.ring

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioTimestamp
import android.media.AudioTrack
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.round
import kotlin.time.Duration.Companion.seconds

/** A standing ring with a secret: tap it to set it spinning, and again to stand it back up. */
@Composable
fun SpinnableRing(
    finish: RingFinish,
    ringSize: RingSize,
    boxSize: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isSpinning by remember { mutableStateOf(false) }
    var orientation by remember { mutableStateOf(RingOrientation.STANDING) }
    LaunchedEffect(isSpinning) {
        if (isSpinning) {
            spin(context) { orientation = it }
        } else {
            standUp(from = orientation) { orientation = it }
        }
    }
    RingIllustration(
        finish,
        ringSize,
        { orientation },
        boxSize,
        // Not announced to screen readers, because the picture is only decoration.
        modifier.pointerInput(Unit) {
            detectTapGestures { isSpinning = !isSpinning && ValueAnimator.areAnimatorsEnabled() }
        },
    )
}

/** Runs until the ring lies flat and silent, or until cancelled by a tap or by leaving the screen. */
private suspend fun spin(
    context: Context,
    onChange: (RingOrientation) -> Unit,
) = coroutineScope {
    var track: AudioTrack? = null
    var joinedAt = 0.0
    var elapsed = 0.0
    try {
        // Making the sound takes a moment. The ring starts silently anyway, so it joins in on time.
        launch {
            val sound = withContext(Dispatchers.Default) { spinSound }
            joinedAt = elapsed
            track = ringSpinTrack(context, sound, skip = (elapsed * SAMPLE_RATE).toInt())?.also { it.play() }
        }
        var last = withFrameNanos { it }
        while (elapsed < RingSpin.DURATION) {
            withFrameNanos { now ->
                elapsed += (now - last) / NANOS
                last = now
                // What is being heard decides where the ring is. Corrected gradually, so it never jumps.
                track?.secondsHeard(now)?.let { heard -> elapsed += (joinedAt + heard - elapsed).coerceIn(-0.25, 0.25) * 0.15 }
                onChange(RingSpin.orientationAt(elapsed))
            }
        }
        if (track != null) delay(1.seconds) // Let the metal ring out.
    } finally {
        track?.release()
    }
}

/** How much has left the speaker so far, or null until Android knows. */
private fun AudioTrack.secondsHeard(nowNanos: Long): Double? {
    val timestamp = AudioTimestamp()
    if (playState != AudioTrack.PLAYSTATE_PLAYING || !getTimestamp(timestamp) || timestamp.framePosition <= 0) return null
    return timestamp.framePosition / SAMPLE_RATE.toDouble() + (nowNanos - timestamp.nanoTime) / NANOS
}

private const val NANOS = 1_000_000_000.0

private suspend fun standUp(
    from: RingOrientation,
    onChange: (RingOrientation) -> Unit,
) {
    val to = RingOrientation.STANDING
    if (from == to) return

    /** The same angle as [target], by the shortest way round. */
    fun nearest(
        target: Float,
        current: Float,
    ) = target + RingGeometry.FULL_TURN * round((current - target) / RingGeometry.FULL_TURN)
    val heading = nearest(to.heading, from.heading)
    val roll = nearest(to.roll, from.roll)
    animate(0f, 1f, animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)) { part, _ ->
        fun between(
            start: Float,
            end: Float,
        ) = start + (end - start) * part
        onChange(
            RingOrientation(
                between(from.viewedFrom, to.viewedFrom),
                between(from.lean, to.lean),
                between(from.heading, heading),
                between(from.roll, roll),
            ),
        )
    }
    onChange(to)
}

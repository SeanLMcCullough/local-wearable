package io.github.seanlmccullough.localwearable.ui.ring

import android.animation.ValueAnimator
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.round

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
        if (!isSpinning) {
            standUp(from = orientation) { orientation = it }
            return@LaunchedEffect
        }
        val spin = RingSpin()
        coroutineScope {
            // Making the sound takes a moment, so it joins in once the ring is already moving.
            val sound = launch { playRingSpin(context, spin::seconds) }
            var last = withFrameNanos { it }
            while (!spin.isDone) {
                withFrameNanos { now ->
                    spin.advance((now - last) / 1_000_000_000f)
                    last = now
                    orientation = spin.orientation
                }
            }
            sound.cancel()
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

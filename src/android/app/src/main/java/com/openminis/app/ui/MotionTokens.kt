package com.openminis.app.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp

/**
 * [audit-ux] Shared motion specs.
 *
 * The three spring sites previously each carried a bare literal, so the
 * same motion language drifted (0.6/900, 0.72/420, 0.8/500) with no record
 * of which value was deliberate. The values below are byte-identical to
 * the literals they replace — this file consolidates, it does not retune.
 * Retuning needs slow-motion footage + frame times first (see the audit
 * report); the one deliberately asymmetric pair (menu open under-damped,
 * close critically damped) is kept as-is.
 *
 * Reduced motion: [spec] returns [snap] when the system animator scale is
 * 0, so state still lands in one frame with no motion. Call sites read
 * [com.openminis.app.ui.chat.animationsDisabled] and pass it in.
 */
object MotionTokens {

    /** Voice waveform bars: iOS spring response 0.18 s, damping 0.6. */
    fun voiceBarSpring(): SpringSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 900f)

    /** Send/Stop chooser menu, opening: slight under-damped overshoot. */
    fun menuOpenSpring(): SpringSpec<Float> = spring(dampingRatio = 0.72f, stiffness = 420f)

    /** Send/Stop chooser menu, closing: critically damped, quick collapse. */
    fun menuCloseSpring(): SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 900f)

    /** Share format-switch sliding pill. */
    fun pillSpring(): SpringSpec<Dp> = spring(dampingRatio = 0.8f, stiffness = 500f)

    /** Reduced-motion alternative: land instantly, preserving the end state. */
    fun <T> spec(reduceMotion: Boolean, spec: AnimationSpec<T>): AnimationSpec<T> =
        if (reduceMotion) snap() else spec
}

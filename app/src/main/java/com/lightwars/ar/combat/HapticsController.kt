package com.lightwars.ar.combat

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Android [VibrationEffect] haptic feedback helper for hit, headshot, kill, and damage events.
 */
class HapticsController(
    context: Context,
    @Volatile var enabled: Boolean = true
) {
    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    fun onHit(isHeadshot: Boolean) {
        vibrateOneShot(durationMs = if (isHeadshot) 35L else 18L, amplitude = if (isHeadshot) 220 else 130)
    }

    fun onKill() {
        vibrateWaveform(longArrayOf(0, 35, 30, 55), intArrayOf(0, 200, 0, 255))
    }

    fun onDamageTaken(shieldBroken: Boolean) {
        if (shieldBroken) {
            vibrateWaveform(longArrayOf(0, 60, 25, 90), intArrayOf(0, 240, 0, 255))
        } else {
            vibrateOneShot(durationMs = 45L, amplitude = 180)
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        if (!enabled) return
        val vib = vibrator ?: return
        try {
            if (!vib.hasVibrator()) return
            vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
        } catch (_: Throwable) {
            // Safe no-op if emulator/device denies haptic
        }
    }

    private fun vibrateWaveform(timings: LongArray, amplitudes: IntArray) {
        if (!enabled) return
        val vib = vibrator ?: return
        try {
            if (!vib.hasVibrator()) return
            vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } catch (_: Throwable) {
            // Safe no-op
        }
    }
}

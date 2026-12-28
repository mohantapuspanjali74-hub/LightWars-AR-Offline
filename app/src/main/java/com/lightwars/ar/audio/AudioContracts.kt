package com.lightwars.ar.audio

/**
 * Low-latency SoundPool audio & haptic feedback contracts.
 */
enum class SoundEffect {
    FIRE_PULSE,
    FIRE_RIFLE,
    FIRE_SCATTER,
    FIRE_SNIPER,
    HIT_CONFIRM,
    SHIELD_BREAK,
    RELOAD,
    ELIMINATION
}

interface AudioFeedbackEngine {
    fun play(effect: SoundEffect, volume: Float = 1f)
    fun release()
}

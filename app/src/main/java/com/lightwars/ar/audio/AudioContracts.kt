package com.lightwars.ar.audio

/**
 * Low-latency procedural SoundPool audio feedback contracts.
 */
enum class SoundEffect {
    FIRE_PULSE,
    FIRE_RIFLE,
    FIRE_SCATTER,
    FIRE_SNIPER,
    HIT_CONFIRM,
    HEADSHOT_PING,
    SHIELD_BREAK,
    RELOAD,
    LOW_HP_ALARM,
    ELIMINATION,
    OPTIC_ZOOM_IN,
    OPTIC_ZOOM_OUT
}

interface AudioFeedbackEngine {
    fun play(effect: SoundEffect, volume: Float = 1f)
    fun setMuted(muted: Boolean)
    fun release()
}

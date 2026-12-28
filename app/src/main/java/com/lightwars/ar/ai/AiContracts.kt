package com.lightwars.ar.ai

import com.lightwars.ar.ar.Vec3

/**
 * Offline bot / drone AI contracts for solo training and squad fill.
 */
enum class BotDifficulty {
    RECRUIT,
    TACTICAL,
    VETERAN
}

enum class BotBehaviorState {
    PATROL,
    ENGAGE,
    TAKE_COVER,
    RELOAD
}

data class BotSnapshot(
    val botId: String,
    val difficulty: BotDifficulty,
    val state: BotBehaviorState,
    val position: Vec3,
    val health: Int
)

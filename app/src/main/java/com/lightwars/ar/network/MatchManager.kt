package com.lightwars.ar.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Host-authoritative lobby & match state manager supporting:
 * - Team Deathmatch (Red vs Blue)
 * - Free-For-All
 * - Solo Drone Waves (single-phone offline mode)
 *
 * Manages configurable timer (default 5 min), kill limit (25), damage/kill/respawn rules,
 * disconnect cleanup, and zero-disconnect rematch loops.
 */
class MatchManager(
    val localPlayerId: String,
    localPlayerName: String,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onHostBroadcast: (suspend (LanEvent) -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var timerJob: Job? = null
    private val respawnJobs = mutableMapOf<String, Job>()

    private val _snapshot = MutableStateFlow(
        MatchSnapshot(
            localPlayerId = localPlayerId,
            isHost = false,
            players = listOf(
                LobbyPlayer(
                    playerId = localPlayerId,
                    displayName = localPlayerName,
                    team = Team.RED,
                    isReady = false,
                    isHost = false
                )
            )
        )
    )
    val snapshot: StateFlow<MatchSnapshot> = _snapshot.asStateFlow()

    private val _events = MutableSharedFlow<LanEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<LanEvent> = _events.asSharedFlow()

    fun beginHosting(
        localDisplayName: String,
        hostAddress: String?,
        config: MatchConfig = MatchConfig()
    ) {
        cancelTimers()
        val hostPlayer = LobbyPlayer(
            playerId = localPlayerId,
            displayName = localDisplayName,
            team = if (config.mode == GameMode.TEAM_DEATHMATCH) Team.RED else Team.NONE,
            isReady = true,
            isHost = true
        )
        _snapshot.value = MatchSnapshot(
            phase = MatchPhase.LOBBY,
            config = config,
            remainingSeconds = config.durationSeconds,
            players = listOf(hostPlayer),
            localPlayerId = localPlayerId,
            isHost = true,
            hostAddress = hostAddress,
            statusMessage = if (hostAddress != null) "Hosting at $hostAddress" else "Hosting offline lobby"
        )
    }

    fun startSoloDroneWaves(
        localDisplayName: String,
        durationSeconds: Int = LanDefaults.DEFAULT_MATCH_DURATION_SECONDS,
        killLimit: Int = LanDefaults.DEFAULT_KILL_LIMIT
    ) {
        val config = MatchConfig(
            mode = GameMode.SOLO_DRONE_WAVES,
            durationSeconds = durationSeconds,
            killLimit = killLimit,
            maxPlayers = 1
        )
        beginHosting(localDisplayName, hostAddress = "127.0.0.1", config = config)
        startMatch()
    }

    fun joinOrUpdatePlayer(playerId: String, displayName: String, isHost: Boolean = false) {
        val current = _snapshot.value
        val existing = current.players.find { it.playerId == playerId }
        val updatedPlayers = if (existing != null) {
            current.players.map {
                if (it.playerId == playerId) {
                    it.copy(displayName = displayName, lastHeartbeatMs = System.currentTimeMillis())
                } else {
                    it
                }
            }
        } else {
            val assignedTeam = autoAssignTeam(current.config.mode, current.players)
            current.players + LobbyPlayer(
                playerId = playerId,
                displayName = displayName,
                team = assignedTeam,
                isReady = isHost,
                isHost = isHost,
                lastHeartbeatMs = System.currentTimeMillis()
            )
        }
        updateAndSync(current.copy(players = updatedPlayers, statusMessage = "$displayName joined lobby"))
    }

    fun removePlayer(playerId: String, reason: String = "left") {
        respawnJobs.remove(playerId)?.cancel()
        val current = _snapshot.value
        val name = current.players.find { it.playerId == playerId }?.displayName ?: playerId
        val remaining = current.players.filterNot { it.playerId == playerId }
        updateAndSync(current.copy(players = remaining, statusMessage = "$name $reason"))
    }

    fun setPlayerTeam(playerId: String, team: Team) {
        val current = _snapshot.value
        if (current.config.mode != GameMode.TEAM_DEATHMATCH) return
        val updated = current.players.map { if (it.playerId == playerId) it.copy(team = team) else it }
        updateAndSync(current.copy(players = updated))
    }

    fun setPlayerReady(playerId: String, isReady: Boolean) {
        val current = _snapshot.value
        val updated = current.players.map { if (it.playerId == playerId) it.copy(isReady = isReady) else it }
        updateAndSync(current.copy(players = updated))
    }

    fun updatePlayerPing(playerId: String, pingMs: Long) {
        val current = _snapshot.value
        val updated = current.players.map {
            if (it.playerId == playerId) {
                it.copy(pingMs = pingMs.coerceAtLeast(0L), lastHeartbeatMs = System.currentTimeMillis())
            } else {
                it
            }
        }
        _snapshot.value = current.copy(players = updated)
    }

    fun updateConfig(config: MatchConfig) {
        val current = _snapshot.value
        if (current.phase != MatchPhase.LOBBY) return
        val remappedPlayers = current.players.mapIndexed { idx, p ->
            val team = if (config.mode == GameMode.TEAM_DEATHMATCH) {
                if (idx % 2 == 0) Team.RED else Team.BLUE
            } else {
                Team.NONE
            }
            p.copy(team = team)
        }
        updateAndSync(
            current.copy(
                config = config,
                remainingSeconds = config.durationSeconds,
                players = remappedPlayers,
                statusMessage = "${config.mode.label} • ${config.durationSeconds / 60}m / ${config.killLimit} kills"
            )
        )
    }

    fun startMatch() {
        val current = _snapshot.value
        cancelTimers()
        val resetPlayers = current.players.map {
            it.copy(health = it.maxHealth, isAlive = true, kills = 0, deaths = 0)
        }
        val started = current.copy(
            phase = MatchPhase.IN_PROGRESS,
            remainingSeconds = current.config.durationSeconds,
            redScore = 0,
            blueScore = 0,
            waveNumber = 1,
            winnerLabel = null,
            players = resetPlayers,
            statusMessage = "${current.config.mode.label} LIVE"
        )
        _snapshot.value = started
        val startEvent = LanEvent.StartMatch(started.config, System.currentTimeMillis())
        _events.tryEmit(startEvent)
        if (started.isHost) {
            scope.launch {
                onHostBroadcast?.invoke(startEvent)
                onHostBroadcast?.invoke(LanEvent.LobbySync(started))
            }
        }
        startTimerLoop()
    }

    /**
     * Authoritatively processes a hit report on the host.
     * Prevents friendly fire in Team Deathmatch and ignores hits against already-eliminated targets.
     */
    fun processHitReport(shooterId: String, targetId: String, damage: Int, isHeadshot: Boolean): Boolean {
        val current = _snapshot.value
        if (current.phase != MatchPhase.IN_PROGRESS) return false
        val shooter = current.players.find { it.playerId == shooterId } ?: return false

        // Solo Drone Waves: target is a synthetic drone id (e.g. "drone-1")
        if (current.config.mode == GameMode.SOLO_DRONE_WAVES && targetId.startsWith("drone-")) {
            val newKills = shooter.kills + 1
            val nextWave = 1 + (newKills / 5)
            val updatedPlayers = current.players.map {
                if (it.playerId == shooterId) it.copy(kills = newKills) else it
            }
            val next = current.copy(
                players = updatedPlayers,
                redScore = newKills,
                waveNumber = nextWave,
                statusMessage = "Drone destroyed! Wave $nextWave ($newKills/${current.config.killLimit})"
            )
            _snapshot.value = next
            _events.tryEmit(LanEvent.KillEvent(shooterId, targetId, newKills, 0))
            if (newKills >= current.config.killLimit) {
                endMatch("Victory • ${shooter.displayName}")
            }
            return true
        }

        val target = current.players.find { it.playerId == targetId } ?: return false
        if (!target.isAlive) return false
        if (shooterId == targetId) return false
        if (current.config.mode == GameMode.TEAM_DEATHMATCH && shooter.team == target.team && shooter.team != Team.NONE) {
            return false // No friendly fire
        }

        val appliedDmg = if (isHeadshot) (damage * 2).coerceAtLeast(damage) else damage.coerceAtLeast(1)
        val remainingHp = (target.health - appliedDmg).coerceAtLeast(0)
        val killed = remainingHp == 0

        var red = current.redScore
        var blue = current.blueScore
        val updatedPlayers = current.players.map { p ->
            when (p.playerId) {
                targetId -> p.copy(
                    health = remainingHp,
                    isAlive = !killed,
                    deaths = if (killed) p.deaths + 1 else p.deaths
                )
                shooterId -> if (killed) p.copy(kills = p.kills + 1) else p
                else -> p
            }
        }
        if (killed) {
            when (shooter.team) {
                Team.RED -> red += 1
                Team.BLUE -> blue += 1
                Team.NONE -> Unit
            }
        }

        val dmgEvent = LanEvent.DamageApplied(shooterId, targetId, appliedDmg, remainingHp)
        _events.tryEmit(dmgEvent)

        val next = current.copy(
            players = updatedPlayers,
            redScore = red,
            blueScore = blue,
            statusMessage = if (killed) "${shooter.displayName} tagged ${target.displayName}" else current.statusMessage
        )
        updateAndSync(next)

        if (current.isHost) {
            scope.launch { onHostBroadcast?.invoke(dmgEvent) }
        }

        if (killed) {
            val killEvent = LanEvent.KillEvent(shooterId, targetId, red, blue)
            _events.tryEmit(killEvent)
            if (current.isHost) {
                scope.launch { onHostBroadcast?.invoke(killEvent) }
            }
            scheduleRespawn(targetId)
            checkWinCondition(next)
        }
        return true
    }

    fun requestRematch() {
        val current = _snapshot.value
        cancelTimers()
        val resetPlayers = current.players.map {
            it.copy(health = it.maxHealth, isAlive = true, kills = 0, deaths = 0, isReady = it.isHost)
        }
        updateAndSync(
            current.copy(
                phase = MatchPhase.LOBBY,
                remainingSeconds = current.config.durationSeconds,
                redScore = 0,
                blueScore = 0,
                waveNumber = 1,
                winnerLabel = null,
                players = resetPlayers,
                statusMessage = "Rematch lobby ready"
            )
        )
    }

    fun evictTimedOutPeers(nowMs: Long = System.currentTimeMillis(), timeoutMs: Long = LanDefaults.PEER_TIMEOUT_MS): List<String> {
        val current = _snapshot.value
        if (!current.isHost) return emptyList()
        val stale = current.players.filter { !it.isHost && nowMs - it.lastHeartbeatMs > timeoutMs }
        stale.forEach { removePlayer(it.playerId, reason = "timed out") }
        return stale.map { it.playerId }
    }

    /**
     * Client-side mirror helper when receiving authoritative [LanEvent.LobbySync] from host.
     */
    fun applyRemoteSnapshot(remote: MatchSnapshot, hostAddress: String?) {
        _snapshot.value = remote.copy(
            localPlayerId = localPlayerId,
            isHost = false,
            hostAddress = hostAddress ?: _snapshot.value.hostAddress
        )
    }

    fun emitRemoteEvent(event: LanEvent) {
        _events.tryEmit(event)
    }

    fun release() {
        cancelTimers()
        scope.cancel()
    }

    private fun startTimerLoop() {
        timerJob = scope.launch {
            while (isActive && _snapshot.value.phase == MatchPhase.IN_PROGRESS) {
                delay(1_000L)
                val current = _snapshot.value
                if (current.phase != MatchPhase.IN_PROGRESS) break
                val nextSec = (current.remainingSeconds - 1).coerceAtLeast(0)
                val updated = current.copy(remainingSeconds = nextSec)
                updateAndSync(updated)
                if (nextSec == 0) {
                    endMatch(computeWinnerLabel(updated))
                    break
                }
            }
        }
    }

    private fun scheduleRespawn(playerId: String) {
        respawnJobs.remove(playerId)?.cancel()
        respawnJobs[playerId] = scope.launch {
            delay(LanDefaults.RESPAWN_DELAY_MS)
            val current = _snapshot.value
            if (current.phase != MatchPhase.IN_PROGRESS) return@launch
            val updatedPlayers = current.players.map {
                if (it.playerId == playerId) it.copy(health = it.maxHealth, isAlive = true) else it
            }
            updateAndSync(current.copy(players = updatedPlayers))
            val evt = LanEvent.RespawnEvent(playerId, 100)
            _events.tryEmit(evt)
            if (current.isHost) {
                onHostBroadcast?.invoke(evt)
            }
        }
    }

    private fun checkWinCondition(state: MatchSnapshot) {
        val limit = state.config.killLimit
        when (state.config.mode) {
            GameMode.TEAM_DEATHMATCH -> {
                if (state.redScore >= limit) endMatch("RED TEAM WINS")
                else if (state.blueScore >= limit) endMatch("BLUE TEAM WINS")
            }
            GameMode.FREE_FOR_ALL -> {
                val leader = state.players.maxByOrNull { it.kills }
                if (leader != null && leader.kills >= limit) {
                    endMatch("${leader.displayName} WINS")
                }
            }
            GameMode.SOLO_DRONE_WAVES -> Unit
        }
    }

    private fun endMatch(winnerLabel: String) {
        cancelTimers()
        val current = _snapshot.value
        val ended = current.copy(
            phase = MatchPhase.MATCH_ENDED,
            winnerLabel = winnerLabel,
            statusMessage = "Match ended • $winnerLabel"
        )
        _snapshot.value = ended
        val endEvt = LanEvent.MatchEnded(winnerLabel, ended.redScore, ended.blueScore)
        _events.tryEmit(endEvt)
        if (ended.isHost) {
            scope.launch {
                onHostBroadcast?.invoke(endEvt)
                onHostBroadcast?.invoke(LanEvent.LobbySync(ended))
            }
        }
    }

    private fun computeWinnerLabel(state: MatchSnapshot): String = when (state.config.mode) {
        GameMode.TEAM_DEATHMATCH -> when {
            state.redScore > state.blueScore -> "RED TEAM WINS"
            state.blueScore > state.redScore -> "BLUE TEAM WINS"
            else -> "DRAW"
        }
        GameMode.FREE_FOR_ALL -> state.players.maxByOrNull { it.kills }?.let { "${it.displayName} WINS" } ?: "DRAW"
        GameMode.SOLO_DRONE_WAVES -> "SURVIVED WAVE ${state.waveNumber}"
    }

    private fun autoAssignTeam(mode: GameMode, existing: List<LobbyPlayer>): Team {
        if (mode != GameMode.TEAM_DEATHMATCH) return Team.NONE
        val redCount = existing.count { it.team == Team.RED }
        val blueCount = existing.count { it.team == Team.BLUE }
        return if (redCount <= blueCount) Team.RED else Team.BLUE
    }

    private fun updateAndSync(next: MatchSnapshot) {
        _snapshot.value = next
        if (next.isHost) {
            scope.launch {
                onHostBroadcast?.invoke(LanEvent.LobbySync(next))
            }
        }
    }

    private fun cancelTimers() {
        timerJob?.cancel()
        timerJob = null
        respawnJobs.values.forEach { it.cancel() }
        respawnJobs.clear()
    }
}

package com.lightwars.ar.weapons

/**
 * Registry defining the 4 procedural sci-fi blasters in LightWars AR:
 * - VX-9 Pulse Rifle (full-auto, 30 mag, 18 dmg, 650 RPM, cyan bolts, 1.6s reload)
 * - M44 Scatter Blaster (semi-auto, 6 shells, 8x14 cone pellets, orange plasma, heavy kick)
 * - K-7 Rail Sniper (4-cell beam, 75 body / 150 headshot, 1.2s cooldown, 2.5x ADS zoom)
 * - Arc Plasma Pistol (infinite ammo, 22 dmg, overheat bar + manual vent, magenta bolts)
 */
object WeaponRegistry {
    val VX9_PULSE_RIFLE = WeaponSpec(
        id = WeaponId.LIGHT_RIFLE,
        displayName = "VX-9 Pulse Rifle",
        shortName = "VX-9",
        fireMode = FireMode.FULL_AUTO,
        damage = 18,
        headshotDamage = 36,
        pelletCount = 1,
        spreadDegrees = 0.8f,
        fireRateMs = 92L, // ~650 RPM
        magazineSize = 30,
        reloadDurationMs = 1_600L,
        maxRangeMeters = 45f,
        recoilKick = 0.35f,
        adsZoomFactor = 1.15f,
        boltColorHex = 0xFF38BDF8L // Cyan
    )

    val M44_SCATTER_BLASTER = WeaponSpec(
        id = WeaponId.ION_SCATTER,
        displayName = "M44 Scatter Blaster",
        shortName = "M44",
        fireMode = FireMode.SEMI_AUTO,
        damage = 14, // per pellet (8 pellets => 112 max)
        headshotDamage = 28,
        pelletCount = 8,
        spreadDegrees = 7.5f,
        fireRateMs = 680L,
        magazineSize = 6,
        reloadDurationMs = 2_000L,
        maxRangeMeters = 18f,
        recoilKick = 0.95f,
        adsZoomFactor = 1.0f,
        boltColorHex = 0xFFFF8C24L // Orange plasma
    )

    val K7_RAIL_SNIPER = WeaponSpec(
        id = WeaponId.PLASMA_SNIPER,
        displayName = "K-7 Rail Sniper",
        shortName = "K-7",
        fireMode = FireMode.SEMI_AUTO,
        damage = 75,
        headshotDamage = 150,
        pelletCount = 1,
        spreadDegrees = 0f,
        fireRateMs = 1_200L,
        magazineSize = 4,
        reloadDurationMs = 2_200L,
        maxRangeMeters = 90f,
        recoilKick = 0.85f,
        adsZoomFactor = 2.5f,
        boltColorHex = 0xFFE0F7FFL // Piercing white-cyan
    )

    val ARC_PLASMA_PISTOL = WeaponSpec(
        id = WeaponId.PULSE_PISTOL,
        displayName = "Arc Plasma Pistol",
        shortName = "ARC",
        fireMode = FireMode.SEMI_AUTO,
        damage = 22,
        headshotDamage = 44,
        pelletCount = 1,
        spreadDegrees = 1.2f,
        fireRateMs = 190L,
        magazineSize = 0, // Infinite ammo
        reloadDurationMs = 0L,
        maxRangeMeters = 30f,
        recoilKick = 0.25f,
        adsZoomFactor = 1.1f,
        usesOverheat = true,
        heatPerShot = 0.14f,
        coolRatePerSec = 0.26f,
        manualVentCoolRatePerSec = 0.85f,
        boltColorHex = 0xFFF43F5EL // Magenta
    )

    val all: List<WeaponSpec> = listOf(
        VX9_PULSE_RIFLE,
        M44_SCATTER_BLASTER,
        K7_RAIL_SNIPER,
        ARC_PLASMA_PISTOL
    )

    fun byId(id: WeaponId): WeaponSpec = all.first { it.id == id }
}

package com.lightwars.ar.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-Kotlin procedural PCM/WAV synthesizer generating all LightWars sci-fi SFX in memory
 * (zero external audio asset files required).
 */
object WavSynth {
    const val SAMPLE_RATE_HZ = 22_050

    fun synthesize(effect: SoundEffect): ByteArray {
        val samples = when (effect) {
            SoundEffect.FIRE_RIFLE -> generateSweepZap(durationSec = 0.095f, f0 = 980f, f1 = 190f, decay = 28f, noiseMix = 0.18f)
            SoundEffect.FIRE_SCATTER -> generateScatterBlast()
            SoundEffect.FIRE_SNIPER -> generateRailSniper()
            SoundEffect.FIRE_PULSE -> generateSweepZap(durationSec = 0.11f, f0 = 1320f, f1 = 290f, decay = 24f, noiseMix = 0.10f)
            SoundEffect.HIT_CONFIRM -> generateHitTick()
            SoundEffect.HEADSHOT_PING -> generateHeadshotPing()
            SoundEffect.SHIELD_BREAK -> generateShieldBreak()
            SoundEffect.RELOAD -> generateReloadClick()
            SoundEffect.LOW_HP_ALARM -> generateLowHpAlarm()
            SoundEffect.ELIMINATION -> generateEliminationChime()
            SoundEffect.OPTIC_ZOOM_IN -> generateOpticZoom(rising = true)
            SoundEffect.OPTIC_ZOOM_OUT -> generateOpticZoom(rising = false)
        }
        return encodeWav16Mono(samples, SAMPLE_RATE_HZ)
    }

    private fun generateOpticZoom(rising: Boolean): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.085f).toInt()
        val f0 = if (rising) 520f else 1180f
        val f1 = if (rising) 1280f else 480f
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val prog = i.toFloat() / n.toFloat()
            val freq = f0 + (f1 - f0) * prog
            phase += 2.0 * PI * freq / SAMPLE_RATE_HZ
            val env = sin(prog * PI).toFloat() * exp(-t * 10f)
            toPcm16(sin(phase).toFloat() * env * 0.65f)
        }
    }

    private fun generateSweepZap(
        durationSec: Float,
        f0: Float,
        f1: Float,
        decay: Float,
        noiseMix: Float
    ): ShortArray {
        val n = (SAMPLE_RATE_HZ * durationSec).toInt()
        val rng = Random(42)
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val prog = i.toFloat() / n.toFloat()
            val freq = f0 + (f1 - f0) * prog
            phase += 2.0 * PI * freq / SAMPLE_RATE_HZ
            val env = exp(-t * decay)
            val tone = sin(phase).toFloat()
            val noise = (rng.nextFloat() * 2f - 1f) * noiseMix
            val sample = (tone * (1f - noiseMix) + noise) * env * 0.85f
            toPcm16(sample)
        }
    }

    private fun generateScatterBlast(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.22f).toInt()
        val rng = Random(77)
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val freq = 180f * exp(-t * 10f) + 55f
            phase += 2.0 * PI * freq / SAMPLE_RATE_HZ
            val boom = sin(phase).toFloat() * exp(-t * 14f)
            val crack = (rng.nextFloat() * 2f - 1f) * exp(-t * 22f)
            toPcm16((boom * 0.65f + crack * 0.55f) * 0.9f)
        }
    }

    private fun generateRailSniper(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.34f).toInt()
        val rng = Random(99)
        var pHigh = 0.0
        var pLow = 0.0
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            pHigh += 2.0 * PI * (2400f * exp(-t * 12f) + 320f) / SAMPLE_RATE_HZ
            pLow += 2.0 * PI * (120f * exp(-t * 6f) + 42f) / SAMPLE_RATE_HZ
            val crack = (rng.nextFloat() * 2f - 1f) * exp(-t * 36f)
            val sample = sin(pHigh).toFloat() * exp(-t * 9f) * 0.48f +
                sin(pLow).toFloat() * exp(-t * 6.5f) * 0.45f +
                crack * 0.35f
            toPcm16(sample * 0.92f)
        }
    }

    private fun generateHitTick(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.045f).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val env = exp(-t * 75f)
            toPcm16(sin(2.0 * PI * 1850.0 * t).toFloat() * env * 0.7f)
        }
    }

    private fun generateHeadshotPing(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.16f).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val env = exp(-t * 16f)
            val s = sin(2.0 * PI * 2100.0 * t).toFloat() * 0.55f +
                sin(2.0 * PI * 3150.0 * t).toFloat() * 0.45f
            toPcm16(s * env * 0.85f)
        }
    }

    private fun generateShieldBreak(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.28f).toInt()
        val rng = Random(123)
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val f = 1400f * exp(-t * 7f) + 180f
            phase += 2.0 * PI * f / SAMPLE_RATE_HZ
            val shatter = (rng.nextFloat() * 2f - 1f) * exp(-t * 14f) * 0.45f
            toPcm16((sin(phase).toFloat() * 0.55f + shatter) * exp(-t * 6f) * 0.85f)
        }
    }

    private fun generateReloadClick(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.18f).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val click1 = if (t < 0.045f) sin(2.0 * PI * 640.0 * t).toFloat() * exp(-t * 85f) else 0f
            val click2 = if (t in 0.09f..0.15f) {
                val dt = t - 0.09f
                sin(2.0 * PI * 980.0 * dt).toFloat() * exp(-dt * 70f)
            } else {
                0f
            }
            toPcm16((click1 + click2) * 0.8f)
        }
    }

    private fun generateLowHpAlarm(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.26f).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val gate = if (t < 0.09f || t in 0.14f..0.23f) 1f else 0f
            toPcm16(sin(2.0 * PI * 740.0 * t).toFloat() * gate * 0.55f)
        }
    }

    private fun generateEliminationChime(): ShortArray {
        val n = (SAMPLE_RATE_HZ * 0.22f).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / SAMPLE_RATE_HZ
            val freq = if (t < 0.1f) 880.0 else 1320.0
            val env = exp(-(if (t < 0.1f) t else t - 0.1f) * 18f)
            toPcm16(sin(2.0 * PI * freq * t).toFloat() * env * 0.72f)
        }
    }

    private fun toPcm16(normalized: Float): Short =
        (normalized.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()

    fun encodeWav16Mono(samples: ShortArray, sampleRate: Int): ByteArray {
        val dataBytes = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // AudioFormat PCM
        buf.putShort(1) // Channels: mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2) // ByteRate
        buf.putShort(2) // BlockAlign
        buf.putShort(16) // BitsPerSample
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        samples.forEach { buf.putShort(it) }
        return buf.array()
    }
}

/**
 * Low-latency [SoundPool] SFX engine backed by procedurally synthesized WAV files in cacheDir.
 */
class SynthSoundEngine(
    context: Context,
    @Volatile private var muted: Boolean = false
) : AudioFeedbackEngine {
    private val soundPool: SoundPool
    private val soundIds = HashMap<SoundEffect, Int>()

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()

        val sfxDir = File(context.cacheDir, "lw_synth_sfx").apply { mkdirs() }
        SoundEffect.entries.forEach { effect ->
            try {
                val wavBytes = WavSynth.synthesize(effect)
                val outFile = File(sfxDir, "${effect.name.lowercase()}.wav")
                outFile.writeBytes(wavBytes)
                soundIds[effect] = soundPool.load(outFile.absolutePath, 1)
            } catch (_: Throwable) {
                // Safe no-op if cache storage is unavailable
            }
        }
    }

    override fun play(effect: SoundEffect, volume: Float) {
        if (muted) return
        val id = soundIds[effect] ?: return
        val clamped = volume.coerceIn(0f, 1f)
        try {
            soundPool.play(id, clamped, clamped, 1, 0, 1.0f)
        } catch (_: Throwable) {
            // Ignore audio playback errors
        }
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
    }

    override fun release() {
        soundPool.release()
        soundIds.clear()
    }
}

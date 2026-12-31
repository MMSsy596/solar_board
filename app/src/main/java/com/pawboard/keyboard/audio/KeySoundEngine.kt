package com.pawboard.keyboard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.pawboard.keyboard.config.SoundPack
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency, leak-free SoundPool synthesizer.
 * Pre-generates tiny WAV files in cacheDir once and plays them directly through
 * SoundPool (works reliably on Xiaomi/HyperOS/Samsung where dynamic AudioTrack
 * creation per key press leaks or fails silently).
 */
class KeySoundEngine(private val context: Context) {
    private val sampleRate = 22050
    private var pool: SoundPool? = null
    private var usingMediaStream: Boolean = true
    private val soundIds = mutableMapOf<String, Int>()
    private val loadedIds = mutableSetOf<Int>()

    @Volatile
    private var released = false

    @Synchronized
    fun ensureReady(useMediaStream: Boolean) {
        if (released) return
        if (pool != null && usingMediaStream == useMediaStream) return
        releasePoolOnly()
        usingMediaStream = useMediaStream

        val usage = if (useMediaStream) {
            AudioAttributes.USAGE_MEDIA
        } else {
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
        }
        val contentType = if (useMediaStream) {
            AudioAttributes.CONTENT_TYPE_MUSIC
        } else {
            AudioAttributes.CONTENT_TYPE_SONIFICATION
        }

        val sp = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(contentType)
                    .build()
            )
            .build()

        sp.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                synchronized(this) { loadedIds.add(sampleId) }
            }
        }
        pool = sp
        soundIds.clear()
        loadedIds.clear()

        val dir = File(context.applicationContext.cacheDir, "pawboard_sfx")
        if (!dir.exists()) dir.mkdirs()

        for (pack in SoundPack.entries) {
            val f = File(dir, "key_${pack.name.lowercase()}_v2.wav")
            if (!f.exists() || f.length() < 64) {
                writeWav(f, synthesize(pack))
            }
            val id = sp.load(f.absolutePath, 1)
            soundIds[pack.name] = id
        }

        val meowFile = File(dir, "key_meow_chirp_v2.wav")
        if (!meowFile.exists() || meowFile.length() < 64) {
            writeWav(meowFile, synthesizeMeowChirp())
        }
        soundIds[MEOW_ACCENT_KEY] = sp.load(meowFile.absolutePath, 1)
    }

    fun playKey(pack: SoundPack, volume: Float, useMediaStream: Boolean = true, isAccent: Boolean = false) {
        if (released || volume <= 0.01f) return
        ensureReady(useMediaStream)
        val sp = pool ?: return
        val key = if (isAccent && pack == SoundPack.MEOW_POP) MEOW_ACCENT_KEY else pack.name
        val id = soundIds[key] ?: return
        val safeVol = volume.coerceIn(0f, 1f)
        // Slight organic pitch variation feels crisp & lively during fast typing
        val rate = if (isAccent) 1.06f else (0.96f + Random.nextFloat() * 0.08f)
        val ready = synchronized(this) { loadedIds.contains(id) }
        if (ready) {
            sp.play(id, safeVol, safeVol, 1, 0, rate)
        }
    }

    fun release() {
        released = true
        releasePoolOnly()
    }

    private fun releasePoolOnly() {
        runCatching { pool?.release() }
        pool = null
        soundIds.clear()
        loadedIds.clear()
    }

    private fun synthesize(pack: SoundPack): ShortArray {
        val durationSec = when (pack) {
            SoundPack.POP -> 0.055f
            SoundPack.SOFT -> 0.045f
            SoundPack.MECHANICAL -> 0.040f
            SoundPack.MEOW_POP -> 0.068f
        }
        val count = (sampleRate * durationSec).toInt()
        val data = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val progress = i.toFloat() / count
            val sample = when (pack) {
                SoundPack.POP -> {
                    val freq = 660.0 * exp(-progress * 1.45) + 220.0
                    phase += 2.0 * PI * freq / sampleRate
                    val env = exp(-t * 62.0) * (1.0 - exp(-t * 1100.0))
                    sin(phase) * env * 0.95
                }
                SoundPack.SOFT -> {
                    val freq = 300.0 * exp(-progress * 0.85) + 125.0
                    phase += 2.0 * PI * freq / sampleRate
                    val env = exp(-t * 72.0) * (1.0 - exp(-t * 700.0))
                    sin(phase) * env * 0.82
                }
                SoundPack.MECHANICAL -> {
                    val bodyFreq = 360.0 * exp(-progress * 1.05) + 160.0
                    phase += 2.0 * PI * bodyFreq / sampleRate
                    val click = (Random.nextDouble() * 2.0 - 1.0) * exp(-t * 580.0) * 0.72
                    val body = sin(phase) * exp(-t * 85.0) * 0.68
                    click + body
                }
                SoundPack.MEOW_POP -> {
                    val freq = 520.0 + 280.0 * sin(progress * PI)
                    phase += 2.0 * PI * freq / sampleRate
                    val env = exp(-t * 44.0) * (1.0 - exp(-t * 750.0))
                    sin(phase) * env * 0.85
                }
            }
            data[i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return data
    }

    private fun synthesizeMeowChirp(): ShortArray {
        val count = (sampleRate * 0.068f).toInt()
        val data = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val p = i.toFloat() / count
            val freq = 660.0 + 420.0 * p
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-t * 34.0) * (1.0 - exp(-t * 550.0))
            data[i] = (sin(phase) * env * 0.88 * Short.MAX_VALUE).toInt().toShort()
        }
        return data
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // Audio format = PCM
            putShort(1) // Channels = mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) body.putShort(s)
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(body.array())
        }
    }

    companion object {
        private const val MEOW_ACCENT_KEY = "__MEOW_ACCENT__"
    }
}

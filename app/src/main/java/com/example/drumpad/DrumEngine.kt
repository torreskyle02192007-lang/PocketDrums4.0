package com.example.drumpad

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.Process

/**
 * Plays pre-generated PCM buffers through AudioTrack (MODE_STATIC).
 *
 * Every pad owns a small pool of static AudioTracks. Each hit rewinds the next
 * track in the pool and plays it, so different pads always overlap
 * (polyphony) and fast repeats of the same pad can overlap too.
 *
 * All AudioTrack calls run on one high-priority audio thread so the UI thread
 * never blocks on the audio system.
 */
class DrumEngine {

    private val thread = HandlerThread("drum-audio", Process.THREAD_PRIORITY_URGENT_AUDIO).apply { start() }
    private val handler = Handler(thread.looper)
    private val pools = HashMap<Int, VoicePool>() // touched only on the audio thread

    private val gains = HashMap<Int, Float>() // audio thread only
    private var master = 1f                    // audio thread only

    @Volatile
    private var released = false

    /** Live per-pad mixer volume (0..1). No re-render needed. */
    fun setGain(id: Int, g: Float) {
        handler.post {
            gains[id] = g
            pools[id]?.setGain(g * master)
        }
    }

    /** Live master volume (0..1). */
    fun setMaster(m: Float) {
        handler.post {
            master = m
            pools.forEach { (id, pool) -> pool.setGain((gains[id] ?: 1f) * master) }
        }
    }

    /** Install (or replace) the sound for a pad. */
    fun setSound(id: Int, pcm: ShortArray) {
        handler.post {
            if (released) return@post
            val pool = VoicePool(pcm)
            pool.setGain((gains[id] ?: 1f) * master)
            pools.put(id, pool)?.release()
        }
    }

    fun trigger(id: Int) {
        handler.post { pools[id]?.trigger() }
    }

    /** Frees a pad's sound completely (used when a pad is deleted from the kit). */
    fun remove(id: Int) {
        handler.post {
            pools.remove(id)?.release()
            gains.remove(id)
        }
    }

    /** Silence a pad immediately (used for hi-hat choke). */
    fun stop(id: Int) {
        handler.post { pools[id]?.stopAll() }
    }

    /** Releases every AudioTrack and stops the audio thread. Safe to call twice. */
    fun release() {
        if (released) return
        released = true
        handler.post {
            pools.values.forEach { it.release() }
            pools.clear()
        }
        thread.quitSafely()
    }

    private class VoicePool(pcm: ShortArray) {
        private val tracks: List<AudioTrack> = List(VOICES) { buildTrack(pcm) }.filterNotNull()
        private var next = 0

        fun trigger() {
            if (tracks.isEmpty()) return
            val t = tracks[next]
            next = (next + 1) % tracks.size
            try {
                t.stop()
                t.reloadStaticData()
                t.play()
            } catch (e: IllegalStateException) {
            }
        }

        fun setGain(g: Float) {
            val v = g.coerceIn(0f, 1f)
            tracks.forEach {
                try { it.setVolume(v) } catch (e: Exception) {}
            }
        }

        fun stopAll() {
            tracks.forEach {
                try { it.stop() } catch (e: IllegalStateException) {}
            }
        }

        fun release() {
            tracks.forEach {
                try { it.stop() } catch (e: IllegalStateException) {}
                it.release()
            }
        }

        companion object {
            private const val VOICES = 2

            private fun buildTrack(pcm: ShortArray): AudioTrack? = try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(DrumSynth.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
                track.write(pcm, 0, pcm.size)
                track
            } catch (e: Exception) {
                null
            }
        }
    }
}

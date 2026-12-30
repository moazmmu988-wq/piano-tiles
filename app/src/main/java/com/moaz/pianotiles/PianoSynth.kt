package com.moaz.pianotiles

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Piano-ish tones synthesised on the fly through AudioTrack.
 * No sound files, no network, nothing to download.
 */
class PianoSynth {

    private companion object {
        const val RATE = 44100
        const val BLOCK = 192
        const val MASTER = 0.34
        val PENTATONIC = intArrayOf(0, 2, 4, 7, 9)
    }

    private class Voice(
        val f0: Double,
        val startSample: Long,
        val amp: Double,
        val decay: Double,
        val attack: Double,
        val harmonics: DoubleArray
    )

    private var track: AudioTrack? = null
    @Volatile private var running = false
    private var thread: Thread? = null
    private val lock = Any()
    private val voices = ArrayList<Voice>()
    private var clock = 0L
    @Volatile private var firstWriteLogged = false
    @Volatile var notesPlayed = 0
        private set

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT
            )
            val bytes = if (minBuf > 0) minBuf * 2 else BLOCK * 4 * 4
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val builder = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            val t = builder.build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    t.setBufferSizeInFrames(BLOCK * 4)
                } catch (_: Throwable) {
                }
            }
            t.play()
            track = t
        } catch (e: Throwable) {
            track = null
            Log.i("PianoTiles", "AUDIO_INIT ok=false err=${e.javaClass.simpleName}")
        }
        running = true
        Log.i("PianoTiles", "AUDIO_INIT ok=${track != null} rate=$RATE")
        thread = Thread({ renderLoop() }, "piano-synth").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun renderLoop() {
        val buf = FloatArray(BLOCK)
        while (running) {
            val tr = track ?: break
            java.util.Arrays.fill(buf, 0f)
            synchronized(lock) {
                val it = voices.iterator()
                while (it.hasNext()) {
                    val v = it.next()
                    val age = (clock - v.startSample).toDouble() / RATE
                    if (age > 4.5) it.remove()
                }
                for (i in 0 until BLOCK) {
                    val t = (clock + i).toDouble() / RATE
                    var s = 0.0
                    for (v in voices) {
                        val lt = t - v.startSample.toDouble() / RATE
                        if (lt < 0.0) continue
                        val env = exp(-lt * v.decay) * min(1.0, lt / v.attack)
                        if (env < 1e-4) continue
                        var sum = 0.0
                        val h = v.harmonics
                        for (k in h.indices) {
                            sum += sin(2.0 * PI * v.f0 * (k + 1) * (1.0 + 0.0006 * (k + 1)) * lt) * h[k]
                        }
                        s += sum * env * v.amp
                    }
                    buf[i] = (s * MASTER).toFloat().coerceIn(-1f, 1f)
                }
                clock += BLOCK
            }
            try {
                val n = tr.write(buf, 0, BLOCK, AudioTrack.WRITE_BLOCKING)
                if (n > 0 && !firstWriteLogged) {
                    firstWriteLogged = true
                    Log.i("PianoTiles", "AUDIO_FIRST_WRITE n=$n state=${tr.playState}")
                }
            } catch (_: Throwable) {
                break
            }
        }
    }

    private fun harmonics(count: Int): DoubleArray {
        val a = DoubleArray(count)
        for (i in 0 until count) a[i] = 1.0 / (i + 1).toDouble().pow(1.75)
        return a
    }

    private fun addVoice(freq: Double, delaySec: Double, amp: Double, decay: Double, attack: Double) {
        synchronized(lock) {
            if (voices.size > 14) return
            val start = clock + (delaySec * RATE).toLong()
            voices.add(Voice(freq, start, amp, decay, attack, harmonics(5)))
        }
    }

    /** step 0 is the root; each step walks up a pentatonic scale, octave by octave. */
    fun note(step: Int, velocity: Float = 1f) {
        if (!running) return
        val s = step.coerceAtLeast(0)
        val octave = (s / PENTATONIC.size) % 3
        val semi = PENTATONIC[s % PENTATONIC.size] + 12 * octave
        val freq = 220.0 * 2.0.pow(semi / 12.0)
        val decay = 2.6 + semi * 0.06
        addVoice(freq, 0.0, 0.85 * velocity, decay, 0.004)
        notesPlayed++
    }

    fun fail() {
        if (!running) return
        addVoice(196.0, 0.0, 0.9, 4.0, 0.004)
        addVoice(155.6, 0.10, 0.85, 4.2, 0.004)
        addVoice(116.5, 0.21, 0.9, 3.4, 0.004)
        notesPlayed++
    }

    fun win() {
        if (!running) return
        val steps = intArrayOf(0, 2, 4, 7, 9, 12)
        for ((i, st) in steps.withIndex()) {
            val freq = 220.0 * 2.0.pow(st / 12.0 + 1.0)
            addVoice(freq, i * 0.085, 0.8, 2.2, 0.004)
        }
        notesPlayed++
    }

    fun click() {
        if (!running) return
        addVoice(880.0, 0.0, 0.35, 26.0, 0.002)
        notesPlayed++
    }

    fun framesPlayed(): Int = try {
        track?.playbackHeadPosition ?: 0
    } catch (_: Throwable) {
        0
    }

    fun stop() {
        running = false
        thread?.let {
            try {
                it.join(300)
            } catch (_: Throwable) {
            }
        }
        thread = null
        synchronized(lock) { voices.clear() }
        try {
            track?.pause()
            track?.flush()
            track?.release()
        } catch (_: Throwable) {
        }
        track = null
    }
}

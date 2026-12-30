package com.exory550.player.equalizer

import java.nio.ByteBuffer

/**
 * Keeps the last seconds of the player's own audio for the visualizer. The audio
 * never leaves the app, so no microphone permission is needed.
 */
object SpectrumTap {
    private const val SIZE = 1 shl 17
    private val ring = FloatArray(SIZE)

    @Volatile
    private var written = 0L

    @Volatile
    private var rate = 44100

    /** How far the audio output runs behind what has been processed. */
    @Volatile
    var bufferMs = 500

    val sampleRate get() = rate

    /** Changes whenever audio arrives, so the view can tell when it has stopped. */
    val position get() = written

    fun reset() {
        written = 0L
    }

    /** Reads 16 bit samples without consuming the buffer. */
    fun write(buffer: ByteBuffer, sampleRate: Int, channels: Int) {
        rate = sampleRate
        var index = buffer.position()
        var count = written
        while (index + channels * 2 <= buffer.limit()) {
            var sum = 0f
            for (c in 0 until channels) sum += buffer.getShort(index + c * 2) / 32768f
            ring[(count % SIZE).toInt()] = sum / channels
            count++
            index += channels * 2
        }
        written = count
    }

    /** Copies the samples that are being heard about now. */
    fun read(out: FloatArray): Boolean {
        val behind = minOf((rate.toLong() * bufferMs / 1000), (SIZE / 2).toLong())
        val end = written - behind
        if (end < out.size) return false
        val start = end - out.size
        for (i in out.indices) out[i] = ring[((start + i) % SIZE).toInt()]
        return true
    }
}

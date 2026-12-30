package com.exory550.player.equalizer

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/** Runs [SoundEngine] on the audio on its way to the speaker. */
@OptIn(UnstableApi::class)
class SoundProcessor : BaseAudioProcessor() {
    private var engine: SoundEngine? = null
    private var engineRate = 0
    private var engineChannels = 0
    private var frame = FloatArray(0)

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val params = EqualizerManager.params
        val rate = inputAudioFormat.sampleRate
        val channels = inputAudioFormat.channelCount
        if (engine == null || rate != engineRate || channels != engineChannels) {
            engine = SoundEngine(rate, channels)
            engineRate = rate
            engineChannels = channels
            frame = FloatArray(channels)
        }
        val current = engine!!
        if (current.isIdle(params)) {
            // Switched off: the audio is passed on bit for bit
            current.reset()
            output.put(inputBuffer)
        } else {
            while (inputBuffer.remaining() >= channels * 2) {
                for (c in 0 until channels) frame[c] = inputBuffer.short / 32768f
                current.process(frame, params)
                for (c in 0 until channels) {
                    output.putShort((frame[c] * 32767f).toInt().toShort())
                }
            }
        }
        output.flip()
        SpectrumTap.write(output, rate, channels)
    }

    override fun onFlush() {
        engine?.reset()
        SpectrumTap.reset()
    }
}

/** ExoPlayer renderers with our sound processing in the audio path. */
@OptIn(UnstableApi::class)
class SoundRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf<AudioProcessor>(SoundProcessor()))
            .setAudioTrackBufferSizeProvider(bufferSizeProvider())
            .build()
    }

    /** The default buffer size, noted so the visualizer can stay in step with the sound. */
    private fun bufferSizeProvider() = DefaultAudioSink.AudioTrackBufferSizeProvider {
            minBufferSize, encoding, outputMode, frameSize, sampleRate, bitrate, maxSpeed ->
        val size = DefaultAudioSink.AudioTrackBufferSizeProvider.DEFAULT.getBufferSizeInBytes(
            minBufferSize, encoding, outputMode, frameSize, sampleRate, bitrate, maxSpeed
        )
        if (frameSize > 0 && sampleRate > 0) {
            SpectrumTap.bufferMs = (size.toLong() * 1000 / frameSize / sampleRate).toInt()
        }
        size
    }
}

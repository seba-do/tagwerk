package me.ttdrp.tagwerk.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import me.ttdrp.tagwerk.model.FocusSound
import me.ttdrp.tagwerk.model.NoiseSource
import kotlin.concurrent.thread

/** Schreibt das Rauschen in einem eigenen Thread fortlaufend in einen AudioTrack. Sanft ein- und ausgeblendet. */
class NoisePlayer(val sound: FocusSound) {
    private var running = true
    @Volatile private var fadingOut = false
    private val track: AudioTrack
    private val worker: Thread

    init {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minBytes = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBytes, CHUNK * 4) * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        worker = thread(name = "focus-noise", isDaemon = true) { loop() }
    }

    private fun loop() {
        val source = NoiseSource.of(sound, SAMPLE_RATE)
        val buffer = FloatArray(CHUNK)
        val step = 1f / (SAMPLE_RATE * FADE_SECONDS)
        var gain = 0f
        while (running) {
            source.fill(buffer)
            for (i in buffer.indices) {
                gain = if (fadingOut) (gain - step).coerceAtLeast(0f) else (gain + step).coerceAtMost(1f)
                buffer[i] *= gain * VOLUME
            }
            track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
            if (fadingOut && gain == 0f) running = false
        }
        runCatching { track.stop() }
        track.release()
    }

    /** Blendet aus und gibt den Track danach im Worker frei. Blockiert den Aufrufer nicht. */
    fun release() {
        fadingOut = true
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val CHUNK = 2048
        const val FADE_SECONDS = 1.5f
        const val VOLUME = 0.6f
    }
}

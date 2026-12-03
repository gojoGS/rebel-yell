package com.rebelyell.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * Streams 16 kHz mono PCM16 in ~100 ms chunks.
 */
class PcmRecorder(
    private val onChunk: (ByteArray, Int) -> Unit,
    private val onError: (String) -> Unit,
) {
    private var record: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            onError("This device cannot record 16 kHz mono audio.")
            return false
        }
        val bufferSize = maxOf(minBuffer * 2, CHUNK_BYTES * 4)
        val audioRecord = buildRecord(bufferSize)
        if (audioRecord == null) {
            onError("Could not open the microphone.")
            return false
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            onError("Could not initialize the microphone.")
            return false
        }

        record = audioRecord
        running = true
        audioRecord.startRecording()
        if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            running = false
            audioRecord.release()
            record = null
            onError("The microphone did not start recording.")
            return false
        }

        worker = thread(name = "rebel-yell-audio", isDaemon = true) {
            val buffer = ByteArray(CHUNK_BYTES)
            while (running) {
                val read = audioRecord.read(buffer, 0, buffer.size)
                if (read > 0) {
                    onChunk(buffer, read)
                } else if (read < 0) {
                    onError("Microphone read failed ($read).")
                    break
                }
            }
        }
        return true
    }

    fun stop() {
        running = false
        worker?.join(600)
        worker = null
        record?.let {
            try {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
            } catch (_: IllegalStateException) {
                // Already stopped.
            }
            it.release()
        }
        record = null
    }

    @SuppressLint("MissingPermission")
    private fun buildRecord(bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            try {
                val candidate = AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .build()
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate
                }
                candidate.release()
            } catch (_: Exception) {
                // Try the next source.
            }
        }
        return null
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_BYTES = 3_200 // 100 ms of 16-bit mono at 16 kHz.
    }
}

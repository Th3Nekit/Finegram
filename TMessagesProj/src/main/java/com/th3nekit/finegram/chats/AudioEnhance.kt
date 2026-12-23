/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 * Please, be respectful and credit the original author if you use this code.
 *
 * Copyright github.com/arsLan4k1390, 2022-2026.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.telegram.messenger.FileLog
import com.th3nekit.finegram.core.configs.FinegramChatsConfig
import com.th3nekit.finegram.core.configs.FinegramDebugConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.roundToInt

object AudioEnhance {

    fun getAudioSource(): Int = when (FinegramDebugConfig.audioSource) {
        FinegramDebugConfig.AUDIO_SOURCE_CAMCORDER -> MediaRecorder.AudioSource.CAMCORDER
        FinegramDebugConfig.AUDIO_SOURCE_MIC -> MediaRecorder.AudioSource.MIC
        FinegramDebugConfig.AUDIO_SOURCE_REMOTE_SUBMIX -> MediaRecorder.AudioSource.REMOTE_SUBMIX
        FinegramDebugConfig.AUDIO_SOURCE_UNPROCESSED -> MediaRecorder.AudioSource.UNPROCESSED
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_CALL -> MediaRecorder.AudioSource.VOICE_CALL
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_COMMUNICATION -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_DOWNLINK -> MediaRecorder.AudioSource.VOICE_DOWNLINK
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_PERFORMANCE -> MediaRecorder.AudioSource.VOICE_PERFORMANCE
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_RECOGNITION -> MediaRecorder.AudioSource.VOICE_RECOGNITION
        FinegramDebugConfig.AUDIO_SOURCE_VOICE_UPLINK -> MediaRecorder.AudioSource.VOICE_UPLINK
        else -> MediaRecorder.AudioSource.DEFAULT
    }

    private fun useStereoMode(): Boolean = FinegramChatsConfig.recordInStereo
    private fun useMultiMic(): Boolean = FinegramChatsConfig.recordMultiMic

    @JvmStatic
    fun outputChannels(recorder: AudioRecord): Int =
        if (useMultiMic() && useStereoMode() && recorder.channelCount >= 2) 2 else 1

    @JvmStatic
    @JvmOverloads
    @SuppressLint("MissingPermission")
    fun createRecorder(sampleRate: Int, monoBufferSize: Int, preferStereo: Boolean = useMultiMic()): AudioRecord {
        val source = getAudioSource()
        if (preferStereo) {
            val stereo = try {
                val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBufferSize > 0) {
                    AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBufferSize, monoBufferSize * 2))
                } else {
                    null
                }
            } catch (e: Exception) {
                FileLog.e(e)
                null
            }
            if (stereo != null) {
                if (stereo.state == AudioRecord.STATE_INITIALIZED && stereo.channelCount == 2) return stereo
                stereo.release()
            }
        }
        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBufferSize, monoBufferSize))
    }

    @JvmStatic
    @SuppressLint("MissingPermission")
    fun createStartedRecorder(sampleRate: Int, monoBufferSize: Int): AudioRecord {
        var preferStereo = useMultiMic()
        while (true) {
            val recorder = createRecorder(sampleRate, monoBufferSize, preferStereo)
            try {
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Voice capture did not start" }
                return recorder
            } catch (e: RuntimeException) {
                val retryMono = preferStereo && recorder.channelCount == 2
                com.th3nekit.finegram.camera.AudioCaptureLifecycle.release(recorder)
                if (!retryMono) throw e
                FileLog.e(e)
                preferStereo = false
            }
        }
    }

    class MonoMixer {
        private var tmp: ByteBuffer? = null
        private var lastRecorder: AudioRecord? = null
        private var gainA = 0.5f
        private var gainB = 0.5f
        private var energyA = 0f
        private var energyB = 0f

        @JvmOverloads
        fun read(recorder: AudioRecord, out: ByteBuffer, maxBytes: Int, keepStereo: Boolean = false): Int {
            if (recorder.channelCount < 2 || keepStereo) {
                return com.th3nekit.finegram.camera.AudioCaptureLifecycle.read(recorder, out, maxBytes)
            }
            if (recorder !== lastRecorder) {
                lastRecorder = recorder
                gainA = 0.5f; gainB = 0.5f
                energyA = 0f; energyB = 0f
            }

            val need = maxBytes * 2
            var t = tmp
            if (t == null || t.capacity() < need) {
                t = ByteBuffer.allocateDirect(need).order(ByteOrder.nativeOrder())
                tmp = t
            }
            t!!.clear()
            val r = com.th3nekit.finegram.camera.AudioCaptureLifecycle.read(recorder, t, need)
            if (r <= 0) return r
            val frames = r / 4
            if (frames == 0) return 0
            t.position(0)
            t.limit(r)
            val inp = t.asShortBuffer()

            var dA = 0L
            var dB = 0L
            var prevA = inp.get(0).toInt()
            var prevB = inp.get(1).toInt()
            for (i in 0 until frames) {
                val a = inp.get(i * 2).toInt()
                val b = inp.get(i * 2 + 1).toInt()
                val da = a - prevA
                val db = b - prevB
                dA += da.toLong() * da
                dB += db.toLong() * db
                prevA = a
                prevB = b
            }

            val rate = recorder.sampleRate.toFloat()
            val e = 1f - exp(-(frames / rate) / 0.2f)
            val g = 1f - exp(-1f / (rate * 0.01f))
            energyA += (dA.toFloat() / frames - energyA) * e
            energyB += (dB.toFloat() / frames - energyB) * e

            var targetA = 0.5f
            var targetB = 0.5f
            if (energyA + energyB > SILENCE) {
                if (energyA < energyB * RATIO) {
                    targetA = 0f; targetB = 1f
                } else if (energyB < energyA * RATIO) {
                    targetA = 1f; targetB = 0f
                }
            }

            val o = out.duplicate()
            o.clear()
            for (i in 0 until frames) {
                gainA += (targetA - gainA) * g
                gainB += (targetB - gainB) * g
                val s = (inp.get(i * 2) * gainA + inp.get(i * 2 + 1) * gainB)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                o.put(i * 2, (s and 0xFF).toByte())
                o.put(i * 2 + 1, ((s shr 8) and 0xFF).toByte())
            }
            return frames * 2
        }

        private companion object {
            const val RATIO = 0.1f
            const val SILENCE = 2000f
        }
    }

}

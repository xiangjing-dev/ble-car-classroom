package com.example.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * 手机本地喇叭音效合成器（AudioTrack 实时合成，无需外部音频文件）。
 * 支持 3 种音色：
 * - "single": 单音（440Hz）
 * - "dual": 双音（410Hz + 510Hz 汽车双音喇叭）
 * - "short": 短促（高频双促鸣音）
 */
class HornSynthesizer(private val scope: CoroutineScope) {

    private var playJob: Job? = null

    fun startHorn(tone: String) {
        stopHorn()
        playJob = scope.launch(Dispatchers.Default) {
            try {
                val sampleRate = 24000
                val chunkSamples = sampleRate / 20 // 50ms per chunk
                val minBufSize = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(chunkSamples * 2)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                val buffer = ShortArray(chunkSamples)
                var sampleIndex = 0L

                try {
                    while (isActive) {
                        for (i in 0 until chunkSamples) {
                            val t = sampleIndex.toDouble() / sampleRate
                            val sampleValue = when (tone) {
                                "single" -> {
                                    // 单音 440Hz + 少量泛音
                                    0.75 * sin(2.0 * PI * 440.0 * t) +
                                        0.25 * sin(2.0 * PI * 880.0 * t)
                                }
                                "short" -> {
                                    // 短促：每 120ms 断续蜂鸣
                                    val cycle = (t * 1000.0).toInt() % 180
                                    if (cycle < 90) {
                                        0.8 * sin(2.0 * PI * 587.33 * t)
                                    } else {
                                        0.0
                                    }
                                }
                                else -> {
                                    // 默认双音喇叭 (410Hz + 510Hz + 谐波)
                                    0.45 * sin(2.0 * PI * 410.0 * t) +
                                        0.45 * sin(2.0 * PI * 510.0 * t) +
                                        0.10 * sin(2.0 * PI * 820.0 * t)
                                }
                            }
                            buffer[i] = (sampleValue * 18000).toInt()
                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                .toShort()
                            sampleIndex++
                        }
                        track.write(buffer, 0, buffer.size)
                    }
                } finally {
                    try {
                        track.stop()
                        track.release()
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
                // 忽略音频设备不可用异常，绝不崩溃
            }
        }
    }

    fun playShortBurst(tone: String, durationMs: Long = 260L) {
        stopHorn()
        playJob = scope.launch(Dispatchers.Default) {
            try {
                val sampleRate = 24000
                val totalSamples = ((sampleRate * durationMs) / 1000L).toInt().coerceAtLeast(1000)
                val buffer = ShortArray(totalSamples)
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate
                    val v = when (tone) {
                        "single" -> 0.8 * sin(2.0 * PI * 440.0 * t)
                        "short" -> {
                            val ms = (t * 1000.0).toInt()
                            if (ms in 0..90 || ms in 130..220) {
                                0.85 * sin(2.0 * PI * 587.33 * t)
                            } else 0.0
                        }
                        else -> 0.48 * sin(2.0 * PI * 410.0 * t) + 0.48 * sin(2.0 * PI * 510.0 * t)
                    }
                    buffer[i] = (v * 18000).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(totalSamples * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(buffer, 0, buffer.size)
                track.play()
                kotlinx.coroutines.delay(durationMs + 50L)
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stopHorn() {
        playJob?.cancel()
        playJob = null
    }
}

/*
 * This file is part of IRIS Music.
 * Copyright (C) 2026 WWRJ
 *
 * IRIS Music is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.iris.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp

/**
 * 增强余量（v5.0.2）：任一增强（动态范围 / 虚拟环绕 / 宽场 / 虚拟低音）开启时，
 * 在链头先让出 [HEADROOM_DB] 的余量，由 [SafeLimiter] 在链尾补回并前瞻限幅。
 *
 * 根因：链路是 16 位 PCM，每级增强超过 0.95 就各自软限幅。离线模拟（全 25）
 * 1–2% 的采样在进入防失真之前就已饱和，全 100 时宽场一级达 17%——
 * 失真在中途已经写死，末端限幅救不回来。让出余量后中途饱和降到 0。
 *
 * 链头降、链尾补共用 [target]（按缓冲锁存）和相同的平滑时间常数，
 * 开关增强时两端同步过渡，整体音量不跳。
 */
@OptIn(UnstableApi::class)
object Headroom : BaseAudioProcessor() {

    const val HEADROOM_DB = 6f
    /** 链头增益：0.5012（−6dB） */
    val PRE: Float = Math.pow(10.0, -HEADROOM_DB / 20.0).toFloat()

    /** 任一会抬电平的增强开着 */
    fun wanted(): Boolean =
        RangeEnhancer.enabled || VirtualSurround.enabled || SpatialWide.enabled || VirtualBass.enabled

    /** 本缓冲锁存的目标链头增益（PRE 或 1），链尾按它补回 */
    @Volatile var target: Float = 1f
        private set

    /** 平滑时间常数（秒），链尾用同一个值 */
    const val RAMP_SEC = 0.05f

    private var gain = 1f
    private var coef = 0f
    private var designedRate = 0

    fun rampCoef(sampleRate: Int): Float =
        1f - exp(-1f / (RAMP_SEC * sampleRate.coerceAtLeast(8000)))

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val e = inputAudioFormat.encoding
        if (e != C.ENCODING_PCM_16BIT && e != C.ENCODING_PCM_FLOAT) return AudioFormat.NOT_SET
        if (inputAudioFormat.channelCount < 1) return AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush() {
        // seek / 切歌：直接落位，不做过渡
        target = if (wanted()) PRE else 1f
        gain = target
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val t = if (wanted()) PRE else 1f
        target = t
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
        if (t == 1f && gain == 1f) return

        val format = inputAudioFormat
        val channels = format.channelCount
        val is16 = format.encoding == C.ENCODING_PCM_16BIT
        if (designedRate != format.sampleRate) {
            designedRate = format.sampleRate
            coef = rampCoef(format.sampleRate)
        }
        val bpf = channels * (if (is16) 2 else 4)
        var i = 0
        while (i + bpf <= remaining) {
            gain += coef * (t - gain)
            if (kotlin.math.abs(gain - t) < 1e-5f) gain = t
            for (c in 0 until channels) {
                if (is16) {
                    val o = i + c * 2
                    out.putShort(o, (out.getShort(o) * gain).toInt().coerceIn(-32768, 32767).toShort())
                } else {
                    val o = i + c * 4
                    out.putFloat(o, out.getFloat(o) * gain)
                }
            }
            i += bpf
        }
    }
}

/*
 * IRIS Music Haptics Core
 * Copyright (C) 2026 WWRJ
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.wwrj3321.irismusic.haptics

import kotlin.math.exp
import kotlin.math.tanh

/**
 * 音乐触感的节拍检测器：纯 Kotlin，不依赖 Android，不读偏好设置，不碰马达。
 *
 * 输入：每个分析帧（hop，约 11.6ms）一组 [Frame]——低音包络 dB、全频 dB、宽频谱通量、高频谱通量、相对响度。
 * 输出：[Beat] 列表（底鼓 / 中频 / 高频），带力度、幅度系数和建议时长；什么时候震、怎么震由调用方决定。
 *
 * 检测延后一帧（要看候选帧后一帧才能确认是局部峰），所以 push 第 n 帧返回的是第 n−1 帧的起拍。
 * 时间全部用流内时间（帧号 × 帧长），同样的输入一定得到同样的输出，可离线回放、可单测。
 *
 * 规则（来自 IRIS Music v5.0 r6–r18 的实测迭代）：
 * 1. 底鼓：低音 dB 包络 2 帧上升量须为局部峰，且达到近期大击打典型上升量 pk 的 [Config.sensitivity] 对应比例；
 *    上升不够猛时须有宽频起拍旁证，否则多半是贝斯换音。底鼓优先，会撤销 60ms 内排队的中高频。
 * 2. 宽频节奏（扫弦/钢琴/军鼓/镲）：谱通量局部峰须达近期 pk 的比例并高于背景均值 2 倍；
 *    底鼓后 110ms、任一击后 120ms 内不补位。高频通量占优判为 HIGH（脆），否则 MID。
 * 3. 整体比近期峰值低 12dB 视为安静段，不出拍；复位后 50 帧预热只积累基线。
 */
class BeatDetector(var config: Config = Config()) {

    /** 可调参数。全部是数值，没有存储；默认值即 IRIS Music 的出厂手感 */
    data class Config(
        /** 触发灵敏度 1–10，5 为默认，越大越容易出拍 */
        val sensitivity: Int = 5,
        /** false 时只出底鼓（例如只需要封面随底鼓跳动、不需要震动） */
        val emitMidHigh: Boolean = true,
        /** 自适应时长：true 时时长随力度变化，否则固定 [fixedDurationMs] */
        val adaptiveDuration: Boolean = false,
        val fixedDurationMs: Int = 20,
    )

    /** 一个分析帧的特征（由频谱分析器提供） */
    data class Frame(
        val kickDb: Float,
        val totalDb: Float,
        val flux: Float,
        val fluxHigh: Float,
        /** 当前段落相对长期平均的响度（dB），用来让副歌震得比主歌重 */
        val relativeLoudnessDb: Float = 0f,
    )

    enum class Kind { LOW, MID, HIGH }

    data class Beat(
        val kind: Kind,
        /** 起拍所在帧号（push 计数，从 0 起） */
        val frame: Long,
        /** 起拍的流内时间（ms） */
        val timeMs: Float,
        /** 检测力度 0–1 */
        val strength: Float,
        /** 建议幅度系数 0.2–1（已含段落响度加权） */
        val amplitude: Float,
        /** 建议基础时长（ms）；底鼓的拖尾加长见 [sustainExtraMs] */
        val durationMs: Int,
        /** 底鼓到来时，调用方应撤销仍在排队的上一个中高频拍 */
        val cancelsPendingMidHigh: Boolean,
    )

    private val kick = FloatArray(RING)
    private val total = FloatArray(RING)
    private val fluxR = FloatArray(RING)
    private val fluxHighR = FloatArray(RING)
    private val loud = FloatArray(RING)

    /** 已推入的帧数 */
    var frameCount = 0L
        private set

    private var lowPk = 0f
    private var fluxPk = 0f
    private var fluxMean = 0f
    private var refTotal = -200f
    private var lowAtMs = NEVER
    private var anyAtMs = NEVER
    private var midHighAtMs = NEVER
    private var warmup = 0

    fun reset() {
        frameCount = 0L
        lowPk = 0f; fluxPk = 0f; fluxMean = 0f
        refTotal = -200f
        lowAtMs = NEVER; anyAtMs = NEVER; midHighAtMs = NEVER
        warmup = 0
    }

    private fun r(a: FloatArray, f: Long) = a[(f % RING).toInt()]

    /**
     * 推入一帧，返回因此确认的起拍（0 或 1 个）。
     * [frameMs] 为帧长（hop / 采样率），随采样率变化，通常 11.6ms。
     */
    fun push(frame: Frame, frameMs: Float): Beat? {
        val f = frameCount
        val slot = (f % RING).toInt()
        kick[slot] = frame.kickDb; total[slot] = frame.totalDb
        fluxR[slot] = frame.flux; fluxHighR[slot] = frame.fluxHigh
        loud[slot] = frame.relativeLoudnessDb
        frameCount++
        return if (f >= 4) process(f, frameMs) else null
    }

    /** 从 [onset] 帧起低音包络维持在峰值 −6dB 内的帧数（上限 20，≈230ms），只能看已推入的帧 */
    fun sustainFrames(onset: Long): Int {
        val cur = frameCount - 1
        if (onset < 0 || cur - onset >= RING - 1) return 0
        val pk = r(kick, onset)
        var n = 0
        while (n < 20 && onset + n <= cur && r(kick, onset + n) > pk - 6f) n++
        return n
    }

    /** 底鼓拖尾加长（ms，0–15）：808 长尾给到更长的"咚——"。在起拍之后若干帧（输出延迟期间）调用 */
    fun sustainExtraMs(onset: Long): Int =
        ((sustainFrames(onset) * 2.5f - 10f) * 0.5f).coerceIn(0f, 15f).toInt()

    private fun amplitude(strength: Float, relLoudDb: Float): Float {
        val st = tanh(strength * AMP_CURVE)
        val adj = (relLoudDb * LOUDNESS_GAIN_PER_DB).coerceIn(LOUDNESS_ADJ_MIN, LOUDNESS_ADJ_MAX)
        return (AMP_MIN + (1f - AMP_MIN) * st + adj).coerceIn(0.2f, 1f)
    }

    private fun process(f: Long, fm: Float): Beat? {
        val cfg = config
        val sens = cfg.sensitivity.coerceIn(1, 10)
        val live = warmup >= WARMUP_FRAMES
        if (!live) warmup++
        val onset = f - 1
        val onsetMs = onset * fm
        val kickDb = r(kick, onset)
        val totDb = r(total, onset)
        refTotal = maxOf(refTotal - fm / 1000f, totDb)

        // 低音上升量（候选帧 onset 的 2 帧差，须为局部峰），更新 lowPk
        lowPk *= exp(-fm / LOW_PK_DECAY_MS)
        val r0 = r(kick, onset) - r(kick, onset - 2)
        val rp = r(kick, onset - 1) - r(kick, onset - 3)
        val rn = r(kick, f) - r(kick, f - 2)
        val rL = if (r0 < rp || r0 < rn || r0 <= 0f) -1f else r0
        if (rL > 0f) { val rc = minOf(rL, 26f); if (rc > lowPk) lowPk += 0.3f * (rc - lowPk) }

        // 宽频通量
        val fo = r(fluxR, onset)
        val fluxPeak = fo > 0f && fo >= r(fluxR, onset - 1) && fo >= r(fluxR, f)
        fluxPk *= exp(-fm / FLUX_PK_DECAY_MS)
        fluxMean += 0.02f * (fo - fluxMean)
        if (fluxPeak && fo > fluxPk) fluxPk += 0.3f * (minOf(fo, 4f * fluxPk.coerceAtLeast(1e-3f)) - fluxPk)

        if (!live || totDb < refTotal - 12f) return null
        val ratio = 0.55f + (5 - sens) * 0.03f
        val relLoud = r(loud, onset)

        // ---- 底鼓 ----
        var lowOk = rL >= maxOf(7f, ratio * lowPk) && kickDb >= totDb - 15f && onsetMs - lowAtMs >= 170f
        if (lowOk && rL < LOW_STRONG * lowPk) {
            var near = 0f
            for (k in onset - 2..f) near = maxOf(near, r(fluxR, k))
            lowOk = near >= LOW_FLUX_GATE * fluxPk
        }
        if (lowOk) {
            val rel = ((rL / lowPk.coerceAtLeast(1f) - ratio) / 0.6f).coerceIn(0f, 1f)
            val weight = ((kickDb - totDb + 12f) / 12f).coerceIn(0f, 1f)
            val s = 0.5f * rel + 0.5f * weight
            val cancel = onsetMs - midHighAtMs < 60f
            lowAtMs = onsetMs; anyAtMs = onsetMs
            val dur = if (cfg.adaptiveDuration) (18f * (0.7f + 0.3f * s)).toInt() else cfg.fixedDurationMs
            return Beat(Kind.LOW, onset, onsetMs, s, amplitude(s, relLoud), dur, cancel)
        }
        if (!cfg.emitMidHigh) return null

        // ---- 宽频节奏 ----
        if (onsetMs - lowAtMs < 110f || onsetMs - anyAtMs < 120f) return null
        val rf = FLUX_RATIO + (5 - sens) * 0.03f
        if (!fluxPeak || fo < rf * fluxPk || fo < FLUX_MEAN_MULT * fluxMean) return null
        val rel = fo / fluxPk.coerceAtLeast(1e-4f)
        val s = (0.8f * (rel - rf) / 0.5f + 0.4f).coerceIn(0.3f, 1f)
        val isHigh = r(fluxHighR, onset) > 1.3f * fo
        anyAtMs = onsetMs; midHighAtMs = onsetMs
        val dur = if (cfg.adaptiveDuration) ((if (isHigh) 6f else 11f) * (0.7f + 0.3f * s)).toInt() else cfg.fixedDurationMs
        return Beat(if (isHigh) Kind.HIGH else Kind.MID, onset, onsetMs, s, amplitude(s, relLoud), dur, false)
    }

    companion object {
        /** 环形缓冲长度（帧），需覆盖输出延迟 + 拖尾回看（≈1.5s） */
        const val RING = 128
        private const val NEVER = -1_000_000f
        private const val WARMUP_FRAMES = 50
        private const val LOW_PK_DECAY_MS = 10_000f
        /** r18：10s → 4s，段落变轻后 4s 内适应 */
        private const val FLUX_PK_DECAY_MS = 4_000f
        private const val FLUX_RATIO = 0.55f
        private const val FLUX_MEAN_MULT = 2.0f
        private const val LOW_FLUX_GATE = 0.30f
        private const val LOW_STRONG = 0.95f
        private const val AMP_MIN = 0.35f
        private const val AMP_CURVE = 2.4f
        private const val LOUDNESS_GAIN_PER_DB = 0.04f
        private const val LOUDNESS_ADJ_MIN = -0.30f
        private const val LOUDNESS_ADJ_MAX = 0.28f
    }
}

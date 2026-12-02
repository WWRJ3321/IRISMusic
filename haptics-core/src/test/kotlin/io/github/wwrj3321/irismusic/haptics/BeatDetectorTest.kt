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

import io.github.wwrj3321.irismusic.haptics.BeatDetector.Frame
import io.github.wwrj3321.irismusic.haptics.BeatDetector.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 用合成节拍验证检测器：纯 JVM，不需要手机 */
class BeatDetectorTest {

    private val fm = 512f * 1000f / 44100f // 11.61ms

    /** 合成一段音乐特征：kicks / snares 为起拍时间（ms），level 为整体电平偏移（dB） */
    private fun synth(
        durMs: Float,
        kicks: List<Float> = emptyList(),
        snares: List<Float> = emptyList(),
        bright: Boolean = false,
        level: (Float) -> Float = { 0f },
    ): List<Frame> {
        val n = (durMs / fm).toInt()
        val kickF = kicks.map { (it / fm).toInt() }.toSet()
        val snareF = snares.map { (it / fm).toInt() }.toSet()
        val out = ArrayList<Frame>(n)
        var kick = -45f
        for (i in 0 until n) {
            val lv = level(i * fm)
            kick = when {
                i in kickF -> -20f
                (i - 1) in kickF -> -10f
                else -> maxOf(-45f, kick - 1.5f)
            }
            val flux = when {
                i in snareF || (i - 1) in kickF -> 1.0f
                else -> 0.05f
            }
            val fluxHigh = if (bright && i in snareF) 2.0f else flux * 0.5f
            out += Frame(
                kickDb = kick + lv,
                // 乐曲铺底 −12dB，底鼓峰值处全频 −8dB
                totalDb = maxOf(-12f, kick + 2f) + lv,
                flux = flux,
                fluxHigh = fluxHigh,
            )
        }
        return out
    }

    private fun run(frames: List<Frame>, cfg: BeatDetector.Config = BeatDetector.Config()): List<BeatDetector.Beat> {
        val d = BeatDetector(cfg)
        return frames.mapNotNull { d.push(it, fm) }
    }

    private fun grid(fromMs: Float, toMs: Float, stepMs: Float, offset: Float = 0f) =
        generateSequence(fromMs + offset) { it + stepMs }.takeWhile { it < toMs }.toList()

    @Test fun steadyKickIsFoundOnEveryBeat() {
        val kicks = grid(1000f, 9000f, 500f)
        val beats = run(synth(10000f, kicks))
        val lows = beats.filter { it.kind == Kind.LOW }
        assertEquals(kicks.size, lows.size)
        // 起拍时间与真实鼓点相差不超过 2 帧
        lows.zip(kicks).forEach { (b, k) -> assertTrue("${b.timeMs} vs $k", abs(b.timeMs - k) <= 2 * fm + 1f) }
        assertTrue(lows.all { it.amplitude in 0.2f..1f && it.strength in 0f..1f })
    }

    @Test fun silenceAndSteadyToneGiveNothing() {
        assertTrue(run(synth(5000f)).isEmpty())
    }

    @Test fun warmupSuppressesStartupTransient() {
        // 一开播就有的鼓（前 0.58s 预热期内）不出拍
        val beats = run(synth(1500f, kicks = listOf(100f, 300f)))
        assertTrue(beats.isEmpty())
    }

    @Test fun quietPassageAfterLoudSectionStaysStill() {
        val kicks = grid(1000f, 12000f, 500f)
        // 6s 后整体掉 20dB：近期峰值 −12dB 以下视为安静段
        val beats = run(synth(12000f, kicks) { t -> if (t > 6000f) -20f else 0f })
        val quiet = beats.filter { it.timeMs in 6100f..9000f }
        assertTrue("quiet beats: ${quiet.size}", quiet.isEmpty())
        assertTrue(beats.any { it.timeMs < 6000f })
    }

    @Test fun snareBetweenKicksIsMidAndBrightIsHigh() {
        val kicks = grid(1000f, 9000f, 500f)
        val snares = grid(1000f, 9000f, 500f, offset = 250f)
        val mids = run(synth(10000f, kicks, snares)).filter { it.kind == Kind.MID }
        assertTrue("mid ${mids.size}", mids.size >= snares.size - 2)
        val highs = run(synth(10000f, kicks, snares, bright = true)).filter { it.kind == Kind.HIGH }
        assertTrue("high ${highs.size}", highs.size >= snares.size - 2)
    }

    @Test fun lowOnlyModeEmitsNoMidHigh() {
        val kicks = grid(1000f, 9000f, 500f)
        val snares = grid(1000f, 9000f, 500f, offset = 250f)
        val beats = run(synth(10000f, kicks, snares), BeatDetector.Config(emitMidHigh = false))
        assertTrue(beats.isNotEmpty() && beats.all { it.kind == Kind.LOW })
    }

    @Test fun nothingCloserThanGapAfterKick() {
        // 军鼓紧贴底鼓 60ms 后：在 110ms 补位窗内，不应出 MID
        val kicks = grid(1000f, 9000f, 500f)
        val snares = kicks.map { it + 60f }
        val beats = run(synth(10000f, kicks, snares))
        val sorted = beats.sortedBy { it.timeMs }
        sorted.zipWithNext().forEach { (a, b) -> assertTrue(b.timeMs - a.timeMs >= 110f - 1f) }
    }

    @Test fun deterministicAfterReset() {
        val frames = synth(8000f, grid(1000f, 8000f, 430f), grid(1200f, 8000f, 430f))
        val d = BeatDetector()
        val a = frames.mapNotNull { d.push(it, fm) }
        d.reset()
        val b = frames.mapNotNull { d.push(it, fm) }
        assertEquals(a, b)
    }

    @Test fun higherSensitivityNeverFindsFewer() {
        // 强弱交替的鼓：弱拍只有强拍上升量的一半
        val n = (10000f / fm).toInt()
        val strong = grid(1000f, 10000f, 500f).map { (it / fm).toInt() }.toSet()
        val weak = grid(1250f, 10000f, 500f).map { (it / fm).toInt() }.toSet()
        var k = -45f
        val frames = (0 until n).map { i ->
            k = when {
                i in strong -> -20f; (i - 1) in strong -> -10f
                i in weak -> -38f; (i - 1) in weak -> -30f
                else -> maxOf(-45f, k - 1.5f)
            }
            val fl = if ((i - 1) in strong || (i - 1) in weak) 1f else 0.05f
            Frame(k, maxOf(-12f, k + 2f), fl, fl * 0.5f)
        }
        val lo = run(frames, BeatDetector.Config(sensitivity = 1)).size
        val hi = run(frames, BeatDetector.Config(sensitivity = 10)).size
        assertTrue("lo=$lo hi=$hi", hi >= lo)
    }

    @Test fun sustainExtendsLongKick() {
        val d = BeatDetector()
        val frames = synth(3000f, listOf(1500f))
        var beat: BeatDetector.Beat? = null
        // 只推到起拍后 ~320ms（真实场景在输出延迟到点时回看），再往后环形缓冲会被覆盖
        for (fr in frames) {
            d.push(fr, fm)?.let { beat = it }
            if (beat != null && d.frameCount - beat!!.frame > 28) break
        }
        val b = beat!!
        // 衰减 1.5dB/帧 → 峰值 −6dB 内约 4–5 帧，拖尾加长为 0
        assertEquals(0, d.sustainExtraMs(b.frame))
        assertTrue(d.sustainFrames(b.frame) in 3..6)
    }
}

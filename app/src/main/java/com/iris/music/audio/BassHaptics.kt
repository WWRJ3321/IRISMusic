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

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 低音马达震动（beta · 多维听感）：低频能量超过阈值时让马达轻轻跟一下。
 *
 * 与 [com.iris.music.ui.Haptics] 的分工：
 * - Haptics 管 UI 触感（点击/滚动），走系统预设波形；
 * - 这里管"音乐触感"，幅度按低频电平连续调制，跟鼓点强弱有关。
 *
 * 分层（r21）：起拍检测在纯 Kotlin 的 [io.github.wwrj3321.irismusic.haptics.BeatDetector]，
 * 这里只做 Android 一侧——读 SpectrumAnalyzer 的帧、按输出延迟排时间、选触感原语驱动马达、读写偏好。
 */
object BassHaptics {

    const val KEY_ENABLED = "bass_haptics_enabled"
    const val KEY_INTENSITY = "bass_haptics_intensity"
    /** r18d：连续强度 0–100（取代三档 KEY_INTENSITY，旧值迁移：0→20 1→55 2→100） */
    const val KEY_STRENGTH = "bass_haptics_strength"
    fun migrateStrength(prefs: android.content.SharedPreferences): Int =
        if (prefs.contains(KEY_STRENGTH)) prefs.getInt(KEY_STRENGTH, 55).coerceIn(0, 100)
        else when (prefs.getInt(KEY_INTENSITY, 1)) { 0 -> 20; 2 -> 100; else -> 55 }
    /** 单次震动时长（ms），1-30，默认 20 */
    const val KEY_PULSE_MS = "bass_haptics_pulse_ms"
    /** 触发灵敏度 1-10，越大越容易触发 */
    const val KEY_SENSITIVITY = "bass_haptics_sensitivity"
    /** 低音截止频率（Hz）：多少 Hz 以下算作低音（走底鼓闷震），可调 120–320 */
    const val KEY_LOW_CUTOFF = "bass_haptics_low_cutoff"
    const val PREFS = "iris_prefs"

    @Volatile
    var enabled: Boolean = false
        private set

    /** r14：封面随节拍跳动。与震动开关相互独立——只借用同一套底鼓检测，不震马达。 */
    const val KEY_COVER_BEAT = "cover_beat_pulse"
    @Volatile
    var coverBeat: Boolean = false
        private set

    /** 检测器是否需要运行：震动或封面跳动任一开启 */
    val detecting: Boolean get() = enabled || coverBeat

    /**
     * 底鼓事件序号：每命中一下底鼓 +1，在与震动相同的「输出延迟后」时刻发出（声画对齐）。
     * UI 只在协程里 collect 它驱动 Animatable，不进 PlayerUiState、不触发重组。
     */
    private val _kick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val kick: kotlinx.coroutines.flow.StateFlow<Long> = _kick

    /**
     * 震动强度档位：0=轻点 1=标准 2=重击。
     * 幅度直接指定（60/150/255），不用系统预定义 EFFECT_*——
     * 部分厂商 ROM 对预设波形映射非标准（实测有轻档反而重的机器）。
     */
    @Volatile
    var intensity: Int = 55
        private set
    /** 强度 0–1 线性插值 */
    private fun lerpS(level: Int, lo: Float, hi: Float) = lo + (hi - lo) * (level.coerceIn(0, 100) / 100f)

    /** 单次震动时长 ms，默认 20 */
    @Volatile
    var pulseMs: Int = 20
        private set

    /** 触发灵敏度 1-10：越大起拍阈值越低，越容易触发。默认 5（对应原 ONSET_DELTA 0.18）。自适应下作为基准 */
    @Volatile
    var sensitivity: Int = 5
        private set

    /** 低音截止频率（Hz）：多少 Hz 以下算作低音。默认 250，可调 120–320 */
    @Volatile
    var lowCutoffHz: Int = 250
        private set

    /** 自适应：开启后单次震动时长与触发灵敏度跟随音乐实时变化，忽略手动档位 */
    const val KEY_ADAPTIVE = "bass_haptics_adaptive"

    @Volatile
    var adaptive: Boolean = false
        private set

    /** 鼓点类型：决定用哪种触感原语（脆/中/闷）与节流间隔 */
    private enum class Hit { LOW, MID, HIGH }

    // v5.0 r4：检测 + 震动挪到独立线程。旧版在主线程 8ms 轮询一次并在主线程发 vibrate（Binder 调用），
    // 播放期间每秒 125 次挤占 UI 帧；界面一忙（切布局、滚列表）震动就跟着迟到、扎堆。
    private val handler: Handler by lazy {
        val t = android.os.HandlerThread("iris-haptics", android.os.Process.THREAD_PRIORITY_DISPLAY)
        t.start(); Handler(t.looper)
    }
    private val fireToken = Any()
    private var appContext: Context? = null
    private var btCheckedAt = 0L
    private var btOut = false

    /** 用户同步微调（ms，−250…+250，正值 = 震动更晚） */
    const val KEY_SYNC_OFFSET = "bass_haptics_sync_offset"
    @Volatile
    var syncOffsetMs: Int = 0
        private set
    fun setSyncOffsetMs(ms: Int) { syncOffsetMs = ms.coerceIn(-250, 250) }

    /**
     * 声画（声触）对齐：频谱旁路挂在音频链末端，PCM 在这里被分析时还要先进 AudioTrack 缓冲
     * （ExoPlayer 默认约 250ms）才真正出声，所以旧版的震动整体比鼓点早——手先到、耳后到。
     * 这里按输出延迟把每一下往后推：扬声器/有线约 320ms，蓝牙约 480ms（r4.1 实机反馈仍偏早，从 230/400 上调），叠加用户微调。
     */
    private fun outputDelayMs(): Long {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - btCheckedAt > 3000L) {
            btCheckedAt = now
            btOut = runCatching {
                val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.any {
                    it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == 26 /* TYPE_BLE_HEADSET */ || it.type == 27 /* TYPE_BLE_SPEAKER */
                } ?: false
            }.getOrDefault(false)
        }
        val base = if (btOut) 480 else 320
        return (base + syncOffsetMs).coerceAtLeast(0).toLong()
    }

    private fun scheduleFire(block: () -> Unit) {
        handler.postAtTime(block, fireToken, android.os.SystemClock.uptimeMillis() + outputDelayMs())
    }
    private var vibrator: Vibrator? = null
    /** 上次处理到的分析帧序号，避免同一 FFT 帧被轮询重复消费 */
    private var lastFrame = 0L

    /** 纯 Kotlin 检测器（io.github.wwrj3321.irismusic.haptics）：这里只负责喂帧、排时间、驱动马达 */
    private val detector = io.github.wwrj3321.irismusic.haptics.BeatDetector()
    /** 检测器帧号 → SpectrumAnalyzer 帧号 的偏移（每次复位后重新对齐） */
    private var frameBase = 0L
    private var pendingMh: Runnable? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        syncOffsetMs = prefs.getInt(KEY_SYNC_OFFSET, 0).coerceIn(-250, 250)
        enabled = prefs.getBoolean(KEY_ENABLED, false)
        coverBeat = prefs.getBoolean(KEY_COVER_BEAT, false)
        intensity = migrateStrength(prefs)
        pulseMs = prefs.getInt(KEY_PULSE_MS, 20).coerceIn(1, 30)
        sensitivity = prefs.getInt(KEY_SENSITIVITY, 5).coerceIn(1, 10)
        adaptive = prefs.getBoolean(KEY_ADAPTIVE, false)
        lowCutoffHz = prefs.getInt(KEY_LOW_CUTOFF, SpectrumAnalyzer.LOW_CUTOFF_DEFAULT_HZ).coerceIn(120, 320)
        SpectrumAnalyzer.setLowCutoffHz(lowCutoffHz)
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        refreshSidechain()
        if (detecting) startPolling()
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        applyDetecting()
    }

    /** 封面随节拍跳动开关（独立于震动） */
    fun setCoverBeat(value: Boolean) {
        coverBeat = value
        applyDetecting()
    }

    private fun applyDetecting() {
        refreshSidechain()
        if (detecting) startPolling() else {
            handler.removeCallbacks(poll)
            handler.removeCallbacksAndMessages(fireToken)
        }
    }

    fun setIntensity(level: Int) {
        intensity = level.coerceIn(0, 100)
    }

    /** 单次震动时长 ms，1-30 */
    fun setPulseMs(ms: Int) {
        pulseMs = ms.coerceIn(1, 30)
    }

    /** 触发灵敏度 1-10，越大越容易触发 */
    fun setSensitivity(level: Int) {
        sensitivity = level.coerceIn(1, 10)
    }

    /** 低音截止频率（Hz）：120–320，多少 Hz 以下算作低音走底鼓闷震 */
    fun setLowCutoffHz(hz: Int) {
        lowCutoffHz = hz.coerceIn(120, 320)
        SpectrumAnalyzer.setLowCutoffHz(lowCutoffHz)
    }

    /** 自适应开关：时长/灵敏度跟随音乐实时变化 */
    fun setAdaptive(value: Boolean) {
        adaptive = value
    }

    /** 选档预览：立刻用该档位波形震一下，让用户直接感受 */
    fun preview(level: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        firePulse(v, Hit.LOW, level.coerceIn(0, 100))
    }

    /**
     * 发一次触感。全部走系统预设脆震波形（EFFECT_TICK/CLICK/HEAVY_CLICK），
     * 与 UI 按钮同款手感——干脆、一击即止，"鼓一下震一下"的关键。
     * 力度与鼓点类型共同决定用哪一档预设：
     * - 类型基准：踩镲=TICK（最脆最轻）、军鼓=CLICK（脆实）、底鼓=HEAVY_CLICK（重脆）
     * - 自适应力度：弱拍降一档更轻、强拍升一档更重
     * - 强度档位 intensity：作为整体轻重偏移，任何模式都生效
     */
    private fun firePulse(
        v: Vibrator,
        hit: Hit = Hit.LOW,
        level: Int = intensity,
        durationMs: Int = pulseMs,
        ampFactor: Float = 1f
    ) {
        // 底鼓(LOW)：略长的低频闷震，用带幅度的 oneShot——落地"沉"且有回弹感，
        // 这是脆震给不了的质感。军鼓/踩镲(MID/HIGH)：系统预设脆震，干脆利落。
        if (hit == Hit.LOW) {
            fireLowThump(v, level, durationMs, ampFactor)
            return
        }
        // 军鼓/踩镲的脆震分三级降级，优先保"脆感"：
        //
        // 为什么不能用裸 oneShot：LRA 线性马达有质量惯性，需要约 10-20ms 才振得起来。
        // 上一版为了让时长档生效改走 oneShot，结果"短 4ms"档下马达还没动就结束了，
        // 脆震直接消失。厂商的 TICK/CLICK 之所以脆，是用了带主动刹车的整形波形。
        //
        // Composition 图元（API 30+）是唯一能同时做到"脆"和"有强弱"的 API：
        // 波形由厂商调校，scale 参数还能缩放力度。优先走它。
        val f = ampFactor.coerceIn(0f, 1f)
        // r18d：强度滑条直接决定整体量级（0.28→1.0），单拍力度只在其上浮动 ±，
        // 旧版三档被 0.4 下限和力度因子压扁，实测"没区别"。
        val levelScale = lerpS(level, 0.28f, 1f)
        val typeScale = if (hit == Hit.HIGH) 0.8f else 1f
        val dyn = 0.6f + 0.4f * f
        val scale = (levelScale * dyn * typeScale).coerceIn(0.2f, 1f)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primitive = if (hit == Hit.HIGH) {
                VibrationEffect.Composition.PRIMITIVE_TICK
            } else {
                VibrationEffect.Composition.PRIMITIVE_CLICK
            }
            val ok = runCatching {
                if (v.areAllPrimitivesSupported(primitive)) {
                    v.vibrate(
                        VibrationEffect.startComposition()
                            .addPrimitive(primitive, scale)
                            .compose()
                    )
                    true
                } else false
            }.getOrDefault(false)
            if (ok) return
        }
        // 预设脆震：没有图元支持的机器，脆感保住但没有力度层次
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effect = pickEffect(hit, level, ampFactor)
            val ok = runCatching {
                v.vibrate(VibrationEffect.createPredefined(effect)); true
            }.getOrDefault(false)
            if (ok) return
        }
        // 兜底 oneShot：时长必须给够 12ms 以上，否则 LRA 根本推不动。
        // 这里不再使用用户的时长档——太短的值在这条路径上等于静音。
        val base = lerpS(level, 70f, 255f)
        val amp = (base * (0.6f + 0.4f * f)).toInt().coerceIn(40, 255)
        val ms = if (hit == Hit.HIGH) 12L else 16L
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    /**
     * 底鼓落地：略长的低频闷震。
     * 时长比脆震长（自适应用传入 dur，手动用"单次震动时长"档，范围拉到 14–40ms），
     * 幅度按档位与力度，做出"咚——"的下坠回沉感而非"哒"的一点。
     */
    private fun fireLowThump(v: Vibrator, level: Int, durationMs: Int, ampFactor: Float) {
        val f = ampFactor.coerceIn(0f, 1f)
        val base = lerpS(level, 60f, 255f)
        // r18d：力度只在强度之上浮动，不再把弱档压到下限
        // 幅度下限 45：LRA 马达低于这个值基本推不动，设太低等于漏震。
        // 上一版放到 25 想拉开动态范围，结果弱击直接没感觉了。
        val amp = (base * (0.55f + 0.45f * f)).toInt().coerceIn(40, 255)
        // 底鼓时长：短档也要保底 8ms。马达有惯性，4ms 还没振起来就结束了，
        // 强弱对比要靠幅度做，不能靠把时长压到马达响应不了的区间。
        // r18d：强度也拉长/缩短底鼓时长（×0.7–1.4），比单靠幅度更能感到差别
        val ms = (durationMs * lerpS(level, 0.7f, 1.4f)).toInt().coerceIn(8, 60).toLong()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && v.hasAmplitudeControl() && ms > 28) {
                // 长低音（808 拖尾）：前段满幅、后段半幅，做出"咚——"的下沉回落
                val head = (ms * 0.55f).toLong()
                v.vibrate(VibrationEffect.createWaveform(
                    longArrayOf(head, ms - head), intArrayOf(amp, (amp * 0.5f).toInt().coerceAtLeast(45)), -1))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // 无幅度控制的机器：退而用最重的预设脆震，至少档位上区分开
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    /** 选预设波形档：0=TICK 1=CLICK 2=HEAVY_CLICK。仅用于军鼓/踩镲（底鼓走 oneShot 闷震）。 */
    private fun pickEffect(hit: Hit, level: Int, ampFactor: Float): Int {
        // 类型基准：踩镲最轻脆，军鼓中脆
        var lv = when (hit) { Hit.HIGH -> 0; else -> 1 }
        // 自适应：本拍力度上下浮动一档（弱拍更脆更轻，强拍更沉）
        if (adaptive) {
            lv += when {
                ampFactor < 0.55f -> -1
                ampFactor > 0.85f -> 1
                else -> 0
            }
        }
        // 强度档位作为整体轻重偏移（0 轻点整体降一档，2 重击整体升一档）
        lv += when { level < 34 -> -1; level > 70 -> 1; else -> 0 }
        return when (lv.coerceIn(0, 2)) {
            0 -> VibrationEffect.EFFECT_TICK
            1 -> VibrationEffect.EFFECT_CLICK
            else -> VibrationEffect.EFFECT_HEAVY_CLICK
        }
    }

    private fun refreshSidechain() {
        SpectrumAnalyzer.sidechainEnabled = SilenceSkipper.enabled || detecting
        SpectrumAnalyzer.hapticBands = detecting
    }

    private fun startPolling() {
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    private fun resetState() {
        lastFrame = 0L
        detector.reset()
        pendingMh = null
        // 暂停/切歌：还排在输出延迟里的震动作废，不在静音后补震
        handler.removeCallbacksAndMessages(fireToken)
    }

    // 检测规则与历次调参说明见 haptics-core 模块的 BeatDetector.kt。

    private fun ring(arr: FloatArray, f: Long): Float = arr[(f % SpectrumAnalyzer.RING).toInt()]

    private fun processFrame(v: Vibrator?, f: Long, cur: Long, now: Long) {
        val fm = SpectrumAnalyzer.frameMs
        // 帧不连续（落后太多被跳过）：检测器的历史已对不上，从这一帧重新开始
        if (detector.frameCount > 0L && f != frameBase + detector.frameCount) { detector.reset(); pendingMh = null }
        if (detector.frameCount == 0L) frameBase = f
        val beat = detector.push(
            io.github.wwrj3321.irismusic.haptics.BeatDetector.Frame(
                kickDb = ring(SpectrumAnalyzer.kickDbRing, f),
                totalDb = ring(SpectrumAnalyzer.totalDbRing, f),
                flux = ring(SpectrumAnalyzer.fluxRing, f),
                fluxHigh = ring(SpectrumAnalyzer.fluxHighRing, f),
                relativeLoudnessDb = SpectrumAnalyzer.relativeLoudnessDb,
            ),
            fm,
        ) ?: return
        val onsetAt = now - ((cur - (frameBase + beat.frame)) * fm).toLong()
        val fireAt = onsetAt + outputDelayMs()
        val lv = intensity
        if (beat.kind == io.github.wwrj3321.irismusic.haptics.BeatDetector.Kind.LOW) {
            if (beat.cancelsPendingMidHigh) pendingMh?.let { handler.removeCallbacks(it) }
            pendingMh = null
            val onset = beat.frame
            handler.postAtTime({
                if (enabled && v != null) {
                    val dur = (beat.durationMs + detector.sustainExtraMs(onset)).coerceIn(8, 40)
                    firePulse(v, Hit.LOW, lv, dur, beat.amplitude)
                }
                if (coverBeat) _kick.value = _kick.value + 1
            }, fireToken, fireAt)
            return
        }
        if (v == null) return
        val hit = if (beat.kind == io.github.wwrj3321.irismusic.haptics.BeatDetector.Kind.HIGH) Hit.HIGH else Hit.MID
        val r = Runnable { firePulse(v, hit, lv, beat.durationMs, beat.amplitude) }
        pendingMh = r
        handler.postAtTime(r, fireToken, fireAt)
    }

    private fun syncConfig(v: Vibrator?) {
        val c = io.github.wwrj3321.irismusic.haptics.BeatDetector.Config(
            sensitivity = sensitivity,
            emitMidHigh = enabled && v != null,
            adaptiveDuration = adaptive,
            fixedDurationMs = pulseMs,
        )
        if (c != detector.config) detector.config = c
    }

    private val poll = object : Runnable {
        override fun run() {
            if (!detecting) { resetState(); return }
            // r14：无马达的机器也要跑检测（封面跳动），只是不发震动
            val v = vibrator?.takeIf { it.hasVibrator() }
            if (v == null && !coverBeat) return
            if (!SpectrumAnalyzer.isFresh()) {
                resetState()
                handler.postDelayed(this, 500L)
                return
            }
            val cur = SpectrumAnalyzer.analysisFrame
            if (lastFrame == 0L || cur - lastFrame > SpectrumAnalyzer.RING / 2 || cur < lastFrame) {
                // 首帧或落后太多：从当前帧起步，不回放积压
                lastFrame = cur
            }
            if (cur > lastFrame) {
                val now = android.os.SystemClock.uptimeMillis()
                var f = lastFrame + 1
                syncConfig(v)
                while (f <= cur) { processFrame(v, f, cur, now); f++ }
                lastFrame = cur
            }
            // 一帧 ~11.6ms：按帧率轮询即可，旧版 8ms 空转一半是无用唤醒
            handler.postDelayed(this, 10L)
        }
    }
}

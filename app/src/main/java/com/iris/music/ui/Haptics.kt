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
package com.iris.music.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 触感反馈。用 Vibrator 直接发预设波形而不是 View.performHapticFeedback，
 * 因为后者会被系统"触摸反馈"总开关整体吞掉，App 内的开关就失去意义了。
 *
 * 三档强度对应三类操作，避免所有按键都是同一种"嗒"：
 * [click] 主控制、[tap] 次级控制/列表/开关、[tick] 滚动条刻度（带节流）。
 */
object Haptics {

    const val PREFS = "iris_prefs"
    const val KEY_ENABLED = "haptics_enabled"
    const val KEY_DRAG_ENABLED = "haptics_drag_enabled"

    @Volatile
    var enabled: Boolean = true

    /** 拖动类刻度震动（进度条/唱片墙滑动）独立开关，默认开 */
    @Volatile
    var dragEnabled: Boolean = true

    private var vibrator: Vibrator? = null
    private var lastTickAt = 0L

    /** 上次震动的秒位（进度条跨秒刻度用） */
    private var lastSeekSecond = -1L

    /** 上次震动的格子序号（唱片墙 0.25 格距离刻度用） */
    private var lastWallCell = Long.MIN_VALUE

    fun init(context: Context) {
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
        dragEnabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DRAG_ENABLED, true)
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /** 主操作：播放/暂停/切歌 */
    fun click() = fire(VibrationEffect.EFFECT_CLICK, 14L, 120)

    /** 轻触：次级按钮、列表项、开关、徽章 */
    fun tap() = fire(VibrationEffect.EFFECT_TICK, 9L, 70)

    /** 滚动条刻度：连续触发，25ms 节流避免拖动时变成持续嗡鸣 */
    fun tick() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastTickAt < 25L) return
        lastTickAt = now
        fire(VibrationEffect.EFFECT_TICK, 6L, 50)
    }
    /** 拖动刻度（进度条）：拖动位置每跨 1 秒才震一次，原地小幅移动不震 */
    fun drag(fraction: Float, durationMs: Long) {
        if (!dragEnabled || durationMs <= 0L) return
        val sec = ((fraction * durationMs).toLong()) / 1000L
        val now = android.os.SystemClock.uptimeMillis()
        if (sec != lastSeekSecond && now - lastTickAt >= 40L) {
            lastSeekSecond = sec
            lastTickAt = now
            fire(VibrationEffect.EFFECT_TICK, 5L, 45)
        }
    }
    /** 拖动刻度（唱片墙滑动）：按距离刻度——每滑过 0.25 格震一次，拖动与惯性共用，慢滑少震、快滑密震 */
    fun dragWall(worldOffset: Float, stepPx: Float) {
        if (!dragEnabled || stepPx <= 0f) return
        val cell = kotlin.math.floor(worldOffset / (stepPx * 0.25f)).toLong()
        val now = android.os.SystemClock.uptimeMillis()
        // 45ms 下限只为保护马达：极快甩动时 0.25 格刻度可能超过马达响应率，封顶 ~22 次/秒
        if (cell != lastWallCell && now - lastTickAt >= 45L) {
            lastWallCell = cell
            lastTickAt = now
            fire(VibrationEffect.EFFECT_TICK, 5L, 45)
        }
    }

    /**
     * @param predefined API 29+ 的系统预设波形（各厂商调过，手感比自己定时长好）
     * @param fallbackMs 低版本回退的振动时长
     * @param amplitude 低版本回退的强度 1..255
     */
    private fun fire(predefined: Int, fallbackMs: Long, amplitude: Int) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        // v5.2.1：vibrate() 是一次跨进程 binder 调用，部分机型马达 HAL 会阻塞数毫秒；
        // 滑墙时最多每秒 22 次全压在主线程 = 偶发掉帧。改为单独后台线程串行发出。
        vibExecutor.execute { runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    v.vibrate(VibrationEffect.createPredefined(predefined))
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                    v.vibrate(VibrationEffect.createOneShot(fallbackMs, amplitude))
                else -> {
                    @Suppress("DEPRECATION")
                    v.vibrate(fallbackMs)
                }
            }
        } }
    }

    private val vibExecutor: java.util.concurrent.ExecutorService =
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "iris-haptics").apply { isDaemon = true } }
}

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
package com.iris.music

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.music.player.PlayerViewModel
import com.iris.music.ui.MainScreen
import com.iris.music.ui.theme.IRISMusicTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            // 只有真拿到了新权限才重扫；全拒绝时重扫一遍也还是空库，白白耗电
            if (result.values.any { it }) viewModel.reloadLibrary()
        }

    // 用户从「所有文件访问」设置页返回后重新建库
    private val allFilesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.reloadLibrary()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // i18n：在任何 Compose 内容之前确定语言（读取偏好/系统 locale）
        com.iris.music.ui.L.init(application)
        // 旋转/换主题重建 Activity 时不再重复弹权限（被拒过的会每转一次屏就弹一次）
        if (savedInstanceState == null) requestNeededPermissions()
        enableImmersiveMode()

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            // 进度独立收集：State 对象本身经 CompositionLocal 下发，根节点不读它的值，
            // 进度变化不会让整棵树重组（见 ui/PlaybackClock.kt）
            val position = viewModel.position.collectAsStateWithLifecycle()
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            // App 内字号倍率叠在系统字号上：系统 200% × App 1.3 = 260%，大片文字被裁。
            // 合成值封顶 max(系统值, 1.45)——用户在系统里调得更大时尊重系统，否则不让 App 倍率放飞。
            val fontScale = (baseDensity.fontScale * state.fontScale)
                .coerceAtMost(maxOf(baseDensity.fontScale, 1.45f))
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = fontScale
                ),
                com.iris.music.ui.LocalPlaybackPosition provides position
            ) {
            IRISMusicTheme(
                theme = state.theme,
                mode = state.mode,
                cornerBase = state.cornerBase,
                surfaceStyle = state.surfaceStyle,
                glassBlur = state.glassBlur,
                uiFont = state.uiFont,
                systemDark = state.systemDark,
                customPrimary = androidx.compose.ui.graphics.Color(state.customPrimaryArgb),
                customSecondary = androidx.compose.ui.graphics.Color(state.customSecondaryArgb)
            ) {
                MainScreen(
                    state = state,
                    viewModel = viewModel,
                    onToggle = viewModel::togglePlay,
                    onPrev = viewModel::previous,
                    onNext = viewModel::next,
                    onSeek = viewModel::seekTo,
                    onSelect = viewModel::playAt,
                    onSearch = viewModel::updateSearch,
                    onToggleLike = viewModel::toggleLike,
                    onCyclePlayMode = viewModel::cyclePlayMode,
                    onToggleSettings = viewModel::toggleSettings
                )
            }
            }
        }
    }

    /** 沉浸式系统栏：内容延伸至状态栏/导航栏区域，系统栏透明、图标跟随主题，常驻显示 */
    private fun enableImmersiveMode() {
        // 内容延伸到状态栏/导航栏区域，背景铺满全屏（消除黑块）
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // v5.2.1（issue #10）：横屏时挖孔落在左/右侧，默认模式会把那一条留成黑边。
        // SHORT_EDGES 让窗口画进挖孔区，内容侧的让位由 MainScreen 的 displayCutout 内边距处理。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // 保持系统栏常驻（不隐藏），只做透明化处理，避免滑动唤出导致退应用要划两次
    }

    private fun requestNeededPermissions() {
        // targetSdk 30+：「所有文件访问」(MANAGE_EXTERNAL_STORAGE) 是曲库直扫的推荐权限，
        // 但属于系统级高危权限且页面常被用户跳过——旧实现每次冷启动都强制跳过去，
        // 等于每开一次 App 先把用户踢出去一趟。现在只在首次启动引导一次，
        // 之后设置页「数据 → 存储权限」可随时手动开启。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            val prefs = getSharedPreferences("app_state", MODE_PRIVATE)
            if (!prefs.getBoolean("all_files_prompted", false)) {
                prefs.edit().putBoolean("all_files_prompted", true).apply()
                runCatching {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    allFilesLauncher.launch(intent)
                }.onFailure {
                    // 个别 ROM 不支持带包名的定向页，退回总列表页
                    runCatching {
                        allFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
            }
            // 不再 return：继续走下面的常规权限（通知等）一次性申请
        }

        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.READ_MEDIA_AUDIO
            perms += Manifest.permission.POST_NOTIFICATIONS
        } else {
            perms += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        // 只在确有未授予的权限时才弹窗。否则权限回调会触发 reloadLibrary()（完整扫盘），
        // 导致每次冷启动都强制重扫一遍——这正是"重新进应用又重新加载"的来源。
        // 权限齐全时什么都不做：ViewModel init 里的 loadLibrary() 已经走"缓存秒开"路径。
        val missing = perms.filter {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }
}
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
package com.iris.music.player

import android.app.Application
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.iris.music.audio.BassHaptics
import com.iris.music.audio.RangeEnhancer
import com.iris.music.audio.SafeLimiter
import com.iris.music.audio.VirtualBass
import com.iris.music.audio.TrackGain
import com.iris.music.audio.VirtualSurround
import com.iris.music.audio.SpatialWide
import com.iris.music.audio.FadeController
import com.iris.music.audio.SilenceSkipper
import com.iris.music.audio.SpectrumAnalyzer
import com.iris.music.data.ListenEntry
import com.iris.music.data.ListenReport
import com.iris.music.data.ListenReportBuilder
import com.iris.music.data.ListenStats
import com.iris.music.data.DataTransfer
import com.iris.music.data.MusicFolder
import com.iris.music.data.MusicRepository
import com.iris.music.data.PlayHistory
import com.iris.music.data.Playlist
import com.iris.music.data.Playlists
import com.iris.music.data.Recommender
import com.iris.music.data.RepeatMode
import com.iris.music.data.ScanPath
import com.iris.music.data.BrowseFilter
import com.iris.music.data.BrowseKind
import com.iris.music.data.groupKeys
import com.iris.music.data.Song
import com.iris.music.data.SortDirection
import com.iris.music.data.SortOrder
import com.iris.music.data.StatRange
import com.iris.music.playback.MusicService
import com.iris.music.playback.SleepTimer
import com.iris.music.ui.ArtworkLoader
import com.iris.music.ui.Haptics
import com.iris.music.ui.theme.BG_BLUR_DEFAULT
import com.iris.music.ui.theme.BG_BLUR_MAX
import com.iris.music.ui.theme.BG_BLUR_MIN
import com.iris.music.ui.theme.GLASS_BLUR_DEFAULT
import com.iris.music.ui.theme.GLASS_BLUR_MAX
import com.iris.music.ui.theme.GLASS_BLUR_MIN
import com.iris.music.ui.theme.IrisMode
import com.iris.music.ui.theme.IrisLayout
import com.iris.music.ui.theme.IrisSurfaceStyle
import com.iris.music.ui.theme.IrisTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 播放器全局 UI 状态 */
data class PlayerUiState(
    val allSongs: List<Song> = emptyList(),
    val queue: List<Song> = emptyList(),
    val folders: List<MusicFolder> = emptyList(),
    val selectedFolders: Set<String> = emptySet(),
    val searchQuery: String = "",
    val sortOrder: SortOrder = SortOrder.TITLE,
    val sortDirection: SortDirection = SortDirection.ASCENDING,
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val theme: IrisTheme = IrisTheme.MONO,
    val mode: IrisMode = IrisMode.LIGHT,
    val systemDark: Boolean = false,
    /** 表面材质：实色 / 毛玻璃 / 液态玻璃 */
    val surfaceStyle: IrisSurfaceStyle = IrisSurfaceStyle.SOLID,
    /** 界面排布：纵向列表 / 横向卡片 / 堆叠卡片 */
    val layout: IrisLayout = IrisLayout.LIST,
    /** 模糊浓度倍率，1.0 为基准（同时作用于毛玻璃与液态玻璃） */
    val glassBlur: Float = GLASS_BLUR_DEFAULT,
    /** 背景封面高斯模糊半径（dp），与材质无关，实色下同样生效 */
    val bgBlur: Float = BG_BLUR_DEFAULT,
    /** 歌单行大小：0=紧凑 1=标准 2=宽松 */
    val rowSize: Int = 1,
    /** 歌单行左侧显示封面 */
    val showRowCover: Boolean = false,
    /** 歌单行显示歌手副标题 */
    val showRowArtist: Boolean = true,
    /** 歌单行右下角显示所属歌单名 */
    val showRowPlaylist: Boolean = true,
    /** 搜索框常驻上栏；关闭后点标题才展开，闲置自动收起 */
    val searchPersistent: Boolean = true,
    /** 歌单行右下角显示点赞角标 */
    val showLikedBadge: Boolean = false,
    /** 已点赞歌曲 ID 集合 */
    val likedSongIds: Set<Long> = emptySet(),
    /** 队列仅显示点赞歌曲（我的收藏筛选） */
    val onlyLiked: Boolean = false,
    val showSettings: Boolean = false,
    val loading: Boolean = true,
    /** 正在刷新音乐库（下拉刷新/刷新按钮），驱动 UI 指示器 */
    val refreshing: Boolean = false,
    /** 海报墙果冻动效：磁贴位移/尺寸变化带弹性果冻拉伸 */
    val jellyAnim: Boolean = false,
    /** 睡眠定时器总时长，0 表示未启用 */
    val sleepTimerMs: Long = 0L,
    /** 睡眠定时器到点的绝对时间戳（System.currentTimeMillis 基准） */
    val sleepTimerEndMs: Long = 0L,
    /** 推荐歌曲列表 */
    val recommendations: List<Song> = emptyList(),
    /** 听歌报告弹层是否展开 */
    val showReport: Boolean = false,
    /** 听歌报告数据（按 [ListenReport.range] 汇总） */
    val report: ListenReport = ListenReport(),
    /** 推荐版本计数器：每次重新计算推荐时递增，用于触发 Crossfade 动画 */
    val recommendationsVersion: Int = 0,
    /** 推荐探索度 0-1（0=纯偏好，1=纯探索） */
    val exploration: Float = 0.3f,
    /** 所有自定义歌单（按创建顺序） */
    val playlists: List<Playlist> = emptyList(),
    /** 当前选中的歌单 ID，null = 显示全部（文件夹/收藏视图） */
    val activePlaylistId: Long? = null,
    /** 分类浏览（艺术家/专辑）。与歌单互斥：选了分类就不在歌单里，反之亦然 */
    val browse: BrowseFilter? = null,
    /** 主页分类分区：非 null 时列表按该维度归组重排（同组歌曲相邻，组间按拼音） */
    val browseSections: BrowseKind? = null,
    /** 播放卡全屏：去掉四周留白与圆角，卡片铺满屏幕（双击卡片空白处或设置里切换） */
    val fullScreenCard: Boolean = false,
    /** 上次使用的睡眠定时时长（分钟），用于「再来一次」快捷项；0 = 从未用过 */
    val sleepLastMinutes: Int = 0,
    /** 播放页可视化频谱开关（点击音频格式徽章切换） */
    val visualizerEnabled: Boolean = false,
    /** 实验性：可视化随手机倾斜变化（向哪侧倾斜哪侧升幅加大） */
    val tiltSpectrum: Boolean = false,
    /** 实验性：摇动手机封面跟着一晃（duangduang） */
    val coverShake: Boolean = false,
    /** 封面左下角单行歌词（锁在封面上，换词时模糊渐隐渐出） */
    val coverLyric: Boolean = false,
    /** 封面歌词同时显示几行：1=只有当前行，2/3=再带上后续行（淡化） */
    val coverLyricLines: Int = 1,
    /** r12：堆叠/横向卡片下封面歌词铺满整张封面（暗层 + 多行滚动，当前行高亮居中） */
    val coverLyricFull: Boolean = false,
    /** v5.2.1（issue #8）：全屏歌词以当前专辑封面（模糊 + 压暗/提亮）作背景。 */
    val lyricCoverBg: Boolean = false,
    /** 全屏歌词当前行的伪逐字扫光（无词级时间时按行时长匀速扫过） */
    val karaokeLyric: Boolean = true,
    /** 全屏歌词对齐：0=靠左 1=居中 2=靠右 */
    val lyricAlign: Int = 1,
    /** 歌词字体：0=系统 1=衬线 */
    val lyricFont: Int = 0,
    /** 歌词字号 (sp) */
    val lyricFontSize: Float = 20f,
    /** 界面字体：0=系统无衬线 1=衬线 */
    val uiFont: Int = 0,
    /** 上栏（卡片模式顶栏）完全静止时是否淡到完全透明（关=停在半透明 30%） */
    val topBarAutoHide: Boolean = false,
    /** 全局圆角基准值（dp），驱动所有卡片/列表/徽章的圆角 */
    val cornerBase: Float = 38f,
    /** 全局字号缩放倍率，1.0 为系统默认 */
    val fontScale: Float = 1f,
    /** 音乐渐入渐出开关 */
    val fadeEnabled: Boolean = false,
    /** 渐变时长（毫秒），默认 2 秒 */
    val fadeMs: Long = 2000L,
    /** 触感反馈开关 */
    val hapticsEnabled: Boolean = true,
    /** 拖动刻度震动（进度条/唱片墙滑动）独立开关 */
    val hapticsDrag: Boolean = true,
    /** 歌单页显示"为你推荐"区域 */
    val showRecommendations: Boolean = true,
    /** 上栏排序行显示开关（关闭后上栏不再展开排序胶囊） */
    val showSortBar: Boolean = true,
    /** 无声略过（beta）：自动跳过曲首/曲尾静音段 */
    val silenceSkip: Boolean = false,
    /** 低音马达震动（beta · 多维听感） */
    val bassHaptics: Boolean = false,
    /** 震动强度档位：0=轻点 1=标准 2=重击 */
    val bassHapticsIntensity: Int = 55,
    /** 单次震动时长 ms，1-30 */
    val bassHapticsPulseMs: Int = 20,
    /** 触发灵敏度 1-10，越大越容易触发 */
    val bassHapticsSensitivity: Int = 5,
    /** 低音截止频率 Hz：多少 Hz 以下算作低音，120–320，默认 250 */
    val bassHapticsLowCutoff: Int = 250,
    val bassHapticsSync: Int = 0,
    /** 自适应：时长/灵敏度跟随音乐实时变化 */
    val bassHapticsAdaptive: Boolean = false,
    /** r14：封面随节拍（底鼓）跳动，独立于 bassHaptics */
    val coverBeatPulse: Boolean = false,
    /** 虚拟低音（V2.2 · beta） */
    val virtualBass: Boolean = false,
    /** 虚拟低音混合强度 0-100 */
    val virtualBassStrength: Int = 50,
    /** 动态范围增强（V2.2 · beta） */
    val rangeEnhancer: Boolean = false,
    /** 动态范围增强强度 0-100 */
    val rangeEnhancerStrength: Int = 70,
    /** 虚拟环绕（V2.2 · beta）：立体声声场展宽 */
    val virtualSurround: Boolean = false,
    /** 虚拟环绕强度 0-100 */
    val virtualSurroundStrength: Int = 40,
    /** 宽场环绕（V4.4 · beta）：多频段展宽 + 早期反射，进一步提升空间感 */
    val spatialWide: Boolean = false,
    /** 宽场环绕强度 0-100 */
    val spatialWideStrength: Int = 50,
    /** 防失真限幅（V3.10）：防止推高/增强后削波撕裂 */
    val safeLimiter: Boolean = false,
    /** 防失真限幅强度 0-100（越大余量越足、越安全） */
    val safeLimiterStrength: Int = 30,
    /** 曲间响度均衡（V3.11）：在线测响度、按曲拉平 */
    val loudnorm: Boolean = false,
    /** 拉平力度 0-100（100=完全对齐 -14 LUFS） */
    val loudnormStrength: Int = 70,
    /** 自定义主题主色（ARGB_8888，仅 theme==CUSTOM 时生效） */
    val customPrimaryArgb: Long = 0xFF00F0FFL,
    /** 自定义主题次色（ARGB_8888，仅 theme==CUSTOM 时生效） */
    val customSecondaryArgb: Long = 0xFFFF2E97L,
    /** 自定义背景图 URI（SAF 持久化 URI）；null = 用专辑封面做背景 */
    val customBackgroundUri: String? = null,
    /**
     * 限定扫描目录的绝对路径；null = 不限定（扫描整个共享存储）。
     * 开启后曲库只包含该目录及子目录内的音频。
     */
    val scanRoot: String? = null
) {
    val currentSong: Song? get() = queue.getOrNull(currentIndex)
}

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    init {
        // 必须在下面读 prefs 之前：新装首启把内置默认设置先灌进 iris_prefs，
        // 否则这一批 readXxx() 读到的还是代码硬编码值，首帧会闪一下旧样式。
        DataTransfer.seedDefaultSettingsIfFirstRun(app)
    }

    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 播放进度（ms）。独立于 [state]：高频变化只通知真正显示进度的界面叶子 */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    // 注意：这几个字段必须声明在 init 块之前（init 里会赋值，声明在后会被初始化器覆盖回 null）
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    @Volatile private var cleared = false

    /**
     * 当前进行中的建库任务（冷启动校正扫描 / 手动刷新 / 改扫描目录）。
     * 新任务开始前取消旧的：否则慢的旧扫描后完成，会把新结果（比如刚改的扫描目录）覆盖回去，
     * 两次 loadSongs 还会并发回写同一份元数据缓存。
     */
    private var libraryJob: Job? = null

    private val _state = MutableStateFlow(readPrefsState())

    /** 从设置文件读出全部持久化的界面状态（冷启动 & 导入数据后重载共用） */
    private fun readPrefsState(): PlayerUiState =
        PlayerUiState(
            theme = readTheme(),
            mode = readMode(),
            surfaceStyle = readSurfaceStyle(),
            sortOrder = readSortOrder(),
            sortDirection = readSortDirection(),
            layout = readLayout(),
            glassBlur = prefs.getFloat(KEY_GLASS_BLUR, GLASS_BLUR_DEFAULT)
                .coerceIn(GLASS_BLUR_MIN, GLASS_BLUR_MAX),
            bgBlur = prefs.getFloat(KEY_BG_BLUR, BG_BLUR_DEFAULT)
                .coerceIn(BG_BLUR_MIN, BG_BLUR_MAX),
            shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatMode = readRepeatMode(),
            rowSize = prefs.getInt(KEY_ROW_SIZE, 1).coerceIn(0, 2),
            showRowCover = prefs.getBoolean(KEY_ROW_COVER, false),
            showRowArtist = prefs.getBoolean(KEY_ROW_ARTIST, true),
            showRowPlaylist = prefs.getBoolean(KEY_ROW_PLAYLIST, true),
            searchPersistent = prefs.getBoolean(KEY_SEARCH_PERSISTENT, true),
            showLikedBadge = prefs.getBoolean(KEY_LIKED_BADGE, false),
            exploration = prefs.getFloat(KEY_EXPLORATION, 0.3f),
            visualizerEnabled = prefs.getBoolean(KEY_VISUALIZER, false),
            tiltSpectrum = prefs.getBoolean(KEY_TILT_SPECTRUM, false),
            coverShake = prefs.getBoolean(KEY_COVER_SHAKE, false),
            coverLyric = prefs.getBoolean(KEY_COVER_LYRIC, false),
            coverLyricLines = prefs.getInt(KEY_COVER_LYRIC_LINES, 1).coerceIn(1, 3),
            coverLyricFull = prefs.getBoolean(KEY_COVER_LYRIC_FULL, false),
            lyricCoverBg = prefs.getBoolean(KEY_LYRIC_COVER_BG, false),
            karaokeLyric = prefs.getBoolean(KEY_KARAOKE_LYRIC, true),
            lyricAlign = prefs.getInt(KEY_LYRIC_ALIGN, 1).coerceIn(0, 2),
            lyricFont = if (prefs.getInt(KEY_LYRIC_FONT, 0) == 1) 1 else 0,
            lyricFontSize = prefs.getFloat(KEY_LYRIC_FONT_SIZE, 20f).coerceIn(14f, 32f),
            uiFont = if (prefs.getInt(KEY_UI_FONT, 0) == 1) 1 else 0,
            topBarAutoHide = prefs.getBoolean(KEY_TOPBAR_AUTOHIDE, false),
            cornerBase = prefs.getFloat(KEY_CORNER_BASE, 38f),
            fontScale = prefs.getFloat(KEY_FONT_SCALE, 1f).coerceIn(0.85f, 1.30f),
            fadeEnabled = prefs.getBoolean(FadeController.KEY_ENABLED, false),
            fadeMs = prefs.getLong(FadeController.KEY_FADE_MS, FadeController.DEFAULT_FADE_MS),
            hapticsEnabled = prefs.getBoolean(Haptics.KEY_ENABLED, true),
            hapticsDrag = prefs.getBoolean(Haptics.KEY_DRAG_ENABLED, true),
            showRecommendations = prefs.getBoolean(KEY_SHOW_RECS, true),
            showSortBar = prefs.getBoolean(KEY_SHOW_SORT_BAR, true),
            jellyAnim = prefs.getBoolean(KEY_JELLY_ANIM, false),
            silenceSkip = prefs.getBoolean(SilenceSkipper.KEY_ENABLED, false),
            bassHaptics = prefs.getBoolean(BassHaptics.KEY_ENABLED, false),
            bassHapticsIntensity = BassHaptics.migrateStrength(prefs),
            bassHapticsPulseMs = prefs.getInt(BassHaptics.KEY_PULSE_MS, 20).coerceIn(1, 30),
            bassHapticsSensitivity = prefs.getInt(BassHaptics.KEY_SENSITIVITY, 5).coerceIn(1, 10),
            bassHapticsLowCutoff = prefs.getInt(BassHaptics.KEY_LOW_CUTOFF, 250).coerceIn(120, 320),
            bassHapticsSync = prefs.getInt(BassHaptics.KEY_SYNC_OFFSET, 0).coerceIn(-250, 250),
            bassHapticsAdaptive = prefs.getBoolean(BassHaptics.KEY_ADAPTIVE, false),
            coverBeatPulse = prefs.getBoolean(BassHaptics.KEY_COVER_BEAT, false),
            virtualBass = prefs.getBoolean(VirtualBass.KEY_ENABLED, false),
            virtualBassStrength = prefs.getInt(VirtualBass.KEY_STRENGTH, 50).coerceIn(0, 100),
            rangeEnhancer = prefs.getBoolean(RangeEnhancer.KEY_ENABLED, false),
            rangeEnhancerStrength = prefs.getInt(RangeEnhancer.KEY_STRENGTH, 70).coerceIn(0, 100),
            virtualSurround = prefs.getBoolean(VirtualSurround.KEY_ENABLED, false),
            virtualSurroundStrength = prefs.getInt(VirtualSurround.KEY_STRENGTH, 40).coerceIn(0, 100),
            spatialWide = prefs.getBoolean(SpatialWide.KEY_ENABLED, false),
            spatialWideStrength = prefs.getInt(SpatialWide.KEY_STRENGTH, 50).coerceIn(0, 100),
            safeLimiter = prefs.getBoolean(SafeLimiter.KEY_ENABLED, false),
            safeLimiterStrength = prefs.getInt(SafeLimiter.KEY_STRENGTH, 30).coerceIn(0, 100),
            loudnorm = prefs.getBoolean(TrackGain.KEY_ENABLED, false),
            loudnormStrength = prefs.getInt(TrackGain.KEY_STRENGTH, 70).coerceIn(0, 100),
            customPrimaryArgb = prefs.getLong(KEY_CUSTOM_PRIMARY, 0xFF00F0FFL),
            customSecondaryArgb = prefs.getLong(KEY_CUSTOM_SECONDARY, 0xFFFF2E97L),
            customBackgroundUri = prefs.getString(KEY_CUSTOM_BG_URI, null),
            selectedFolders = readSelectedFolders(),
            scanRoot = readScanRoot(),
            browse = readBrowse(),
            browseSections = readBrowseSections(),
            fullScreenCard = prefs.getBoolean(KEY_FULLSCREEN_CARD, false),
            sleepLastMinutes = prefs.getInt(KEY_SLEEP_LAST_MIN, 0)
        )

    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    init {
        // 首帧前就把果冻开关同步到动效中心（不等 LaunchedEffect 晚一帧）
        com.iris.music.ui.IrisMotion.jelly = _state.value.jellyAnim
    }

    private var controller: MediaController? = null
    private var sleepUnsub: (() -> Unit)? = null
    private var searchJob: Job? = null
    private var reportJob: Job? = null

    /**
     * 听歌明细缓存。切换日/周/月/年只是同一份数据换个聚合口径，
     * 每次都重读文件既慢又没必要；打开弹层时才刷新（见 [toggleReport]）。
     */
    private var statEntries: List<ListenEntry>? = null

    /**
     * 切歌追踪：上一首歌的 ID 与其【实际播放】的累计时长。
     *
     * 不能用墙钟差：暂停挂机一小时再切歌，墙钟差会把挂机时间全记成"已播放"，
     * 还会把只听了几秒的歌误判成完整播放计数，污染推荐权重。
     * 与 MusicService.settleListenTime 同口径：只在 isPlaying 期间走表。
     */
    private var prevSongId: Long = -1L

    /**
     * v5.2.1（issue #3）：用户点歌/划卡后，MediaController 要绕服务一圈才会把
     * currentMediaItem 换成新歌。这段窗口内的同步回调（例如 isPlaying 先变 true）
     * 读到的还是上一首，会把 currentIndex/时长回写成旧值一拍——堆叠排布里表现为
     * 上一首卡闪回 1 帧、新卡显示旧时长。记录待生效的目标，窗口内忽略旧值。
     */
    private var pendingSongId: Long = -1L
    private var pendingSince: Long = 0L
    private var prevAccumMs: Long = 0L
    /** 当前"正在播放"时间段的起点（elapsedRealtime），0 = 没有在走表 */
    private var prevLegStartElapsed: Long = 0L
    /** 结算 prevSong 到目前为止实际播放了多久（含未闭合的当前段） */
    private fun prevPlayedMs(): Long {
        val open = if (prevLegStartElapsed > 0L)
            android.os.SystemClock.elapsedRealtime() - prevLegStartElapsed else 0L
        return prevAccumMs + open
    }
    /** isPlaying 变化时闭合/开启当前播放段（不切歌） */
    private fun updatePlayLeg(isPlaying: Boolean) {
        if (prevSongId < 0) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (isPlaying) {
            if (prevLegStartElapsed == 0L) prevLegStartElapsed = now
        } else if (prevLegStartElapsed > 0L) {
            prevAccumMs += now - prevLegStartElapsed
            prevLegStartElapsed = 0L
        }
    }

    /**
     * 待恢复的曲目与位置。
     *
     * 两种来源：进程复用时播放器里已有的当前曲目，或上次退出时落盘的记录。
     * 库是异步加载的，连上 controller 的那一刻队列还是空的，没法直接定位下标，
     * 所以先把 id 记在这里，等 [applyFilters] 建好队列再对齐。
     */
    private var pendingRestoreId: Long? = null
    private var pendingRestorePos: Long = 0L

    /** 上次把播放进度落盘的时间，用于限流（每 5 秒一次足够） */
    private var lastPersistMs = 0L


    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // 暂停/继续影响"实际播放时长"走表，先闭合或开启当前段
            updatePlayLeg(isPlaying)
            _state.value = _state.value.copy(isPlaying = isPlaying)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 「关」档（播完当前歌就停）已移到 MusicService：用 ExoPlayer 的
            // pauseAtEndOfMediaItems 在播放器内部完成，UI 层不再在切歌后补 pause()。
            // 旧做法依赖 UI 状态、晚一拍，条件一写错就误伤随机档（后台随机播完即停）。
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) = syncFromController()
    }

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = refreshSystemDark()
        override fun onLowMemory() {}
    }
    init {
        PlayHistory.init(app)
        ListenStats.init(app)
        ArtworkLoader.init(app)
        Playlists.init(app)

        // 点赞集合在 PlayHistory 初始化后读取（prefs lateinit）
        val allPlaylists = Playlists.all()
        // 恢复上次选中的歌单：存盘里的 ID 必须仍存在于歌单列表才采纳，
        // 否则（歌单已被删）回落到全部视图，避免指向不存在的歌单。
        // 「我喜欢」是虚拟歌单，不在 allPlaylists 里，单独放行。
        val restoredActive = prefs.getLong(KEY_ACTIVE_PLAYLIST, -1L).takeIf { id ->
            id == Playlists.LIKED_PLAYLIST_ID || allPlaylists.any { it.id == id }
        }
        _state.value = _state.value.copy(
            likedSongIds = PlayHistory.getLikes(),
            playlists = allPlaylists,
            activePlaylistId = restoredActive,
            // 歌单与分类互斥；旧数据里两者都在时以歌单为准
            browse = if (restoredActive != null) null else _state.value.browse
        )
        // 频谱分析器状态跟随持久化开关（服务可能先于本次读取创建）
        SpectrumAnalyzer.enabled = _state.value.visualizerEnabled
        // 触感与渐变：服务进程内的 FadeController 由 MusicService 自行 init，
        // 这里只需保证 UI 进程的 Haptics 拿到配置
        Haptics.init(app)

        // 上次退出时播的那首歌。冷启动时播放器是空的，只能靠这份记录恢复；
        // 若服务还活着（划后台再回来），connectController 会用播放器里的真实曲目覆盖它。
        pendingRestoreId = prefs.getLong(KEY_LAST_SONG, -1L).takeIf { it >= 0 }
        pendingRestorePos = prefs.getLong(KEY_LAST_POS, 0L).coerceAtLeast(0L)

        connectController()

        libraryJob = viewModelScope.launch { loadLibrary() }
        viewModelScope.launch { tickPosition() }
        // 睡眠定时器状态恢复：计时在 SleepTimer（进程级），若服务已 attach 过
        // 或上次定时未到期，把剩余定时映射回 UI（进度环、角标）。
        SleepTimer.attach(getApplication())
        if (SleepTimer.endMs > 0L) {
            _state.value = _state.value.copy(
                sleepTimerMs = SleepTimer.totalMs,
                sleepTimerEndMs = SleepTimer.endMs
            )
        }
        sleepUnsub = SleepTimer.addExpireObserver {
            _state.value = _state.value.copy(sleepTimerMs = 0L, sleepTimerEndMs = 0L)
        }
        // 老版本只有"每首歌累计多久"，没有按天明细。把它折算成一条条记录，
        // 升级用户第一次打开报告才不会是空的（只执行一次，见 seedFromLegacy）。
        viewModelScope.launch(Dispatchers.IO) {
            ListenStats.seedFromLegacy(PlayHistory.getTotalPlayedMs(), PlayHistory.getLastPlayed())
        }

        refreshSystemDark()
        app.registerComponentCallbacks(configCallbacks)
    }

    // ==================== 播放控制 ====================

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
            // 暂停后位置就不动了，轮询不会再写，这里补一次
            persistPlayback(throttle = false)
        } else {
            if (c.mediaItemCount == 0) pushQueue(startIndex = 0, startPositionMs = 0L)
            c.play()
        }
    }

    /**
     * 上一首。
     *
     * - 播放超过 3 秒：先回到本曲开头（常见播放器手感）。
     * - 否则跳到时间线上的上一首；不用 seekToPrevious()：它内部也有一个
     *   "超过 maxSeekToPreviousPosition 就回开头"的判断，和上面这条叠在一起，
     *   在 3 秒附近会出现"按了两次才切走"的手感。直接用 seekToPreviousMediaItem。
     * - 已在第一首（「关」档 / 单曲循环档没有上一首）：手动操作绕到最后一首，
     *   而不是原地回到开头"像没反应"。自动播放的停止语义不受影响。
     */
    fun previous() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        when {
            c.currentPosition > PREV_RESTART_MS -> c.seekTo(0L)
            c.hasPreviousMediaItem() -> c.seekToPreviousMediaItem()
            else -> c.seekTo(c.mediaItemCount - 1, 0L)
        }
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    /**
     * 下一首。最后一首（「关」档）时手动下一首绕回第一首——「关」档的含义是
     * "自动播完就停"，用户亲手按下一首却毫无反应，体验上就是按钮坏了。
     */
    fun next() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        if (c.hasNextMediaItem()) c.seekToNextMediaItem() else c.seekTo(0, 0L)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    /** 按进度比例跳转，fraction 取值 0f..1f */
    fun seekTo(fraction: Float) {
        val c = controller ?: return
        val duration = c.duration
        if (duration <= 0) return
        val target = (duration * fraction.coerceIn(0f, 1f)).toLong()
        c.seekTo(target)
        _position.value = target
    }

    /** 播放队列中指定位置的歌曲 */
    fun playAt(index: Int) {
        val c = controller ?: return
        val queue = _state.value.queue
        if (index !in queue.indices) return
        val wantId = queue[index].id.toString()

        // 播放器时间线开着随机时是洗牌序，主页 index 在时间线里没有对应位置。
        // 直接在时间线上找目标歌的当前下标；找不到（时间线还是旧队列）就重写。
        val playIdx = (0 until c.mediaItemCount).firstOrNull { i ->
            c.getMediaItemAt(i).mediaId == wantId
        }

        if (playIdx != null && c.mediaItemCount == queue.size) {
            c.seekTo(playIdx, 0L)
            // 上一首解码失败等原因会让播放器停在 IDLE，此时 play() 不生效
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        } else {
            // 不能走 pushQueue——它在"当前曲目仍在播放"时会跳过重写直接返回，
            // 于是播放器一直留着旧队列，用户点哪首都只是高亮变了、声音没换。
            // 用户明确点歌时必须以 UI 队列为准重写（随机开启时目标置顶重洗）。
            val pinId = if (_state.value.shuffle) queue[index].id else null
            val order = playOrder(queue, pinId)
            val pIdx = if (pinId != null) 0 else index
            c.setMediaItems(order.map { it.toMediaItem() }, pIdx, 0L)
            c.prepare()
        }
        c.play()
        pendingSongId = queue[index].id
        pendingSince = android.os.SystemClock.uptimeMillis()
        _state.value = _state.value.copy(currentIndex = index)
    }

    /**
     * 按歌曲对象播放（推荐卡片入口）。
     *
     * 不接受"UI 先算好下标再传进来"：推荐基于全库打分，而队列可能被文件夹或
     * 收藏筛选过，推荐的歌不在队列里时 `indexOfFirst` 返回 -1，调用方一句
     * `if (idx >= 0)` 就把点击静默吞掉了。这里改为找不到就把歌插进队列再播。
     */
    fun playSong(song: Song) {
        if (controller == null) return
        val queue = _state.value.queue

        val idx = queue.indexOfFirst { it.id == song.id }
        if (idx >= 0) {
            playAt(idx)
            return
        }

        // 插到当前曲目后面，保留用户的筛选条件而不是把筛选清掉
        val insertAt = (_state.value.currentIndex + 1).coerceIn(0, queue.size)
        _state.value = _state.value.copy(
            queue = queue.toMutableList().apply { add(insertAt, song) }
        )
        // 队列变长，playAt 会检测到不同步并重写播放器队列
        playAt(insertAt)
    }

    fun toggleShuffle() {
        val next = !_state.value.shuffle
        prefs.edit().putBoolean(KEY_SHUFFLE, next).apply()
        _state.value = _state.value.copy(shuffle = next)
        // 随机只改写【播放器时间线】的顺序，state.queue（主页列表）永远保持
        // 固定的 筛选→排序 结果。旧实现直接把 state.queue 洗掉，主页列表跟着
        // 变成乱序——这不是随机播放，这是把用户的排序砸了。
        rebuildPlayOrder()
        applyPlaybackModes()
    }

    /**
     * 按当前 shuffle 状态重建播放器时间线，主页队列（state.queue）不动。
     *
     * 随机序 = 偏好加权洗牌（Recommender.weightedPermutation， exploration 控制
     * 趋近均匀的程度）：当前播放的歌钉在第 0 位续播，其余按权重随机排列。
     * 正在播放时走 syncQueueAroundCurrent 只替换前后条目——声音不中断
     * （直接 setMediaItems 会把正在解码的当前曲也重建，听到"咔"一下）。
     */
    private fun rebuildPlayOrder() {
        val c = controller ?: return
        val base = _state.value.queue
        if (base.isEmpty()) return
        // 当前曲以播放器为准；它若被搜索/筛选挡在列表外，不重建时间线——
        // 旧实现会 setMediaItems(列表[0], 旧歌的播放位置)，等于跳歌还 seek 到错的位置。
        // 模式本身已记下，下次队列重建（清空搜索/点歌）时自然按新模式排。
        val playingId0 = c.currentMediaItem?.mediaId?.toLongOrNull()
        val cur = base.firstOrNull { it.id == playingId0 } ?: _state.value.currentSong
        if (playingId0 != null && cur?.id != playingId0) return
        val order = playOrder(base, if (_state.value.shuffle) cur?.id else null)
        val cIdx = order.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0)
        val playingId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (playingId != null && order.getOrNull(cIdx)?.id == playingId && c.isPlaying) {
            syncQueueAroundCurrent(c, order, cIdx)
        } else {
            c.setMediaItems(order.map { it.toMediaItem() }, cIdx, c.currentPosition.coerceAtLeast(0L))
            c.prepare()
        }
    }

    /** 播放器时间线顺序：shuffle 关闭时等于 base；开启时当前曲置顶 + 其余加权洗牌 */
    private fun playOrder(base: List<Song>, pinId: Long?): List<Song> {
        if (pinId == null) return base
        val curIdx = base.indexOfFirst { it.id == pinId }
        if (curIdx < 0) return base
        val current = base[curIdx]
        val rest = base.filterIndexed { i, _ -> i != curIdx }
        val perm = Recommender.weightedPermutation(rest, exploration = _state.value.exploration)
        return listOf(current) + disperseInitials(perm.map { rest[it] }.toMutableList())
    }
    /**
     * 相邻同名打散：纯随机里"同名/同首字母相连"出现的概率非常高（50 首 10 组的
     * 模拟里约 98% 的洗牌至少出现一对），算法没错，但听感就是"随机坏了"。
     * 贪心单遍：发现与前一首标题首字符（忽略大小写）相同就向后找第一首不同的换过来。
     * 只影响相邻对，整体仍是加权随机的分布。
     */
    private fun disperseInitials(order: MutableList<Song>): List<Song> {
        // 预提取首字符，比较便宜且避免反复 trim
        val ini = CharArray(order.size) { k ->
            order[k].title.trim().firstOrNull()?.uppercaseChar() ?: ' '
        }
        for (i in 1 until order.size) {
            if (ini[i] != ini[i - 1]) continue
            // 找一个 j：交换后 i 位（新歌）与左右邻居、j 位（旧 i 歌）与左右邻居都不撞名。
            // k==i+1 时两边邻居就是被交换的对家，其互异性由第一条 ini[k]!=ini[i-1] 保证。
            val j = (i + 1 until order.size).firstOrNull { k ->
                ini[k] != ini[i - 1] &&
                    (k == i + 1 || i + 1 >= order.size || ini[k] != ini[i + 1]) &&
                    ini[i] != ini[k] &&
                    (k - 1 == i || ini[i] != ini[k - 1]) &&
                    (k + 1 >= order.size || ini[i] != ini[k + 1])
            }
            if (j == null) break // 后面全同名，无解，保留现状
            val t = order[i]; order[i] = order[j]; order[j] = t
            val c = ini[i]; ini[i] = ini[j]; ini[j] = c
        }
        return order
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        prefs.edit().putString(KEY_REPEAT, next.name).apply()
        _state.value = _state.value.copy(repeatMode = next)
        applyPlaybackModes()
    }

    /**
     * 播放模式四档循环（播放页副控制行的合并按钮）：
     * 关 → 随机 → 列表循环 → 单曲循环 → 关。
     *
     * 随机与循环底层仍是两个正交状态（shuffle / repeatMode，各自持久化到
     * 原有 key，旧版本数据无缝兼容）；这里只是按"一枚按钮"的心智模型切换。
     * 旧数据里可能存在「随机+循环」同时开的组合（两枚按钮时代的合法状态），
     * 随机视为主导，第一次点击直接落回「列表循环」档归一。
     */
    fun cyclePlayMode() {
        val s = _state.value
        val (nextShuffle, nextRepeat) = when {
            s.shuffle -> false to RepeatMode.ALL                       // 随机（含旧组合）→ 列表循环
            s.repeatMode == RepeatMode.OFF -> true to RepeatMode.OFF   // 关 → 随机
            s.repeatMode == RepeatMode.ALL -> false to RepeatMode.ONE  // 列表循环 → 单曲循环
            else -> false to RepeatMode.OFF                            // 单曲循环 → 关
        }
        prefs.edit()
            .putBoolean(KEY_SHUFFLE, nextShuffle)
            .putString(KEY_REPEAT, nextRepeat.name)
            .apply()
        _state.value = s.copy(shuffle = nextShuffle, repeatMode = nextRepeat)
        if (nextShuffle != s.shuffle) {
            // 随机开/关只重排播放器时间线；主页列表恒定不动
            rebuildPlayOrder()
        }
        applyPlaybackModes()
    }

    /**
     * 导入数据后调用：设置、点赞、歌单、计数都已写进存储，但内存里的界面状态和
     * 音效开关还是旧值——旧版要重启 App 才生效，且之后任一设置项写盘会把导入值覆盖回去。
     * 这里按存储重载可持久化的部分，运行态（曲库/队列/播放/弹层）原样保留。
     */
    fun onDataImported() {
        val cur = _state.value
        val fresh = readPrefsState()
        _state.value = fresh.copy(
            allSongs = cur.allSongs, queue = cur.queue, folders = cur.folders,
            currentIndex = cur.currentIndex, isPlaying = cur.isPlaying, durationMs = cur.durationMs,
            loading = cur.loading, refreshing = cur.refreshing,
            recommendations = cur.recommendations, recommendationsVersion = cur.recommendationsVersion,
            report = cur.report, showReport = cur.showReport, showSettings = cur.showSettings,
            systemDark = cur.systemDark, searchQuery = cur.searchQuery,
            sleepTimerMs = cur.sleepTimerMs, sleepTimerEndMs = cur.sleepTimerEndMs,
            activePlaylistId = cur.activePlaylistId, browse = cur.browse,
            likedSongIds = PlayHistory.getLikes(),
            playlists = Playlists.all()
        )
        com.iris.music.ui.IrisMotion.jelly = fresh.jellyAnim
        SpectrumAnalyzer.enabled = fresh.visualizerEnabled
        // 纯 prefs 驱动的音效：重读开关与强度（与 MusicService.onCreate 同源）
        VirtualBass.init(prefs); RangeEnhancer.init(prefs); VirtualSurround.init(prefs)
        SpatialWide.init(prefs); SafeLimiter.init(prefs)
        // 音律震动 / 封面随节拍：检测器开关跟随导入值（r14）
        BassHaptics.setEnabled(fresh.bassHaptics)
        BassHaptics.setCoverBeat(fresh.coverBeatPulse)
        applyPlaybackModes()
        applyFilters(resetToFirst = false)
        updateRecommendations()
    }

    // ==================== 库 / 筛选 ====================

    /** @param force true = 即使正在刷新也重来（改扫描目录时，旧扫描的范围已经错了） */
    fun reloadLibrary(force: Boolean = false) {
        if (_state.value.refreshing && !force) return
        libraryJob?.cancel()
        libraryJob = viewModelScope.launch {
            _state.value = _state.value.copy(refreshing = true)
            // 刷新 = 触发媒体扫描（新文件可被索引）+ 重新读库。
            // rescanAndReload 内部走 IO；文件夹聚合也一并放到 IO，避免大库在主线程算。
            val songs = MusicRepository.rescanAndReload(getApplication(), _state.value.scanRoot)
            val folders = withContext(Dispatchers.Default) { MusicRepository.buildFolders(songs) }
            _state.value = _state.value.copy(
                allSongs = songs,
                folders = folders,
                loading = false,
                refreshing = false
            )
            applyFilters(resetToFirst = true)
            // 队列重建后刷新推荐
            updateRecommendations()
            // 报告里的歌名来自 allSongs，库换了要跟着重算
            refreshReportIfNeeded()
            // 收编孤儿数据：JSON 解析 + 归并较重，放 IO 线程，别卡刷新动画收尾那一帧
            withContext(Dispatchers.IO) { DataTransfer.attachOrphans(getApplication(), songs) }
            // 收编改了点赞/歌单/计数：界面状态跟着刷新，否则要重启才看得到导入结果
            _state.value = _state.value.copy(
                likedSongIds = PlayHistory.getLikes(),
                playlists = Playlists.all()
            )
        }
    }

    // ==================== 限定扫描目录 ====================

    /**
     * 设定"只显示该目录内的音乐"。传 null 表示取消限定、恢复全盘扫描。
     *
     * 目录不存在（被删/换机）时不写入——否则曲库会瞬间变空，用户找不到原因。
     * 设定后立即重扫：曲库范围变了，没必要也不应该让用户再手动刷新一次。
     */
    fun setScanRoot(path: String?) {
        val normalized = path?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        if (normalized != null && !java.io.File(normalized).isDirectory) return
        prefs.edit().putString(KEY_SCAN_ROOT, normalized.orEmpty()).apply()
        _state.value = _state.value.copy(scanRoot = normalized)
        reloadLibrary(force = true)
    }

    /** 解析 SAF 选中的目录 → 绝对路径。拿不到真实路径（部分文档提供方）时返回 null。 */
    fun resolveScanRoot(uri: android.net.Uri): String? =
        ScanPath.resolve(getApplication(), uri)

    /** 仅重新计算推荐（不重扫媒体、不改队列） */
    fun refreshRecommendations() {
        if (_state.value.refreshing) return
        _state.value = _state.value.copy(refreshing = true)
        val pool = recommendationPool()
        val exploration = _state.value.exploration
        // 纯元数据排序，毫秒级
        val recs = Recommender.recommend(pool, exploration = exploration)
        // 延迟 500ms 后重置（保证旋转动画可见）
        viewModelScope.launch {
            kotlinx.coroutines.delay(500)
            _state.value = _state.value.copy(
                recommendations = recs,
                recommendationsVersion = _state.value.recommendationsVersion + 1,
                refreshing = false
            )
        }
    }

    fun updateSearch(query: String) {
        _state.value = _state.value.copy(searchQuery = query)
        // 防抖：停止输入 250ms 后才执行过滤，避免每个字符都重写队列
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(250)
            applyFilters(resetToFirst = false)
        }
    }

    fun toggleFolder(path: String) {
        val cur = _state.value.selectedFolders
        val next = if (path in cur) cur - path else cur + path
        _state.value = _state.value.copy(selectedFolders = next)
        saveSelectedFolders(next)
        applyFilters(resetToFirst = true)
        // 推荐候选池跟随筛选范围，选了文件夹推荐也要跟着收窄
        updateRecommendations()
    }

    /** 清空文件夹选择（回到全部音乐） */
    fun clearFolders() {
        _state.value = _state.value.copy(selectedFolders = emptySet())
        saveSelectedFolders(emptySet())
        applyFilters(resetToFirst = true)
        updateRecommendations()
    }

    // ==================== 自定义歌单 ====================

    /** 刷新歌单列表（增删后同步到 state） */
    private fun refreshPlaylists() {
        _state.value = _state.value.copy(playlists = Playlists.all())
    }

    /** 创建歌单并选中它 */
    fun createPlaylist(name: String): Long {
        val id = Playlists.create(name)
        refreshPlaylists()
        selectPlaylist(id)
        return id
    }

    /** 重命名歌单 */
    fun renamePlaylist(playlistId: Long, newName: String) {
        Playlists.rename(playlistId, newName)
        refreshPlaylists()
    }

    /** 删除歌单；若正选中则回到全部 */
    fun deletePlaylist(playlistId: Long) {
        Playlists.delete(playlistId)
        if (_state.value.activePlaylistId == playlistId) {
            _state.value = _state.value.copy(activePlaylistId = null)
            prefs.edit().putLong(KEY_ACTIVE_PLAYLIST, -1L).apply()
            applyFilters(resetToFirst = true)
        }
        refreshPlaylists()
    }

    /**
     * 选中歌单（null = 回到文件夹视图）。
     * 传 [Playlists.LIKED_PLAYLIST_ID] 即进入「我喜欢」虚拟歌单。
     */
    fun selectPlaylist(playlistId: Long?) {
        _state.value = _state.value.copy(activePlaylistId = playlistId, browse = null)
        prefs.edit().putLong(KEY_ACTIVE_PLAYLIST, playlistId ?: -1L).apply()
        saveBrowse(null)
        applyFilters(resetToFirst = true)
    }

    // ==================== 分类浏览（艺术家 / 专辑） ====================

    /**
     * 进入某位艺术家 / 某张专辑（null = 退出分类，回到全部）。
     * 与歌单互斥：进分类即退出当前歌单；文件夹/收藏筛选此时不叠加
     * （"看某位歌手的全部歌"不该被文件夹勾选悄悄截掉一半）。
     */
    fun selectBrowse(filter: BrowseFilter?) {
        // 分类是叠加筛选，不清歌单选择：在"当前视图"内过滤
        _state.value = _state.value.copy(browse = filter)
        saveBrowse(filter)
        applyFilters(resetToFirst = true)
    }

    /** 主页分类分区：null=关，非 null=列表按该维度归组重排 */
    fun setBrowseSections(kind: BrowseKind?) {
        prefs.edit().putString(KEY_BROWSE_SECTIONS, kind?.name).apply()
        _state.value = _state.value.copy(browseSections = kind)
        applyFilters(resetToFirst = true)
    }

    private fun readBrowseSections(): BrowseKind? =
        runCatching { BrowseKind.valueOf(prefs.getString(KEY_BROWSE_SECTIONS, null) ?: return null) }.getOrNull()

    /**
     * 某个维度下的全部分组：名称 + 歌曲数，按拼音/字母排序。
     * 纯计算，供分类弹层直接调用（数千首歌毫秒级）；UI 侧用 remember(allSongs) 缓存。
     */
    fun groups(kind: BrowseKind): List<Pair<String, Int>> {
        val counts = HashMap<String, Int>()
        _state.value.allSongs.forEach { song ->
            song.groupKeys(kind).forEach { k -> counts[k] = (counts[k] ?: 0) + 1 }
        }
        val keyed = counts.entries.map { Triple(it.key, it.value, zhCollator.getCollationKey(it.key)) }
        return keyed.sortedWith { a, b -> a.third.compareTo(b.third) }.map { it.first to it.second }
    }

    private fun saveBrowse(filter: BrowseFilter?) {
        prefs.edit()
            .putString(KEY_BROWSE_KIND, filter?.kind?.name)
            .putString(KEY_BROWSE_NAME, filter?.name)
            .apply()
    }

    private fun readBrowse(): BrowseFilter? {
        val kind = runCatching { BrowseKind.valueOf(prefs.getString(KEY_BROWSE_KIND, null) ?: return null) }
            .getOrNull() ?: return null
        val name = prefs.getString(KEY_BROWSE_NAME, null) ?: return null
        return BrowseFilter(kind, name)
    }

    // ==================== 全屏卡片 ====================

    fun setFullScreenCard(on: Boolean) {
        prefs.edit().putBoolean(KEY_FULLSCREEN_CARD, on).apply()
        _state.value = _state.value.copy(fullScreenCard = on)
    }

    fun toggleFullScreenCard() = setFullScreenCard(!_state.value.fullScreenCard)
    /**
     * 把一首歌加入歌单。
     *
     * [Playlists.LIKED_PLAYLIST_ID] 是「我喜欢」虚拟歌单：它的数据源就是红心集合，
     * 所以「加入我喜欢」= 点赞，而不是往自定义歌单表里多写一条。
     */
    fun addToPlaylist(playlistId: Long, songId: Long) {
        if (playlistId == Playlists.LIKED_PLAYLIST_ID) {
            setLiked(songId, true)
            return
        }
        Playlists.addSong(playlistId, songId)
        refreshPlaylists()
        // 若当前正显示该歌单，需要把新歌加入队列
        if (_state.value.activePlaylistId == playlistId) applyFilters(resetToFirst = false)
    }
    /**
     * 把一首歌移出歌单（「我喜欢」= 取消点赞）。
     *
     * 移出当前正在播的那首会连带重建播放队列（显示列表与队列同源），
     * 这是点「移出」的预期后果，不做二次确认；UI 文案已写明。
     */
    fun removeFromPlaylist(playlistId: Long, songId: Long) {
        if (playlistId == Playlists.LIKED_PLAYLIST_ID) {
            setLiked(songId, false)
            return
        }
        Playlists.removeSong(playlistId, songId)
        refreshPlaylists()
        if (_state.value.activePlaylistId == playlistId) applyFilters(resetToFirst = false)
    }

    fun setSortOrder(order: SortOrder) {
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
        _state.value = _state.value.copy(sortOrder = order)
        applyFilters(resetToFirst = false)
    }
    fun setSortDirection(direction: SortDirection) {
        prefs.edit().putString(KEY_SORT_DIRECTION, direction.name).apply()
        _state.value = _state.value.copy(sortDirection = direction)
        applyFilters(resetToFirst = false)
    }

    // ==================== 设置 ====================

    fun toggleSettings(show: Boolean) {
        _state.value = _state.value.copy(showSettings = show)
    }

    fun setTheme(theme: IrisTheme) {
        prefs.edit().putString(KEY_THEME, theme.name).apply()
        _state.value = _state.value.copy(theme = theme)
    }

    fun setMode(mode: IrisMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _state.value = _state.value.copy(mode = mode)
    }

    /** 表面材质：实色 / 毛玻璃 / 液态玻璃 */
    fun setSurfaceStyle(style: IrisSurfaceStyle) {
        prefs.edit().putString(KEY_SURFACE_STYLE, style.name).apply()
        _state.value = _state.value.copy(surfaceStyle = style)
    }

    /** 自定义主题取色：主/次色（ARGB_8888）。调用方通常随后 setTheme(CUSTOM)。 */
    fun setCustomColors(primaryArgb: Long, secondaryArgb: Long) {
        prefs.edit()
            .putLong(KEY_CUSTOM_PRIMARY, primaryArgb)
            .putLong(KEY_CUSTOM_SECONDARY, secondaryArgb)
            .apply()
        _state.value = _state.value.copy(
            customPrimaryArgb = primaryArgb,
            customSecondaryArgb = secondaryArgb
        )
    }

    /**
     * 自定义背景图。传入 SAF 返回的 content URI；传 null 清除自定义背景、回退专辑封面。
     * 这里尝试持久化读权限，使重启后仍能读取该图；若来源不支持持久授权，
     * 本次会话仍可用，重启后会自动回退到封面（不崩）。
     */
    fun setCustomBackground(uri: android.net.Uri?) {
        if (uri == null) {
            prefs.edit().remove(KEY_CUSTOM_BG_URI).apply()
            _state.value = _state.value.copy(customBackgroundUri = null)
            return
        }
        val ctx = getApplication<android.app.Application>()
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        prefs.edit().putString(KEY_CUSTOM_BG_URI, uri.toString()).apply()
        _state.value = _state.value.copy(customBackgroundUri = uri.toString())
    }

    /**
     * 界面排布：纵向列表 / 横向卡片 / 堆叠卡片。
     *
     * 切到卡片模式时把队列位置对齐到一个有效下标：卡片模式没有"未选中"这个状态，
     * currentIndex 还是 -1 的话第一张卡会是空的（冷启动没点过歌就是这个情况）。
     */
    fun setLayout(layout: IrisLayout) {
        prefs.edit().putString(KEY_LAYOUT, layout.name).apply()
        _state.value = _state.value.copy(layout = layout)
        if (layout.isDeck && _state.value.currentIndex < 0 && _state.value.queue.isNotEmpty()) {
            _state.value = _state.value.copy(currentIndex = 0)
        }
    }

    private var lastLayoutCycleAt = 0L

    /**
     * 布局按钮：从 ViewModel 当前值取下一档，而不是用界面捕获的 state.layout.next——
     * 连点时两次点击之间界面还没重组，捕获的旧值会让第二下"切回同一个"，表现为切不动。
     * 再加 280ms 防抖：交叉淡化 420ms 内连点只认第一下，不让三套布局在过渡中层层叠建。
     */
    fun cycleLayout() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastLayoutCycleAt < 280L) return
        lastLayoutCycleAt = now
        setLayout(_state.value.layout.next)
    }

    /** 模糊浓度倍率，同时作用于毛玻璃半径与液态玻璃各层级半径 */
    fun setGlassBlur(scale: Float) {
        val v = scale.coerceIn(GLASS_BLUR_MIN, GLASS_BLUR_MAX)
        prefs.edit().putFloat(KEY_GLASS_BLUR, v).apply()
        _state.value = _state.value.copy(glassBlur = v)
    }

    /** 背景封面模糊半径（dp）。0 = 封面清晰可见，越大越糊 */
    fun setBgBlur(dp: Float) {
        val v = dp.coerceIn(BG_BLUR_MIN, BG_BLUR_MAX)
        prefs.edit().putFloat(KEY_BG_BLUR, v).apply()
        _state.value = _state.value.copy(bgBlur = v)
    }

    fun setRowSize(size: Int) {
        val s = size.coerceIn(0, 2)
        prefs.edit().putInt(KEY_ROW_SIZE, s).apply()
        _state.value = _state.value.copy(rowSize = s)
    }

    fun setShowRowCover(show: Boolean) {
        prefs.edit().putBoolean(KEY_ROW_COVER, show).apply()
        _state.value = _state.value.copy(showRowCover = show)
    }
    fun setShowRowArtist(show: Boolean) {
        prefs.edit().putBoolean(KEY_ROW_ARTIST, show).apply()
        _state.value = _state.value.copy(showRowArtist = show)
    }
    fun setShowRowPlaylist(show: Boolean) {
        prefs.edit().putBoolean(KEY_ROW_PLAYLIST, show).apply()
        _state.value = _state.value.copy(showRowPlaylist = show)
    }
    fun setSearchPersistent(on: Boolean) {
        prefs.edit().putBoolean(KEY_SEARCH_PERSISTENT, on).apply()
        _state.value = _state.value.copy(searchPersistent = on)
    }

    fun setShowLikedBadge(show: Boolean) {
        prefs.edit().putBoolean(KEY_LIKED_BADGE, show).apply()
        _state.value = _state.value.copy(showLikedBadge = show)
    }

    /**
     * 切换可视化频谱。关闭时 SpectrumAnalyzer 会跳过全部 FFT 计算，
     * 因此这里同步开关分析器而不是只改 UI 标志。
     */
    fun setVisualizerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VISUALIZER, enabled).apply()
        SpectrumAnalyzer.enabled = enabled
        _state.value = _state.value.copy(visualizerEnabled = enabled)
    }

/** 实验性：物理动效开关（频谱倾斜 + 封面摇动 合并，一个开关同时控制）。 */
    fun setPhysicsFx(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TILT_SPECTRUM, enabled).putBoolean(KEY_COVER_SHAKE, enabled).apply()
        _state.value = _state.value.copy(tiltSpectrum = enabled, coverShake = enabled)
    }

    /** 全屏歌词对齐：0=靠左 1=居中 2=靠右 */
    fun setLyricAlign(align: Int) {
        val a = align.coerceIn(0, 2)
        prefs.edit().putInt(KEY_LYRIC_ALIGN, a).apply()
        _state.value = _state.value.copy(lyricAlign = a)
    }
    /** 封面左下角单行歌词开关。 */
    fun setCoverLyric(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COVER_LYRIC, enabled).apply()
        _state.value = _state.value.copy(coverLyric = enabled)
    }
    /** 封面歌词同时显示几行（1..3）。 */
    fun setCoverLyricLines(lines: Int) {
        val n = lines.coerceIn(1, 3)
        prefs.edit().putInt(KEY_COVER_LYRIC_LINES, n).apply()
        _state.value = _state.value.copy(coverLyricLines = n)
    }
    /** 封面歌词铺满整张封面（仅堆叠/横向卡片布局生效）。 */
    fun setCoverLyricFull(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COVER_LYRIC_FULL, enabled).apply()
        _state.value = _state.value.copy(coverLyricFull = enabled)
    }
    /** 全屏歌词背景用专辑封面（issue #8）。 */
    fun setLyricCoverBg(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LYRIC_COVER_BG, enabled).apply()
        _state.value = _state.value.copy(lyricCoverBg = enabled)
    }
    /** 全屏歌词伪逐字扫光开关。 */
    fun setKaraokeLyric(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KARAOKE_LYRIC, enabled).apply()
        _state.value = _state.value.copy(karaokeLyric = enabled)
    }
    /** 上栏静止时是否淡到完全透明。 */
    fun setTopBarAutoHide(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TOPBAR_AUTOHIDE, enabled).apply()
        _state.value = _state.value.copy(topBarAutoHide = enabled)
    }

    /** 设置全局圆角基准（dp），0=直角，44=接近胶囊 */
    fun setCornerBase(dp: Float) {
        val v = dp.coerceIn(0f, 44f)
        prefs.edit().putFloat(KEY_CORNER_BASE, v).apply()
        _state.value = _state.value.copy(cornerBase = v)
    }
    fun setFontScale(scale: Float) {
        val v = scale.coerceIn(0.85f, 1.30f)
        prefs.edit().putFloat(KEY_FONT_SCALE, v).apply()
        _state.value = _state.value.copy(fontScale = v)
    }

    fun setUiFont(font: Int) {
        val v = if (font == 1) 1 else 0
        prefs.edit().putInt(KEY_UI_FONT, v).apply()
        _state.value = _state.value.copy(uiFont = v)
    }

    fun setLyricFont(font: Int) {
        val v = font.coerceIn(0, 1)
        prefs.edit().putInt(KEY_LYRIC_FONT, v).apply()
        _state.value = _state.value.copy(lyricFont = v)
    }

    fun setLyricFontSize(size: Float) {
        val v = size.coerceIn(14f, 32f)
        prefs.edit().putFloat(KEY_LYRIC_FONT_SIZE, v).apply()
        _state.value = _state.value.copy(lyricFontSize = v)
    }

    /**
     * 音乐渐入渐出开关。服务与 UI 同进程，FadeController 的静态字段可直接写，
     * 无需经由 MediaController 传命令。
     */
    fun setFadeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(FadeController.KEY_ENABLED, enabled).apply()
        FadeController.enabled = enabled
        if (!enabled) FadeController.resetVolume()
        _state.value = _state.value.copy(fadeEnabled = enabled)
    }

    /** 渐变时长（毫秒） */
    fun setFadeMs(ms: Long) {
        val v = ms.coerceIn(FadeController.MIN_FADE_MS, FadeController.MAX_FADE_MS)
        prefs.edit().putLong(FadeController.KEY_FADE_MS, v).apply()
        FadeController.fadeMs = v
        _state.value = _state.value.copy(fadeMs = v)
    }

    /** 触感反馈开关 */
    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(Haptics.KEY_ENABLED, enabled).apply()
        Haptics.enabled = enabled
        _state.value = _state.value.copy(hapticsEnabled = enabled)
        // 打开时立刻给一次反馈，让用户当场感知强度
        if (enabled) Haptics.click()
    }
    /** 拖动刻度震动独立开关（进度条/唱片墙滑动） */
    fun setHapticsDrag(enabled: Boolean) {
        prefs.edit().putBoolean(Haptics.KEY_DRAG_ENABLED, enabled).apply()
        Haptics.dragEnabled = enabled
        _state.value = _state.value.copy(hapticsDrag = enabled)
        if (enabled) Haptics.drag(0.5f, 120000L)
    }

    /** 歌单页"为你推荐"区域显示开关 */
    fun setShowRecommendations(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_RECS, show).apply()
        _state.value = _state.value.copy(showRecommendations = show)
    }

    /** 上栏排序行显示开关 */
    fun setShowSortBar(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SORT_BAR, show).apply()
        _state.value = _state.value.copy(showSortBar = show)
    }
    /** 海报墙果冻动效开关 */
    fun setJellyAnim(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_JELLY_ANIM, enabled).apply()
        _state.value = _state.value.copy(jellyAnim = enabled)
        com.iris.music.ui.IrisMotion.jelly = enabled
    }

    /** 无声略过（beta） */
    fun setSilenceSkip(enabled: Boolean) {
        prefs.edit().putBoolean(SilenceSkipper.KEY_ENABLED, enabled).apply()
        SilenceSkipper.setEnabled(enabled)
        _state.value = _state.value.copy(silenceSkip = enabled)
    }

    /** 低音马达震动（beta · 多维听感） */
    fun setBassHaptics(enabled: Boolean) {
        prefs.edit().putBoolean(BassHaptics.KEY_ENABLED, enabled).apply()
        BassHaptics.setEnabled(enabled)
        _state.value = _state.value.copy(bassHaptics = enabled)
    }

    /** r14：封面随节拍跳动（复用音律震动的底鼓检测，震动关闭时也可用） */
    fun setCoverBeatPulse(enabled: Boolean) {
        prefs.edit().putBoolean(BassHaptics.KEY_COVER_BEAT, enabled).apply()
        BassHaptics.setCoverBeat(enabled)
        _state.value = _state.value.copy(coverBeatPulse = enabled)
    }

    /** 震动强度：0=轻点 1=标准 2=重击 */
    fun setBassHapticsIntensity(level: Int) {
        val lv = level.coerceIn(0, 100)
        prefs.edit().putInt(BassHaptics.KEY_STRENGTH, lv).apply()
        BassHaptics.setIntensity(lv)
        BassHaptics.preview(lv) // 松手即时预览
        _state.value = _state.value.copy(bassHapticsIntensity = lv)
    }

    /** 单次震动时长 ms，1-30 */
    fun setBassHapticsPulseMs(ms: Int) {
        val v = ms.coerceIn(1, 30)
        prefs.edit().putInt(BassHaptics.KEY_PULSE_MS, v).apply()
        BassHaptics.setPulseMs(v)
        _state.value = _state.value.copy(bassHapticsPulseMs = v)
    }

    /** 触发灵敏度 1-10，越大越容易触发 */
    fun setBassHapticsSensitivity(level: Int) {
        val v = level.coerceIn(1, 10)
        prefs.edit().putInt(BassHaptics.KEY_SENSITIVITY, v).apply()
        BassHaptics.setSensitivity(v)
        _state.value = _state.value.copy(bassHapticsSensitivity = v)
    }

    /** 低音截止频率 Hz：120–320，多少 Hz 以下算作低音走底鼓闷震 */
    fun setBassHapticsLowCutoff(hz: Int) {
        val v = hz.coerceIn(120, 320)
        prefs.edit().putInt(BassHaptics.KEY_LOW_CUTOFF, v).apply()
        BassHaptics.setLowCutoffHz(v)
        _state.value = _state.value.copy(bassHapticsLowCutoff = v)
    }

    /** 自适应：时长/灵敏度跟随音乐实时变化 */
    fun setBassHapticsSync(ms: Int) {
        val v = ms.coerceIn(-250, 250)
        prefs.edit().putInt(BassHaptics.KEY_SYNC_OFFSET, v).apply()
        BassHaptics.setSyncOffsetMs(v)
        _state.value = _state.value.copy(bassHapticsSync = v)
    }

    fun setBassHapticsAdaptive(enabled: Boolean) {
        prefs.edit().putBoolean(BassHaptics.KEY_ADAPTIVE, enabled).apply()
        BassHaptics.setAdaptive(enabled)
        _state.value = _state.value.copy(bassHapticsAdaptive = enabled)
    }
    // ==================== V2.2 声音增强 ====================
    /** 虚拟低音（beta · 多维听感）：心理声学谐波合成 */
    fun setVirtualBass(enabled: Boolean) {
        prefs.edit().putBoolean(VirtualBass.KEY_ENABLED, enabled).apply()
        VirtualBass.setEnabled(enabled)
        _state.value = _state.value.copy(virtualBass = enabled)
    }
    /** 虚拟低音混合强度 0-100 */
    fun setVirtualBassStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(VirtualBass.KEY_STRENGTH, x).apply()
        VirtualBass.setStrength(x)
        _state.value = _state.value.copy(virtualBassStrength = x)
    }
    /** 动态范围增强（beta · 多维听感）：压缩 + 化妆增益 */
    fun setRangeEnhancer(enabled: Boolean) {
        prefs.edit().putBoolean(RangeEnhancer.KEY_ENABLED, enabled).apply()
        RangeEnhancer.setEnabled(enabled)
        _state.value = _state.value.copy(rangeEnhancer = enabled)
    }
    /** 动态范围增强强度 0-100 */
    fun setRangeEnhancerStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(RangeEnhancer.KEY_STRENGTH, x).apply()
        RangeEnhancer.setStrength(x)
        _state.value = _state.value.copy(rangeEnhancerStrength = x)
    }
    /** 虚拟环绕（beta · 多维听感）：立体声声场展宽 */
    fun setVirtualSurround(enabled: Boolean) {
        prefs.edit().putBoolean(VirtualSurround.KEY_ENABLED, enabled).apply()
        VirtualSurround.setEnabled(enabled)
        _state.value = _state.value.copy(virtualSurround = enabled)
    }
    /** 虚拟环绕强度 0-100 */
    fun setVirtualSurroundStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(VirtualSurround.KEY_STRENGTH, x).apply()
        VirtualSurround.setStrength(x)
        _state.value = _state.value.copy(virtualSurroundStrength = x)
    }

    /** 宽场环绕（beta · 多维听感）：多频段展宽 + 早期反射，进一步提升空间感 */
    fun setSpatialWide(enabled: Boolean) {
        prefs.edit().putBoolean(SpatialWide.KEY_ENABLED, enabled).apply()
        SpatialWide.setEnabled(enabled)
        _state.value = _state.value.copy(spatialWide = enabled)
    }
    /** 宽场环绕强度 0-100 */
    fun setSpatialWideStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(SpatialWide.KEY_STRENGTH, x).apply()
        SpatialWide.setStrength(x)
        _state.value = _state.value.copy(spatialWideStrength = x)
    }

    /** 防失真限幅（V3.10）：防止推高/增强后削波撕裂 */
    fun setSafeLimiter(enabled: Boolean) {
        prefs.edit().putBoolean(SafeLimiter.KEY_ENABLED, enabled).apply()
        SafeLimiter.setEnabled(enabled)
        _state.value = _state.value.copy(safeLimiter = enabled)
    }
    /** 防失真限幅强度 0-100 */
    fun setSafeLimiterStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(SafeLimiter.KEY_STRENGTH, x).apply()
        SafeLimiter.setStrength(x)
        _state.value = _state.value.copy(safeLimiterStrength = x)
    }
    /** 曲间响度均衡（V3.11）开关 */
    fun setLoudnorm(enabled: Boolean) {
        prefs.edit().putBoolean(TrackGain.KEY_ENABLED, enabled).apply()
        TrackGain.setEnabled(enabled)
        _state.value = _state.value.copy(loudnorm = enabled)
    }
    /** 响度均衡拉平力度 0-100 */
    fun setLoudnormStrength(v: Int) {
        val x = v.coerceIn(0, 100)
        prefs.edit().putInt(TrackGain.KEY_STRENGTH, x).apply()
        TrackGain.setStrength(x)
        _state.value = _state.value.copy(loudnormStrength = x)
    }

    /** 一键复位全部音效：面板里 7 个独立音效全部关停、强度回到默认（配合 EQ 曲线 reset 构成完整 Reset） */
    fun resetAllEffects() {
        setBassHaptics(false)
        setBassHapticsIntensity(55)
        setBassHapticsPulseMs(20)
        setBassHapticsSensitivity(5)
        setBassHapticsLowCutoff(250)
        setBassHapticsAdaptive(false)
        setBassHapticsSync(0)
        setVirtualBass(false)
        setVirtualBassStrength(50)
        setRangeEnhancer(false)
        setRangeEnhancerStrength(70)
        setVirtualSurround(false)
        setVirtualSurroundStrength(40)
        setSpatialWide(false)
        setSpatialWideStrength(50)
        setSafeLimiter(false)
        setSafeLimiterStrength(30)
        setLoudnorm(false)
        setLoudnormStrength(70)
    }

    // ==================== 点赞 ====================
    fun toggleLike(songId: Long) {
        setLiked(songId, songId !in _state.value.likedSongIds)
    }
    /**
     * 点赞的唯一落点：写盘 + 状态 + 推荐缓存 + 视图同步。
     *
     * 红心集合同时是「我喜欢」虚拟歌单的数据源，所以两种视图
     * （旧收藏开关 onlyLiked / activePlaylistId==我喜欢）都要跟着重刷，
     * 否则在「我喜欢」里点心取消，那首歌还留在屏上。
     */
    private fun setLiked(songId: Long, liked: Boolean) {
        if ((songId in _state.value.likedSongIds) == liked) return
        PlayHistory.toggleLike(songId)
        _state.value = _state.value.copy(likedSongIds = PlayHistory.getLikes())
        // 点赞是单项最强信号（×1.5），不失效缓存的话推荐结果不会变
        updateRecommendations()
        if (_state.value.onlyLiked ||
            _state.value.activePlaylistId == Playlists.LIKED_PLAYLIST_ID
        ) applyFilters(resetToFirst = false)
    }
    /** 队列仅显示点赞歌曲（旧「我的收藏」开关） */
    fun setOnlyLiked(only: Boolean) {
        _state.value = _state.value.copy(onlyLiked = only)
        applyFilters(resetToFirst = true)
    }

// ==================== 睡眠定时器 ====================
    // 计时权威在 playback.SleepTimer（随 MusicService 进程存活，界面销毁不失效）。
    // 这里只负责：下发设置 + 把到期/恢复映射到 UI 状态。

    /** 设置睡眠定时器，minutes <= 0 视为取消 */
    fun setSleepTimer(minutes: Int) {
        val app = getApplication<Application>()
        if (minutes <= 0) {
            SleepTimer.cancel()
            _state.value = _state.value.copy(sleepTimerMs = 0L, sleepTimerEndMs = 0L)
            return
        }
        val totalMs = minutes * 60_000L
        val end = SleepTimer.set(app, minutes)
        prefs.edit().putInt(KEY_SLEEP_LAST_MIN, minutes).apply()
        _state.value = _state.value.copy(
            sleepTimerMs = totalMs,
            sleepTimerEndMs = end,
            sleepLastMinutes = minutes
        )
    }

    /**
     * 在当前定时基础上延长 [minutes] 分钟（快捷「+10」）。没有定时就等同新设。
     * 剩余时间按墙钟算，向上取整到分钟，避免"+10 后显示 9 分 59 秒"。
     */
    fun extendSleepTimer(minutes: Int) {
        val s = _state.value
        if (s.sleepTimerEndMs <= 0L) { setSleepTimer(minutes); return }
        val remainMs = (s.sleepTimerEndMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val remainMin = ((remainMs + 59_999L) / 60_000L).toInt()
        val total = (remainMin + minutes).coerceAtMost(SLEEP_MAX_MIN)
        val end = SleepTimer.set(getApplication(), total)
        _state.value = s.copy(sleepTimerMs = total * 60_000L, sleepTimerEndMs = end)
    }

    fun cancelSleepTimer() {
        SleepTimer.cancel()
        if (_state.value.sleepTimerMs > 0) {
            _state.value = _state.value.copy(sleepTimerMs = 0L, sleepTimerEndMs = 0L)
        }
    }

    // ==================== 听歌报告 ====================

    /**
     * 打开/关闭听歌报告。
     *
     * 每次打开都重读一次明细：音乐是在服务进程里记账的，UI 这边缓存下来会越看越旧
     * （挂后台听了一小时回来还是打开前的数字）。读文件 + 聚合都在 IO 线程。
     */
    fun toggleReport(show: Boolean) {
        _state.value = _state.value.copy(showReport = show)
        if (show) loadReport(_state.value.report.range)
    }

    /** 切换日/周/月/年。明细已在内存里就地重算，不再碰磁盘 */
    fun setReportRange(range: StatRange) {
        val cached = statEntries
        if (cached != null) {
            _state.value = _state.value.copy(
                report = ListenReportBuilder.build(cached, _state.value.allSongs, range)
            )
        } else {
            loadReport(range)
        }
    }

    /** 从报告里点歌：按 ID 找回 Song 再走正常播放路径 */
    fun playSongById(songId: Long) {
        val song = _state.value.allSongs.firstOrNull { it.id == songId } ?: return
        playSong(song)
    }

    private fun loadReport(range: StatRange) {
        reportJob?.cancel()
        // loading 只在没有旧数据时置位：切范围时保留上一份，避免整块闪一下"统计中"
        if (statEntries == null) {
            _state.value = _state.value.copy(report = _state.value.report.copy(loading = true))
        }
        reportJob = viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { ListenStats.load() }
            statEntries = entries
            val report = withContext(Dispatchers.Default) {
                ListenReportBuilder.build(entries, _state.value.allSongs, range)
            }
            _state.value = _state.value.copy(report = report)
        }
    }

    /**
     * 库变化后重算已生成的报告。
     *
     * 明细里只有歌曲 ID，标题/艺术家/曲长都要现查 allSongs。库是异步加载的，
     * 若报告先建好，排行榜会整列显示"已移除的歌曲"，刷新库后新增的歌也对不上。
     */
    private fun refreshReportIfNeeded() {
        val entries = statEntries ?: return
        _state.value = _state.value.copy(
            report = ListenReportBuilder.build(entries, _state.value.allSongs, _state.value.report.range)
        )
    }

    // ==================== 内部实现 ====================

    private fun connectController() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, MusicService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future

        future.addListener({
            runCatching {
                // ViewModel 已销毁才连上：立即释放，别把会话绑定泄漏在死对象上
                if (cleared) { MediaController.releaseFuture(future); return@runCatching }
                val c = future.get()
                c.addListener(listener)
                controller = c
                applyPlaybackModes()

                // 服务还活着（划后台再回来、Activity 被重建）：播放器里那首才是真相，
                // 用它覆盖 prefs 里的记录，免得恢复成更早的一首。
                c.currentMediaItem?.mediaId?.toLongOrNull()?.let { id ->
                    pendingRestoreId = id
                    pendingRestorePos = c.currentPosition.coerceAtLeast(0L)
                }

                // 这里不能无条件 pushQueue。连上的瞬间 UI 队列通常还是空的（库在异步加载中），
                // 而 pushQueue 见到空队列会 clearMediaItems，把服务里正在放的队列直接掐掉，
                // 随后 loadLibrary 又从第 0 首重建 —— "划后台回来变回第一首歌"就是这么来的。
                //
                // 队列已就绪才推：这条兜底是必要的，库有可能比连接先加载完，那一次
                // applyFilters 里的 pushQueue 会因为 controller 还是 null 而空转。
                if (_state.value.queue.isNotEmpty()) {
                    // 优先对齐要恢复的那首；找不到就退回队列现有下标
                    val restoreId = pendingRestoreId
                    val hit = if (restoreId != null) {
                        _state.value.queue.indexOfFirst { it.id == restoreId }
                    } else -1
                    pendingRestoreId = null
                    val startPos = if (hit >= 0) pendingRestorePos else c.currentPosition.coerceAtLeast(0L)
                    pendingRestorePos = 0L
                    pushQueue(
                        startIndex = if (hit >= 0) hit else _state.value.currentIndex.coerceAtLeast(0),
                        startPositionMs = startPos
                    )
                }
                viewModelScope.launch { warmUpSync() }
            }
        }, MoreExecutors.directExecutor())
    }

    /** 连接建立初期 controller 状态可能还没就绪，短轮询几次直到拿到有效索引 */
    private suspend fun warmUpSync() {
        repeat(10) {
            delay(200)
            syncFromController()
            if (_state.value.currentIndex >= 0) return
        }
    }

    /** 播放进度轮询：仅在播放中且进度变化时刷新，减少无谓重组 */
    private suspend fun tickPosition() {
        var lastPos = -1L
        while (true) {
            val c = controller
            if (c != null && c.isPlaying) {
                // 队列重建窗口（随机/筛选）里索引错位：跳过这一拍，
                // 等下次轮询时队列与播放器对齐了再刷新进度
                val song = _state.value.currentSong
                val cid = c.currentMediaItem?.mediaId?.toLongOrNull()
                if (song != null && cid != null && song.id != cid) {
                    delay(200)
                    continue
                }
                val pos = c.currentPosition
                if (pos != lastPos) {
                    lastPos = pos
                    // 进度走独立流，不再整份 copy 87 字段的 UI 状态（那会让整棵界面树 2Hz 重组）
                    _position.value = pos
                    val dur = c.duration.coerceAtLeast(0L)
                    if (dur != _state.value.durationMs) _state.value = _state.value.copy(durationMs = dur)
                    persistPlayback(throttle = true)
                }
            } else {
                // 暂停/无控制器：位置不会变，降频到 2s 一次只为感知播放恢复
                delay(2000)
                continue
            }
            // 界面不在前台（没人收集进度）时降到 2s 一拍：只为限流落盘断点，省电
            delay(if (_position.subscriptionCount.value > 0) 500L else 2000L)
        }
    }

    /**
     * 记录"当前在放哪首、放到哪儿"。
     *
     * 进程被杀之后 MediaSession 也没了，重启只能靠这份记录恢复，
     * 否则冷启动永远从第一首开始。写得很频繁没意义，默认每 5 秒落一次。
     */
    private fun persistPlayback(throttle: Boolean) {
        val song = _state.value.currentSong ?: return
        val now = System.currentTimeMillis()
        if (throttle && now - lastPersistMs < 5_000L) return
        lastPersistMs = now
        prefs.edit()
            .putLong(KEY_LAST_SONG, song.id)
            .putLong(KEY_LAST_POS, (controller?.currentPosition ?: _position.value).coerceAtLeast(0L))
            .apply()
    }

    private fun syncFromController() {
        val c = controller ?: return

        // UI 的 currentIndex 必须落在【主页队列】里正在播的那首上。
        // 播放器时间线开着随机时是洗牌序，c.currentMediaItemIndex 与主页下标
        // 完全不对应——必须按 mediaId 反查主页队列下标，高亮才是对的。
        val cid = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (pendingSongId != -1L) {
            val stale = cid != pendingSongId &&
                android.os.SystemClock.uptimeMillis() - pendingSince < 1500L
            if (stale) return
            pendingSongId = -1L
        }
        val newIndex = if (cid != null) _state.value.queue.indexOfFirst { it.id == cid }
            .takeIf { it >= 0 } ?: c.currentMediaItemIndex else c.currentMediaItemIndex
        val newSong = _state.value.queue.getOrNull(newIndex)

        // 队列重建中途（筛选/收藏）：UI 队列已换新，controller 索引还指着
        // 旧位置，读到的 position/duration 是脏的。（按 id 对齐后此错位已基本消除，
        // 保留防御：id 都对得上才继续。）
        if (newSong != null && cid != null && newSong.id != cid) return

        // 切歌追踪：如果歌曲变了，记录上一首歌的播放时长
        // 播放计数已挪进 MusicService（服务里按曲目切换结算），这里不再记，避免双计
        if (newSong != null && newSong.id != prevSongId) {
            prevSongId = newSong.id
            // 新曲从头走表：闭合段清零，当前段按播放器状态开启
            prevAccumMs = 0L
            prevLegStartElapsed = if (c.isPlaying) android.os.SystemClock.elapsedRealtime() else 0L
            // 切歌是关键节点，不走限流，立刻落盘
            _state.value = _state.value.copy(currentIndex = newIndex)
            persistPlayback(throttle = false)
        }

        _state.value = _state.value.copy(
            currentIndex = newIndex,
            isPlaying = c.isPlaying,
            durationMs = c.duration.coerceAtLeast(0L)
        )
        _position.value = c.currentPosition

        // 切歌后不自动刷新推荐——推荐保持稳定，手动刷新或点赞时才更新
    }

    /** 基于用户行为生成推荐（独立打分，不依赖当前歌曲）。候选池跟随选中文件夹。 */
    private fun updateRecommendations() {
        val pool = recommendationPool()
        if (pool.isEmpty()) return
        val exploration = _state.value.exploration
        // 打分在大库下不算便宜，放后台算，别和刷新/筛选挤在主线程同一帧——
        // 那正是"刷新时转圈先卡住、结果才一次性刷出来"的主线程阻塞来源。
        viewModelScope.launch {
            val recs = withContext(Dispatchers.Default) {
                Recommender.recommend(pool, exploration = exploration)
            }
            _state.value = _state.value.copy(
                recommendations = recs,
                recommendationsVersion = _state.value.recommendationsVersion + 1
            )
        }
    }

    /**
     * 推荐候选池：选了文件夹就只从那几个文件夹里出。
     * 推荐区应当反映"我正在看的范围"——用户圈定 L1 后还总推荐别目录的歌，
     * 体验上就像推荐不认筛选。排行/点赞等打分逻辑不变，只是候选集收窄。
     */
    private fun recommendationPool(): List<Song> {
        val all = _state.value.allSongs
        val sel = _state.value.selectedFolders
        return if (sel.isEmpty()) all else all.filter { it.folderPath in sel }
    }

    /** 库加载完成/刷新后调用 */
    private fun onLibraryChanged() = updateRecommendations()


    fun setExploration(value: Float) {
        val v = value.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_EXPLORATION, v).apply()
        _state.value = _state.value.copy(exploration = v)
        // 探索度变化后立即刷新推荐
        updateRecommendations()
    }

    private fun applyPlaybackModes() {
        val c = controller ?: return
        // 随机播放由本 App 自己重排【播放器时间线】实现（playOrder 的偏好加权洗牌），
        // 所以播放器的 shuffleModeEnabled 必须保持关闭。
        // 两者同时开会叠加两层随机：播放器在已洗好的队列上再套一个均匀随机序，
        // 偏好权重被抹掉，而且"下一首"跳到的行和列表里高亮行的下一行不是同一首。
        c.shuffleModeEnabled = false
        c.repeatMode = when (_state.value.repeatMode) {
            // 「随机」档 = shuffle + repeatMode OFF。底层若真用 REPEAT_MODE_OFF，
            // 洗牌时间线放到最后一首就 STATE_ENDED 停了（小歌单/文件夹很快触发）。
            // 随机应当一直放下去，所以底层按列表循环处理。
            RepeatMode.OFF -> if (_state.value.shuffle) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    private suspend fun loadLibrary() {
        val root = _state.value.scanRoot
        // 秒开：先只读元数据缓存直接出歌（毫秒级），不等全盘扫描。
        val cached = MusicRepository.loadFromCache(getApplication(), root)
        if (cached.isNotEmpty()) {
            _state.value = _state.value.copy(
                allSongs = cached,
                folders = MusicRepository.buildFolders(cached),
                loading = false
            )
            applyFilters(resetToFirst = true)
            updateRecommendations()
            refreshReportIfNeeded()
        }

        // 后台校正：完整扫盘一次（增删改会在这里被纠正并回写缓存）。
        // 缓存为空（首次安装/清过数据）时这就是唯一数据来源，需要显示加载态。
        if (cached.isEmpty()) _state.value = _state.value.copy(loading = true)
        val songs = MusicRepository.loadSongs(getApplication(), root)
        // 扫描结果与缓存版一致时不重建队列，避免"进来又跳一下/闪一下"。
        // 比对的不只是 ID 集合：ID 由路径决定，改了标签（标题/歌手/时长）路径不变，
        // 只比 ID 会让改过的标签一直显示旧值，直到手动刷新。
        fun sig(l: List<Song>) = l.mapTo(HashSet(l.size)) { listOf(it.id, it.title, it.artist, it.album, it.durationMs) }
        if (cached.isNotEmpty() && songs.size == cached.size && sig(songs) == sig(cached)) {
            _state.value = _state.value.copy(loading = false)
            return
        }
        _state.value = _state.value.copy(
            allSongs = songs,
            folders = MusicRepository.buildFolders(songs),
            // 库有增删移动时重新拉一遍按 ID 记账的状态：文件移动会触发 ID 迁移，
            // 点赞/歌单不重读的话，收藏心标和歌单内容会停在旧 ID 上显示丢失。
            likedSongIds = PlayHistory.getLikes(),
            playlists = Playlists.all(),
            loading = false
        )
        applyFilters(resetToFirst = true)
        // 随机序由 applyFilters→pushQueue 内部按 shuffle 状态自动写入播放器时间线，
        // 主页队列始终保持排序。
        // 首次库加载完成即生成推荐（不依赖当前歌曲）
        updateRecommendations()
        // 库比报告晚到时（打开报告后才扫完库）补一次，避免排行榜显示"已移除的歌曲"
        refreshReportIfNeeded()
    }

    /**
     * 按文字键排序，先算 CollationKey 再比（Collator.compare 每次都要重新分解字符串，
     * 5000 首 × log n 次比较会明显慢）。[then] 为并列时的次级键。
     */
    private fun List<Song>.sortedByText(
        key: (Song) -> String,
        then: ((Song) -> String)? = null
    ): List<Song> {
        val keyed = map { song ->
            Triple(
                song,
                zhCollator.getCollationKey(key(song)),
                then?.let { zhCollator.getCollationKey(it(song)) }
            )
        }
        return keyed.sortedWith { a, b ->
            val c = a.second.compareTo(b.second)
            if (c != 0 || a.third == null || b.third == null) c else a.third!!.compareTo(b.third!!)
        }.map { it.first }
    }

    /**
     * 按 文件夹 → 搜索 → 排序 重建队列。
     * 当前曲目仍在结果中时保留它的播放位置，否则按 resetToFirst 决定是否从头开始。
     */
    private fun applyFilters(resetToFirst: Boolean) {
        val s = _state.value
        // 以播放器里"真正在放的那首"为准，而不是 UI 列表的当前项：
        // 搜索把当前歌筛掉后 currentSong=null，清空搜索时旧实现会误判"没在放歌"
        // 而 pushQueue(0)，播放直接跳到第一首从头开始。
        val playingId = controller?.currentMediaItem?.mediaId?.toLongOrNull() ?: s.currentSong?.id

        var list = s.allSongs

        // 自定义歌单优先：选中歌单时只显示歌单内的歌（按加入顺序），与文件夹筛选互斥。
        // 「我喜欢」是同一入口下的虚拟歌单，数据源是红心集合。
        val activePid = _state.value.activePlaylistId
        val browse = s.browse
        if (activePid == Playlists.LIKED_PLAYLIST_ID) {
            list = list.filter { it.id in _state.value.likedSongIds }
        } else if (activePid != null) {
            val ids = Playlists.songs(activePid).toSet()
            list = list.filter { it.id in ids }
        } else {
            if (_state.value.onlyLiked) {
                list = list.filter { it.id in _state.value.likedSongIds }
            }
            if (_state.value.selectedFolders.isNotEmpty()) {
                list = list.filter { it.folderPath in _state.value.selectedFolders }
            }
        }
        // 分类是叠加筛选：在"当前视图"（全部/歌单/文件夹）内再按艺术家/专辑过滤
        if (browse != null) {
            list = list.filter { browse.name in it.groupKeys(browse.kind) }
        }

        val query = s.searchQuery.trim().lowercase()
        if (query.isNotEmpty()) {
            list = list.filter {
                it.title.lowercase().contains(query) ||
                    it.artist.lowercase().contains(query) ||
                    it.album.lowercase().contains(query)
            }
        }

        list = when (s.sortOrder) {
            // 文字类排序走 Collator：中文按拼音、英文忽略大小写，中英混排时
            // 中文不再统统挤到 Z 之后（旧实现按 Unicode 码位比较）。
            SortOrder.TITLE -> list.sortedByText({ it.title }, { it.artist })
            SortOrder.ARTIST -> list.sortedByText({ it.artist }, { it.album + "\u0000" + it.title })
            SortOrder.ALBUM -> list.sortedByText({ it.album }, { it.title })
            SortOrder.DURATION -> list.sortedBy { it.durationMs }
            // 文件修改时间作为本地可用的“添加/修改时间”代理，先按旧到新排列。
            // 读内存字段（扫描时由 MetaEntry.mtime 带入），旧数据未重扫前 modifiedAt=0 排最前，
            // 下次全量扫描后自动归位。
            SortOrder.RECENT -> list.sortedBy { it.modifiedAt }
            // 播放次数：少→多（正序），倒序即"最常听"。同次数按标题稳定排列。
            // 注意：只在 applyFilters 时取快照，播放中计数变化不会实时重排列表
            // （否则每切一首歌主页就跳一次，违反"主页排序任何情景不乱"）。
            SortOrder.PLAYS -> {
                val counts = PlayHistory.getPlayCounts()
                list.sortedByText({ it.title }).sortedBy { counts[it.id] ?: 0 }
            }
        }
        if (s.sortDirection == SortDirection.DESCENDING) list = list.asReversed()

        // 分类分区：在已排序结果上归组重排——同组歌曲相邻（组内保持上面的排序），
        // 组间按拼音。多艺术家歌曲归入第一个名字所在的组。
        if (s.browseSections != null) {
            val kind = s.browseSections
            val byGroup = LinkedHashMap<String, MutableList<Song>>()
            list.forEach { song ->
                val key = song.groupKeys(kind).firstOrNull()?.ifBlank { "\u0000" } ?: "\u0000"
                byGroup.getOrPut(key) { mutableListOf() }.add(song)
            }
            list = byGroup.entries
                .sortedWith { a, b -> zhCollator.getCollationKey(a.key).compareTo(zhCollator.getCollationKey(b.key)) }
                .flatMap { it.value }
        }

        val keptIndex = if (playingId != null) list.indexOfFirst { it.id == playingId } else -1

        // 首次建队列时按上次那首歌定位。库是异步加载的，队列建好之前 currentSong 一直是 null，
        // 光靠 keptIndex 只能落到 0，于是每次冷启动/回前台都从第一首开始。
        val restoreId = pendingRestoreId
        val restoreIndex = if (keptIndex < 0 && restoreId != null) {
            list.indexOfFirst { it.id == restoreId }
        } else -1
        val restorePos = if (restoreIndex >= 0) pendingRestorePos else 0L
        // 只在真的能把位置喂给播放器时才消费掉这条记录。controller 还没连上时
        // pushQueue 会空转，记录必须留着让 connectController 那边接手。
        if (controller != null && (restoreIndex >= 0 || list.isNotEmpty())) {
            pendingRestoreId = null
            pendingRestorePos = 0L
        }

        val newIndex = when {
            keptIndex >= 0 -> keptIndex
            restoreIndex >= 0 -> restoreIndex
            list.isEmpty() -> -1
            resetToFirst -> 0
            else -> -1
        }

        _state.value = _state.value.copy(queue = list, currentIndex = newIndex)
        // 浏览类筛选（搜索防抖等，resetToFirst=false）且当前歌被筛掉：不动播放器。
        // 旧实现会 pushQueue(0)——播放中一搜索，当前歌立刻被第一条搜索结果顶掉。
        // 现在浏览列表与播放队列解耦：筛选只改显示，队列只在点歌/显式重建时改变。
        if (playingId != null && newIndex < 0 && !resetToFirst) return
        // 当前曲目仍在队列里则续播原位置，否则用恢复位置（都没有就从头）
        val keepPosition = when {
            keptIndex >= 0 -> controller?.currentPosition ?: 0L
            restoreIndex >= 0 -> restorePos
            else -> 0L
        }
        pushQueue(startIndex = newIndex.coerceAtLeast(0), startPositionMs = keepPosition)
    }

    /** 把当前队列写入 controller；队列为空则清空播放器 */
    private fun pushQueue(startIndex: Int, startPositionMs: Long) {
        val c = controller ?: return
        val queue = _state.value.queue

        if (queue.isEmpty()) {
            c.clearMediaItems()
            _state.value = _state.value.copy(currentIndex = -1)
            return
        }

        val index = startIndex.coerceIn(0, queue.lastIndex)

        // v5.0.1：随机播放下只是换了排序（歌曲集合没变）时，保留现有洗牌时间线，
        // 不再重洗——否则用户改个排序，「下一首」就变了。集合变了（筛选/文件夹/歌单）才重洗。
        if (_state.value.shuffle && timelineHasSameSongs(c, queue)) {
            val wantId = queue[index].id.toString()
            val t = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == wantId }
            if (t != null) {
                if (t != c.currentMediaItemIndex) {
                    c.seekTo(t, startPositionMs)
                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                }
                _state.value = _state.value.copy(currentIndex = index)
                return
            }
        }

        // 目标位置正好是当前正在播放的那一首：保住这首不重建，只同步它前后的条目。
        // 原先这里直接 return，播放器会一直留着旧队列——筛选后 UI 显示 30 首、
        // 播放器里还是全库 500 首，自动切歌会放到筛选外的歌，点歌也会因为
        // 队列不同步而失效（看起来就是点了没反应）。
        val playingId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (playingId != null && queue.getOrNull(index)?.id == playingId && c.isPlaying) {
            syncQueueAroundCurrent(c, queue, index)
            _state.value = _state.value.copy(currentIndex = index)
            return
        }

        // 播放器时间线按 shuffle 状态排（随机序只存在于这里）；
        // state.queue 始终是主页那份固定排序。
        val pinId = if (_state.value.shuffle) queue[index].id else null
        val order = playOrder(queue, pinId)
        val playIdx = if (pinId != null) 0 else index
        c.setMediaItems(order.map { it.toMediaItem() }, playIdx, startPositionMs)
        c.prepare()
        _state.value = _state.value.copy(currentIndex = index)
    }

    /** 播放器时间线与 [queue] 是否是同一批歌（只比集合，不比顺序） */
    private fun timelineHasSameSongs(c: MediaController, queue: List<Song>): Boolean {
        if (c.mediaItemCount != queue.size) return false
        val ids = HashSet<String>(queue.size * 2)
        for (s in queue) ids.add(s.id.toString())
        for (i in 0 until c.mediaItemCount) if (c.getMediaItemAt(i).mediaId !in ids) return false
        return true
    }

    /**
     * 只替换当前曲目之外的条目：正在放的那一首原地留着，播放不中断。
     * 先删尾再删头，否则删头会让当前曲目的下标位移。
     *
     * [queue]/[index] 是主页那份固定排序；实际写入播放器前换成时间线顺序
     * （开着随机就是洗牌序），当前曲目在两份顺序里指向同一首歌。
     */
    private fun syncQueueAroundCurrent(c: MediaController, queue: List<Song>, index: Int) {
        val pinId = if (_state.value.shuffle) queue[index].id else null
        val order = playOrder(queue, pinId)
        // 当前曲目在时间线顺序里的位置（随机置顶后是 0；非随机时与主页下标一致）
        val playIdx = order.indexOfFirst { it.id == queue[index].id }.coerceAtLeast(0)
        val cur = c.currentMediaItemIndex
        val count = c.mediaItemCount
        if (cur + 1 < count) c.removeMediaItems(cur + 1, count)
        if (cur > 0) c.removeMediaItems(0, cur)

        val after = order.drop(playIdx + 1)
        val before = order.take(playIdx)
        if (after.isNotEmpty()) c.addMediaItems(after.map { it.toMediaItem() })
        if (before.isNotEmpty()) c.addMediaItems(0, before.map { it.toMediaItem() })
    }

private fun refreshSystemDark() {
        val dark = (getApplication<Application>().resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        _state.value = _state.value.copy(systemDark = dark)
    }

    private fun readTheme(): IrisTheme =
        runCatching { IrisTheme.valueOf(prefs.getString(KEY_THEME, IrisTheme.MONO.name)!!) }
            .getOrDefault(IrisTheme.MONO)

    private fun readMode(): IrisMode =
        runCatching { IrisMode.valueOf(prefs.getString(KEY_MODE, IrisMode.LIGHT.name)!!) }
            .getOrDefault(IrisMode.LIGHT)

    /**
     * 读取材质。v1.41 把「毛玻璃开关」并入材质枚举，老版本的 haze_enabled=true
     * 且材质仍是默认实色时迁移为 FROSTED，避免升级后观感突然变回纯实色。
     */
    private fun readSurfaceStyle(): IrisSurfaceStyle {
        val saved = prefs.getString(KEY_SURFACE_STYLE, null)
        if (saved == null) {
            val legacyHaze = prefs.getBoolean(KEY_HAZE, true)
            val migrated = if (legacyHaze) IrisSurfaceStyle.FROSTED else IrisSurfaceStyle.SOLID
            prefs.edit().putString(KEY_SURFACE_STYLE, migrated.name).apply()
            return migrated
        }
        return runCatching { IrisSurfaceStyle.valueOf(saved) }.getOrDefault(IrisSurfaceStyle.SOLID)
    }

        private fun readSortOrder(): SortOrder =
        runCatching { SortOrder.valueOf(prefs.getString(KEY_SORT_ORDER, SortOrder.TITLE.name)!!) }
            .getOrDefault(SortOrder.TITLE)
    private fun readSortDirection(): SortDirection =
        runCatching { SortDirection.valueOf(prefs.getString(KEY_SORT_DIRECTION, SortDirection.ASCENDING.name)!!) }
            .getOrDefault(SortDirection.ASCENDING)
    /** 界面排布。未存过（老版本升级）时为纵向列表，也就是原有观感 */
    private fun readLayout(): IrisLayout =
        runCatching { IrisLayout.valueOf(prefs.getString(KEY_LAYOUT, IrisLayout.LIST.name)!!) }
            .getOrDefault(IrisLayout.LIST)

    private fun readSelectedFolders(): Set<String> {
        val raw = prefs.getString(KEY_SELECTED_FOLDERS, null) ?: return emptySet()
        if (raw.isBlank()) return emptySet()
        // v5.0 起存 JSON 数组（文件夹名可能含逗号，旧的逗号拼接会把它拆坏、筛出空列表）；
        // 兼容读取旧格式。
        if (raw.startsWith("[")) {
            return runCatching {
                val arr = org.json.JSONArray(raw)
                (0 until arr.length()).map { arr.getString(it) }.toSet()
            }.getOrDefault(emptySet())
        }
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** 循环模式：其它开关都持久化了，这两个原先是漏的，重启会回到默认 */
    private fun readRepeatMode(): RepeatMode =
        runCatching { RepeatMode.valueOf(prefs.getString(KEY_REPEAT, RepeatMode.OFF.name)!!) }
            .getOrDefault(RepeatMode.OFF)

    private fun saveSelectedFolders(sets: Set<String>) {
        prefs.edit().putString(KEY_SELECTED_FOLDERS, org.json.JSONArray(sets.toList()).toString()).apply()
    }

    /** 限定扫描目录：空串/缺失 = 不限定（全盘扫描） */
    private fun readScanRoot(): String? =
        prefs.getString(KEY_SCAN_ROOT, null)?.trim()?.takeIf { it.isNotEmpty() }

    private fun Song.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(albumArtUri)
                    // 悬浮歌词在服务侧解析需要真实文件路径（content URI 的 path 不是文件路径），
                    // 用 extras 透传 filePath
                    .setExtras(
                        android.os.Bundle().apply { putString("file_path", filePath) }
                    )
                    .build()
            )
            .build()

    override fun onCleared() {
        cleared = true
        controllerFuture?.let { if (!it.isDone) MediaController.releaseFuture(it) }
        sleepUnsub?.let { it() }; sleepUnsub = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        getApplication<Application>().unregisterComponentCallbacks(configCallbacks)
        super.onCleared()
    }

    private companion object {
        const val PREFS = "iris_prefs"
private const val KEY_THEME = "theme"
        const val KEY_MODE = "mode"
        const val KEY_HAZE = "haze_enabled"
        const val KEY_SURFACE_STYLE = "surface_style"
        const val KEY_CUSTOM_PRIMARY = "custom_primary"
        const val KEY_CUSTOM_SECONDARY = "custom_secondary"
        const val KEY_CUSTOM_BG_URI = "custom_bg_uri"
        /** 上次选中的歌单 ID，-1 = 无（全部/文件夹视图）。需持久化，否则重启回到默认全部。 */
        const val KEY_ACTIVE_PLAYLIST = "active_playlist_id"
        const val KEY_LAYOUT = "ui_layout"
        const val KEY_SORT_ORDER = "sort_order"
        const val KEY_SORT_DIRECTION = "sort_direction"
        const val KEY_GLASS_BLUR = "glass_blur"
        const val KEY_BG_BLUR = "bg_blur"
        const val KEY_ROW_SIZE = "row_size"
        const val KEY_ROW_COVER = "row_cover"
        const val KEY_ROW_ARTIST = "row_artist"
        const val KEY_ROW_PLAYLIST = "row_playlist"
        const val KEY_SEARCH_PERSISTENT = "search_persistent"
        const val KEY_LIKED_BADGE = "liked_badge"
        const val KEY_VISUALIZER = "visualizer_enabled"
        const val KEY_TILT_SPECTRUM = "tilt_spectrum"
        const val KEY_COVER_SHAKE = "cover_shake"
        const val KEY_COVER_LYRIC = "cover_lyric"
        const val KEY_COVER_LYRIC_LINES = "cover_lyric_lines"
        const val KEY_COVER_LYRIC_FULL = "cover_lyric_full"
        const val KEY_LYRIC_COVER_BG = "lyric_cover_bg"
        const val KEY_KARAOKE_LYRIC = "karaoke_lyric"
        const val KEY_LYRIC_ALIGN = "lyric_align"
        const val KEY_LYRIC_FONT = "lyric_font"
        const val KEY_LYRIC_FONT_SIZE = "lyric_font_size"
        const val KEY_UI_FONT = "ui_font"
        const val KEY_TOPBAR_AUTOHIDE = "topbar_autohide"
        const val KEY_CORNER_BASE = "corner_base"
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_EXPLORATION = "exploration"
        const val KEY_SELECTED_FOLDERS = "selected_folders"
        const val KEY_SCAN_ROOT = "scan_root"
        const val KEY_SHUFFLE = "shuffle_enabled"
        const val KEY_REPEAT = "repeat_mode"
        const val KEY_LAST_SONG = "last_song_id"
        const val KEY_LAST_POS = "last_position_ms"
        const val KEY_SHOW_RECS = "show_recommendations"
        const val KEY_SHOW_SORT_BAR = "show_sort_bar"
        const val KEY_JELLY_ANIM = "jelly_anim"
        const val KEY_BROWSE_KIND = "browse_kind"
        const val KEY_BROWSE_NAME = "browse_name"
        const val KEY_BROWSE_SECTIONS = "browse_sections"
        const val KEY_FULLSCREEN_CARD = "fullscreen_card"
        const val KEY_SLEEP_LAST_MIN = "sleep_last_minutes"
        /** 「上一首」先回开头的阈值 */
        const val PREV_RESTART_MS = 3_000L
        /** 睡眠定时上限（分钟） */
        const val SLEEP_MAX_MIN = 240

        /**
         * 中文按拼音、西文忽略大小写的比较器（Android ICU 实现）。
         * 放 companion 而不是实例属性：实例属性按书写顺序初始化，init 块里
         * 已经可能间接走到 applyFilters，届时实例属性还是 null。
         * Collator 非线程安全——只在主线程（applyFilters / groups）使用。
         */
        val zhCollator: java.text.Collator =
            java.text.Collator.getInstance(java.util.Locale.CHINA).apply {
                strength = java.text.Collator.SECONDARY
            }
    }
}
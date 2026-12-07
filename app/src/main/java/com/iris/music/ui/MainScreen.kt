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

import com.iris.music.ui.theme.fieldSolid
import com.iris.music.ui.theme.fieldGlass
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.derivedStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

import com.iris.music.audio.BassHaptics
import com.iris.music.audio.EqualizerController
import com.iris.music.data.MusicFolder
import com.iris.music.data.BrowseFilter
import com.iris.music.data.BrowseKind
import com.iris.music.data.LyricLine
import com.iris.music.data.LyricParser
import com.iris.music.data.RepeatMode
import com.iris.music.data.Playlist
import com.iris.music.data.Playlists
import com.iris.music.data.Song
import com.iris.music.data.SortDirection
import com.iris.music.data.SortOrder
import com.iris.music.data.formatLabel
import com.iris.music.player.PlayerUiState
import com.iris.music.player.PlayerViewModel
import com.iris.music.ui.theme.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 主界面：列表 ↔ 播放器（左右滑动），右上角设置 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onSelect: (Int) -> Unit,
    onSearch: (String) -> Unit,
    onToggleLike: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleSettings: (Boolean) -> Unit
) {
    // 横屏「天台夜航」场景已暂时下线（NightFlightScene 文件保留，恢复时在此处重新接回）。
    // 自定义背景图 SAF 选择器
    val bgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> viewModel.setCustomBackground(uri) }
    // 果冻开关同步到全局动效中心：所有组件读 IrisMotion.jelly
    // （v5.0 起由 ViewModel 直接写入 IrisMotion.jelly，snapshot 状态自动驱动重组）
    // 主题色过渡：切主题/明暗时整套配色 450ms 渐变，不整屏硬闪。
    // 快速连续切主题：新动画总是从「当前显示的混色」出发（LaunchedEffect 重启时
    // holder 里正是上一段动画停下的帧），所以接续而不是跳变。
    val targetColors = state.theme.colors(
        state.mode, state.systemDark,
        customPrimary = Color(state.customPrimaryArgb),
        customSecondary = Color(state.customSecondaryArgb)
    )
    val colorAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    var mixedColors by remember { mutableStateOf(targetColors) }
    LaunchedEffect(state.theme, state.mode, state.systemDark, state.customPrimaryArgb, state.customSecondaryArgb) {
        val from = mixedColors
        val to = targetColors
        if (from == to) { colorAnim.snapTo(1f); return@LaunchedEffect }
        colorAnim.snapTo(0f)
        colorAnim.animateTo(
            1f,
            androidx.compose.animation.core.tween(450, easing = androidx.compose.animation.core.EaseInOutCubic)
        ) { mixedColors = lerpIrisColors(from, to, value) }
    }
    val colors = if (colorAnim.value >= 1f) targetColors else mixedColors
    val pagerState = rememberPagerState(pageCount = { 2 })
    val glass = isLiquidGlass
    // v5.1 r24：毛玻璃也走玻璃的取样背板（只模糊、不折射）。旧版毛玻璃用 Haze，
    // 实机上歌词层/弹层只剩一层半透明染色、背后内容清清楚楚（haze 0.7 退化成 scrim）。
    val sampled = glass || isFrostedGlass

    // 液态玻璃的取样背板：背景一层、页面内容一层。
    // 弹层（设置 / 均衡器）浮在页面之上，要同时折射这两层，
    // 才会出现"透过玻璃看见下面的卡片被压缩变形"这种真玻璃观感。
    val bgBackdrop = rememberIrisBackdrop()
    val pageBackdrop = rememberIrisBackdrop()
    val pageBackdrops = remember(sampled, bgBackdrop) {
        if (sampled) listOf(bgBackdrop) else emptyList()
    }
    val sheetBackdrops = remember(sampled, bgBackdrop, pageBackdrop) {
        if (sampled) listOf(bgBackdrop, pageBackdrop) else emptyList()
    }

    // 均衡器弹层
    var showEqualizer by remember { mutableStateOf(false) }
    val eqState by EqualizerController.state.collectAsState()

    // 睡眠定时器弹层：提到根层级，才能和设置/均衡器一样折射「背景 + 页面」两层
    var showSleepTimer by remember { mutableStateOf(false) }

    // 歌单管理弹层
    var showPlaylists by remember { mutableStateOf(false) }

    // 长按歌曲 → 待加入歌单的歌曲
    var pendingAddSong by remember { mutableStateOf<Song?>(null) }

    /**
     * 播放页（Pager 第 2 页）按返回回到库页，而不是退出应用。
     * 只在没有任何浮层时生效——有浮层时上面那个 BackHandler 会先接管。
     */
    val onPlayerPage by remember { derivedStateOf { pagerState.currentPage == 1 } }

    /**
     * 返回键分级处理。
     *
     * 这些二级界面都是状态驱动的浮层而不是独立 Activity/路由，
     * 系统返回键默认直接落到 Activity 上导致退出应用——用户预期是「退回上一级」。
     *
     * 判定顺序 = 视觉堆叠顺序，永远只关最上面那一层：
     * 加歌单 > 歌单管理 > 均衡器 > 睡眠定时 > 收听报告 > 设置 > 播放页。
     * 全都关着时不拦截，交还系统（此时返回 = 退出，符合预期）。
     */
    val hasOverlay = pendingAddSong != null || showPlaylists || showEqualizer ||
        showSleepTimer || state.showReport || state.showSettings
    BackHandler(enabled = hasOverlay) {
        when {
            pendingAddSong != null -> pendingAddSong = null
            showPlaylists -> showPlaylists = false
            showEqualizer -> showEqualizer = false
            showSleepTimer -> showSleepTimer = false
            state.showReport -> viewModel.toggleReport(false)
            state.showSettings -> onToggleSettings(false)
        }
    }

    // 库页 ← 播放页。卡片模式（isDeck）没有 Pager 结构，不适用。
    val backScope = rememberCoroutineScope()
    BackHandler(enabled = !hasOverlay && !state.layout.isDeck && onPlayerPage) {
        backScope.launch { pagerState.animateScrollToPage(0) }
    }

    // 库页列表状态：提升到根层级，滚动条挂在根 Box 上（保证钉在屏幕右缘）
    val libraryListState = rememberLazyListState()

    // v5.2.1（issue #7）：从播放页滑回曲库时，若离开曲库期间换过歌，列表自动定位到正在播放的那首。
    // 只在"换过歌"时才跳：用户在曲库翻到某处、去播放页看一眼再回来，位置不该被打乱。
    // 在曲库刚开始滑入（偏移 3%）时就定位，此时它几乎还在屏外，跳转不可见。
    // 另：点击右侧快速滚动条本身也会定位到当前歌曲（已有功能）。
    val latestState by rememberUpdatedState(state)
    LaunchedEffect(pagerState) {
        var songWhenLeft: Long? = null
        var away = false
        snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }
            .collect { pos ->
                val st = latestState
                if (!away && pos >= 0.97f) {
                    away = true
                    songWhenLeft = st.currentSong?.id
                } else if (away && pos < 0.97f) {
                    away = false
                    val cur = st.currentSong
                    if (cur != null && cur.id != songWhenLeft && st.currentIndex >= 0) {
                        val recPoolNotEmpty = if (st.selectedFolders.isEmpty()) st.allSongs.isNotEmpty()
                        else st.allSongs.any { it.folderPath in st.selectedFolders }
                        val header = if (recPoolNotEmpty && st.searchQuery.isBlank() && st.showRecommendations) 1 else 0
                        val target = st.currentIndex + header
                        val visible = libraryListState.layoutInfo.visibleItemsInfo.any { it.index == target }
                        if (!visible) libraryListState.scrollToItem(target)
                    }
                }
            }
    }
    // r14：首屏错峰浮现「已播过」标记提升到根层级（Crossfade 之外）。
    // 原先放在 LibraryPage 里用 rememberSaveable——但 LibraryPage 在 Crossfade(layout) 与 Pager 之内，
    // 切到卡片/堆叠/唱片墙时整棵子树被移除，保存值随之丢弃；切回列表又是 false，错峰重播：
    // 前 14 行一进入组合就从透明开始、等 index×28ms 再 460ms 淡入。用户切回后马上上滑，
    // 新滚进视口的行都还是透明的——即「切回列表下滑，下方列表消失」。
    val libraryRevealDone = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // r12：播放页点歌手名 → 回库页、搜索词设为歌手名并展开搜索框（一次性请求，库页消费后清掉）
    var librarySearchRequest by remember { mutableStateOf(false) }
    val onArtistSearch: (String) -> Unit = { a ->
        onSearch(a)
        librarySearchRequest = true
        backScope.launch {
            pagerState.animateScrollToPage(0)
            libraryListState.scrollToItem(0)
        }
    }
    // 快速滚动条是否正在拖动（拖动期间列表由滑条驱动，上栏需实时跟随）
    val scrollerDragging = remember { mutableStateOf(false) }

    // 上栏计数（几首 / 已选文件夹）：启动时显示 4 秒后自动隐藏，之后不再常驻。
    // 状态放在根层级而不是 LibraryPage：切到播放页再切回来不会重新计时显示。
    var showCountLabel by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(4000)
        showCountLabel = false
    }

    // v5.1：封面平均色（卡片 ≤4% 混色）与毛玻璃共享模糊源
    var coverTintTarget by remember { mutableStateOf<Color?>(null) }
    val coverTintAnim by androidx.compose.animation.animateColorAsState(
        coverTintTarget ?: Color.Transparent,
        animationSpec = tween(1050, easing = androidx.compose.animation.core.EaseInOutSine),
        label = "coverTint"
    )
    val coverTint = if (coverTintTarget == null && coverTintAnim.alpha < 0.01f) null else coverTintAnim

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // 共享模糊背景（玻璃的最底层背板）
        AuroraBackground(
            state.currentSong?.filePath,
            isDark = colors.isDark,
            blurRadius = state.bgBlur,
            customUri = state.customBackgroundUri,
            modifier = if (sampled) Modifier.irisBackdropSource(bgBackdrop) else Modifier,
            onCoverTint = { coverTintTarget = it }
        )

        CompositionLocalProvider(LocalCoverTint provides coverTint) {
        CompositionLocalProvider(LocalIrisBackdrops provides pageBackdrops) {
            // 卡片模式：整个 App 只剩一叠播放卡片，没有歌单页也没有上栏。
            // 不是"在 Pager 里加一页"，而是彻底替掉 Pager——两种结构的手势
            // （横滑翻页 / 横滑翻卡）会互相抢，同时存在必然打架。
            //
            // 用 Crossfade 包住切换：if/else 直接换树，两种结构的首帧
            // （玻璃背板重录、Pager 重建）在同一帧里裸奔，看着就是闪。
            // v5.0 r3：试过「旧层放大淡出 + 新层延迟 80ms 缩放浮现」，实机会闪——
            // 两层透明度同时探底时露出空背景，且缩放带玻璃背板的整层会让背板重录发白。
            // 回到同时起止的交叉淡化（任意时刻两层透明度之和≈1，不会露底），不做缩放。
            Crossfade(
                targetState = state.layout,
                // v5.2.1（issue #10）：窗口已延伸进挖孔区（横屏不再留黑条），
                // 背景铺满，内容让开挖孔所在的那一侧（竖屏为 0）。
                modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                animationSpec = if (IrisMotion.jelly) IrisMotion.appear() else tween(420, easing = IrisEase.standard),
                label = "layoutSwitch"
            ) { layout ->
            // r14：交叉淡化期间新旧两层同时在场，只让目标层录进共享的 pageBackdrop。
            // 两层都录同一个 GraphicsLayer 时谁后画谁覆盖：淡出中的卡片层只要重绘一次，
            // 列表那层引用的背板就变成卡片内容，淡化结束卡片被移除后列表层画的是失效的录制，
            // 直到它自己下次整体重绘（滚动只重绘列表子层，不会触发），表现为列表区域空白。
            val recordPage = sampled && layout == state.layout
            if (layout.isDeck) {
                SongDeck(
                    state = state,
                    colors = colors,
                    modifier = if (recordPage) Modifier.irisBackdropSource(pageBackdrop) else Modifier,
                    onToggle = onToggle,
                    onPrev = onPrev,
                    onNext = onNext,
                    onSeek = onSeek,
                    onSelect = onSelect,
                    onToggleLike = onToggleLike,
                    onCyclePlayMode = onCyclePlayMode,
                    onToggleVisualizer = { viewModel.setVisualizerEnabled(!state.visualizerEnabled) },
                    onOpenEqualizer = { showEqualizer = true },
                    onOpenSleepTimer = { showSleepTimer = true },
                    onOpenReport = { viewModel.toggleReport(true) },
                    onOpenSettings = { onToggleSettings(true) },
                    onCycleLayout = { viewModel.cycleLayout() },
                    onOpenPlaylists = { showPlaylists = true },
                    onReload = { viewModel.reloadLibrary() },
                    onAddToPlaylist = { song -> pendingAddSong = song },
                    eqActive = eqState.active
                )
            } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (recordPage) Modifier.irisBackdropSource(pageBackdrop) else Modifier)
            ) { page ->
                when (page) {
                    0 -> LibraryPage(
                        state = state,
                        colors = colors,
                        listState = libraryListState,
                        onSelect = { index ->
                            onSelect(index)
                        },
                        onPlaySong = viewModel::playSong,
                        onSearch = onSearch,
                        onSettings = { onToggleSettings(true) },
                        onReport = { viewModel.toggleReport(true) },
                        onReload = { viewModel.reloadLibrary() },
                        onCycleLayout = { viewModel.cycleLayout() },
onOpenPlaylists = { showPlaylists = true },
                         onSortOrder = viewModel::setSortOrder,
                         onSortDirection = viewModel::setSortDirection,
                         onAddToPlaylist = { song -> pendingAddSong = song },
                        scrollerDragging = scrollerDragging,
                        firstRevealDone = libraryRevealDone,
                        showCount = showCountLabel,
                        openSearchRequest = librarySearchRequest,
                        onOpenSearchConsumed = { librarySearchRequest = false }
                    )

                    1 -> PlayerPage(
                        state = state,
                        colors = colors,
                        viewModel = viewModel,
                        onToggle = onToggle,
                        onPrev = onPrev,
                        onNext = onNext,
                        onSeek = onSeek,
                        onToggleLike = onToggleLike,
                        onCyclePlayMode = onCyclePlayMode,
                        onOpenEqualizer = { showEqualizer = true },
                        onOpenSleepTimer = { showSleepTimer = true },
                        eqActive = eqState.active,
                        onClickArtist = onArtistSearch
                    )
                }
            }
            }
            } // Crossfade
        }

        // ===== 快速滚动条：挂在根层级、Pager 之上，钉死屏幕右缘且不被页面遮挡 =====
        // 仅库页显示：翻到播放页或滑动中时隐藏。卡片模式下没有歌单，整条不存在。
val scrollerVisible by remember {
             derivedStateOf { pagerState.currentPage == 0 && !pagerState.isScrollInProgress }
         }
         val locateScope = rememberCoroutineScope()
         // 行程
         // 行程：原先居中占屏高 55%（22.5%~77.5%），拇指要伸到很靠上的位置才够。
        // 顶部再收 20%、底部收 10%（按原行程比例），落到 33.5%~72%，
        // 行程缩到 38.5% 屏高且整体下移，单手拖动更省力。
        if (!state.layout.isDeck) {
         Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            Spacer(Modifier.weight(0.335f))
            Box(Modifier.weight(0.385f)) {
                // 推荐区占据 LazyColumn 的 item 0，因此队列索引需要减去该偏移。
                // 条件必须与 LibraryPage 里推荐区 item 的渲染条件逐字一致
                // （recPool 非空 && 无搜索词 && showRecommendations）——
                // 曾因漏掉 showRecommendations：关掉推荐后列表少一个 item 而这里仍按
                // 有算，侧边条整体错位一格（气泡显示上一首、定位跳到下一首）。
                val recPoolNotEmpty = if (state.selectedFolders.isEmpty())
                    state.allSongs.isNotEmpty()
                else state.allSongs.any { it.folderPath in state.selectedFolders }
                val headerOffset =
                    if (recPoolNotEmpty && state.searchQuery.isBlank() && state.showRecommendations) 1 else 0
                FastScroller(
                    listState = libraryListState,
                    colors = colors,
                    topPadding = 0.dp,
                    bottomPadding = 0.dp,
visible = scrollerVisible,
                     onClick = {
                         Haptics.tap()
                         if (state.currentIndex >= 0) {
                             locateScope.launch { libraryListState.animateScrollToItem(state.currentIndex + headerOffset) }
                         }
                     },
                     labelForIndex = { i ->
                        // 文字类排序时气泡带首字母分组（中文按拼音归入 A–Z），
                        // 拖动时能看出"现在到 G 了"，而不是只有一串歌名。
                        state.queue.getOrNull(i - headerOffset)?.let { song ->
                            when (state.sortOrder) {
                                SortOrder.TITLE -> "${indexLabel(song.title)}  ${song.title}"
                                SortOrder.ARTIST -> "${indexLabel(song.artist)}  ${song.artist}"
                                SortOrder.ALBUM -> "${indexLabel(song.album)}  ${song.album}"
                                // 按时长排序时气泡显示时长（旧版显示歌名首字母，和排序依据无关）
                                SortOrder.DURATION -> formatDuration(song.durationMs)
                                else -> song.title
                            }
                        }
                    },
                    onDraggingChange = { scrollerDragging.value = it }
                )
            }
            Spacer(Modifier.weight(0.28f))
        }
        }

        // 设置面板 / 均衡器：作为最上层玻璃，折射「背景 + 页面」两层背板
        CompositionLocalProvider(LocalIrisBackdrops provides sheetBackdrops) {
            IrisSheetHost(visible = state.showSettings, modifier = Modifier.fillMaxSize()) {
                // 拖把手下滑关闭：面板根随手指位移，把手命中在 SettingsPanel 内部
                val settingsDrag = rememberSheetDragState()
                IrisSheet(
                    colors = colors,
                    onDismiss = { onToggleSettings(false) },
                    drag = settingsDrag,
                    panelModifier = Modifier.heightIn(max = 720.dp)
                ) {
                    SettingsPanel(
                        state = state,
                        colors = colors,
                        viewModel = viewModel,
                        onPickBackground = { bgPickerLauncher.launch(arrayOf("image/*")) },
                        sheetDrag = settingsDrag,
                        onDismiss = { onToggleSettings(false) }
                    )
                }
            }

            // 歌单管理弹层
            IrisSheetHost(visible = showPlaylists, modifier = Modifier.fillMaxSize()) {
                PlaylistSheet(
                    state = state,
                    colors = colors,
                    onDismiss = { showPlaylists = false },
                    onSelect = { viewModel.selectPlaylist(it) },
                    onCreate = { name -> viewModel.createPlaylist(name) },
                    onRename = { id, name -> viewModel.renamePlaylist(id, name) },
                    onDelete = { viewModel.deletePlaylist(it) },
                    onBrowseSections = { viewModel.setBrowseSections(it) }
                )
            }

            // 添加到歌单弹层（长按歌曲触发）
            IrisSheetHost(visible = pendingAddSong != null) {
                // 退场动画期间 pendingAddSong 已是 null：记住最后一首，让面板淡出而不是瞬间消失
                val lastSong = remember { mutableStateOf<com.iris.music.data.Song?>(null) }
                if (pendingAddSong != null) lastSong.value = pendingAddSong
                val song = lastSong.value
                if (song != null) {
                    AddToPlaylistSheet(
                        song = song,
                        state = state,
                        colors = colors,
                        onDismiss = { pendingAddSong = null },
                        onCreateAndAdd = { name ->
                            val id = viewModel.createPlaylist(name)
                            viewModel.addToPlaylist(id, song.id)
                            pendingAddSong = null
                        },
                        onAdd = { pid -> viewModel.addToPlaylist(pid, song.id) },
                        // 移出同样不关弹层：状态实时翻转，可连续操作
                        onRemove = { pid -> viewModel.removeFromPlaylist(pid, song.id) }
                    )
                }
            }

            // 均衡器弹层
            IrisSheetHost(visible = showEqualizer) {
                EqualizerSheet(
                    state = eqState,
                    onDismiss = { showEqualizer = false },
                    onSelectBoost = { EqualizerController.selectBoost(it) },
                    onToggleLoudness = { EqualizerController.setLoudness(it) },
                     onLoudnessStrengthChange = { EqualizerController.setLoudnessStrength(it) },
                    virtualBass = state.virtualBass,
                    virtualBassStrength = state.virtualBassStrength,
                    onVirtualBassChange = viewModel::setVirtualBass,
                    onVirtualBassStrengthChange = viewModel::setVirtualBassStrength,
                    rangeEnhancer = state.rangeEnhancer,
                    rangeEnhancerStrength = state.rangeEnhancerStrength,
                    onRangeEnhancerChange = viewModel::setRangeEnhancer,
                    onRangeEnhancerStrengthChange = viewModel::setRangeEnhancerStrength,
                    virtualSurround = state.virtualSurround,
                    virtualSurroundStrength = state.virtualSurroundStrength,
                    onVirtualSurroundChange = viewModel::setVirtualSurround,
                    onVirtualSurroundStrengthChange = viewModel::setVirtualSurroundStrength,
                    spatialWide = state.spatialWide,
                    spatialWideStrength = state.spatialWideStrength,
                    onSpatialWideChange = viewModel::setSpatialWide,
                    onSpatialWideStrengthChange = viewModel::setSpatialWideStrength,
                    safeLimiter = state.safeLimiter,
                    safeLimiterStrength = state.safeLimiterStrength,
                    onSafeLimiterChange = viewModel::setSafeLimiter,
                    onSafeLimiterStrengthChange = viewModel::setSafeLimiterStrength,
                    loudnorm = state.loudnorm,
                    loudnormStrength = state.loudnormStrength,
                    onLoudnormChange = viewModel::setLoudnorm,
                    onLoudnormStrengthChange = viewModel::setLoudnormStrength,
                    onSetEditMode = { EqualizerController.setEditMode(it) },
                    onBandLevel = { band, level -> EqualizerController.setBandLevel(band, level) },
                    onMoveAnchor = { index, freq, gain -> EqualizerController.moveAnchor(index, freq, gain) },
                    onCommitAnchors = { EqualizerController.commitAnchors() },
                    onAddAnchor = { freq, gain -> EqualizerController.addAnchor(freq, gain) },
                    onRemoveAnchor = { EqualizerController.removeAnchor(it) },
                    onReset = {
                        // r13：重置只管下面的 EQ 曲线（用户：按钮挨着曲线，就该只复位曲线）。
                        // 各独立音效有自己的开关和强度，不再被一并关掉。
                        EqualizerController.reset()
                    },
                    colors = colors
                )
            }

            // 睡眠定时器弹层
            IrisSheetHost(visible = showSleepTimer) {
                SleepTimerSheet(
                    currentMinutes = if (state.sleepTimerMs > 0) (state.sleepTimerMs / 60000).toInt() else 0,
                    onDismiss = { showSleepTimer = false },
                    onSetMinutes = { minutes ->
                        if (minutes > 0) viewModel.setSleepTimer(minutes)
                        else viewModel.cancelSleepTimer()
                    },
                    colors = colors,
                    active = state.sleepTimerEndMs > 0L,
                    lastMinutes = state.sleepLastMinutes,
                    onExtend = { viewModel.extendSleepTimer(it) }
                )
            }

            // 听歌报告弹层：和设置/均衡器同层，折射「背景 + 页面」两层背板
            IrisSheetHost(visible = state.showReport) {
                ListenReportSheet(
                    report = state.report,
                    onDismiss = { viewModel.toggleReport(false) },
                    onRangeChange = viewModel::setReportRange,
                    onPlaySong = { id ->
                        viewModel.playSongById(id)
                        viewModel.toggleReport(false)
                    },
                    colors = colors
                )
            }
        }
    }
        }
    }

/**
 * 曲库排序栏：上栏卡片的扩展行（与搜索框同级）。
 *
 * 交互是"点一下切换"，没有弹出选单——Popup 悬浮层无法折射上栏背板、
 * 嵌套圆角和主题适配都容易出缝，循环切换从根上没有这些问题：
 * 左胶囊点击循环 标题→艺术家→时长→修改/添加时间，右胶囊切换 正序/倒序。
 * 胶囊与搜索框同形：同圆角（IrisShape.item）、同底色、同字号。
 */
@Composable
private fun LibrarySortBar(
    order: SortOrder,
    direction: SortDirection,
    colors: IrisColors,
    glass: Boolean,
    onOrderChange: (SortOrder) -> Unit,
    onDirectionChange: (SortDirection) -> Unit
) {
    // v4.9：排序键从 4 个扩到 6 个，继续"点一下循环"要连点五次才能回来。
    // 改成一排可横滑的胶囊：所有键平铺、当前项主题色高亮，一次点击直达；
    // 方向胶囊固定在最左，不随横滑滚走。仍然没有 Popup（玻璃折射问题同上）。
    val chipHeight = 30.dp
    val chipBg = if (glass) {
        colors.fieldGlass
    } else {
        colors.fieldSolid
    }
    val accent = colors.primary.readableOn(chipBg, 3.2f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 方向：固定在左
        Box(
            modifier = Modifier
                .height(chipHeight)
                .clip(IrisShape.item)
                .background(chipBg)
                .clickable {
                    Haptics.tap()
                    onDirectionChange(
                        if (direction == SortDirection.ASCENDING) SortDirection.DESCENDING
                        else SortDirection.ASCENDING
                    )
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (direction == SortDirection.ASCENDING) L.sortAscArrow else L.sortDescArrow,
                color = colors.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SortOrder.entries.forEach { o ->
                val selected = o == order
                Box(
                    modifier = Modifier
                        .height(chipHeight)
                        .clip(IrisShape.item)
                        .background(if (selected) accent.copy(alpha = 0.18f) else chipBg)
                        .clickable {
                            if (!selected) { Haptics.tap(); onOrderChange(o) }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        o.label,
                        color = if (selected) accent else colors.text,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 首字母分组索引（A–Z + #）。中文按拼音归桶：「周杰伦」→ Z。
 * android.icu.text.AlphabeticIndex 自 API 24 起可用，与 minSdk 一致，零依赖。
 */
private val alphaIndex by lazy {
    android.icu.text.AlphabeticIndex<String>(java.util.Locale.CHINA)
        .addLabels(java.util.Locale.ENGLISH)
        .buildImmutableIndex()
}

internal fun indexLabel(text: String): String =
    runCatching { alphaIndex.getBucket(alphaIndex.getBucketIndex(text)).label }.getOrDefault("#")

// ==================== 列表页 ====================
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryPage(
    state: PlayerUiState,
    colors: IrisColors,
    listState: androidx.compose.foundation.lazy.LazyListState,
    scrollerDragging: MutableState<Boolean>,
    onSelect: (Int) -> Unit,
    onPlaySong: (Song) -> Unit,
    onSearch: (String) -> Unit,
    onSettings: () -> Unit,
    onReport: () -> Unit,
    onReload: () -> Unit,
    onCycleLayout: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onSortOrder: (SortOrder) -> Unit,
    onSortDirection: (SortDirection) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    /** 首屏错峰是否已播过（根层级持有，见 MainScreen 的 libraryRevealDone） */
    firstRevealDone: androidx.compose.runtime.MutableState<Boolean>,
    showCount: Boolean = true,
    /** r12：外部（播放页点歌手）请求展开搜索框；消费后回调清掉 */
    openSearchRequest: Boolean = false,
    onOpenSearchConsumed: () -> Unit = {}
) {
    // 首屏入场只播一次：列表第一次有内容后 1.2s 标记完成（状态在根层级：转屏、切排布都不重播）
    LaunchedEffect(state.queue.isNotEmpty()) {
        if (state.queue.isNotEmpty() && !firstRevealDone.value) {
            kotlinx.coroutines.delay(1200)
            firstRevealDone.value = true
        }
    }
    // r14：错峰只属于「冷启动第一眼」。用户一开始滚动就立即收尾，
    // 之后滚进视口的行直接显示，不再从透明等延迟（否则下方新行会空一段）。
    LaunchedEffect(listState) {
        if (firstRevealDone.value) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }
            .first { it }
        firstRevealDone.value = true
    }
    // 上栏高度（px）与当前偏移：上滑跟手滑出屏幕，下滑从任意位置随时拉回
    val density = LocalDensity.current
    val statusBarHeightDp = WindowInsets.statusBars.getTop(density)
    val barTopGap = 20.dp // 上栏距离状态栏底部的间距：贴近顶部，不压到屏幕中间
    val barSlotHeight = 84.dp // 上栏卡片估算高度（实际由 onSizeChanged 校准），用于给歌单顶部预留空间
    // 初始估算上栏高度，实际值由 onSizeChanged 更新
    val barHeight = remember { mutableStateOf(with(density) { barSlotHeight.toPx().toInt() }) }
    val barOffset = remember { mutableStateOf(0f) }

    // 歌单列表状态（由外部传入：滚动条挂在根层级共享）
    // 不再自动滚动到当前播放行：用户在浏览列表时切歌（推荐点歌/自动切歌）不打断浏览位置
    // 毛玻璃模糊源状态
    val hazeState = remember { HazeState() }
    // ===== 搜索输入焦点管理 =====
    // 用户诉求：输入时点任何地方都中断输入（收起键盘、失焦）。
    // 追踪搜索框是否聚焦 + 它在根坐标下的矩形；页面根层在聚焦期间监听按下，
    // 落点在搜索框外就 clearFocus()。监听只读不消费，不干扰列表点击/滚动。
    val focusManager = LocalFocusManager.current
    val searchInteraction = remember { MutableInteractionSource() }
    val searchFocused by searchInteraction.collectIsFocusedAsState()
    val searchBounds = remember { mutableStateOf(Rect.Zero) }
    // ===== 搜索框常驻开关 =====
    // 关闭常驻后：搜索框收起，点标题「IRIS MUSIC」展开并自动聚焦；
    // 再点标题收起（有查询词时一并清空回到全库）；聚焦后又闲置且清空了词，几秒后自动收起。
    var searchExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val showSearch = state.searchPersistent || searchExpanded
    // r12：由点歌手名展开时不自动聚焦（不弹键盘，直接看筛选结果）
    var searchQuiet by remember { mutableStateOf(false) }
    LaunchedEffect(openSearchRequest) {
        if (openSearchRequest) {
            if (!state.searchPersistent && !searchExpanded) {
                searchQuiet = true
                searchExpanded = true
            }
            onOpenSearchConsumed()
        }
    }
    // 展开后自动聚焦（等 TextField 进入组合再请求焦点）
    LaunchedEffect(searchExpanded, state.searchPersistent) {
        if (!state.searchPersistent) {
            if (searchExpanded) {
                if (searchQuiet) { searchQuiet = false; return@LaunchedEffect }
                delay(150)
                runCatching { searchFocusRequester.requestFocus() }
            }
        }
    }
    // 闲置自动收起：非展开开关周期内、未聚焦、无查询词 → 4 秒后收起
    LaunchedEffect(searchExpanded, searchFocused, state.searchQuery, state.searchPersistent) {
        if (!state.searchPersistent && searchExpanded && !searchFocused && state.searchQuery.isBlank()) {
            delay(4000)
            searchExpanded = false
        }
    }
    val frosted = isFrostedGlass
    val frostedBlur = frostedBlurRadius
    val glass = isLiquidGlass

    // 上栏浮在歌单之上，除了背景还要折射歌单本身——"玻璃下面的歌名被压弯"是最能
    // 说明这是真玻璃的一处细节。歌单单独录一层背板，上栏取样【外层背板 + 歌单】。
    // 上栏是歌单的兄弟节点，不在歌单的录制内容里，所以不会互相失效。
    val listBackdrop = rememberIrisBackdrop()
    val outerBackdrops = LocalIrisBackdrops.current
    val barBackdrops = remember(glass, frosted, outerBackdrops, listBackdrop) {
        if (glass || frosted) outerBackdrops + listBackdrop else emptyList()
    }

    // 上栏隐藏行程：状态栏 + 间距 + 上栏实测高度。
    // 用 rememberUpdatedState 暴露给下面 remember 出来的连接体：直接让它捕获会锁死首帧值，
    // 上栏实测高度校准、insets 变化之后行程还是旧的。
    val hideDistancePx = statusBarHeightDp + with(density) { barTopGap.toPx() } + barHeight.value
    val hideDistanceState = rememberUpdatedState(hideDistancePx)
    val barScope = rememberCoroutineScope()
    // 排序行是上栏的扩展：上栏几乎完整露出（≈90%）才展开，滚走时随上栏收起。
    // 与搜索框同款"闲置自动收起"：选完排序/方向后短暂停留自动收起，
    // 上栏完全收起再重新拉出时恢复展开。不占列表条目，滚动条索引不受影响。
    val sortBarExposed by remember {
        derivedStateOf { barOffset.value > -hideDistanceState.value * 0.1f }
    }
    var sortBarDismissed by remember { mutableStateOf(false) }
    var sortInteractionTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(sortBarExposed) { if (!sortBarExposed) sortBarDismissed = false }
    LaunchedEffect(sortInteractionTick) {
        if (sortInteractionTick > 0) {
            delay(1400)
            sortBarDismissed = true
        }
    }
    val sortBarVisible = state.showSortBar && sortBarExposed && !sortBarDismissed
    var barSettleJob by remember { mutableStateOf<Job?>(null) }
    val settleBarTo: (Float) -> Unit = { target ->
        barSettleJob?.cancel()
        barSettleJob = barScope.launch {
            Animatable(barOffset.value).animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
            ) { barOffset.value = value }
        }
    }

    // 滑条拖动（scrollToItem 跳转）不经过嵌套滚动，上栏不会自动跟随。
    // 拖动中：完全按当前索引实时决定上栏；松手后交由 scrollConnection 的滚动增量驱动
    LaunchedEffect(listState, scrollerDragging.value) {
        if (!scrollerDragging.value) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                barSettleJob?.cancel()
                barOffset.value = if (index == 0) 0f else -hideDistanceState.value
            }
    }

    // 列表真正回到顶部时上栏必须完整露出——这是整套位移逻辑的兜底。
    // 少了它，任何一次"上栏位移没跟上列表位移"都会把上栏永久留在屏幕外：
    // 到了顶部，下滑手势归下拉刷新，上栏再没有机会被拉回来。
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
            .distinctUntilChanged()
            .collect { atTop -> if (atTop) settleBarTo(0f) }
    }
    // 内容不足一屏（搜索只剩几首）时列表根本不能滚，上栏一旦被推走就推不回来
    val listScrollable = listState.canScrollForward || listState.canScrollBackward
    LaunchedEffect(listScrollable) {
        if (!listScrollable && barOffset.value != 0f) settleBarTo(0f)
    }

    // ===== 下拉刷新：橡皮筋位移 + 弹性回弹 =====
    // 原先位移只喂给指示文字，界面本体不动，所以看着"不跟手"；现在位移直接作用在
    // 歌单与上栏上（见下方 graphicsLayer），整页跟着手指走。
    val refreshTriggerPx = with(density) { 96.dp.toPx() }
    // 拉到底的上限：再往下也不动，避免把整页拖出屏幕
    val maxPullPx = refreshTriggerPx * 1.7f
    // 刷新中内容停在这个位置，露出指示器
    val holdPullPx = refreshTriggerPx * 0.68f
    var refreshOffset by remember { mutableFloatStateOf(0f) }
    // 刷新序列是否进行中（触发的瞬间置位，回弹归零后复位）。
    // 圆圈旋转原本只看 state.refreshing：触发后要先弹簧停到指示位（~300ms），
    // 扫描又快时圆圈"露脸"时 refreshing 已经false——用户看到圆圈整个刷新期间
    // 一动不动（v4.6.15 修复）。旋转与最短驻留改由这个"held"状态驱动。
    var refreshHeld by remember { mutableStateOf(false) }
    val isRefreshing = state.refreshing
    val pullScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // 回弹用低阻尼 spring：过冲一点再回摆，这才是"Q弹"，直接置 0 是硬切
    suspend fun springOffsetTo(target: Float) {
        Animatable(refreshOffset).animateTo(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)
        ) { refreshOffset = value }
    }
    val settleTo: (Float) -> Unit = { target ->
        settleJob?.cancel()
        settleJob = pullScope.launch { springOffsetTo(target) }
    }
    // remember 块里的连接体不能直接读 state.refreshing / onReload：会永远拿到首帧的值
    val refreshingState = rememberUpdatedState(state.refreshing)
    val reloadState = rememberUpdatedState(onReload)
    val heldState = rememberUpdatedState(refreshHeld)
    // 统一触发：置 held（圆圈立即开始转）、弹簧停在指示位、驻留到扫描结束
    // 且至少转满一圈，再回弹。慢速松手与甩动两条触发路径都走这里；
    // reloadLibrary 自带 refreshing 去重，双路径先后调用也只刷一次。
    val runRefresh: () -> Unit = {
        settleJob?.cancel()
        refreshHeld = true
        settleJob = pullScope.launch {
            reloadState.value.invoke()
            springOffsetTo(holdPullPx)
            delay(700)
            snapshotFlow { refreshingState.value }.first { !it }
            springOffsetTo(0f)
            refreshHeld = false
        }
    }
    val runRefreshState = rememberUpdatedState(runRefresh)
    // 慢速松手兜底：拖过阈值后缓慢释放不产生 fling，onPreFling 根本不会被调——
    // 位移晾在半空、不触发也不回弹（"圆圈不转"的主根因）。列表停止滚动时统一收尾。
    LaunchedEffect(Unit) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (inProgress) return@collect
                val off = refreshOffset
                if (off > 0f && !refreshingState.value && !heldState.value) {
                    if (off >= refreshTriggerPx) runRefreshState.value.invoke()
                    else settleTo(0f)
                }
            }
    }

    // 下拉位移与上栏位移合并进同一个连接。
    // 拆成两个 nestedScroll 时，同一段手势会被两边各消化一次：下拉时上栏收到同样的
    // 增量，于是"下拉过程中往上滑，上栏跟着一起飞上去"。合并后每段手势只有一个归属。
    //
    // 上栏位移的驱动源是【列表真正消费掉的位移】(onPostScroll)，不是手势原始增量。
    // 用原始增量会失衡：列表到底/到顶还硬拖时列表不动、上栏却继续走，一段手势下来
    // 上栏比内容多走一截；等滑回顶部时上栏还差这一截没露出来，而顶部的下滑手势已经
    // 归下拉刷新，上栏就永久卡在屏幕外了。按消费量走，隐藏与拉回天然对称。
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta == 0f) return Offset.Zero
                val byFinger = source == NestedScrollSource.UserInput

                // 1) 已经拉出下拉位移：这段手势先把位移收回，不传给列表也不动上栏。
                //    held（刷新序列进行中）时不放行：cancel 会杀掉驱动协程，
                //    位移与 held 状态都会卡在半途。
                if (byFinger && refreshOffset > 0f && delta < 0f && !heldState.value) {
                    settleJob?.cancel()
                    val consumed = delta.coerceAtLeast(-refreshOffset)
                    refreshOffset += consumed
                    return Offset(0f, consumed)
                }

                // 2) 下滑且列表已在顶部：列表没法再吃这段位移，由上栏和下拉接手
                if (delta > 0f && !listState.canScrollBackward) {
                    // 2a) 上栏还没露全：先把它拉回来。这段自己消费掉，
                    //     否则会同时触发列表的 overscroll 拉伸与下拉刷新
                    if (barOffset.value < 0f) {
                        barSettleJob?.cancel()
                        val used = delta.coerceAtMost(-barOffset.value)
                        barOffset.value += used
                        return Offset(0f, used)
                    }
                    // 2b) 上栏已归位：橡皮筋下拉，越拉越沉（惯性阶段不触发刷新）
                    if (byFinger && !heldState.value) {
                        settleJob?.cancel()
                        val resistance = (1f - refreshOffset / maxPullPx).coerceIn(0.15f, 1f)
                        refreshOffset = (refreshOffset + delta * resistance).coerceAtMost(maxPullPx)
                        return Offset(0f, delta)
                    }
                }

                return Offset.Zero // 不消费，列表正常滚动，上栏交给 onPostScroll
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // 上栏跟随列表实际滚动量：上滑滑出、下滑拉回。
                // consumed 只含列表自己吃掉的量（不含 onPreScroll 的消费，也不含 overscroll
                // 拉伸），所以到底/到顶硬拖时上栏不会白走一截。惯性阶段同样计入，
                // 否则 fling 时列表飞很远而上栏停着，松手后两者位置就对不上了。
                val delta = consumed.y
                if (delta == 0f) return Offset.Zero
                if (delta > 0f) {
                    // 下滑露出上栏。区分手指与惯性：
                    // - 手指主动下拉（UserInput）：任何位置都一次性动画完整滑出。
                    //   之前按列表消费量逐帧累加，列表在中间能一直回滚吃掉位移，
                    //   上栏每帧只涨一点，单次手势拉不满——得连拉几次才全露。改成
                    //   检测到手指下拉就 settle 到 0，一拉到底。
                    // - fling 惯性：仅在接近顶部（前两条内）才跟手，否则一次长距离甩动会把
                    //   上栏在列表还远没到顶时就整块拉出来提前遮挡内容。
                    val byFinger = source == NestedScrollSource.UserInput
                    if (byFinger) {
                        if (barOffset.value < 0f && barSettleJob?.isActive != true) settleBarTo(0f)
                    } else if (listState.firstVisibleItemIndex <= 1) {
                        barSettleJob?.cancel()
                        barOffset.value = (barOffset.value + delta).coerceIn(-hideDistanceState.value, 0f)
                    }
                } else {
                    // 上滑隐藏：任何位置都 1:1 收起，保证滚动时不挡内容
                    barSettleJob?.cancel()
                    barOffset.value = (barOffset.value + delta).coerceIn(-hideDistanceState.value, 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (refreshOffset <= 0f) return Velocity.Zero
                if (refreshOffset >= refreshTriggerPx && !heldState.value) {
                    runRefreshState.value.invoke()
                } else if (!refreshingState.value && !heldState.value) {
                    settleTo(0f)
                }
                // 吃掉这段惯性：位移已经消化了手势，再让列表 fling 会突然一跳
                return Velocity(0f, available.y)
            }
        }
    }
    // 回弹全部由 onPreFling 里那个协程负责（先停在指示位、等刷新结束再弹回）。
    // 这里不再放 LaunchedEffect(refreshing)：两个 Animatable 同时驱动同一个位移会互相打架。


    Box(
        Modifier
            .fillMaxSize()
            // 聚焦监听：仅搜索框聚焦时重启生效。按下落在搜索框外就 clearFocus() 收键盘。
            // 不消费事件——点列表项照常选中/播放，同时收起键盘（输入完点歌的直觉行为）；
            // 点空白处则单纯收键盘。落点在框内不动作，保持编辑。
            .pointerInput(searchFocused) {
                if (!searchFocused) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!searchBounds.value.contains(down.position)) focusManager.clearFocus()
                }
            }
    ) {
        // 推荐候选池：跟随选中文件夹。解释卡用的池必须与打分的池同一个，
        // 否则"排名靠前"的口径会和实际排序对不上。
        // 算在 LazyColumn 之外——LazyListScope 的 content 不是 Composable 上下文，
        // 里面不能用 remember。
        val recPool = remember(state.allSongs, state.selectedFolders) {
            val sel = state.selectedFolders
            if (sel.isEmpty()) state.allSongs
            else state.allSongs.filter { it.folderPath in sel }
        }
        // ===== 歌单：毛玻璃模糊源，同时作为上栏的折射背板 =====
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (glass || frosted) Modifier.irisBackdropSource(listBackdrop)
                    else Modifier
                )
                // 下拉位移作用在歌单本体上，整列跟着手指走。
                // 放在背板/haze 之后（内层）：录进背板层的是已位移的内容，
                // 玻璃取样时才不会和屏幕上看到的错位。
                .graphicsLayer { translationY = refreshOffset }
                .nestedScroll(scrollConnection),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(
                start = 22.dp, end = 22.dp,
                // 预留上栏空间（状态栏 + barTopGap + 上栏实际高度），第一条歌单不被遮挡
                // barHeight 由 onSizeChanged 实时校准，预留空间自动跟随
                top = with(density) { statusBarHeightDp.toDp() + barTopGap + barHeight.value.toDp() + 8.dp },
                // 底部让出导航栏（三键导航/横屏侧边时行不再压在系统栏下）
                bottom = 50.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
        ) {
            // 推荐区：候选池非空即显示（池跟随选中文件夹），可在设置里关掉
            if (recPool.isNotEmpty() && state.searchQuery.isBlank() && state.showRecommendations) {
                // 稳定 key：推荐区开关/出现时滚动锚点不跳
                item(key = "recommendations") {
                    // Crossfade 必须让 targetState 携带数据本身，否则淡出的旧内容
                    // 会读到已更新的 state.recommendations，看不出过渡效果。
                    Crossfade(
                        targetState = state.recommendationsVersion to state.recommendations,
                        animationSpec = tween(500, easing = androidx.compose.animation.core.EaseInOut),
                        label = "recommendationFade"
                    ) { (_, recs) ->
                        if (recs.isNotEmpty()) {
                            RecommendationSection(
                                recommendations = recs,
                                colors = colors,
                                showArtist = state.showRowArtist,
                                onSelect = onPlaySong
                            )
                        } else {
                            // 后台计算中，显示占位
                            Box(
                                Modifier.fillMaxWidth().height(60.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(L.recommending, color = colors.subText, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            // 空库 / 首次扫描 / 搜索无结果：给出明确状态，而不是一整块空白
            if (state.queue.isEmpty()) {
                item(key = "placeholder") {
                    LibraryPlaceholder(
                        loading = state.loading || state.refreshing,
                        colors = colors,
                        emptyText = if (state.searchQuery.isNotBlank()) L.noSearchResults else L.emptyLibrary
                    )
                }
            }
            itemsIndexed(state.queue, key = { _, song -> "song-${song.id}" }) { index, song ->
                SongRow(
                    // 冷启动首屏：前 14 行自上而下错峰浮现（只播一次，之后滚动进来的行不再动画）
                    revealDelayMs = if (!firstRevealDone.value && index < 14) index * 28 else -1,
                    // 排序/筛选/增删时行平滑换位，而不是整表瞬间跳变。
                    // 只要位移动画、不要淡入淡出：快速滚动条拖动时每帧 scrollToItem，
                    // 新进入视口的行会被当成"出现"走淡入，拖动全程整屏行都是半透明（看起来像糊掉/消失）
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                    song = song,
                    active = index == state.currentIndex,
                    index = index,
                    colors = colors,
                    rowSize = state.rowSize,
                    showCover = state.showRowCover,
                    showArtist = state.showRowArtist,
                    showPlaylist = state.showRowPlaylist,
                    showLikedBadge = state.showLikedBadge,
                    liked = song.id in state.likedSongIds,
                    playlistNames = Playlists.playlistsOfSong(song.id),
                    onClick = { onSelect(index) },
                    onLongPress = { onAddToPlaylist(song) }
                )
            }
        }

        // ===== 快速滚动条：已移到 MainScreen 根层级（见下方），此处移除 =====

        // ===== 下拉刷新指示器 =====
        // 落在「状态栏底部 ↔ 上栏顶边」这段随下拉张开的空隙正中，
        // 所以它不会被跟着下移的上栏压住。
        val refreshProgress = (refreshOffset / refreshTriggerPx).coerceIn(0f, 1f)
        if (refreshOffset > 0.5f) {
            val spin by rememberInfiniteTransition(label = "pullSpin").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "pullSpinValue"
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset {
                        val gap = statusBarHeightDp + with(density) { barTopGap.toPx() } + refreshOffset
                        IntOffset(0, (gap * 0.5f - with(density) { 13.dp.toPx() }).toInt())
                    }
                    .graphicsLayer {
                        alpha = refreshProgress
                        // 到阈值前随进度长大，过阈值轻微过冲，给一点"胀开"的手感
                        val s = 0.6f + 0.5f * refreshProgress
                        scaleX = s; scaleY = s
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(26.dp)) {
                    // 不能写 2.6f * density：外层 LibraryPage 里有个同名的 Density 局部变量，
                    // 会盖住 DrawScope 自己的 density（Float），乘法解析不出来。
                    val stroke = 2.6.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    // 底环
                    drawArc(
                        color = colors.primary.copy(alpha = 0.18f),
                        startAngle = 0f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    )
                    // 进度弧：刷新序列中（held，含扫描已完成但仍在最短驻留期）改成定长弧持续旋转。
                    // 只看 state.refreshing 会因"扫描快于动画"整场不转（v4.6.15 修复）。
                    val spinning = isRefreshing || refreshHeld
                    drawArc(
                        color = colors.primary,
                        startAngle = if (spinning) spin else -90f,
                        sweepAngle = if (spinning) 100f else 360f * refreshProgress,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    )
                }
            }
        }

        // ===== 上栏：覆盖层 =====
        // 整体下移：状态栏下方 barTopGap 处开始，不贴顶部、不盖摄像头
        // tint 压暗/提亮：深色主题压暗、浅色主题提亮，保证与歌单的边界可读性
        // 玻璃模式下上栏走真折射（取样背景 + 歌单），不再叠 haze 与额外 tint
        val barTint = if (colors.isDark) Color.Black.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.5f)
        // 折射背板要在 Modifier 链外先算好：glassSurface 是 @Composable，不能写在 .then{} 里
        val barGlass = if (glass || frosted) {
            Modifier.glassSurface(
                spec = if (glass) GlassLevel.CARD.currentSpec(colors) else GlassLevel.CARD.frostSpec(colors),
                shape = IrisShape.item,
                backdrops = barBackdrops
            )
        } else Modifier
        Column(
            Modifier
                // 横屏窄化：上栏玻璃与横屏播放卡片同宽（LANDSCAPE_BAR_MAX_WIDTH
                // 已含玻璃外 22dp padding 的补偿）；竖屏 fillMaxWidth 原样。
                // ⚠ 封顶必须在 fillMaxWidth 之外（先 widthIn 再 fillMaxWidth）：
                // 反过来写 fillMaxWidth 会先把外层尺寸定成整屏、minWidth 抵消封顶
                // （同款教训见本页播放卡片注释），上栏变成整屏宽、玻璃靠左，
                // 与居中的 680 播放卡片完全对不齐。
                .then(
                    if (LocalConfiguration.current.orientation ==
                        android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    ) Modifier.widthIn(max = LANDSCAPE_BAR_MAX_WIDTH) else Modifier
                )
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .offset(y = with(density) { statusBarHeightDp.toDp() + barTopGap })
                .onSizeChanged { barHeight.value = it.height }
                // 上栏跟着下拉一起走，界面整体是一块在动；
                // 系数 0.55 让它比歌单慢一点，两层之间张开一点视差空隙给指示器
                .graphicsLayer { translationY = barOffset.value + refreshOffset * 0.55f }
        ) {
            // 卡片：毛玻璃背景贴合内容（22dp 水平 padding 内），不超出内容区域
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    // 搜索框需要接收完整点击/拖动，不能由上栏外层统一消费触摸。
                     .then(
                        if (glass || frosted) {
                            barGlass
                        } else if (frosted) {
                            Modifier.hazeChild(
                                state = hazeState,
                                style = HazeStyle(blurRadius = frostedBlur, tint = barTint),
                                shape = IrisShape.item
                            )
                        } else {
                            Modifier.clip(IrisShape.item).background(colors.surface)
                        }
                    )
            ) {
                GlassContent {
                Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                // 标题行
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        // 搜索框收起时点标题展开；已展开时再点收起（有词则清空回全库）
                        modifier = Modifier
                            .clip(IrisShape.item)
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) {
                                Haptics.tap()
                                if (state.searchPersistent) return@clickable
                                if (searchExpanded) {
                                    if (state.searchQuery.isNotBlank()) onSearch("")
                                    focusManager.clearFocus()
                                    searchExpanded = false
                                } else {
                                    searchExpanded = true
                                }
                            }
                    ) {
                        // 没人保证它在上栏底上可读。黑白主题的辅色两边都翻车——浅色模式是
                        // 纯白落在白上栏、深色模式是纯黑落在近黑上栏，对比度都在 1.1 以下。
                        // 基准取 colors.surface：实色模式就是上栏底色；玻璃/毛玻璃下底是半透明的，
                        // 实际会更偏背景色，按不透明底算属于偏保守，宁可修多一点。
                        // 用默认 4.5（正文级）而不是大字号的 3.0：黑白主题修到刚过 3.0 只能得到
                        // 一个发灰的 #8D8D8D，标题该有的力度撑不住。
                        val wordPrimary = colors.primary.readableOn(colors.surface)
                        val wordSecondary = colors.secondary.readableOn(colors.surface)
                        Text("IRIS", color = wordPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.width(4.dp))
                        Text("MUSIC", color = wordSecondary, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlaylistButton(onClick = onOpenPlaylists, colors = colors, active = state.activePlaylistId != null || state.browse != null)
                        Spacer(Modifier.width(8.dp))
                        LayoutButton(onClick = onCycleLayout, colors = colors)
                        Spacer(Modifier.width(8.dp))
                        ReportButton(onClick = onReport, colors = colors)
                        Spacer(Modifier.width(8.dp))
                        SettingsButton(onClick = onSettings, colors = colors)
                    }
                }

                // 排序行：上栏的扩展，上栏基本露出后才展开，随上栏收起
                AnimatedVisibility(
                    visible = sortBarVisible,
                    enter = IrisMotion.expandIn(),
                    exit = IrisMotion.collapseOut()
                ) {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        LibrarySortBar(
                            order = state.sortOrder,
                            direction = state.sortDirection,
                            colors = colors,
                            glass = glass,
                            onOrderChange = {
                                onSortOrder(it)
                                sortInteractionTick++
                            },
                            onDirectionChange = {
                                onSortDirection(it)
                                sortInteractionTick++
                            }
                        )
                    }
                }

                // 搜索框：灰底 + 放大镜图标，简约统一
                // 液态玻璃下改半透明底，否则实色方块会把整条玻璃切成两半
                val searchBg = if (glass) {
                    colors.fieldGlass
                } else {
                    colors.fieldSolid
                }
                val iconTint = colors.subText
                AnimatedVisibility(
                    visible = showSearch,
                    enter = IrisMotion.expandIn(),
                    exit = IrisMotion.collapseOut()
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                TextField(
                    value = state.searchQuery,
                    onValueChange = onSearch,
                    singleLine = true,
                    interactionSource = searchInteraction,
                    // 记录搜索框在根坐标下的矩形，供聚焦期"点框外收键盘"判定
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                        .onGloballyPositioned { searchBounds.value = it.boundsInRoot() },
                    placeholder = { Text(L.searchHint, color = colors.subText, fontSize = 12.sp) },
                    textStyle = TextStyle(color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    leadingIcon = {
                        Canvas(Modifier.size(15.dp)) {
                            val r = size.minDimension * 0.32f
                            // 圆心略微偏左上，让手柄指向右下，视觉居中
                            val cx = size.width * 0.38f
                            val cy = size.height * 0.38f
                            drawCircle(
                                color = iconTint,
                                radius = r,
                                center = Offset(cx, cy),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.12f)
                            )
                            drawLine(
                                color = iconTint,
                                start = Offset(cx + r * 0.7f, cy + r * 0.7f),
                                end = Offset(size.width * 0.88f, size.height * 0.88f),
                                strokeWidth = size.minDimension * 0.12f,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                        }
                    },
                    shape = IrisShape.item,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = searchBg,
                        unfocusedContainerColor = searchBg,
                        disabledContainerColor = searchBg,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        cursorColor = colors.primary,
                         focusedTextColor = colors.text,
                         unfocusedTextColor = colors.text,
                      )
                 )
                    }
                }

                // 计数：启动后显示 4 秒自动隐藏（showCount 由根层级控制），淡出后收回高度
                AnimatedVisibility(
                    visible = showCount,
                    enter = IrisMotion.expandIn(),
                    exit = IrisMotion.collapseOut()
                ) {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        val countLabel = when {
                            state.browse != null ->
                                L.browseLabel(state.browse.kind == com.iris.music.data.BrowseKind.ARTIST, state.browse.name, state.queue.size)
                            state.activePlaylistId == Playlists.LIKED_PLAYLIST_ID ->
                                L.likedLabel(state.queue.size)
                            state.activePlaylistId != null ->
                                state.playlists.firstOrNull { it.id == state.activePlaylistId }?.let { L.playlistLabel(L.displayName(it.name), state.queue.size) } ?: L.songs(state.queue.size)
                            state.selectedFolders.isNotEmpty() -> L.folderLabel(state.queue.size, state.selectedFolders.size)
                            state.onlyLiked -> L.legacyLikedLabel(state.queue.size)
                            else -> L.songs(state.queue.size)
                        }
                        Text(
                            countLabel,
                            color = colors.subText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentWidth(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
            }
            }
        }
    }
}

// ==================== 播放器页 ====================

@Composable
private fun PlayerPage(
    state: PlayerUiState,
    colors: IrisColors,
    viewModel: PlayerViewModel,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleLike: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    /** 均衡器曲线是否非全平，决定副控制行里那枚推子图标点不点亮 */
    eqActive: Boolean,
    /** r12：点歌手名 → 回库页按歌手筛选 */
    onClickArtist: ((String) -> Unit)? = null
) {
    // 歌词弹层状态
    val lyricOverlay = rememberLyricOverlayState(state.currentSong?.filePath, state.durationMs)

    // 歌词层比根层级的那些弹层更靠内：它开着时先关它，不要退出应用。
    // 这个 BackHandler 注册得比 MainScreen 根部那个晚，因此优先级更高，
    // 正好匹配它在视觉上更靠上的层级。
    BackHandler(enabled = lyricOverlay.visible) { lyricOverlay.visible = false }
    val scope = rememberCoroutineScope()
    // 歌词弹层毛玻璃：PlayerPage 作为模糊源，弹层作为模糊子层
    val lyricsHazeState = remember { HazeState() }
    val glass = isLiquidGlass
    val frosted = isFrostedGlass
    val frostedBlur = frostedBlurRadius

    // 歌词层浮在播放卡片之上，要折射「背景 + 卡片」两层。卡片单独录一层背板，
    // 歌词层是它的兄弟节点，取样方向单向，不会互相触发重绘。
    val cardBackdrop = rememberIrisBackdrop()
    val outerBackdrops = LocalIrisBackdrops.current
    val lyricsBackdrops = remember(glass, frosted, outerBackdrops, cardBackdrop) {
        if (glass || frosted) outerBackdrops + cardBackdrop else emptyList()
    }

    // 点击封面：弹出歌词层（内嵌优先，其次同名 .lrc）
    val onClickArtwork: () -> Unit = {
        // 立即弹出歌词层（层内显示加载态），解析由 rememberLyricOverlayState 在后台完成
        val song = state.currentSong
        if (song != null && song.filePath.isNotBlank()) lyricOverlay.open()
    }

    Box(Modifier.fillMaxSize()) {
        // 播放卡片：毛玻璃模糊源 / 歌词层的折射背板
        // 横屏窄化只在 PlayerCard 内部单层封顶（LANDSCAPE_PLAYER_MAX_WIDTH），
        // 外层不再封顶——双层套娃会把卡片压得比封顶值还窄一圈，
        // 和 CAROUSEL/STACK 横屏的宽度对不齐。列本身水平居中即可。
        // 全屏卡片：外层不再留系统栏与 26dp 侧边距，卡片自己铺满并处理系统栏。
        val fullCard = state.fullScreenCard
        // 5.1.1：全屏切换做展开动画——外层留白按 (1−t) 收、卡片内按 t 补，总量不变，内容不跳
        val fullTRaw by androidx.compose.animation.core.animateFloatAsState(
            if (fullCard) 1f else 0f, IrisMotion.move(), label = "fullCard"
        )
        val fullT = fullTRaw.coerceIn(0f, 1f) // 果冻档弹簧会过冲，留白不能为负
        val sysTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val sysBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = 26.dp * (1f - fullT), end = 26.dp * (1f - fullT),
                    top = sysTop * (1f - fullT), bottom = sysBottom * (1f - fullT)
                )
                .then(
                    if (glass || frosted) Modifier.irisBackdropSource(cardBackdrop)
                    else Modifier
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PlayerCard(
                title = state.currentSong?.title ?: L.none,
                artist = state.currentSong?.artist ?: "",
                positionMs = rememberLivePosition(),
                durationMs = state.durationMs,
                shuffle = state.shuffle,
                repeatMode = state.repeatMode,
                artworkPath = state.currentSong?.filePath,
                isPlaying = state.isPlaying,
                onToggle = onToggle,
                onPrev = onPrev,
                onNext = onNext,
                onSeek = onSeek,
                onCyclePlayMode = onCyclePlayMode,
                onToggleLike = {
                    state.currentSong?.let { onToggleLike(it.id) }
                },
                liked = state.currentSong?.id in state.likedSongIds,
                onClickArtwork = onClickArtwork,
                colors = colors,
                // 宽度完全交给 PlayerCard 内部决定（横屏封顶居中 / 竖屏铺满）。
                // 这里绝不能传 fillMaxWidth——它在 widthIn(max) 之前设置
                // minWidth=屏宽，封顶会被抵消，横屏卡片又变回整屏宽。
                modifier = Modifier,
                sleepTimerMs = state.sleepTimerMs,
                sleepTimerEndMs = state.sleepTimerEndMs,
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenEqualizer = onOpenEqualizer,
                eqActive = eqActive,
                audioFormat = state.currentSong?.formatLabel ?: "",
visualizerEnabled = state.visualizerEnabled,
                   tiltSpectrum = state.tiltSpectrum,
                   coverShakeEnabled = state.coverShake,
                   coverBeatPulse = state.coverBeatPulse,
                   coverLyricEnabled = state.coverLyric,
                                      coverLyricLines = state.coverLyricLines,
                   onToggleVisualizer = { viewModel.setVisualizerEnabled(!state.visualizerEnabled) },
                   fullScreen = fullCard,
                   fullScreenT = fullT,
                   onDoubleTapBlank = { viewModel.toggleFullScreenCard() },
                   onClickArtist = onClickArtist
              )
        }

        // 歌词弹层：毛玻璃背景 + 滚动歌词
        // 歌词层淡入 + 轻微放大入场、淡出退场（旧版瞬间弹出/消失）
        androidx.compose.animation.AnimatedVisibility(
            visible = lyricOverlay.visible,
            enter = androidx.compose.animation.fadeIn(tween(260, easing = IrisEase.emphasized)) +
                androidx.compose.animation.scaleIn(tween(320, easing = LyricEase), initialScale = 0.97f),
            exit = androidx.compose.animation.fadeOut(tween(200, easing = IrisEase.exit)) +
                androidx.compose.animation.scaleOut(tween(200, easing = IrisEase.exit), targetScale = 0.985f)
        ) {
            LyricsOverlay(
                lines = lyricOverlay.lines,
                loading = lyricOverlay.loading,
                positionMs = rememberLivePosition(),
                durationMs = state.durationMs,
                title = state.currentSong?.title ?: "",
                artist = state.currentSong?.artist ?: "",
                colors = colors,
                hazeState = lyricsHazeState,
                backdrops = lyricsBackdrops,
                onSeek = onSeek,
                lyricAlign = state.lyricAlign,
                lyricFont = state.lyricFont,
                lyricFontSize = state.lyricFontSize,
                karaoke = state.karaokeLyric,
                coverBgPath = if (state.lyricCoverBg) state.currentSong?.filePath else null,
                onDismiss = { lyricOverlay.visible = false }
            )
        }
    }
}

/**
 * v5.2.1（issue #8）：歌词页封面背景。高清封面裁切铺满 → 大半径模糊（API 31+；更低版本
 * 没有 RenderEffect，靠更重的蒙层压住细节）→ 按主题叠一层压暗/提亮蒙层保证歌词可读。
 * 换歌时新封面淡入（叠在旧封面上），不闪空底。
 */
@Composable
internal fun LyricCoverBackdrop(filePath: String, isDark: Boolean) {
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(filePath) { ArtworkLoader.loadHiRes(filePath)?.let { bmp = it } }
    val blurOk = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    Box(Modifier.fillMaxSize().background(if (isDark) Color(0xFF121218) else Color(0xFFF4F4F8))) {
        androidx.compose.animation.Crossfade(bmp, animationSpec = IrisMotion.appear(), label = "lyricCover") { b ->
            if (b != null) {
                androidx.compose.foundation.Image(
                    bitmap = remember(b) { b.asImageBitmap() },
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = 1.15f; scaleY = 1.15f } // 模糊边缘发虚，放大一点裁掉
                        .blur(56.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle)
                )
            }
        }
        val scrimA = when {
            isDark && blurOk -> 0.55f
            isDark -> 0.78f
            blurOk -> 0.62f
            else -> 0.85f
        }
        Box(
            Modifier.fillMaxSize().background(
                (if (isDark) Color(0xFF121218) else Color(0xFFF4F4F8)).copy(alpha = scrimA)
            )
        )
    }
}

/** 全屏歌词覆盖层：毛玻璃背景，当前行高亮，随播放进度滚动 */
// 歌词专用缓动：起步利落、尾部长长地缓缓收住（easeOutQuint 风格贝塞尔）。
// 比对称的 EaseInOutCubic 更"丝滑"——换行不是机械地加速又减速，
// 而是干脆起步后优雅滑停，这是苹果那类歌词页顺滑感的关键。
internal val LyricEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val LYRIC_ANIM_MS = 620

@Composable
internal fun LyricsOverlay(
    lines: List<LyricLine>,
    loading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    title: String,
    artist: String,
    colors: IrisColors,
    hazeState: HazeState,
    backdrops: List<IrisBackdrop>,
    onSeek: (Float) -> Unit,
    lyricAlign: Int = 1,
    lyricFont: Int = 0,
    lyricFontSize: Float = 20f,
    karaoke: Boolean = true,
    /** v5.2.1（issue #8）：非空时以该曲封面模糊铺底（覆盖玻璃/纯色背景）。 */
    coverBgPath: String? = null,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    // 只在"当前句"变化时重组整页歌词（进度 500ms 一拍，句子几秒一换）
    val current by remember(lines, positionMs) {
        derivedStateOf { LyricParser.currentIndex(lines, positionMs()) }
    }
    // r11：同一时间戳的多行（原文 + 译文）合成一组，译文小一号跟在原文下面；
    // 开头的「词 / 曲 / 编曲…」并成一小段署名，不再和歌词同字号各占一行。
    val groups = remember(lines) { groupLyrics(lines) }
    val currentGroup by remember(groups) {
        derivedStateOf {
            val c = current
            if (c < 0) -1 else groups.indexOfLast { it.start <= c }
        }
    }
    val colAlign = when (lyricAlign) { 0 -> Alignment.Start; 2 -> Alignment.End; else -> Alignment.CenterHorizontally }
    val boxAlign = when (lyricAlign) { 0 -> Alignment.CenterStart; 2 -> Alignment.CenterEnd; else -> Alignment.Center }
    val textAlign = when (lyricAlign) { 0 -> TextAlign.Start; 2 -> TextAlign.End; else -> TextAlign.Center }
    val lyricFamily = when (lyricFont) {
        1 -> FontFamily.Serif
        else -> FontFamily.SansSerif
    }
    // 横屏：高度矮，且刘海/挖孔多在左侧——靠左时给更大的左边距避开，
    // 同时压缩列表上下留白、隐藏底部提示，把纵向空间尽量还给歌词。
    val isLand = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val onCard = if (colors.isDark) Color.White else Color.Black
    val glass = isLiquidGlass
    val frosted = isFrostedGlass
    val frostedBlur = frostedBlurRadius * 1.4f
    val scrim = if (glass) {
        if (colors.isDark) Color(0x8C121218) else Color(0xA6F4F4F8)
    } else {
        if (colors.isDark) Color(0xB3121218) else Color(0xCCF4F4F8)
    }
    val lyricsGlass = if (glass || frosted) {
        Modifier.glassSurface(
            // r13：歌词页模糊单独加大到 1.5 倍（用户：背后封面和卡片还看得太清，抢歌词）
            spec = (if (glass) GlassLevel.SHEET.currentSpec(colors) else GlassLevel.SHEET.frostSpec(colors))
                .let { it.copy(blur = it.blur * 1.5f) },
            shape = RectangleShape,
            backdrops = backdrops
        )
    } else Modifier
    // ---- 侧边时间标记：垂直滚动歌词时，在焦点线一侧冒出一个迷你时间戳，
    // 标记"滚到的这一句"对应的时间点；停手后淡出。跟随对齐方向贴在左/右侧。
    val scrubScope = rememberCoroutineScope()
    var scrubHideJob by remember { mutableStateOf<Job?>(null) }
    var showTimeTag by remember { mutableStateOf(false) }
    // 焦点线附近的行：取视口内最靠近焦点线的可见行，它就是"滚到的这一句"
    val focusIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val vis = info.visibleItemsInfo
            if (vis.isEmpty()) return@derivedStateOf -1
            val focusFrac = if (isLand) 0.42f else 0.38f
            val focusPx = info.viewportStartOffset +
                (info.viewportEndOffset - info.viewportStartOffset) * focusFrac
            vis.minByOrNull { kotlin.math.abs((it.offset + it.size / 2f) - focusPx) }?.index ?: -1
        }
    }
    val scrolling = listState.interactionSource.collectIsDraggedAsState().value
    LaunchedEffect(scrolling) {
        if (scrolling) {
            scrubHideJob?.cancel()
            showTimeTag = true
        } else {
            scrubHideJob?.cancel()
            scrubHideJob = scrubScope.launch {
                delay(900)
                showTimeTag = false
            }
        }
    }
    // 跟踪：当前行始终平滑滑向焦点线。滚动曲线用 LyricEase（起步利落、
    // 尾段长缓收住），和行的缩放/淡入/字色过渡同一条曲线、同一时长，节奏统一。
    // 焦点不在正中而在视口偏上（约 38%）：当前行上方留窄、下方留宽，
    // 视线自然落在偏上位置，且能预读更多下一句，接近主流歌词页的观感。
    // 目标不在屏内时先无动画跳到附近，再由 tween 收尾到焦点线，避免跨很多行时滚动过久。
    LaunchedEffect(currentGroup) {
        val current = currentGroup
        if (current < 0) return@LaunchedEffect
        val scrollSpec = tween<Float>(durationMillis = LYRIC_ANIM_MS, easing = LyricEase)
        val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
        if (visible == null) {
            listState.scrollToItem(current)
        }
        val info = listState.layoutInfo
        val vpStart = info.viewportStartOffset
        val vpEnd = info.viewportEndOffset
        // 焦点线：视口内 38% 高度处（横屏空间矮，放到 42% 稍低一点避免贴顶）
        val focusFrac = if (isLand) 0.42f else 0.38f
        val focusLine = vpStart + (vpEnd - vpStart) * focusFrac
        val t = info.visibleItemsInfo.firstOrNull { it.index == current }
        if (t != null) {
            listState.animateScrollBy(t.offset + t.size / 2f - focusLine, scrollSpec)
        }
    }
    Box(Modifier.fillMaxSize()) {
    if (!coverBgPath.isNullOrEmpty()) LyricCoverBackdrop(coverBgPath, colors.isDark)
    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (!coverBgPath.isNullOrEmpty()) {
                    Modifier
                } else if (glass || frosted) {
                    lyricsGlass
                } else if (frosted) {
                    Modifier.hazeChild(
                        state = hazeState,
                        style = HazeStyle(blurRadius = frostedBlur, tint = scrim),
                        shape = IrisShape.item
                    )
                } else {
                    Modifier.background(scrim)
                }
            )
            // 点空白处关闭（歌词行自己会消费点击去 seek，不会冒泡到这里）
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDismiss() }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 侧边迷你时间标记：随垂直滚动出现，贴在焦点线高度、按对齐方向靠左/右。
        // 只有一个超小时间戳 + 一道指向性短横线指向焦点行，无胶囊背景。
        val tagAlpha by animateFloatAsState(
            if (showTimeTag && focusIndex in groups.indices) 1f else 0f,
            animationSpec = tween(180), label = "timeTagAlpha"
        )
        if (focusIndex in groups.indices) {
            val focusFrac = if (isLand) 0.42f else 0.38f
            // 居中/靠左对齐 → 标记贴右；靠右对齐 → 标记贴左
            val onRight = lyricAlign != 2
            // 时间数值平滑过渡：跨行时不是瞬间跳变，而是从旧时间连续滑到新时间，
            // 视觉上像滚动条一样渐变滚过去。
            val animMs by animateFloatAsState(
                targetValue = groups[focusIndex].main.timeMs.toFloat(),
                animationSpec = tween(durationMillis = 260, easing = LyricEase),
                label = "timeTagMs"
            )
            val tagText = formatDuration(animMs.toLong())
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val tagY = maxHeight * focusFrac
                Row(
                    Modifier
                        .align(if (onRight) Alignment.TopEnd else Alignment.TopStart)
                        .padding(top = tagY - 7.dp, start = if (onRight) 0.dp else 12.dp, end = if (onRight) 12.dp else 0.dp)
                        .alpha(tagAlpha),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onRight) {
                        Box(Modifier.width(10.dp).height(2.dp).background(colors.primary))
                        Spacer(Modifier.width(5.dp))
                        Text(tagText,
                            color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text(tagText,
                            color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(5.dp))
                        Box(Modifier.width(10.dp).height(2.dp).background(colors.primary))
                    }
                }
            }
        }
        GlassContent {
        Column(
            Modifier
                .fillMaxSize()
                // 信息区（标题 + 底部提示）压缩：顶部从 48dp 收到 16dp，
                // 把腾出来的纵向空间还给歌词。
                .padding(horizontal = 28.dp)
                .padding(top = 16.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = onCard, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist.isNotBlank()) {
                    Text("  \u00b7  $artist", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(6.dp))
            when {
                loading -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("\u52a0\u8f7d\u6b4c\u8bcd\u2026", color = colors.subText, fontSize = 14.sp)
                }
                lines.isEmpty() -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("\u672a\u627e\u5230\u6b4c\u8bcd\n\uff08\u6b4c\u66f2\u5185\u5d4c\u6b4c\u8bcd\u6216\u540c\u76ee\u5f55\u540c\u540d .lrc\uff09", color = colors.subText,
                        fontSize = 14.sp, textAlign = TextAlign.Center)
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // 靠左/靠右时额外内缩，别贴着屏幕边缘；横屏靠左要躲开左侧刘海/挖孔
                        .padding(
                            start = if (lyricAlign == 0) (if (isLand) 52.dp else 10.dp) else 0.dp,
                            end = if (lyricAlign == 2) (if (isLand) 52.dp else 10.dp) else 0.dp
                        )
                        // 上下边缘渐隐：整层离屏合成后用渐变蒙版擦除首尾，滚动进出更柔
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val fade = 56.dp.toPx()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent, 1f to Color.Black,
                                    startY = 0f, endY = fade
                                ),
                                blendMode = BlendMode.DstIn
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black, 1f to Color.Transparent,
                                    startY = size.height - fade, endY = size.height
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        },
                    verticalArrangement = Arrangement.spacedBy(if (isLand) 14.dp else 18.dp),
                    // 横屏高度矮：上下留白从 120dp 收到 56dp，
                    // 让居中的当前行仍能上下滚入，同时显示更多歌词。
                    contentPadding = PaddingValues(vertical = if (isLand) 56.dp else 120.dp)
                ) {
                    itemsIndexed(groups, key = { _, g -> "lyric-${g.start}" }) { index, group ->
                        val line = group.main
                        val current = currentGroup
                        val isCurrent = index == current
                        if (group.credit) {
                            // 署名段：小字、低调，不参与缩放/扫光，点了也照样能跳转
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                horizontalAlignment = colAlign
                            ) {
                                (listOf(group.main) + group.subs).forEach { c ->
                                    Text(c.text, color = onCard.copy(alpha = 0.4f), fontSize = 12.sp,
                                        fontFamily = lyricFamily, textAlign = textAlign, lineHeight = 17.sp)
                                }
                            }
                            return@itemsIndexed
                        }
                        // 距当前行的行距：用它做连续衰减，离焦点越远越小越淡，
                        // 不再是"当前行/其它行"的二值突变，整屏有纵深层次感。
                        val dist = if (current < 0) 0 else kotlin.math.abs(index - current)
                        // 缩放：当前行最大，随距离平滑收拢到 0.86。用统一字号 + scale
                        // 承载大小差异，行高保持一致，跟踪滚动不会因字号跳变而抖。
                        // 错落延迟：离焦点越远的行响应越晚一点点，整屏像波纹一样依次亮起，
                        // 而不是所有行同一帧齐刷刷变化——这是消除"僵硬感"的关键。
                        val stagger = (dist.coerceAtMost(6)) * 22
                        val scale by animateFloatAsState(
                            targetValue = if (isCurrent) 1f else (0.9f - (dist - 1).coerceAtLeast(0) * 0.015f).coerceAtLeast(0.86f),
                            animationSpec = tween(durationMillis = LYRIC_ANIM_MS, delayMillis = stagger, easing = LyricEase),
                            label = "lyricScale"
                        )
                        // 透明度：当前行全亮，两侧按行距阶梯淡出，最低 0.26
                        val rowAlpha by animateFloatAsState(
                            targetValue = if (isCurrent) 1f else (0.66f - (dist - 1).coerceAtLeast(0) * 0.12f).coerceAtLeast(0.26f),
                            animationSpec = tween(durationMillis = LYRIC_ANIM_MS, delayMillis = stagger, easing = LyricEase),
                            label = "lyricAlpha"
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = rowAlpha
                                    // 缩放锚点跟随对齐方向，靠左/右时不从中心缩放
                                    transformOrigin = when (lyricAlign) {
                                        0 -> androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                                        2 -> androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                                        else -> androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
                                    }
                                }
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() }
                                ) { onDismiss() }
                                .padding(vertical = if (isCurrent) 6.dp else 0.dp),
                            contentAlignment = boxAlign
                        ) {
                            val seekModifier = Modifier.clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) {
                                if (durationMs > 0L) {
                                    onSeek((line.timeMs.toFloat() / durationMs).coerceIn(0f, 1f))
                                }
                            }
                            // 颜色随高亮平滑过渡，换行时字色渐变而非硬切
                            val lineColor by animateColorAsState(
                                targetValue = if (isCurrent) colors.primary else onCard,
                                animationSpec = tween(durationMillis = LYRIC_ANIM_MS, easing = LyricEase),
                                label = "lyricColor"
                            )
                            Column(horizontalAlignment = colAlign) {
                            if (isCurrent && karaoke) {
                                // 当前行走 KaraokeLine 做扫光：
                                //  - 有词级时间（增强型 LRC）→ 真逐字，按每个字的时间戳点亮
                                //  - 无词级时间（普通 LRC）→ 伪逐字，用「本行→下一行」时长按字符
                                //    数均匀铺开模拟扫光。虽非真实咬字，但比整行硬高亮生动。
                                KaraokeLine(
                                    line = line,
                                    positionMs = positionMs,
                                    lineEndMs = groups.getOrNull(index + 1)?.main?.timeMs
                                        ?: (if (durationMs > 0) durationMs else line.timeMs + 4000),
                                    sungColor = colors.primary,
                                    unsungColor = onCard.copy(alpha = 0.42f),
                                    textAlign = textAlign,
                                    fontFamily = lyricFamily,
                                    fontSize = lyricFontSize,
                                    modifier = seekModifier
                                )
                            } else {
                                Text(
                                    line.text,
                                    // 统一字号，大小差异交给 scale，行高恒定 → 跟踪更稳
                                    color = lineColor,
                                    fontSize = lyricFontSize.sp,
                                    fontFamily = lyricFamily,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = textAlign,
                                    modifier = seekModifier
                                )
                            }
                            // 译文：小一号、稍淡，紧贴原文
                            group.subs.forEach { sub ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    sub.text,
                                    color = if (isCurrent) lineColor.copy(alpha = 0.78f) else onCard.copy(alpha = 0.7f),
                                    fontSize = (lyricFontSize * 0.72f).sp,
                                    fontFamily = lyricFamily,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = textAlign,
                                    modifier = seekModifier
                                )
                            }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (!isLand) {
                // 操作提示只在打开后的前 3 秒出现，随后淡出
                var hintOn by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) { delay(3000); hintOn = false }
                val hintAlpha by animateFloatAsState(if (hintOn) 1f else 0f, tween(IrisDur.LONG, easing = IrisEase.standard), label = "lyricHint")
                Text(
                    "\u70b9\u6b4c\u8bcd\u8df3\u8f6c\uff0c\u70b9\u7a7a\u767d\u5904\u5173\u95ed",
                    color = colors.subText, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = hintAlpha }
                )
            }
        }
        }
    }
    } // issue #8 背景容器
}

/**
 * 逐字点亮的当前行：已唱→未唱之间是一道带柔边的渐变扫光，连续平滑推过整行，
 * 不是一个字一个字地硬切。
 *
 * 两种进度来源自动切换：
 *  - 有词级时间戳（增强型 LRC）→ 按每个字的真实时间算已唱比例。
 *  - 无词级时间戳（普通 LRC，如 QQ 音乐内嵌歌词）→ 伪逐字：用「本行开始 [line.timeMs]
 *    → 下一行开始 [lineEndMs]」这段时长线性推进比例。
 *
 * 着色用 horizontalGradient：已唱色 → 一段柔边 → 未唱色，柔边随进度平移，
 * 视觉上就是一道模糊的光带匀速扫过文字。外部 positionMs 约 500ms 才更新一次，
 * 用帧钟在两次更新之间线性外推，让光带每帧连续推进而不顿。
 */
@Composable
private fun KaraokeLine(
    line: LyricLine,
    positionMs: () -> Long,
    lineEndMs: Long,
    sungColor: Color,
    unsungColor: Color,
    textAlign: TextAlign = TextAlign.Center,
    fontFamily: FontFamily = FontFamily.SansSerif,
    fontSize: Float = 20f,
    modifier: Modifier = Modifier
) {
    val text = line.text
    val baseWall = remember { mutableStateOf(0L) }
    val basePos = remember { mutableStateOf(0L) }
    LaunchedEffect(positionMs) {
        snapshotFlow { positionMs() }.collect { p ->
            basePos.value = p
            baseWall.value = System.currentTimeMillis()
        }
    }
    var estMs by remember { mutableStateOf(positionMs()) }
    LaunchedEffect(line) {
        while (true) {
            withFrameMillis {
                // 外推封顶 700ms：播放中进度每 500ms 刷新一次，够用；暂停后进度不再刷新，
                // 光带最多再走 0.7 秒就停住（旧实现会一路扫到行尾），且值不变后不再触发重组
                estMs = basePos.value + (System.currentTimeMillis() - baseWall.value).coerceAtMost(700L)
            }
        }
    }
    // 已唱到的“字符位置”（浮点，含词内小数）。
    // 有词级时间：真逐字，落到正在咬的那个字上；无词级：按行时长线性铺开。
    val charProgress = if (line.hasWords && text.isNotEmpty()) {
        LyricParser.wordProgressCharsF(line, estMs, lineEndMs).coerceIn(0f, text.length.toFloat())
    } else {
        // 伪逐字：分母不是"到下一句的整段间隔"（含唱完后的停顿），但也不能缩太多——
        // 按估算值与行间隔取小、并保底吃满间隔的 92%，光带几乎匀速推到下一句进。
        val span = (lineEndMs - line.timeMs).coerceAtLeast(1L)
        val est = (text.length * 300L).coerceAtLeast(600L)
        val singMs = minOf(est, span).coerceAtLeast((span * 0.92f).toLong())
        val f = ((estMs - line.timeMs).toFloat() / singMs).coerceIn(0f, 1f)
        f * text.length
    }
    // 已唱比例：直接用“字符位置 / 总字符数”。之前尝试按字形像素定位，
    // 但一句歌词换行成多视觉行时 getHorizontalPosition 会在换行处把 x 拨回行首，
    // 分母又是整行宽，导致光带扫过后往回退——按字符数比例是单调递增的，稳。
    val frac = (charProgress / text.length.coerceAtLeast(1)).coerceIn(0f, 1f)
    // 柔边宽度（占整行比例）：过渡带越宽越"模糊"，越窄越"锐利"
    val soft = 0.10f
    val half = soft / 2f
    // 进度 0→1 映射到过渡带中心 -half→1+half：两端各多滑出半个柔边，
    // frac=1 时整行已唱、frac=0 时整行未唱。之前把 center 夹在 [half,1-half]，
    // 行尾永远差最后一段柔边扫不完 —— 最后半个字卡在半透明再直接跳行。
    val center = frac * (1f + soft) - half
    val start = (center - half).coerceIn(0f, 1f)
    val end = (center + half).coerceIn(0f, 1f)
    val sweep = if (end <= start) {
        // 柔边已完全滑出边界：右端=整行已唱，左端=整行未唱
        androidx.compose.ui.graphics.SolidColor(if (frac >= 0.5f) sungColor else unsungColor)
    } else {
        // colorStops 必须严格递增：start=0 或 end=1 时省略重复端点
        val stops = buildList {
            add(0f to sungColor)
            if (start > 0f) add(start to sungColor)
            add(end to unsungColor)
            if (end < 1f) add(1f to unsungColor)
        }.toTypedArray()
        androidx.compose.ui.graphics.Brush.horizontalGradient(colorStops = stops)
    }
    Text(
        text,
        textAlign = textAlign,
        modifier = modifier,
        style = androidx.compose.ui.text.TextStyle(
            brush = sweep,
            fontFamily = fontFamily,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            textAlign = textAlign
        )
    )
}

@Composable
internal fun SettingsButton(onClick: () -> Unit, colors: IrisColors, plain: Boolean = false) {
    Box(
        Modifier
            .size(34.dp)
            .then(if (plain) Modifier else Modifier.irisSurface(GlassLevel.CHIP, colors, IrisShape.chip))
            .irisPressable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // r12：原来的五点阵图标看不出是「设置」（issue #4），换成标准齿轮
        Icon(
            androidx.compose.material.icons.Icons.Rounded.Settings,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * 歌单入口：三横线列表图标，点击打开歌单管理弹层。
 * 点亮的判断交给外层（有自定义歌单/选中歌单时给个视觉暗示）。
 */
@Composable
internal fun PlaylistButton(onClick: () -> Unit, colors: IrisColors, active: Boolean = false) {
    Box(
        Modifier
            .size(34.dp)
            .irisSurface(GlassLevel.CHIP, colors, IrisShape.chip)
            .irisPressable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(17.dp)) {
            val c = if (active) colors.primary else colors.subText
            val lw = size.minDimension * 0.14f
            // 左圆点 + 三条横线（列表 = 带项目标记的清单）
            drawCircle(c, radius = lw * 0.6f, center = Offset(size.width * 0.14f, size.height * 0.2f))
            drawCircle(c, radius = lw * 0.6f, center = Offset(size.width * 0.14f, size.height * 0.5f))
            drawCircle(c, radius = lw * 0.6f, center = Offset(size.width * 0.14f, size.height * 0.8f))
            (0..2).forEach { i ->
                val y = size.height * (0.2f + i * 0.3f)
                drawLine(
                    color = c,
                    start = Offset(size.width * 0.34f, y),
                    end = Offset(size.width * 0.94f, y),
                    strokeWidth = lw,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }
    }
}

/**
 * 听歌报告入口：柱状图图标（三根高低不同的柱子）。
 *
 * 和刷新/设置一样自绘：项目为了体积没引 material-icons-extended，
 * 三根圆头竖线已经足够表达"统计"，不必为一个图标加 5MB 依赖。
 */
@Composable
internal fun ReportButton(onClick: () -> Unit, colors: IrisColors, plain: Boolean = false) {
    Box(
        Modifier
            .size(34.dp)
            .then(if (plain) Modifier else Modifier.irisSurface(GlassLevel.CHIP, colors, IrisShape.chip))
            .irisPressable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(17.dp)) {
            val c = colors.primary
            val w = size.width * 0.17f
            // 三根柱子的高度比例：矮-高-中，一眼能看出是图表而不是三条等长杠
            val heights = floatArrayOf(0.45f, 1f, 0.7f)
            heights.forEachIndexed { i, h ->
                val x = size.width * (0.2f + i * 0.3f)
                val barH = size.height * 0.78f * h
                drawLine(
                    color = c,
                    start = Offset(x, size.height * 0.88f),
                    end = Offset(x, size.height * 0.88f - barH),
                    strokeWidth = w,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }
    }
}

@Composable
internal fun RefreshButton(onClick: () -> Unit, colors: IrisColors, isRefreshing: Boolean = false) {
    // 刷新中：无限正转（用 Animatable 累加，不会像 360→0 那样结束瞬间倒转一圈）。
    // 静止时不转。整体绘制思路改为：3/4 圆弧 + 圆环末端一枚小箭头（收在圆周上，不再外突）。
    //
    // 这里不用 rememberInfiniteTransition：它一经创建就永久驻留帧回调，
    // isRefreshing=false 时仍在每帧算角度再被丢弃，白烧一路重组。
    // 改成 Animatable + LaunchedEffect(isRefreshing)，不刷新时协程挂起、零帧开销；
    // 停下时从当前角度平滑归零，而不是硬跳回 0°。
    val spin = remember { Animatable(0f) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            spin.animateTo(
                targetValue = spin.value + 3600f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing))
            )
        } else if (spin.value != 0f) {
            // 收尾：转到下一个整圈再停，避免箭头停在半途
            val nextWhole = kotlin.math.ceil(spin.value / 360f) * 360f
            spin.animateTo(nextWhole, tween(320, easing = FastOutSlowInEasing))
            spin.snapTo(0f)
        }
    }
    val rotation = spin.value
    Box(
        Modifier
            .size(34.dp)
            .irisSurface(GlassLevel.CHIP, colors, IrisShape.chip)
            .irisPressable(enabled = !isRefreshing, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp).graphicsLayer { this.rotationZ = rotation }) {
            val c = colors.primary
            val strokeW = size.minDimension * 0.11f
            // 圆弧：从 -30° 起扫 300°，缺口留在右上——箭头贴着缺口下端画
            val r = size.minDimension / 2f - strokeW / 2f - size.minDimension * 0.04f
            val inset = size.minDimension / 2f - r - strokeW / 2f
            drawArc(
                color = c,
                startAngle = -30f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = strokeW,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
            // 箭头：等腰三角形，顶点在圆弧终点、指向切线方向（顺时针），
            // 两条腿向切线后方 ±30° 张开——这才是标准 Material 刷新箭头
            val cx = size.width / 2f
            val cy = size.height / 2f
            // 圆弧终点角度 = -30 + 300 = 270°（正下方）
            val endRad = Math.toRadians(270.0)
            val ex = cx + (r * Math.cos(endRad)).toFloat()
            val ey = cy + (r * Math.sin(endRad)).toFloat()
            val s = size.minDimension * 0.14f
            // 顺时针切线方向 = 角度方向 + 90°
            val tangent = endRad + Math.PI / 2
            val half = Math.toRadians(30.0) // 顶角 60°，腿长 s
            val p1 = Offset(
                (ex + s * Math.cos(tangent - half)).toFloat(),
                (ey + s * Math.sin(tangent - half)).toFloat()
            )
            val p2 = Offset(
                (ex + s * Math.cos(tangent + half)).toFloat(),
                (ey + s * Math.sin(tangent + half)).toFloat()
            )
            drawLine(c, Offset(ex, ey), p1, strokeWidth = strokeW * 0.9f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(c, Offset(ex, ey), p2, strokeWidth = strokeW * 0.9f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(
    song: Song,
    active: Boolean,
    index: Int,
    colors: IrisColors,
    rowSize: Int,
    showCover: Boolean = false,
    showArtist: Boolean = true,
    showPlaylist: Boolean = true,
    showLikedBadge: Boolean = false,
    liked: Boolean = false,
    playlistNames: List<String> = emptyList(),
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    /** ≥0 = 首屏入场：延迟该毫秒后上浮淡入；-1 = 直接显示 */
    revealDelayMs: Int = -1
) {
    val reveal = remember { Animatable(if (revealDelayMs >= 0) 0f else 1f) }
    // 无条件挂载：之前包在 if (revealDelayMs >= 0) 里，入场窗口一结束参数变 -1，
    // 等待中的效果被移出组合而取消，行永远停在透明（r3 实机：第 8–12 行整块消失）。
    LaunchedEffect(Unit) {
        if (reveal.value < 1f) {
            kotlinx.coroutines.delay(revealDelayMs.coerceAtLeast(0).toLong())
            reveal.animateTo(1f, tween(460, easing = IrisEase.emphasized))
        }
    }
    // 指示条高度动画：切歌时旧条收缩、新条生长，平滑过渡不瞬移
    val barH by animateDpAsState(if (active) 22.dp else 0.dp, IrisMotion.moveDp(), label = "cursorBar")
    // 激活态整体渐变：底色、文字色都走 260ms 补间，切歌时行内所有颜色一起过渡
    val activeT by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = IrisMotion.move(),
        label = "rowActive"
    )
    val activeBg = lerp(colors.row, colors.secondary.copy(alpha = 0.12f), activeT)
    // 行大小：0=紧凑 1=标准 2=宽松
    val vPad = if (rowSize == 0) 5.dp else if (rowSize == 1) 10.dp else 15.dp
    val titleSize = if (rowSize == 0) 12.sp else if (rowSize == 1) 13.sp else 14.sp
    val subSize = if (rowSize == 0) 10.sp else if (rowSize == 1) 11.sp else 12.sp
    // 封面尺寸
    val coverSize = if (rowSize == 0) 34.dp else if (rowSize == 1) 44.dp else 50.dp
    Row(
        modifier
            .graphicsLayer {
                val r = reveal.value
                if (r < 1f) { alpha = r; translationY = (1f - r) * 18.dp.toPx() }
            }
            .fillMaxWidth()
            .irisSurface(
                level = GlassLevel.ROW,
                colors = colors,
                shape = IrisShape.item,
                solid = activeBg,
                accent = if (activeT > 0.5f) colors.secondary else null
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { Haptics.tap(); onClick() },
                onLongClick = { Haptics.click(); onLongPress() }
            )
            .padding(start = 14.dp, end = 14.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // r18d：去掉序号。左侧槽位只在当前播放行展开（宽度随动效生长），放主色胶囊；其余行不占位
        val slotW by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (active) 14.dp else 0.dp,
            animationSpec = IrisMotion.moveDp(),
            label = "rowSlotW"
        )
        if (slotW > 0.5.dp) {
            Box(
                Modifier.width(slotW),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(barH)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.primary)
                )
            }
        }
        if (showCover) {
            SongArtwork(
                filePath = song.filePath,
                seedId = song.id,
                artworkSize = coverSize,
                isDark = colors.isDark
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, color = lerp(colors.text, colors.primary.readableOn(colors.row, 3.2f), activeT),
                fontSize = titleSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.irisMarquee(active))
            if (showArtist) {
                Text(song.artist, color = colors.subText, fontSize = subSize,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.irisMarquee(active))
            }
        }
        // 右侧信息列限宽：不限宽时它先于 weight(1f) 的标题列测量，
        // 歌单名一长就把标题挤到只剩几个字
        Column(Modifier.padding(start = 8.dp).widthIn(max = 112.dp), horizontalAlignment = Alignment.End) {
            Text(formatDuration(song.durationMs), color = colors.subText, fontSize = subSize, fontWeight = FontWeight.Medium)
            // 所属歌单名：右下角淡显示，多个歌单用「/」分隔
            if (showPlaylist && playlistNames.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    playlistNames.joinToString(" / ") { L.displayName(it) },
                    color = colors.primary.readableOn(colors.row, 3.0f),
                    fontSize = if (rowSize == 0) 9.sp else 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // 点赞角标：弹性放大 + 淡入，不硬出现（赞/取消时同样平滑）
            val badgeT by animateFloatAsState(
                targetValue = if (liked) 1f else 0f,
                animationSpec = if (IrisMotion.jelly) IrisMotion.pressScale() else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "likedBadge"
            )
            if (showLikedBadge && badgeT > 0.01f) {
                Spacer(Modifier.height(2.dp))
                Text("♥", color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.graphicsLayer {
                        alpha = badgeT
                        scaleX = badgeT; scaleY = badgeT
                    })
            }
        }
    }
}

@Composable
internal fun FolderRow(name: String, count: String, active: Boolean, colors: IrisColors, onClick: () -> Unit) {
    // 选中渐变：底色/文字/色块一起补间，切换文件夹不再硬跳
    val t by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(240),
        label = "folderActive"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .irisSurface(
                level = GlassLevel.ROW,
                colors = colors,
                shape = IrisShape.item,
                solid = lerp(colors.row, colors.primary.copy(alpha = 0.12f), t),
                accent = if (t > 0.5f) colors.primary else null
            )
            .clickable { Haptics.tap(); onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(18.dp).clip(IrisShape.chip)
            .background(lerp(colors.card, colors.primary, t)))
        Spacer(Modifier.width(12.dp))
        Text(name, Modifier.weight(1f), color = lerp(colors.text, colors.primary.readableOn(colors.row, 3.2f), t),
            fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(count, color = colors.subText, fontSize = 11.sp)
    }
}

/** 歌词显示分组：同一时间戳的原文 + 译文合为一组；开头的署名行（词/曲/编曲…）合成一段小字。 */
internal data class LyricGroup(
    /** 在原始 lines 中的起始下标（currentIndex 落在这一组内即当前组） */
    val start: Int,
    val main: LyricLine,
    val subs: List<LyricLine>,
    val credit: Boolean = false
)

private val LYRIC_CREDIT = Regex(
    "^\\s*(作?词|作?曲|编曲|制作人?|混音|母带|和声|吉他|贝斯|鼓|弦乐|录音|监制|出品|演唱|原唱|翻唱|策划|统筹|OP|SP|" +
        "Lyrics?|Composer|Arranger|Producer|Mix(ing)?|Master(ing)?|Vocals?)\\s*[:：]",
    RegexOption.IGNORE_CASE
)

internal fun groupLyrics(lines: List<LyricLine>): List<LyricGroup> {
    if (lines.isEmpty()) return emptyList()
    val out = ArrayList<LyricGroup>(lines.size)
    // 开头署名段：第一行若是「歌名 - 歌手」也算进去
    var i = 0
    val credits = ArrayList<LyricLine>()
    while (i < lines.size && i < 12) {
        val t = lines[i].text
        val isCredit = LYRIC_CREDIT.containsMatchIn(t) || (i == 0 && t.contains(" - ") && lines.size > 3)
        if (!isCredit) break
        credits += lines[i]; i++
    }
    if (credits.size >= 2 || (credits.size == 1 && LYRIC_CREDIT.containsMatchIn(credits[0].text))) {
        out += LyricGroup(0, credits.first(), credits.drop(1), credit = true)
    } else i = 0
    while (i < lines.size) {
        val start = i
        val main = lines[i]; i++
        val subs = ArrayList<LyricLine>(1)
        // 同一时间戳（±30ms 容差）的后续行视为译文/注音，最多并 2 行
        while (i < lines.size && subs.size < 2 && kotlin.math.abs(lines[i].timeMs - main.timeMs) <= 30L &&
            lines[i].text.isNotBlank()) {
            subs += lines[i]; i++
        }
        out += LyricGroup(start, main, subs)
    }
    return out
}

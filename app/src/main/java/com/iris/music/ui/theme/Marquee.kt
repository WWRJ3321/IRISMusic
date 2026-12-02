package com.iris.music.ui.theme

import androidx.compose.ui.composed
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * v5.1：单行文字放不下时缓慢横向滚动（歌名 / 歌手）。
 *
 * 只有真的溢出才会动（basicMarquee 自带判断）。停 1.6 s 再走，每圈之间歇 2.4 s，
 * 速度 28 dp/s——慢到能读，不抢注意力。两端 10 dp 渐隐，避免文字被硬切。
 * [enabled] = false 时保持原来的省略号行为（列表里只让正在播放那一行滚）。
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.irisMarquee(enabled: Boolean = true): Modifier =
    if (!enabled) this else composed {
        // r25：渐隐只在真的溢出时画。之前无条件画，短标题两端也被淡掉（实机「左右隐隐的」）。
        val contentW = remember { mutableIntStateOf(0) }
        this
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (contentW.intValue > size.width + 0.5f) {
                    val f = 10.dp.toPx().coerceAtMost(size.width / 4f)
                    drawRect(
                        Brush.horizontalGradient(0f to Color.Transparent, f / size.width to Color.Black, 1f - f / size.width to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
            .basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1600,
                repeatDelayMillis = 2400,
                spacing = MarqueeSpacing(36.dp),
                velocity = 28.dp
            )
            .layout { m, c ->
                val p = m.measure(c)
                contentW.intValue = p.width
                layout(p.width, p.height) { p.place(0, 0) }
            }
    }

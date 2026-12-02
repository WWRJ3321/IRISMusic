# IRIS Haptics Core

音乐触感的节拍检测器：纯 Kotlin，不依赖 Android、不读设置、不碰马达。
从 IRIS Music 拆出，Apache-2.0 授权（IRIS Music 主程序仍为 GPL-3.0）。

- 输入：每个分析帧（约 11.6ms）的低音 dB、全频 dB、宽频/高频谱通量、相对响度
- 输出：`Beat`（LOW 底鼓 / MID 中频 / HIGH 高频），带力度、幅度系数、建议时长
- 同样的输入一定得到同样的输出，可离线回放、可单测

```kotlin
val detector = BeatDetector(BeatDetector.Config(sensitivity = 5))
detector.push(BeatDetector.Frame(kickDb, totalDb, flux, fluxHigh), frameMs)?.let { beat ->
    // 按输出延迟排时间，再交给震动马达
}
```

状态：在 IRIS Music 内部使用中，尚未单独发布。

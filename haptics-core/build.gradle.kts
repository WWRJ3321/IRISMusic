// IRIS Music Haptics Core —— 纯 Kotlin/JVM 的音乐触感节拍检测，不依赖 Android。
// 许可：Apache-2.0（见本目录 LICENSE）；IRIS Music 主程序仍为 GPL-3.0。
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

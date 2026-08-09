@file:Suppress("UnstableApiUsage")

// 仓库列表分两套（见 docs/DECISIONS.md ADR-A010）：
//
// CI（GitHub runner，`CI=true`）用纯官方源，不碰任何镜像。
//
// 开发机上 google() 必须换成阿里云镜像，且**不能把 google() 留在列表里兜底**：
// 本机代理是 TUN 透明模式，去 dl.google.com（maven.google.com 的实际内容源）的连接会被吞掉，
// 而 Gradle 对此没有超时，一旦顺位走到 google() 就是永久挂起而非报错。
// aliyun public 同理保留为 Maven Central 的镜像兜底——虽然 Central 直连正常，
// 但少一次跨境往返，且它在删掉后确实出现过依赖漏命中。
pluginManagement {
    repositories {
        if (System.getenv("CI") == "true") {
            gradlePluginPortal()
            google()
            mavenCentral()
        } else {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
            gradlePluginPortal()
            mavenCentral()
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (System.getenv("CI") == "true") {
            google()
            mavenCentral()
        } else {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
            mavenCentral()
        }
    }
}

rootProject.name = "GotifyAndroid"
include(":app")

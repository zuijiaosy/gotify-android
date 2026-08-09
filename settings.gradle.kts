@file:Suppress("UnstableApiUsage")

// 仓库顺序：阿里云镜像优先，官方源兜底。
// 本机 maven.google.com 无论直连还是走代理都不通，阿里云镜像 73ms 可达（见 docs/DECISIONS.md ADR-A008）。
pluginManagement {
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
    }
}

rootProject.name = "GotifyAndroid"
include(":app")

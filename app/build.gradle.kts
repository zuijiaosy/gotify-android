import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 版本与签名由环境变量注入，CI 发布时从 tag 与 Secrets 取值（见 ADR-A009）。
// 本地不设这些变量时走下面的默认值，release 包不签名。
val releaseKeystore: String? = System.getenv("GOTIFY_KEYSTORE")

android {
    namespace = "com.lin.gotify"
    compileSdk = 36
    // 必须显式指定：AGP 8.11 默认要 35.0.0，本机装的是 36.0.0，
    // 不写会触发 Gradle 自动下载缺失组件而失败（见 scripts/env.sh 的代理说明）
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.lin.gotify"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GOTIFY_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("GOTIFY_VERSION_NAME") ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("GOTIFY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("GOTIFY_KEY_ALIAS")
                keyPassword = System.getenv("GOTIFY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        getByName("main").java.srcDirs("src/main/kotlin")
        getByName("test").java.srcDirs("src/test/kotlin")
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        // WebSocketConnection 里的 android.util.Log 在 JVM 测试中是桩，让它返回默认值而不是抛异常
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            // Gradle 默认不把环境变量传给测试 JVM，集成测试（GOTIFY_E2E=1）需要它们
            listOf("GOTIFY_E2E", "GOTIFY_URL", "GOTIFY_CLIENT_TOKEN", "GOTIFY_APP_TOKEN")
                .forEach { key -> System.getenv(key)?.let { it1 -> it.environment(key, it1) } }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-service:2.9.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

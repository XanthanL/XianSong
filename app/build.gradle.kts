import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// 发布签名：密钥信息放在不入库的 keystore.properties 中
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.inkpage.reader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.inkpage.reader"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // 体积优化：只保留中/英文资源，剔除三方库夹带的其它语言翻译
        resourceConfigurations += listOf("zh", "en")
    }

    signingConfigs {
        // 仅当 keystore.properties 存在时启用发布签名
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile").removePrefix("../"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
            // 体积优化：pdfium 原生库自带 6 种架构（含 mips 等古董），
            // 现实手机只需 arm64-v8a；仅限 release，debug 保留全架构供 x86_64 模拟器使用
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Readium 3.x 的 AAR 元数据强制要求开启（其内部使用 java.time 等需脱糖 API）
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // 体积优化：sherpa-onnx AAR 附带的 C/C++ 调用方接口库（约 4.7MB），
            // Kotlin 端仅加载 libsherpa-onnx-jni.so（其依赖只有 onnxruntime 与系统库）
            excludes += listOf(
                "lib/**/libsherpa-onnx-c-api.so",
                "lib/**/libsherpa-onnx-cxx-api.so",
            )
        }
    }
}

dependencies {
    // Core / Lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.ui.tooling)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Coil
    implementation(libs.coil.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Readium
    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)
    implementation(libs.readium.adapter.pdfium)

    // 通知栏 MediaStyle（TTS 前台服务）
    implementation(libs.androidx.media)

    // 神经网络离线语音（sherpa-onnx VITS，GitHub Releases 预编译 AAR，含四架构 so）
    implementation(files("libs/sherpa-onnx-1.13.4.aar"))
    // 语音包导入：解压 .tar.bz2 模型包
    implementation("org.apache.commons:commons-compress:1.27.1")

    // Logging
    implementation(libs.timber)

    // Desugaring（Readium AAR 强制要求；R8 会裁掉未使用部分）
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")

    // Test
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}

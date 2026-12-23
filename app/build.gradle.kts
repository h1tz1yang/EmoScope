import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// 加载签名密钥配置
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

android {
    namespace = "com.example.emoscope"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.emoscope"
        minSdk = 24
        targetSdk = 36
        versionCode = 9
        versionName = "6.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // MediaPipe 0.10.14 不提供 x86_64 原生库，排除此 ABI 让 x86_64 模拟器回退到 32 位 x86
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86")
        }
    }

    // Release 签名配置
    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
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
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation(libs.okhttp)
    implementation("com.google.code.gson:gson:2.11.0") {
        exclude(group = "com.google.errorprone", module = "error_prone_annotations")
    }
    // 视觉引擎
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.guava)
    implementation(libs.mediapipe.vision)

    // 🎤 语音识别 — 使用 Android 内置 SpeechRecognizer，无需第三方引擎

    // 🎨 专业 UI — 启动画面 + 下拉刷新
    // Fragment / ViewModel / LiveData 由 activity:1.9.3 传递依赖提供
    implementation(libs.splashscreen)
    implementation(libs.swiperefreshlayout)

    testImplementation(libs.junit)
}

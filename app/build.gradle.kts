import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// 正式签名配置放在项目根目录的 keystore.properties（不进版本库）。
// 缺失时 release 包退回 debug 签名，保证 clone 下来就能构建。
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 默认版本号；本地验证更新流程时可用 -PappVersionCode=4 -PappVersionName=1.2.1-test 临时覆盖。
val appVersionCode = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 3
val appVersionName = (project.findProperty("appVersionName") as String?) ?: "1.2.0"

android {
    namespace = "com.cliphistory.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.cliphistory.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // 仅 debug 包使用本机模拟器上的更新索引做端到端验证；release 包走 GitHub / 国内加速镜像。
            buildConfigField("String", "DEBUG_UPDATE_INDEX_URL", "\"http://10.0.2.2:8765/update/index.json\"")
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            buildConfigField("String", "DEBUG_UPDATE_INDEX_URL", "\"\"")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

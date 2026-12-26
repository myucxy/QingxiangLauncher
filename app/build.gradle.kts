import java.io.File
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.qingxiang.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.qingxiang.launcher"
        minSdk = 29
        targetSdk = 34
        versionCode = 11
        versionName = "1.2.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val ttsBundlePath = System.getenv("QINGXIANG_TTS_BUNDLE_APK")
        ?.takeIf { it.isNotBlank() }
        ?: "E:/Android/tts-bundles/sherpa-onnx-tts-zh.apk"
    val ttsBundleFile = File(ttsBundlePath)
    val hasExternalTtsBundle = ttsBundleFile.exists() && ttsBundleFile.isFile
    val requestedWithTtsTask = gradle.startParameter.taskNames.any {
        it.contains("withTts", ignoreCase = true)
    }
    val requestedStandardOnly = gradle.startParameter.taskNames.isNotEmpty() &&
        gradle.startParameter.taskNames.all { it.contains("standard", ignoreCase = true) }
    if (requestedWithTtsTask && !hasExternalTtsBundle) {
        throw GradleException(
            "构建 withTts 版本必须提供外部离线语音包，但未找到：$ttsBundlePath（也可通过环境变量 QINGXIANG_TTS_BUNDLE_APK 指定）"
        )
    }
    val ttsBundleSizeBytes = if (hasExternalTtsBundle) ttsBundleFile.length() else 0L
    // Only compute SHA-256 of the 145MB bundle when building withTts (avoid unnecessary I/O on standard-only tasks)
    val ttsBundleSha256 = if (hasExternalTtsBundle && !requestedStandardOnly) {
        val md = MessageDigest.getInstance("SHA-256")
        ttsBundleFile.inputStream().buffered(256 * 1024).use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } else {
        ""
    }
    flavorDimensions += "edition"
    productFlavors {
        create("standard") {
            dimension = "edition"
            buildConfigField("boolean", "HAS_BUNDLED_TTS", "false")
            buildConfigField("String", "BUNDLED_TTS_ASSET_PATH", "\"\"")
            buildConfigField("String", "BUNDLED_TTS_PACKAGE", "\"com.k2fsa.sherpa.onnx.tts.engine\"")
            buildConfigField("String", "BUNDLED_TTS_SHA256", "\"\"")
            buildConfigField("long", "BUNDLED_TTS_SIZE_BYTES", "0L")
        }
        create("withTts") {
            dimension = "edition"
            buildConfigField("boolean", "HAS_BUNDLED_TTS", hasExternalTtsBundle.toString())
            buildConfigField(
                "String",
                "BUNDLED_TTS_ASSET_PATH",
                if (hasExternalTtsBundle) "\"tts/offline_tts_zh.apk\"" else "\"\""
            )
            buildConfigField("String", "BUNDLED_TTS_PACKAGE", "\"com.k2fsa.sherpa.onnx.tts.engine\"")
            buildConfigField("String", "BUNDLED_TTS_SHA256", "\"$ttsBundleSha256\"")
            buildConfigField("long", "BUNDLED_TTS_SIZE_BYTES", "${ttsBundleSizeBytes}L")
        }
    }

    androidResources {
        // Store bundled TTS APK uncompressed so packaging is instant and runtime extraction streams cleanly
        noCompress += "apk"
    }

    val keystorePropsFile = System.getenv("QINGXIANG_KEYSTORE_PROPERTIES")
        ?.takeIf { it.isNotBlank() }
        ?.let { File(it) }
        ?: rootProject.file("keystore.properties")
    val hasReleaseSigning = keystorePropsFile.exists()

    signingConfigs {
        if (hasReleaseSigning) {
            val props = Properties().apply {
                keystorePropsFile.inputStream().use { load(it) }
            }
            create("release") {
                storeFile = File(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ""
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
        disable += setOf("ProtectedPermissions", "QueryAllPackagesPermission")
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            all {
                it.jvmArgs("-Dfile.encoding=UTF-8")
            }
        }
    }
}

val ttsBundleSourcePath = System.getenv("QINGXIANG_TTS_BUNDLE_APK")
    ?.takeIf { it.isNotBlank() }
    ?: "E:/Android/tts-bundles/sherpa-onnx-tts-zh.apk"
val ttsBundleSourceFile = File(ttsBundleSourcePath)

val stageWithTtsAsset by tasks.registering(Copy::class) {
    doFirst {
        if (!ttsBundleSourceFile.exists() || !ttsBundleSourceFile.isFile) {
            throw GradleException("缺少外部离线语音包：$ttsBundleSourcePath，无法打包 withTts 版本")
        }
    }
    from(ttsBundleSourceFile) {
        into("tts")
        rename { "offline_tts_zh.apk" }
    }
    into(layout.buildDirectory.dir("generated/withTtsAssets"))
}

if (ttsBundleSourceFile.exists() && ttsBundleSourceFile.isFile) {
    android.sourceSets.getByName("withTts").assets.srcDir(stageWithTtsAsset)
}

tasks.matching {
    it.name.contains("WithTts", ignoreCase = true) &&
        (it.name.contains("assets", ignoreCase = true) || it.name.contains("lint", ignoreCase = true))
}.configureEach {
    dependsOn(stageWithTtsAsset)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

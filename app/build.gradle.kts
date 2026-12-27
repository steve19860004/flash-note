plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tw.local.flashnote"
    compileSdk = 35

    defaultConfig {
        applicationId = "tw.local.flashnote"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        create("release") {
            // 正式簽章由 CI 從 GitHub Secret 解出，密碼不寫進 repo
            val kf = System.getenv("SIGNING_KEYSTORE_FILE")
            if (kf != null && file(kf).exists()) {
                storeFile = file(kf)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            ndk { abiFilters += "arm64-v8a" }   // 近年手機都是 64 位元 ARM
            signingConfig = if (System.getenv("SIGNING_KEYSTORE_FILE") != null)
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug { ndk { abiFilters += listOf("arm64-v8a", "x86_64") } }   // x86_64 給模擬器測試用
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES") }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    // 手機內建執行的中文＋英數文字辨識，模型包在 App 裡，不用下載也不用連網
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
}

// 抓重點的規則測試：gradle :app:parserCheck
tasks.register<JavaExec>("parserCheck") {
    dependsOn("compileDebugUnitTestKotlin")
    val v = layout.buildDirectory
    classpath = files(v.dir("tmp/kotlin-classes/debug"), v.dir("tmp/kotlin-classes/debugUnitTest")) + configurations["debugUnitTestRuntimeClasspath"].filter { it.name.startsWith("kotlin-stdlib") }
    mainClass.set("tw.local.flashnote.ParserCheck")
    jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
}

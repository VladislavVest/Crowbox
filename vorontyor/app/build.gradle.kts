import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val build = (findProperty("buildNumber") as String?)?.toInt() ?: 1
val test = findProperty("testBuild") == "true"
// Имя предварительное: меняется здесь, больше нигде не написано.
val appTitle = "Воронтёр"

android {
    namespace = "com.vladislavvest.netcrow"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.vladislavvest.netcrow"
        minSdk = 26
        // Нарочно 28: приложениям с targetSdk 29 и выше Android не даёт включать вайфай.
        targetSdk = 28
        versionCode = build
        versionName = (findProperty("versionName") as String? ?: "0.1.0") + if (test) " (тест $build)" else ""
        if (test) applicationIdSuffix = ".test"
        buildConfigField("boolean", "TEST_BUILD", "$test")
        // день сборки: если часы телефона раньше, они точно сбиты
        buildConfigField("long", "BUILT", "${System.currentTimeMillis() / 86_400_000 * 86_400_000}L")
        // откуда брать обновления, например "VladislavVest/vorontyor". Пусто = обновления выключены.
        buildConfigField("String", "UPDATE_REPO", "\"\"")
        resValue("string", "app_name", appTitle)
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("CROWBOX_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("CROWBOX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CROWBOX_KEY_ALIAS")
                keyPassword = System.getenv("CROWBOX_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }
    buildFeatures.buildConfig = true
    lint { checkReleaseBuilds = false } // ругается на старый targetSdk
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.maxParallelForks = 1
            for (p in listOf("https.proxyHost", "https.proxyPort", "http.nonProxyHosts")) System.getProperty(p)?.let { v -> it.systemProperty(p, v) }
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}

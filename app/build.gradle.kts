plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Версия берётся из тега релиза (v1.2.3 -> 1.2.3), который передаёт сборка на GitHub.
// «v.0.1.2», «V0.1.2», «0.1.2» → «0.1.2»
val appVersionName: String = ((project.findProperty("versionName") as String?) ?: "0.1.0")
    .let { raw -> Regex("\\d+").findAll(raw).map { it.value.toInt().toString() }.take(3).joinToString(".") }
    .ifEmpty { "0.1.0" }
val appVersionCode: Int = appVersionName.split(".").map { it.filter(Char::isDigit).ifEmpty { "0" }.toInt() }
    .let { p -> (p.getOrElse(0) { 0 } * 10000) + (p.getOrElse(1) { 0 } * 100) + p.getOrElse(2) { 0 } }
    .coerceAtLeast(1)

android {
    namespace = "com.vladislavvest.crowbox"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.vladislavvest.crowbox"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        ndk { abiFilters += listOf("arm64-v8a") }
        buildConfigField("String", "GITHUB_REPO", "\"VladislavVest/Crowbox\"")
        // тестовые сборки (ветка test): есть «Что увидел ворон» для разбора ошибок чтения
        buildConfigField("boolean", "TEST_BUILD", ((project.findProperty("testBuild") as String?) == "true").toString())
    }

    // github — обычная версия с обновлением из GitHub Releases; rustore — для RuStore, обновляет сам магазин
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("String", "STORE", "\"github\"")
            // ворон сторожит время в ТикТоке: в RuStore пока нет, лишние разрешения могут задержать проверку
            buildConfigField("boolean", "CROW_WATCH", "true")
        }
        create("rustore") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("String", "STORE", "\"rustore\"")
            buildConfigField("boolean", "CROW_WATCH", "false")
        }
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
            isMinifyEnabled = false
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += listOf("traineddata")
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    // QR-коды со скрина, офлайн (Apache 2.0)
    implementation("com.google.zxing:core:3.5.3")
    // Текст из PDF, офлайн (Apache 2.0)
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        // нужен только для PDF, закрытых сертификатом: без него APK меньше на несколько МБ
        exclude(group = "org.bouncycastle")
    }
    testImplementation("junit:junit:4.13.2")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("androidx.work:work-runtime-ktx:2.11.0")

    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")

    // Распознавание текста на скриншотах (русский + английский), полностью на телефоне
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    // Маленький ИИ прямо на телефоне
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
}

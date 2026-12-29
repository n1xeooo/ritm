import java.util.Properties

// Местные настройки сборки (файл в .gitignore).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Подпись релиза: keystore.properties создаёт tools/create-release-key.ps1 (файл и ключ — в .gitignore).
// Без него release собирается неподписанным, debug-сборка подписывается как обычно.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile")?.let { rootProject.file(it).exists() } == true

// Текущая версия приложения. Не правьте вручную — её меняет tools/release.ps1.
val appVersionName = "1.4.1b"
// 1.2.3 → 102030, 1.2.3a → 102031 (буква — исправленный выпуск той же версии).
val appVersionCode = Regex("""(\d+)\.(\d+)\.(\d+)([a-i]?)""").matchEntire(appVersionName)!!.destructured.let { (a, b, c, s) ->
    val p = listOf(a, b, c).map { it.toInt() }
    require(p.all { it in 0..99 }) { "Версия должна быть вида X.Y.Z или X.Y.Za, части 0–99: $appVersionName" }
    (p[0] * 10000 + p[1] * 100 + p[2]) * 10 + (if (s.isEmpty()) 0 else s[0] - 'a' + 1)
}
// Внутри APK версия только из цифр (1.3.2a → 1.3.2.1): старые версии приложения не понимают букву
// и отказались бы ставить такое обновление. На экране она показывается как «1.3.2a».
val appVersionNameNumeric = Regex("""(\d+\.\d+\.\d+)([a-i])""").matchEntire(appVersionName)
    ?.let { "${it.groupValues[1]}.${it.groupValues[2][0] - 'a' + 1}" } ?: appVersionName

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.nixeo.ritm"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.nixeo.ritm"
        minSdk = 28
        targetSdk = 37
        // Версию меняет tools/release.ps1. versionCode считается из неё: 1.2.3 → 10203,
        // поэтому он всегда растёт вместе с версией и Android ставит обновление поверх.
        versionName = appVersionNameNumeric
        versionCode = appVersionCode
        // Запасные ключи «Лапки» — на случай, если сайт «Ритма» не отвечает.
        buildConfigField("String", "LAPKA_API_KEY", "\"${localProps.getProperty("lapka.api.key", "")}\"")
        // Отдельный ключ «Повітряної тривоги» для приложения. Серверный сюда не класть: лимит — один запрос в минуту на ключ.
        buildConfigField("String", "ALARM_API_KEY", "\"${localProps.getProperty("alarm.api.key", "")}\"")
        // Репозиторий GitHub, в релизах которого приложение ищет обновления. Пусто — проверка выключена.
        buildConfigField("String", "UPDATE_REPO", "\"${localProps.getProperty("ritm.update.repo", "n1xeooo/ritm")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
            // Оптимизация R8 на весь код: APK в несколько раз меньше и быстрее запускается.
            // Правила для классов, которые библиотеки создают через рефлексию, — в src/main/keepRules.
            // tools/release.ps1 перед публикацией проверяет запуск релизного APK на эмуляторе.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
}
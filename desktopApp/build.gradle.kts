import java.util.Properties
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

val generatedConfigDir = layout.buildDirectory.dir("generated/desktopConfig/kotlin")

val generateDesktopBuildConfig by tasks.registering {
    val outDir = generatedConfigDir
    val localPropertiesFile = rootProject.file("local.properties")
    val envFile = rootProject.file(".env")

    if (localPropertiesFile.exists()) {
        inputs.file(localPropertiesFile)
    }
    if (envFile.exists()) {
        inputs.file(envFile)
    }

    val envArchApiUrl = providers.environmentVariable("ARCH_API_URL").orElse("")
    val envArchClientKey = providers.environmentVariable("ARCH_CLIENT_KEY").orElse("")
    val envTmdbApiKey = providers.environmentVariable("TMDB_API_KEY").orElse("")
    val envFanartApiKey = providers.environmentVariable("FANART_API_KEY").orElse("")
    val envOpenSubtitlesApiKey = providers.environmentVariable("OPENSUBTITLES_API_KEY").orElse("")
    val envSentryDsn = providers.environmentVariable("SENTRY_DSN").orElse("")
    val envAppVersionName = providers.environmentVariable("APP_VERSION_NAME").orElse("")
    val envAppVersionCode = providers.environmentVariable("APP_VERSION_CODE").orElse("")

    inputs.property("ARCH_API_URL", envArchApiUrl)
    inputs.property("ARCH_CLIENT_KEY", envArchClientKey)
    inputs.property("TMDB_API_KEY", envTmdbApiKey)
    inputs.property("FANART_API_KEY", envFanartApiKey)
    inputs.property("OPENSUBTITLES_API_KEY", envOpenSubtitlesApiKey)
    inputs.property("SENTRY_DSN", envSentryDsn)
    inputs.property("APP_VERSION_NAME", envAppVersionName)
    inputs.property("APP_VERSION_CODE", envAppVersionCode)

    outputs.dir(outDir)

    doLast {
        val localProperties = Properties()
        if (localPropertiesFile.exists()) {
            localPropertiesFile.inputStream().use { localProperties.load(it) }
        }
        if (envFile.exists()) {
            envFile.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                    val key = trimmed.substringBefore("=").trim()
                    val value = trimmed.substringAfter("=").trim().trim('"', '\'')
                    if (!localProperties.containsKey(key)) {
                        localProperties.setProperty(key, value)
                    }
                }
            }
        }

        fun getSecret(envVal: String, name: String, fallback: String = ""): String {
            val propVal = localProperties.getProperty(name) ?: ""
            val raw = when {
                envVal.isNotBlank() -> envVal
                propVal.isNotBlank() -> propVal
                else -> fallback
            }
            return raw.replace("\r", "").replace("\n", "").trim()
        }

        fun escapeKotlinString(value: String): String = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("$", "\\$")

        val rawArchApiUrl = getSecret(envArchApiUrl.get(), "ARCH_API_URL", "https://your-worker.domain.workers.dev/")
        val archApiUrl = if (
            rawArchApiUrl.contains("streamlit.app") ||
            rawArchApiUrl.isBlank() ||
            rawArchApiUrl.contains("onrender.com")
        ) {
            "https://your-worker.domain.workers.dev/"
        } else {
            rawArchApiUrl
        }
        val archClientKey = getSecret(envArchClientKey.get(), "ARCH_CLIENT_KEY")
        val tmdbApiKey = getSecret(envTmdbApiKey.get(), "TMDB_API_KEY")
        val fanartApiKey = getSecret(envFanartApiKey.get(), "FANART_API_KEY")
        val openSubtitlesApiKey = getSecret(envOpenSubtitlesApiKey.get(), "OPENSUBTITLES_API_KEY")
        val sentryDsn = getSecret(envSentryDsn.get(), "SENTRY_DSN")
        val appVersionName = getSecret(envAppVersionName.get(), "APP_VERSION_NAME", "0.16.84")
        val appVersionCode = getSecret(envAppVersionCode.get(), "APP_VERSION_CODE", "57").toIntOrNull() ?: 57

        val pkgDir = outDir.get().asFile.resolve("dev/roxy/kryptonplayer/desktop")
        pkgDir.mkdirs()
        pkgDir.resolve("DesktopBuildConfig.kt").writeText(
            """
            package dev.roxy.kryptonplayer.desktop

            object DesktopBuildConfig {
                const val ARCH_API_URL: String = "${escapeKotlinString(archApiUrl)}"
                const val ARCH_CLIENT_KEY: String = "${escapeKotlinString(archClientKey)}"
                const val TMDB_API_KEY: String = "${escapeKotlinString(tmdbApiKey)}"
                const val FANART_API_KEY: String = "${escapeKotlinString(fanartApiKey)}"
                const val OPENSUBTITLES_API_KEY: String = "${escapeKotlinString(openSubtitlesApiKey)}"
                const val SENTRY_DSN: String = "${escapeKotlinString(sentryDsn)}"
                const val APP_VERSION_NAME: String = "${escapeKotlinString(appVersionName)}"
                const val APP_VERSION_CODE: Int = $appVersionCode
                const val ENABLE_SELF_UPDATE: Boolean = true
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }
}

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(libs.versions.android.jvm.get()))
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateDesktopBuildConfig.map { generatedConfigDir.get() })
            dependencies {
                implementation(project(":core:agni"))
                implementation(libs.compose.cmp.runtime)
                implementation(libs.compose.cmp.foundation)
                implementation(libs.compose.cmp.ui)
                implementation(libs.compose.cmp.material3)
                implementation(libs.compose.cmp.resources)
                implementation(libs.compose.cmp.preview)
                implementation(compose.materialIconsExtended)
                implementation(libs.liquid.glass)
                implementation(libs.liquid.glass.shape)
                implementation(libs.materialkolor)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.okhttp)
                implementation(libs.reorderable)
                implementation(libs.compottie)
                implementation(libs.compottie.resources)
                implementation(libs.jetbrains.lifecycle.viewmodel.compose)
                implementation(libs.jetbrains.lifecycle.runtime.compose)
                implementation(libs.jetbrains.navigation.compose)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.androidx.datastore.core)
            }
        }

        val desktopMain by getting {
            dependencies {
                implementation(project(":core:model"))
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(files("../core/data/libs/tdlib.jar"))
                implementation(libs.nanohttpd)
                implementation(libs.okhttp)
                implementation(libs.retrofit)
                implementation(libs.retrofit.gson)
                implementation(libs.gson)
                implementation(libs.jna)
                implementation(libs.jna.platform)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "dev.roxy.kryptonplayer.desktop.resources"
}

fun normalizeWindowsInstallerVersion(rawVersion: String): String {
    val clean = rawVersion.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore("-")
        .substringBefore("+")
    val segments = clean.split(".")
        .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
    val major = segments.getOrElse(0) { 0 }.coerceIn(1, 255)
    val minor = segments.getOrElse(1) { 0 }.coerceIn(0, 255)
    val patch = segments.getOrElse(2) { 0 }.coerceIn(0, 65535)
    return "$major.$minor.$patch"
}

val rawDesktopAppVersion = (System.getenv("APP_VERSION_NAME") ?: "0.16.84")
    .substringBefore("-")
    .ifBlank { "0.16.84" }
val safeWindowsInstallerVersion = normalizeWindowsInstallerVersion(rawDesktopAppVersion)

compose.desktop {
    application {
        mainClass = "dev.roxy.kryptonplayer.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Krypton Player"
            packageVersion = safeWindowsInstallerVersion
            vendor = "RoxyBasicNeedBot"
            appResourcesRootDir.set(layout.projectDirectory.dir("resources"))
            modules(
                "java.sql",
                "java.naming",
                "java.management",
                "java.desktop",
                "java.net.http",
                "jdk.unsupported",
                "jdk.crypto.ec",
            )

            windows {
                iconFile.set(layout.projectDirectory.file("packaging/icons/krypton.ico"))
                menuGroup = "Krypton Player"
                upgradeUuid = "9B7E4F3A-8C12-4F5A-9D01-7F6A3C8B2E10"
                perUserInstall = true
                msiPackageVersion = safeWindowsInstallerVersion
                exePackageVersion = safeWindowsInstallerVersion
            }
        }
    }
}

tasks.matching { it.name.contains("compile", ignoreCase = true) }.configureEach {
    dependsOn(generateDesktopBuildConfig)
}


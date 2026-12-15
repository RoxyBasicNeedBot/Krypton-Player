import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    alias(libs.plugins.aboutLibraries) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
}

subprojects {
    apply(plugin = rootProject.libs.plugins.ktlint.get().pluginId)

    configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        android.set(false)
        outputColorName.set("RED")
        ignoreFailures.set(false)
        filter {
            exclude { element ->
                val normalized = element.file.path.replace('\\', '/')
                normalized.contains("/build/generated/") || normalized.contains("resourceGenerator")
            }
        }
    }

    val configureAndroidPlugin: () -> Unit = {
        configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
            android.set(true)
        }

        apply(plugin = rootProject.libs.plugins.aboutLibraries.get().pluginId)

        configure<com.mikepenz.aboutlibraries.plugin.AboutLibrariesExtension> {
            export {
                excludeFields.addAll("generated")
            }
        }
    }

    plugins.withId("com.android.application") { configureAndroidPlugin() }
    plugins.withId("com.android.library") { configureAndroidPlugin() }
}

allprojects {
    tasks.withType<Test>().configureEach {
        testLogging {
            events = setOf(
                TestLogEvent.PASSED,
                TestLogEvent.FAILED,
                TestLogEvent.SKIPPED,
                TestLogEvent.STANDARD_OUT,
                TestLogEvent.STANDARD_ERROR
            )

            exceptionFormat = TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
        }
        ignoreFailures = true
    }
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository {
                ivy {
                    name = "mpvlibGitHubReleases"
                    url = uri("https://github.com/Riteshp2001/mpvlibAndroid/releases/download")
                    patternLayout {
                        artifact("v[revision]/[artifact]-[revision].[ext]")
                    }
                    metadataSources {
                        artifact()
                    }
                }
            }
            filter {
                includeGroup("app.gyrolet.mpvlib")
            }
        }
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "KryptonPlayer"
include(":app")
include(":core:agni")
include(":core:common")
include(":core:data")
include(":core:database")
include(":core:datastore")
include(":core:domain")
include(":core:media")
include(":core:model")
include(":core:torrent")
include(":core:ui")
include(":feature:player")
include(":feature:settings")
include(":feature:videopicker")
// include(":wear")

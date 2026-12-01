pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // کتابخانه‌ی Tesseract4Android (خواندن متن فارسی) فقط از JitPack منتشر می‌شود
        maven {
            url = uri("https://jitpack.io")
            content {
                includeGroupByRegex("cz\\.adaptech.*")
            }
        }
    }
}
rootProject.name = "Rz"
include(":app")

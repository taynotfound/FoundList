plugins {
    // AGP 9: Kotlin support is built in, so kotlin-android is gone. The Compose
    // compiler plugin still comes from Kotlin, and it is what pins the Kotlin version.
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
}

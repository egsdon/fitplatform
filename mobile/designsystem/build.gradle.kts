plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "io.fitplatform.designsystem"
        // As in androidApp: Compose 1.13 needs the Android 17 SDK at minor level 37.1+ (release builds check it).
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 2 }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        withHostTest {}
        // The font (composeResources) reaches the APK as an Android asset only with this on.
        androidResources { enable = true }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.compose.components.resources)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// The fonts, both under the SIL Open Font License (licenses/): Outfit for words, Barlow Semi Condensed for signs.
compose.resources {
    packageOfResClass = "io.fitplatform.designsystem.resources"
    publicResClass = false
    generateResClass = always
}

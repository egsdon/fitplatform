plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "io.fitplatform.shared"
        // As in androidApp: Compose 1.13 needs the Android 17 SDK at minor level 37.1+ (release builds check it).
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 2 }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        withHostTest { }
        // The app's text (composeResources) reaches the APK as Android assets only with this on.
        androidResources { enable = true }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
        // MapLibre's native renderer needs these system libraries (its iOS setup guide). The app target
        // gets the same flags in iosApp/project.yml, because the framework is static.
        target.binaries.all {
            linkerOpts(
                "-lc++", "-lz", "-framework", "CoreFoundation", "-framework", "CoreGraphics", "-framework", "CoreText",
                "-framework", "Foundation", "-framework", "ImageIO", "-framework", "Metal", "-framework", "QuartzCore",
            )
        }
    }

    compilerOptions {
        optIn.addAll(
            "kotlin.time.ExperimentalTime",
            "androidx.compose.material3.ExperimentalMaterial3Api",
        )
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":mobile:domain"))
            implementation(project(":mobile:data"))
            implementation(project(":mobile:designsystem"))
            implementation(libs.jb.lifecycle.viewmodel.compose)
            implementation(libs.jb.lifecycle.runtime.compose)
            implementation(libs.jb.navigation.compose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.maplibre.compose)
            implementation(libs.maplibre.compose.material3)
            implementation(libs.compose.components.resources)
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
            implementation(libs.androidx.activity.compose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
        }
    }
}

// The app's text, in src/commonMain/composeResources/values*/strings.xml (see docs/01-architecture.md, "Text and
// languages"). The generated Res class stays inside this module.
compose.resources {
    packageOfResClass = "io.fitplatform.shared.resources"
    publicResClass = false
    generateResClass = always
}

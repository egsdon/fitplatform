plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "io.fitplatform.domain"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        withHostTest { }
    }
    iosArm64()
    iosSimulatorArm64()

    compilerOptions { optIn.add("kotlin.time.ExperimentalTime") }

    sourceSets {
        commonMain.dependencies {
            // Domain reuses the contracts' enums, validation rules and unit helpers — never its DTOs.
            api(project(":shared-contracts"))
            api(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

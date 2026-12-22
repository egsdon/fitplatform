// Generates the app's baseline profile: the code a fresh install compiles ahead of time, rather than waiting for
// the system to profile the app as it is used. Run on an emulator or phone with
// Android 13+ (no root needed), with the UI test server running on this computer:
//   ./gradlew :backend:uiTestServer        (in one terminal)
//   ./gradlew :mobile:androidApp:generateBaselineProfile
// Check the result's size before committing: with no device it can use (Android 12 or older), the task still succeeds
// and leaves the files deleted. On an emulator, -gpu host: its software graphics crash in the middle of a long run.
// The result is committed under mobile/androidApp/src/release/generated/baselineProfiles/. StartupBenchmark measures
// cold starts with and without it (see that file; on an emulator the difference is within noise).
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "io.fitplatform.baselineprofile"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 28
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":mobile:androidApp"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

baselineProfile {
    // The connected emulator or phone, not a Gradle-managed device: generating needs the UI test server.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

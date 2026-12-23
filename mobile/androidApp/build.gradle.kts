import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// Backend URL baked into the build. Default: the host machine as seen from the Android emulator.
// For a USB-connected phone run `adb reverse tcp:8080 tcp:8080` and build with
//   -Pfitplatform.apiBaseUrl=http://localhost:8080/
// (debug builds allow plain HTTP only to 10.0.2.2 and localhost; anything else must be HTTPS).
val apiBaseUrl = providers.gradleProperty("fitplatform.apiBaseUrl").getOrElse("http://10.0.2.2:8080/")

// Push (docs/06-your-part.md, item 8): the Firebase app's settings, from the google-services.json the Firebase console
// gives for io.fitplatform.app. Put it next to this file (git-ignores it) or let CI write it from a secret. Without
// it the app gets no pushes and refreshes when opened, as always. Read here rather than with Google's Gradle plugin,
// which adds more than these four values.
class FirebaseSettings(val appId: String, val apiKey: String, val projectId: String, val senderId: String)

val firebase: FirebaseSettings? = file("google-services.json").takeIf { it.exists() }?.let { json ->
    @Suppress("UNCHECKED_CAST")
    val root = groovy.json.JsonSlurper().parse(json) as Map<String, Any?>
    val project = root["project_info"] as Map<String, Any?>
    val client = (root["client"] as List<Map<String, Any?>>).firstOrNull { c ->
        val info = c["client_info"] as Map<String, Any?>
        (info["android_client_info"] as Map<String, Any?>)["package_name"] == "io.fitplatform.app"
    } ?: error("google-services.json has no Android app io.fitplatform.app: add it in the Firebase console and download the file again")
    FirebaseSettings(
        appId = (client["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String,
        apiKey = ((client["api_key"] as List<Map<String, Any?>>).first())["current_key"] as String,
        projectId = project["project_id"] as String,
        senderId = project["project_number"] as String,
    )
}

// Release signing (docs/06-your-part.md, item 3): your own key, kept outside the repository. By default the build reads
// ~/.fitplatform/signing.properties (storeFile, storePassword, keyAlias, keyPassword); -Pfitplatform.signing=<file>
// points elsewhere. `infra/android-signing-key.ps1` makes the key and that file. Without it, release builds are
// unsigned, as before, and can't be installed. Updates must be signed with the same key: back up that folder.
val signingFile = providers.gradleProperty("fitplatform.signing").map { file(it) }
    .getOrElse(File(System.getProperty("user.home"), ".fitplatform/signing.properties"))
val releaseSigning: Properties? = signingFile.takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "io.fitplatform.android"
    // Compose 1.13 / Material3 1.5 need the Android 17 SDK at minor level 37.1+.
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.fitplatform.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 3
        versionName = "0.3.0"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"${firebase?.appId.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${firebase?.apiKey.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${firebase?.projectId.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${firebase?.senderId.orEmpty()}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // With the orchestrator below: every UI test starts from a freshly installed app (signed out, no cache).
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    releaseSigning?.let { p ->
        signingConfigs.create("release") {
            storeFile = signingFile.resolveSibling(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            releaseSigning?.let { signingConfig = signingConfigs.getByName("release") }
            // R8 shrinks and optimizes the code (faster start, smaller download) and drops unused resources.
            // Libraries bring their own keep rules; ours are in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The build types the baseline profile plugin adds to measure and profile a release-like app
    // (nonMinifiedRelease, benchmarkRelease) are signed with the debug key so they can be installed, and talk to
    // the UI test server over plain HTTP, like debug builds. They are never shipped; release stays HTTPS-only.
    buildTypes.configureEach {
        if (name == "nonMinifiedRelease" || name == "benchmarkRelease") signingConfig = signingConfigs.getByName("debug")
    }
}

// (continued) The plugin creates those build types late, so their extra sources are added per variant.
androidComponents {
    onVariants { variant ->
        if (variant.buildType == "nonMinifiedRelease" || variant.buildType == "benchmarkRelease") {
            variant.sources.manifests.addStaticManifestFile("src/debug/AndroidManifest.xml")
            variant.sources.res?.addStaticSourceDirectory("src/debug/res")
        }
    }
}

dependencies {
    implementation(project(":mobile:shared"))
    implementation(project(":mobile:data"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.koin.android)
    // The check for new runs in the background (Checks.kt).
    implementation(libs.androidx.work.runtime)
    implementation(project.dependencies.platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    // The subscription, in Google Play (PlayShop.kt).
    implementation(libs.play.billing)
    // Installs the baseline profile on devices where the store doesn't, e.g. a sideloaded APK.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":mobile:baselineprofile"))
    // MapLibre's native map renderer. OpenGL ES rather than Vulkan: it runs on every device and on the emulator.
    runtimeOnly(libs.maplibre.compose.runtime.opengl.android)

    // UI smoke test (src/androidTest): needs the emulator and the UI test server, see SmokeTest.kt.
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.accessibility.test.framework)
    androidTestImplementation(libs.guava.android)
    androidTestUtil(libs.androidx.test.orchestrator)
}

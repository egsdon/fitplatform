plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

composeCompiler {
    // So that a page's parts whose runs, plans or dates haven't changed are skipped, not drawn again.
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("mobile/compose-stability.conf"))
}

// For the common tests: the English text (composeResources/values/*.xml) as a Kotlin map, so tests on Android and
// iOS alike can check word for word what a UiText says (English.kt in commonTest). Made from the files on each build,
// so it can't drift from them.
val englishTextForTests by tasks.registering {
    val values = layout.projectDirectory.dir("src/commonMain/composeResources/values")
    val out = layout.buildDirectory.dir("generated/englishText/kotlin")
    inputs.dir(values)
    outputs.dir(out)
    doLast {
        val strings = sortedMapOf<String, String>()
        val plurals = sortedMapOf<String, Map<String, String>>()
        val arrays = sortedMapOf<String, List<String>>()
        values.asFile.listFiles { f -> f.extension == "xml" }.orEmpty().sortedBy { it.name }.forEach { file ->
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            fun elements(tag: String, parent: org.w3c.dom.Element = doc.documentElement) =
                parent.getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element } }
            elements("string").forEach { strings[it.getAttribute("name")] = it.textContent }
            elements("string-array").forEach { a -> arrays[a.getAttribute("name")] = elements("item", a).map { it.textContent } }
            elements("plurals").forEach { p ->
                plurals[p.getAttribute("name")] = elements("item", p).associate { it.getAttribute("quantity") to it.textContent }
            }
        }
        fun lit(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n") + "\""
        val file = out.get().file("io/fitplatform/shared/EnglishStrings.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            buildString {
                appendLine("// Made by the englishTextForTests task from src/commonMain/composeResources/values/*.xml.")
                appendLine("package io.fitplatform.shared")
                appendLine()
                appendLine("internal object EnglishStrings {")
                appendLine("    val strings: Map<String, String> = mapOf(")
                strings.forEach { (name, text) -> appendLine("        ${lit(name)} to ${lit(text)},") }
                appendLine("    )")
                appendLine("    val plurals: Map<String, Map<String, String>> = mapOf(")
                plurals.forEach { (name, forms) ->
                    appendLine("        ${lit(name)} to mapOf(${forms.entries.joinToString { (q, t) -> "${lit(q)} to ${lit(t)}" }}),")
                }
                appendLine("    )")
                appendLine("    val arrays: Map<String, List<String>> = mapOf(")
                arrays.forEach { (name, items) -> appendLine("        ${lit(name)} to listOf(${items.joinToString { lit(it) }}),") }
                appendLine("    )")
                appendLine("}")
            },
        )
    }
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
            // What other watches and apps recorded (AndroidHealth.kt).
            implementation(libs.androidx.health.connect)
        }
        commonTest.configure { kotlin.srcDir(englishTextForTests) }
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

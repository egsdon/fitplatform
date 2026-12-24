import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.spring.boot)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.addAll("-Xjsr305=strict")
        optIn.add("kotlin.time.ExperimentalTime")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    implementation(platform(libs.spring.boot.dependencies))
    implementation(project(":shared-contracts"))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-kotlinx-serialization-json")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation(libs.kotlin.reflect)
    implementation(libs.bouncycastle) // Argon2 password hashing
    implementation(libs.garmin.fit) // official Garmin FIT SDK: decodes activity files
    // S3-compatible storage for the original files. The JDK HTTP client is enough for one request per upload,
    // so the SDK's Netty and Apache clients stay out.
    implementation(platform(libs.aws.sdk.bom))
    implementation(libs.aws.s3) {
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
        exclude(group = "software.amazon.awssdk", module = "apache-client")
        exclude(group = "software.amazon.awssdk", module = "apache5-client")
    }
    implementation(libs.aws.url.connection.client)
    runtimeOnly("org.postgresql:postgresql")
    // Newer than Spring Boot 4.2.0 brings: 11.0.27 has GHSA-hjgg-fgrg-v37h. Goes with the next Spring Boot.
    constraints {
        for (part in listOf("core", "el", "websocket")) implementation("org.apache.tomcat.embed:tomcat-embed-$part:11.0.30")
    }

    testImplementation(platform(libs.spring.boot.dependencies))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.zonky.postgres.binaries.bom))
    testImplementation(libs.zonky.embedded.postgres)
    testRuntimeOnly(libs.zonky.postgres.binaries.darwin.arm64)
}

// The API's OpenAPI document, generated from the code by OpenApiDocumentTest and committed.
val openApiFile: String = layout.projectDirectory.file("openapi.json").asFile.path

// The pages the server shows under /legal are the ones in docs/legal.
tasks.processResources {
    from(rootProject.layout.projectDirectory.dir("docs/legal")) {
        include("*.md")
        exclude("README.md")
        into("legal")
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    systemProperty("fitplatform.openapi.file", openApiFile)
    // A measurement, run only with SPEED=1: left out otherwise, as CI takes a skipped test for a missing one.
    if (providers.environmentVariable("SPEED").orNull != "1") exclude("**/StreetsSpeedTest.class")
}

tasks.register<Test>("updateOpenApi") {
    description = "Rewrites backend/openapi.json from the code (then commit it)."
    group = "documentation"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("io.fitplatform.backend.openapi.OpenApiDocumentTest") }
    systemProperty("fitplatform.openapi.file", openApiFile)
    systemProperty("fitplatform.openapi.write", "true")
    outputs.upToDateWhen { false }
}

// The backend the UI smoke tests sign in to: the app on a throwaway embedded PostgreSQL with one
// account and one activity (see UiTestServer.kt). Runs until stopped.
tasks.register<JavaExec>("uiTestServer") {
    group = "verification"
    description = "Runs the backend with test data for the Android and iOS UI smoke tests."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.fitplatform.backend.uitest.UiTestServerKt")
}

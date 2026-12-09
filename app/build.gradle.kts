import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
    google()
}

sourceSets {
    main {
        kotlin.srcDirs("src/main/java")
    }
    test {
        kotlin.srcDirs("src/test/java")
    }
}

val kotlinPlugin by configurations.creating

dependencies {
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    // Compile-time-only stubs for real Android API signatures (BluetoothGatt,
    // WifiP2pManager, WifiAwareManager, Service, ...), so Android-API-dependent
    // code type-checks against the real framework even though this module runs
    // as plain Kotlin/JVM (no AGP/emulator in this environment — see ledger).
    // These stub methods throw at runtime; code using them is not executable
    // or instrumented-testable here, only compiled, which is exactly the
    // limitation flagged per-task in the SDD ledger.
    compileOnly(files("${System.getProperty("user.home")}/Library/Android/sdk/platforms/android-34/android.jar"))
    // Compose compiler plugin matched to Kotlin 1.9.24, applied manually via
    // -Xplugin since this module has no AGP to wire it in the usual way.
    kotlinPlugin("androidx.compose.compiler:compiler:1.5.14")
    compileOnly("androidx.compose.runtime:runtime:1.6.8")
    compileOnly("androidx.compose.ui:ui:1.6.8")
    compileOnly("androidx.compose.foundation:foundation:1.6.8")
    compileOnly("androidx.compose.material:material:1.6.8")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.assertj:assertj-core:3.26.3")
}

// Only the main source set has Compose UI code; the Compose compiler plugin
// requires compose-runtime on the classpath, which test code (deliberately
// plain JUnit, no Compose) doesn't have.
tasks.named<KotlinCompile>("compileKotlin") {
    compilerOptions.freeCompilerArgs.addAll(
        kotlinPlugin.files.map { "-Xplugin=${it.absolutePath}" }
    )
}

tasks.test {
    useJUnitPlatform()
}

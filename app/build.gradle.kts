plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
}

sourceSets {
    main {
        kotlin.srcDirs("src/main/java")
    }
    test {
        kotlin.srcDirs("src/test/java")
    }
}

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
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.assertj:assertj-core:3.26.3")
}

tasks.test {
    useJUnitPlatform()
}

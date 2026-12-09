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
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.assertj:assertj-core:3.26.3")
}

tasks.test {
    useJUnitPlatform()
}

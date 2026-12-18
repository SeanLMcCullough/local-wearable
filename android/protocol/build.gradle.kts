import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

kotlin {
    explicitApi()
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

ktlint {
    version = libs.versions.ktlint
}

dependencies {
    testImplementation(kotlin("test"))
}

val fixtures = rootProject.layout.projectDirectory.file("../docs/fixtures/frames.tsv")

tasks.test {
    useJUnitPlatform()
    inputs.file(fixtures).withPathSensitivity(PathSensitivity.NONE)
    systemProperty("fixtures", fixtures.asFile.path)
}

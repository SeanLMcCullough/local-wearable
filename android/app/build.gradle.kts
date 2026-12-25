import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.aboutlibraries.android)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.room)
}

val appVersion = "0.28.3"

// The signing key lives outside the repo. Without it, release builds are unsigned.
val signing =
    File(System.getProperty("user.home"), ".android/local-wearable/signing.properties")
        .takeIf { it.exists() }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "io.github.seanlmccullough.localwearable"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.seanlmccullough.localwearable"
        minSdk = 31
        targetSdk = 37
        versionName = appVersion
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 100 + part.toInt() }
    }

    signingConfigs {
        signing?.let {
            create("release") {
                storeFile = File(it.getProperty("storeFile"))
                storePassword = it.getProperty("storePassword")
                keyAlias = it.getProperty("keyAlias")
                keyPassword = it.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        debug {
            // Installs beside the release app, which has a different signature.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true // android.util.Log
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ktlint {
    version = libs.versions.ktlint
    android = true
}

/** docs/sources.json is the one list of research the app credits, so the app copies it in when built. */
abstract class CopySources : DefaultTask() {
    @get:InputFile
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        source.get().asFile.copyTo(output.get().file("sources.json").asFile, overwrite = true)
    }
}

val copySources =
    tasks.register<CopySources>("copySources") {
        source.set(rootProject.layout.projectDirectory.file("../docs/sources.json"))
    }

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(copySources, CopySources::output) }
}

dependencies {
    implementation(project(":protocol"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    implementation(libs.core)
    implementation(libs.coroutines.android)
    implementation(libs.health.connect)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.ktx)
    implementation(libs.work.runtime)
    ksp(libs.room.compiler)
    debugImplementation(libs.compose.tooling)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.coroutines.test)
    testImplementation(libs.json) // Android only stubs its own copy in unit tests.
}

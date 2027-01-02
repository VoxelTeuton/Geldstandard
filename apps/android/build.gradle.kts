import java.util.Properties

buildscript {
    if (file("google-services.json").isFile &&
        !project.hasProperty("uiLasttest") && !project.hasProperty("uiPerformanceTest")) {
        repositories { google(); mavenCentral() }
        dependencies { classpath("com.google.gms:google-services:4.4.4") }
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val uiPerformanceTest = providers.gradleProperty("uiPerformanceTest").orNull == "true"
val androidMinSdk = libs.versions.androidMinSdk.get().toInt()
val rustAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
val geldstandard = providers.gradleProperty("geldstandard").orNull == "true"
val mitPush = file("google-services.json").isFile &&
    !project.hasProperty("uiLasttest") && !project.hasProperty("uiPerformanceTest")
if (mitPush) apply(plugin = "com.google.gms.google-services")

val localSettings = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val zeitWorker = providers.gradleProperty("zeitspiel.worker").orNull
    ?: localSettings.getProperty("zeitspiel.worker", "")
require(zeitWorker.isBlank() || zeitWorker.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?/?"))) {
    "zeitspiel.worker muss die HTTPS-Adresse ohne Pfad oder Zugangsdaten sein."
}

if (geldstandard) layout.buildDirectory.set(layout.projectDirectory.dir("build/geldstandard"))

android {
    sourceSets.getByName("main").kotlin.srcDir(if (mitPush) "src/push/kotlin" else "src/ohnePush/kotlin")
    if (geldstandard) {
        sourceSets.getByName("debug").res.srcDir("src/geldstandard/res")
        sourceSets.getByName("release").res.srcDir("src/geldstandard/res")
    } else if (providers.gradleProperty("geraetetest").orNull == "true") {
        sourceSets.getByName("debug").res.srcDir("src/geraetetest/res")
        sourceSets.getByName("debug").kotlin.srcDir("src/geraetetest/kotlin")
        sourceSets.getByName("debug").manifest.srcFile("src/geraetetest/AndroidManifest.xml")
        sourceSets.getByName("testDebug").kotlin.srcDir("src/geraetetest/test")
    }
    sourceSets.getByName("test").kotlin.srcDir(rootProject.file("testdaten/kotlin"))
    sourceSets.getByName("androidTest").kotlin.srcDir(rootProject.file("testdaten/kotlin"))
    namespace = "de.teutonstudio.zentralbank"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        buildConfigField("String", "ZEITSPIEL_WORKER", "\"${zeitWorker.trimEnd('/')}\"")
        manifestPlaceholders["zeitPush"] = mitPush.toString()
        applicationId = if (geldstandard) "de.teutonstudio.geldstandard" else "de.teutonstudio.zentralbank"
        ndk { abiFilters += rustAbis }
        minSdk = androidMinSdk
        targetSdk = 33
        versionCode = 13
        versionName = providers.fileContents(rootProject.layout.projectDirectory.file("VERSION")).asText.get().trim()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // UI-Lasttests dürfen neben einer anders signierten Installation laufen.
            if (!geldstandard && providers.gradleProperty("geraetetest").orNull == "true") {
                applicationIdSuffix = ".mk3test"
            } else if (!geldstandard && providers.gradleProperty("uiLasttest").orNull == "true") {
                applicationIdSuffix = ".uitest"
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        if (uiPerformanceTest) {
            create("lasttest") {
                initWith(getByName("release"))
                isDebuggable = false
                isJniDebuggable = false
                signingConfig = signingConfigs.getByName("debug")
                applicationIdSuffix = ".uitest"
                matchingFallbacks += "release"
            }
        }
    }
    if (uiPerformanceTest) testBuildType = "lasttest"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    if (mitPush) implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation(project(":core:domain"))
    implementation(project(":core:application"))
    implementation(project(":adapters:persistence-room"))
    implementation(project(":adapters:persistence-json"))
    implementation(project(":adapters:protocol-json"))
    implementation(project(":adapters:network-game"))
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(libs.material)
    implementation("dev.romainguy:kotlin-math-jvm:1.8.0")
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.viewbinding)
    implementation(libs.androidx.foundation.layout)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.ui)
    implementation(libs.grid)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.vico.compose)
    implementation(libs.vico.compose.m2)
    implementation(libs.vico.compose.m3)
    implementation(libs.vico.views)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    if (uiPerformanceTest) add("lasttestImplementation", libs.androidx.compose.ui.test.manifest)
}

// Nur Laufzeitmodelle ausliefern; Blender, Vorschauen und Rohstoff-Icons bleiben im Quellarchiv.
abstract class SpielbrettAssetsTask : Sync() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val ausgabe: DirectoryProperty
}
val spielbrettAssets = tasks.register<SpielbrettAssetsTask>("spielbrettAssets") {
    from(rootProject.file("assets/3d/spielbrett/glb")) {
        include("*.glb")
        into("spielbrett")
    }
    ausgabe.set(layout.buildDirectory.dir("generated/spielbrettAssets"))
    into(ausgabe)
}
abstract class RustEngineTask : Exec() {
    @get:OutputDirectory abstract val jniLibs: DirectoryProperty
}

val rustNdk = providers.environmentVariable("ANDROID_NDK_HOME").orNull ?: localSettings.getProperty("rust.ndk")
val rustEngine = tasks.register<RustEngineTask>("rustEngine") {
    workingDir(rootProject.file("engine"))
    inputs.files(fileTree(workingDir) { include("src/**", "Cargo.toml", "Cargo.lock", "rust-toolchain.toml") })
    inputs.property("abis", rustAbis)
    inputs.property("minSdk", androidMinSdk)
    inputs.property("ndk", rustNdk ?: "sdk")
    if (rustNdk != null) environment("ANDROID_NDK_HOME", rustNdk)
    jniLibs.set(layout.buildDirectory.dir("generated/rustJni"))
    commandLine(
        listOf("cargo", "ndk", "--platform", androidMinSdk.toString()) +
            rustAbis.flatMap { listOf("-t", it) } +
            listOf("-o", jniLibs.get().asFile.absolutePath, "build", "--release", "--locked")
    )
}
androidComponents.onVariants { variant ->
    checkNotNull(variant.sources.jniLibs).addGeneratedSourceDirectory(rustEngine) { it.jniLibs }
    checkNotNull(variant.sources.assets) { "Android-Assets fehlen für ${variant.name}" }
        .addGeneratedSourceDirectory(spielbrettAssets) { it.ausgabe }
}

// Offline-Export für Blender. Der Test-Classpath enthält den Gleisbau des Spiels.
tasks.register<JavaExec>("kuestenlandSzene") {
    classpath = tasks.named<Test>("testDebugUnitTest").get().classpath
    mainClass.set("de.teutonstudio.zentralbank.spielbrett.KuestenlandKt")
    val szene = layout.buildDirectory.file("kuestenland.json").get().asFile
    outputs.file(szene)
    args(szene)
}

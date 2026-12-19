import de.fayard.refreshVersions.core.versionFor
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jmailen.kotlinter")
}

android {
    namespace = "ca.amandeep.playernumber"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "ca.amandeep.playernumber.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    flavorDimensions += "tier"
    productFlavors {
        create("full") {
            dimension = "tier"
        }
        create("phonePreview") {
            dimension = "tier"
            applicationIdSuffix = ".phonepreview"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
        }
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        screenshotTests.create("screenshotTest") {
            engineVersion = versionFor("version.com.android.tools.screenshot..screenshot-validation-api")
            targetVariants.add("fullDebug")
            dependencies {
                implementation(AndroidX.compose.ui.tooling)
                implementation("com.android.tools.screenshot:screenshot-validation-api:_")
            }
        }
    }
}

dependencies {
    add("ktlint", "io.nlopez.compose.rules:ktlint:_")
    implementation(AndroidX.core.ktx)
    implementation("androidx.core:core-splashscreen:_")
    implementation(AndroidX.lifecycle.runtime.ktx)
    implementation(AndroidX.activity.compose)
    implementation(platform(AndroidX.compose.bom))
    implementation(AndroidX.compose.ui)
    implementation(AndroidX.compose.ui.graphics)
    implementation(AndroidX.compose.ui.toolingPreview)
    implementation(AndroidX.compose.material3)
    implementation(AndroidX.compose.material.icons.extended)
    implementation("androidx.navigation3:navigation3-runtime:_")
    implementation("androidx.navigation3:navigation3-ui:_")
    implementation("androidx.navigationevent:navigationevent-compose:_")
    implementation("androidx.savedstate:savedstate-compose:_")
    implementation("androidx.savedstate:savedstate-ktx:_")
    implementation(AndroidX.compose.ui.text)
    implementation(Square.okHttp3)
    implementation(Square.retrofit2)
    implementation(Square.retrofit2.converter.moshi)
    implementation(Square.moshi)
    ksp("com.squareup.moshi:moshi-kotlin-codegen:_")
    testImplementation(Testing.junit4)
    debugImplementation(AndroidX.compose.ui.tooling)
    debugImplementation(AndroidX.compose.ui.testManifest)
}

// Termux-specific: Work around optimizeFullReleaseResources not emitting an .ap_ on some Termux setups.
val fixOptimizeFullReleaseResources = tasks.register("fixOptimizeFullReleaseResources", Exec::class) {
    val enableAapt2OptimizeFix = providers.gradleProperty("enableAapt2OptimizeFix")
        .map(String::toBoolean)
        .orElse(false)
    val shrunkResources = layout.buildDirectory.file(
        "intermediates/shrunk_resources_binary_format/fullRelease/" +
            "convertShrunkResourcesToBinaryFullRelease/shrunk-resources-binary-format-full-release.ap_"
    )
    val optimizedResources = layout.buildDirectory.file(
        "intermediates/optimized_processed_res/fullRelease/" +
            "optimizeFullReleaseResources/resources-full-release-optimize.ap_"
    )
    val aapt2Executable = providers.gradleProperty("android.aapt2FromMavenOverride")
        .orElse(providers.environmentVariable("AAPT2"))
        .orElse("aapt2")

    inputs.file(shrunkResources)
    outputs.file(optimizedResources)
    dependsOn("convertShrunkResourcesToBinaryFullRelease")
    mustRunAfter("optimizeFullReleaseResources")
    enabled = enableAapt2OptimizeFix.get()

    doFirst {
        val shrunkFile = shrunkResources.get().asFile
        if (!shrunkFile.exists()) {
            throw org.gradle.api.tasks.StopExecutionException(
                "Shrunk resources not found; skipping Termux aapt2 optimize fix."
            )
        }
        optimizedResources.get().asFile.parentFile.mkdirs()
    }

    commandLine(
        aapt2Executable.get(),
        "optimize",
        "-o",
        optimizedResources.get().asFile.absolutePath,
        shrunkResources.get().asFile.absolutePath
    )
}

tasks.matching { it.name == "packageFullRelease" }.configureEach {
    dependsOn(fixOptimizeFullReleaseResources)
}

// Both tasks use the reference directory. Validation alone must never rewrite it.
tasks.matching { it.name == "testFullDebugScreenshotTestDefaultTestSuite" }.configureEach {
    mustRunAfter("updateFullDebugScreenshotTestDefaultTestSuite")
}

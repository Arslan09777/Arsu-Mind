import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val arsuStoreFile: String? = System.getenv("ARSU_STORE_FILE")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("ARSU_STORE_FILE").orNull?.takeIf { it.isNotBlank() }
val arsuStorePassword: String? = System.getenv("ARSU_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("ARSU_STORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val arsuKeyAlias: String? = System.getenv("ARSU_KEY_ALIAS")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("ARSU_KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val arsuKeyPassword: String? = System.getenv("ARSU_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("ARSU_KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }

val hasReleaseSigning = arsuStoreFile != null &&
    arsuStorePassword != null &&
    arsuKeyAlias != null &&
    arsuKeyPassword != null

val isReleaseBuildRequested = gradle.startParameter.taskNames.any { task ->
    task.contains("Release", ignoreCase = true) &&
        !task.contains("UnitTest", ignoreCase = true) &&
        !task.contains("Lint", ignoreCase = true)
}

android {
    namespace = "app.arsumind.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.arsumind.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 153
        versionName = "1.5.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Export Room schemas for migration verification under version control.
        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
            arg("room.incremental", "true")
            arg("room.generateKotlin", "true")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                val keystore = File(arsuStoreFile!!)
                if (!keystore.exists()) {
                    throw GradleException("ARSU_STORE_FILE does not exist: ${keystore.absolutePath}")
                }
                storeFile = keystore
                storePassword = arsuStorePassword
                keyAlias = arsuKeyAlias
                keyPassword = arsuKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isDebuggable = true
            buildConfigField("boolean", "ALLOW_FAKE_PROVIDER", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            buildConfigField("boolean", "ALLOW_FAKE_PROVIDER", "false")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else if (isReleaseBuildRequested) {
                throw GradleException(
                    "Release signing credentials missing. Set ARSU_STORE_FILE, ARSU_STORE_PASSWORD, " +
                        "ARSU_KEY_ALIAS, and ARSU_KEY_PASSWORD. Debug keystore fallback is disabled."
                )
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        disable += listOf("MissingTranslation")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.sqlite.ktx)
    implementation(libs.sqlcipher.android)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.junit)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

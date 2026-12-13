plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val cutPlaybackDiagnostic = providers.gradleProperty("cutPlaybackDiagnostic").orNull == "true"
val cutTouchDiagnostic = providers.gradleProperty("cutTouchDiagnostic").orNull == "true"

android {
    namespace = "compressedge.joshattic.us"
    buildToolsVersion = "37.0.0"
    packaging { dex { useLegacyPackaging = true } }
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = when {
            cutPlaybackDiagnostic -> "app.cut.video.preview.playdiag"
            cutTouchDiagnostic -> "app.cut.video.preview.touchdiag"
            else -> "app.cut.video.preview"
        }
        manifestPlaceholders["cutAppLabel"] = when {
            cutPlaybackDiagnostic -> "CUT 正放诊断"
            cutTouchDiagnostic -> "CUT 拖动诊断"
            else -> "@string/app_name"
        }
        minSdk = 29
        targetSdk = 37
        versionCode = 85
        versionName = if (cutPlaybackDiagnostic) "0.6.18-playdiag" else if (cutTouchDiagnostic) "0.6.14-touchdiag" else "0.7.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    dependenciesInfo {
        includeInBundle = false
        includeInApk = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation(libs.androidx.core.ktx)
    implementation("androidx.activity:activity-ktx:1.8.0")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.common)
    testImplementation(libs.junit)
    testImplementation("org.mockito:mockito-core:5.5.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.1.0")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core:1.5.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

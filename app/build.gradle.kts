plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.genesislab.spatial"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.genesislab.spatial"
        minSdk = 35
        targetSdk = 35
        versionCode = 8
        versionName = "V1.1.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters.add("arm64-v8a") }
    }

    val signingEnv = listOf(
        "GENESIS_KEYSTORE_PATH",
        "GENESIS_KEYSTORE_PASSWORD",
        "GENESIS_KEY_ALIAS",
        "GENESIS_KEY_PASSWORD"
    ).associateWith { providers.environmentVariable(it).orNull }

    val releaseSigning = if (signingEnv.values.all { it == null }) {
        // Installable preview only. Store uploads must use the project's release key.
        signingConfigs.getByName("debug")
    } else {
        val missing = signingEnv.filterValues { it.isNullOrBlank() }.keys
        require(missing.isEmpty()) { "Missing release signing variables: ${missing.joinToString()}" }
        signingConfigs.create("release") {
            storeFile = file(requireNotNull(signingEnv["GENESIS_KEYSTORE_PATH"]))
            storePassword = signingEnv["GENESIS_KEYSTORE_PASSWORD"]
            keyAlias = signingEnv["GENESIS_KEY_ALIAS"]
            keyPassword = signingEnv["GENESIS_KEY_PASSWORD"]
        }
    }

    buildTypes {
        release {
            signingConfig = releaseSigning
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
    }
    androidResources {
        noCompress += listOf("usdz", "glb", "gltf", "bundle", "wav", "ogg")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation(libs.spatial.ui.tracking)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}

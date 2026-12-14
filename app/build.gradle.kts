plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "de.wischbgr.headstart"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.wischbgr.headstart"
        // The ZQ9109 head unit runs Android 10 (API 29).
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-draft"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Draft: sign release with the debug key so it can be sideloaded.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":plugin-api"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.viewpager2)
    implementation(libs.material)
}

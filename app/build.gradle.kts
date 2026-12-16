import java.util.Properties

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
        versionName = "0.1.0"
    }

    signingConfigs {
        // Release key from keystore.properties in the project root (local only, git-ignored):
        // storeFile, storePassword, keyAlias, keyPassword. Without it release builds use the debug key.
        val keyProps = Properties()
        val keyFile = rootProject.file("keystore.properties")
        if (keyFile.exists()) {
            keyFile.inputStream().use { keyProps.load(it) }
            create("release") {
                storeFile = file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // With keystore.properties, test builds use the release key too, so they install over
            // release builds on the head unit (and the other way round) without an uninstall.
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
        aidl = true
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

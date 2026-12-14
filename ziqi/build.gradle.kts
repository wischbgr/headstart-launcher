plugins {
    alias(libs.plugins.android.application)
}

// Headstart widget plugin for ZiQi head units (ZQ9109S): Radio, Music, BT music, BT phone, TPMS.
// It must be signed with the same key as Headstart, which loads its code.
android {
    namespace = "de.wischbgr.headstart.ziqi"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.wischbgr.headstart.ziqi"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-draft"
    }

    buildTypes {
        release {
            // Headstart loads the entry class by name: no shrinking or renaming.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(project(":plugin-api"))
}

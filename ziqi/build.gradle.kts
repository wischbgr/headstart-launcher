import java.util.Properties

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
            // Headstart loads the entry class by name: no shrinking or renaming.
            isMinifyEnabled = false
            // The same key as Headstart (it loads only plugins signed like itself).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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

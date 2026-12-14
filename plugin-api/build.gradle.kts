plugins {
    alias(libs.plugins.android.library)
}

// The interface between Headstart and widget plugin APKs. Headstart bundles it; plugins only
// compile against it (compileOnly) and get Headstart's copy at runtime.
android {
    namespace = "de.wischbgr.headstart.plugin"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

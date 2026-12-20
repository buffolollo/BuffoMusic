plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.buffomusic.core.model"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
}
